package com.girocerto.camera

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.PowerManager
import android.view.ViewConfiguration
import android.widget.ImageButton
import android.widget.Toast
import androidx.compose.ui.graphics.toArgb
import com.girocerto.app.R
import com.girocerto.app.theme.DarkColors
import com.girocerto.monitoring.CopilotPreferences
import kotlin.math.hypot
import android.graphics.ImageFormat
import android.graphics.PixelFormat
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.CompositionSettings
import androidx.camera.core.ConcurrentCamera
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.ExperimentalPersistentRecording
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

enum class VlogMode { SCREEN, POPUP, HIDDEN }
enum class CamMode { STARTING, DUAL, SINGLE, ERROR }

data class VlogState(
    val running: Boolean = false,
    val camMode: CamMode = CamMode.STARTING,
    val mode: VlogMode = VlogMode.SCREEN,
    val recording: Boolean = false,
    val seconds: Long = 0,
    val torch: Boolean = false,
    val frontBig: Boolean = false,
    val corner: Int = 1,
    val size: Int = 1,
    val notice: String? = null,
    val lastSaved: String? = null,
)

/**
 * Câmera do vlog. Mantém as câmeras ligadas e grava num serviço em primeiro plano,
 * para a gravação continuar com o app em segundo plano (modo segundo plano, com aviso na notificação) ou com a janela
 * flutuante de prévia (modo pop-up). No modo câmera dupla, o CameraX junta a traseira e a
 * frontal num único vídeo (picture-in-picture).
 */
class VlogCameraService : LifecycleService() {

    companion object {
        private const val CHANNEL = "vlog_camera"
        private const val NOTIFICATION_ID = 4711
        private const val EXTRA_MODE = "mode"
        private const val EXTRA_RECORD = "record"
        private const val MIN_FREE_BYTES = 500L * 1024 * 1024
        private const val HEALTH_CHECK_SECONDS = 10L
        const val ACTION_STOP = "com.girocerto.camera.STOP"
        const val ACTION_TOGGLE_RECORD = "com.girocerto.camera.TOGGLE_RECORD"

        val SIZES = floatArrayOf(0.26f, 0.34f, 0.44f)

        private val _state = MutableStateFlow(VlogState())
        val state: StateFlow<VlogState> = _state

        @Volatile
        var instance: VlogCameraService? = null
            private set

        fun start(context: Context, mode: VlogMode, record: Boolean = false) {
            val intent = Intent(context, VlogCameraService::class.java).putExtra(EXTRA_MODE, mode.name).putExtra(EXTRA_RECORD, record)
            ContextCompat.startForegroundService(context, intent)
        }

        /** Where the camera goes when the driver leaves its screen, as chosen in Copiloto. */
        fun outsideMode(context: Context) =
            if (CopilotPreferences(context).read().cameraFloating && Settings.canDrawOverlays(context)) VlogMode.POPUP else VlogMode.HIDDEN

        private var busyTop = 0

        /** Height, from the top of the screen, taken by the offer analysis; zero when it is gone. */
        fun keepBelow(bottom: Int) {
            if (busyTop == bottom) return
            busyTop = bottom
            instance?.popup?.place()
        }
    }

    private val prefs by lazy { getSharedPreferences("dual_camera_v2", Context.MODE_PRIVATE) }
    private var provider: ProcessCameraProvider? = null
    private var preview: Preview? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var cameras: List<Camera> = emptyList()
    private var recording: Recording? = null
    private var screenProvider: Preview.SurfaceProvider? = null
    private var popup: VlogPopup? = null
    private var recordWhenReady = false
    private var closeWhenSaved = false
    private var stopReason: String? = null
    private var readerThread: HandlerThread? = null
    private var readerHandler: Handler? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Câmera do vlog", NotificationManager.IMPORTANCE_LOW))
        readerThread = HandlerThread("vlog-hidden-preview").also { it.start() }
        readerHandler = Handler(readerThread!!.looper)
        _state.value = VlogState(
            running = true,
            frontBig = prefs.getBoolean("frontBig", false),
            corner = prefs.getInt("corner", 1),
            size = prefs.getInt("size", 1),
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        startForegroundCompat()
        when (intent?.action) {
            ACTION_STOP -> { shutdown(); return START_NOT_STICKY }
            ACTION_TOGGLE_RECORD -> { if (recording != null) finishRecording() else startRecording(); return START_NOT_STICKY }
        }
        val requested = intent?.getStringExtra(EXTRA_MODE)?.let { runCatching { VlogMode.valueOf(it) }.getOrNull() }
        if (requested != null) _state.update { it.copy(mode = requested) }
        if (intent?.getBooleanExtra(EXTRA_RECORD, false) == true) recordWhenReady = true
        if (provider == null) {
            val future = ProcessCameraProvider.getInstance(this)
            future.addListener({
                try {
                    provider = future.get()
                    bind()
                    recordIfRequested()
                } catch (e: Exception) {
                    _state.update { it.copy(camMode = CamMode.ERROR, notice = "Não consegui abrir a câmera: ${e.message}") }
                }
            }, ContextCompat.getMainExecutor(this))
        } else {
            applySurface()
            recordIfRequested()
        }
        return START_NOT_STICKY
    }

    private fun recordIfRequested() {
        if (!recordWhenReady || _state.value.camMode !in setOf(CamMode.DUAL, CamMode.SINGLE)) return
        recordWhenReady = false
        startRecording()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        popup?.place()
    }

    override fun onDestroy() {
        recording?.stop()
        recording = null
        popup?.dismiss()
        popup = null
        provider?.unbindAll()
        readerThread?.quitSafely()
        instance = null
        _state.value = VlogState(running = false)
        super.onDestroy()
    }

    private fun hasPermission(permission: String) =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun startForegroundCompat() {
        var types = ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
        if (hasPermission(Manifest.permission.RECORD_AUDIO)) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), types)
        } catch (e: Exception) {
            try {
                startForeground(NOTIFICATION_ID, buildNotification())
            } catch (e2: Exception) {
                _state.update { it.copy(notice = "O Android não deixou a câmera rodar em segundo plano: ${e.message}") }
            }
        }
    }

    private fun buildNotification(): Notification {
        val s = _state.value
        val open = PendingIntent.getActivity(
            this, 1, Intent(this, DualCameraActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val toggle = PendingIntent.getService(
            this, 2, Intent(this, VlogCameraService::class.java).setAction(ACTION_TOGGLE_RECORD),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stop = PendingIntent.getService(
            this, 3, Intent(this, VlogCameraService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(com.girocerto.app.R.drawable.ic_notification)
            .setContentTitle(if (s.recording) "Gravando vídeo" else "Câmera ligada")
            .setContentText("Toque para abrir a câmera")
            .setContentIntent(open)
            .setOngoing(true)
            // The system counts the time: one update per recording instead of one per second.
            .setUsesChronometer(s.recording).setShowWhen(s.recording)
            .setWhen(System.currentTimeMillis() - s.seconds * 1000)
            .setOnlyAlertOnce(true)
            .addAction(0, if (s.recording) "Parar gravação" else "Gravar", toggle)
            .addAction(0, "Fechar câmera", stop)
            .build()
    }

    private fun refreshNotification() {
        if (Build.VERSION.SDK_INT >= 33 && !hasPermission(Manifest.permission.POST_NOTIFICATIONS)) return
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification())
    }

    /** Closes the camera. A video in progress is saved first. */
    fun shutdown() {
        if (recording != null) {
            closeWhenSaved = true
            stopRecording()
            return
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    // ---------- Câmeras ----------

    private fun findConcurrentPair(p: ProcessCameraProvider): Pair<CameraInfo, CameraInfo>? {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_CONCURRENT)) return null
        val combos = try { p.availableConcurrentCameraInfos } catch (e: Exception) { emptyList() }
        for (combo in combos) {
            val back = CameraSelector.DEFAULT_BACK_CAMERA.filter(combo).firstOrNull()
            val front = CameraSelector.DEFAULT_FRONT_CAMERA.filter(combo).firstOrNull()
            if (back != null && front != null) return back to front
        }
        return null
    }

    private fun pipSettings(): CompositionSettings {
        val s = _state.value
        val scale = SIZES[s.size.coerceIn(0, SIZES.size - 1)]
        val margin = 0.05f
        val d = 1f - scale - margin
        val (x, y) = when (s.corner % 4) {
            0 -> -d to d
            1 -> d to d
            2 -> d to -d
            else -> -d to -d
        }
        return CompositionSettings.Builder().setAlpha(1f).setOffset(x, y).setScale(scale, scale).build()
    }

    private fun createPreview() = Preview.Builder().setResolutionSelector(
        ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY).build()
    ).build()

    private fun createVideo() = VideoCapture.withOutput(
        Recorder.Builder()
            .setQualitySelector(QualitySelector.from(Quality.HD, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)))
            .build()
    )

    private fun bind() {
        val p = provider ?: return
        p.unbindAll()
        cameras = emptyList()
        // The same use cases are bound again, so a recording survives switching cameras.
        val newPreview = preview ?: createPreview().also { preview = it }
        val newVideo = videoCapture ?: createVideo().also { videoCapture = it }

        val pair = findConcurrentPair(p)
        var notice: String? = null
        if (pair != null) {
            try {
                _state.update { it.copy(camMode = CamMode.DUAL) }
                applySurface()
                val group = UseCaseGroup.Builder().addUseCase(newPreview).addUseCase(newVideo).build()
                val frontBig = _state.value.frontBig
                val big = if (frontBig) pair.second else pair.first
                val small = if (frontBig) pair.first else pair.second
                val bigConfig = ConcurrentCamera.SingleCameraConfig(big.cameraSelector, group, CompositionSettings.Builder().setAlpha(1f).setOffset(0f, 0f).setScale(1f, 1f).build(), this)
                val smallConfig = ConcurrentCamera.SingleCameraConfig(small.cameraSelector, group, pipSettings(), this)
                val concurrent = p.bindToLifecycle(listOf(bigConfig, smallConfig))
                cameras = concurrent.cameras
                _state.update { it.copy(camMode = CamMode.DUAL, notice = null) }
                reapplyTorch()
                return
            } catch (e: Exception) {
                p.unbindAll()
                notice = "O celular recusou as duas câmeras juntas. Gravando com uma por vez."
            }
        } else {
            notice = "Este celular grava uma câmera por vez. Toque em Trocar para mudar."
        }
        try {
            _state.update { it.copy(camMode = CamMode.SINGLE, notice = notice) }
            applySurface()
            val selector = if (_state.value.frontBig) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
            cameras = listOf(p.bindToLifecycle(this, selector, newPreview, newVideo))
            reapplyTorch()
        } catch (e: Exception) {
            _state.update { it.copy(camMode = CamMode.ERROR, notice = "Não consegui abrir a câmera: ${e.message}") }
        }
    }

    private val hiddenProvider = Preview.SurfaceProvider { request ->
        val res = request.resolution
        // Na câmera dupla a imagem passa pelo compositor (OpenGL), que escreve em RGBA.
        // Com uma câmera só, a câmera escreve direto, então usamos o formato privado.
        val format = if (_state.value.camMode == CamMode.DUAL) PixelFormat.RGBA_8888 else ImageFormat.PRIVATE
        val reader = ImageReader.newInstance(res.width, res.height, format, 3)
        reader.setOnImageAvailableListener({ r -> r.acquireLatestImage()?.close() }, readerHandler)
        request.provideSurface(reader.surface, ContextCompat.getMainExecutor(this)) { reader.close() }
    }

    private fun applySurface() {
        val prev = preview ?: return
        when (_state.value.mode) {
            VlogMode.SCREEN -> {
                popup?.dismiss(); popup = null
                prev.setSurfaceProvider(screenProvider ?: hiddenProvider)
            }
            VlogMode.POPUP -> {
                if (!Settings.canDrawOverlays(this)) {
                    _state.update { it.copy(mode = VlogMode.HIDDEN, notice = "Sem permissão de janela flutuante. A câmera segue em segundo plano.") }
                    applySurface()
                    return
                }
                val p = popup ?: VlogPopup().also { popup = it }
                prev.setSurfaceProvider(p.previewView.surfaceProvider)
            }
            VlogMode.HIDDEN -> {
                popup?.dismiss(); popup = null
                prev.setSurfaceProvider(hiddenProvider)
            }
        }
    }

    fun attachScreen(surfaceProvider: Preview.SurfaceProvider) {
        screenProvider = surfaceProvider
        _state.update { it.copy(mode = VlogMode.SCREEN) }
        applySurface()
    }

    fun detachScreen() {
        screenProvider = null
        if (_state.value.mode == VlogMode.SCREEN) applySurface()
    }

    fun setMode(mode: VlogMode) {
        _state.update { it.copy(mode = mode) }
        applySurface()
    }

    // ---------- Controles ----------

    private fun reapplyTorch() {
        val on = _state.value.torch
        if (on) cameras.forEach { cam -> if (cam.cameraInfo.hasFlashUnit()) cam.cameraControl.enableTorch(true) }
    }

    fun hasTorch() = cameras.any { it.cameraInfo.hasFlashUnit() }

    fun toggleTorch(): Boolean {
        val withFlash = cameras.filter { it.cameraInfo.hasFlashUnit() }
        if (withFlash.isEmpty()) {
            _state.update { it.copy(torch = false, notice = "A câmera em uso não tem flash.") }
            return false
        }
        val next = !_state.value.torch
        withFlash.forEach { it.cameraControl.enableTorch(next) }
        _state.update { it.copy(torch = next) }
        return true
    }

    /** The two-camera layout is fixed while it is being recorded. */
    private fun layoutLocked() = recording != null && _state.value.camMode == CamMode.DUAL

    fun swap() {
        if (layoutLocked()) return
        _state.update { it.copy(frontBig = !it.frontBig, torch = false) }
        prefs.edit().putBoolean("frontBig", _state.value.frontBig).apply()
        bind()
    }

    fun nextCorner() {
        if (layoutLocked()) return
        _state.update { it.copy(corner = (it.corner + 1) % 4) }
        prefs.edit().putInt("corner", _state.value.corner).apply()
        if (_state.value.camMode == CamMode.DUAL) bind()
    }

    fun nextSize() {
        if (layoutLocked()) return
        _state.update { it.copy(size = (it.size + 1) % SIZES.size) }
        prefs.edit().putInt("size", _state.value.size).apply()
        if (_state.value.camMode == CamMode.DUAL) bind()
    }

    fun toggleRecording() {
        if (recording != null) stopRecording() else startRecording()
    }

    @SuppressLint("MissingPermission")
    @androidx.annotation.OptIn(ExperimentalPersistentRecording::class)
    fun startRecording() {
        val vc = videoCapture ?: return
        if (recording != null) return
        if (freeBytes() < MIN_FREE_BYTES) {
            announce("Pouco espaço no celular. Libere pelo menos 500 MB para gravar.")
            return
        }
        stopReason = null
        val name = "GiroCerto_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.RELATIVE_PATH, "Movies/GiroCerto")
        }
        val output = MediaStoreOutputOptions.Builder(contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            .setContentValues(values)
            .build()
        var pending = vc.output.prepareRecording(this, output).asPersistentRecording()
        if (hasPermission(Manifest.permission.RECORD_AUDIO)) pending = pending.withAudioEnabled()
        try {
            recording = pending.start(ContextCompat.getMainExecutor(this)) { event ->
                when (event) {
                    is VideoRecordEvent.Start -> {
                        _state.update { it.copy(recording = true, seconds = 0, lastSaved = null) }
                        refreshNotification(); popup?.refresh()
                    }
                    is VideoRecordEvent.Status -> {
                        val sec = event.recordingStats.recordedDurationNanos / 1_000_000_000L
                        if (sec != _state.value.seconds) {
                            _state.update { it.copy(seconds = sec) }
                            popup?.refresh()
                            if (sec % HEALTH_CHECK_SECONDS == 0L) protectPhone()
                        }
                    }
                    is VideoRecordEvent.Finalize -> {
                        recording = null
                        val closing = closeWhenSaved
                        closeWhenSaved = false
                        val ok = !event.hasError() || event.error == VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE
                        _state.update {
                            it.copy(
                                recording = false,
                                lastSaved = if (ok) "Vídeo salvo na galeria, em GiroCerto" else null,
                                notice = null
                            )
                        }
                        announce(listOfNotNull(stopReason, if (ok) null else "A gravação falhou (erro ${event.error}).").joinToString(" "), ok)
                        refreshNotification(); popup?.refresh()
                        if (closing) shutdown()
                    }
                    else -> Unit
                }
            }
        } catch (e: Exception) {
            recording = null
            _state.update { it.copy(notice = "Não consegui começar a gravar: ${e.message}") }
        }
    }

    fun stopRecording() {
        recording?.stop()
    }

    /** Stop from the menu, the notification or voice: outside its screen the camera also turns off. */
    fun finishRecording() {
        if (_state.value.mode == VlogMode.SCREEN) stopRecording() else shutdown()
    }

    /** Outside the camera screen nobody reads the notice there, so it also becomes a toast. */
    private fun announce(problem: String, saved: Boolean = false) {
        if (problem.isNotBlank()) _state.update { it.copy(notice = problem) }
        if (_state.value.mode == VlogMode.SCREEN) return
        val text = listOf(problem, if (saved) "Vídeo salvo na galeria, em GiroCerto" else "").filter { it.isNotBlank() }.joinToString(" ")
        if (text.isNotBlank()) Toast.makeText(this, text, Toast.LENGTH_LONG).show()
    }

    private fun freeBytes() = runCatching {
        android.os.StatFs(android.os.Environment.getExternalStorageDirectory().path).availableBytes
    }.getOrDefault(Long.MAX_VALUE)

    /** The ride apps come first: stops before a full disk or an overheated phone affects them. */
    private fun protectPhone() {
        val hot = Build.VERSION.SDK_INT >= 29 &&
            getSystemService(PowerManager::class.java).currentThermalStatus >= PowerManager.THERMAL_STATUS_CRITICAL
        stopReason = when {
            freeBytes() < MIN_FREE_BYTES -> "Gravação encerrada: pouco espaço no celular."
            hot -> "Gravação encerrada: o celular esquentou demais."
            else -> return
        }
        stopRecording()
    }

    private fun formatTime(seconds: Long) = "%02d:%02d".format(seconds / 60, seconds % 60)

    // ---------- Janela flutuante ----------

    /** Small preview over the driver app: drag to move, tap to open the camera. */
    private inner class VlogPopup {
        private val context = this@VlogCameraService
        private val wm = getSystemService(WindowManager::class.java)
        private val colors = DarkColors
        private val density = resources.displayMetrics.density
        private fun dp(v: Int) = (v * density).roundToInt()
        private var screenLight = false
        private var homeX = prefs.getInt("popupX", dp(12))
        private var homeY = prefs.getInt("popupY", resources.displayMetrics.heightPixels / 2)

        val previewView = PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
        private val time = TextView(context).apply {
            setTextColor(colors.onStatus.toArgb()); textSize = 12f; typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = false
            setPadding(dp(8), dp(4), dp(8), dp(4))
            background = rounded(colors.negative.toArgb(), 10)
        }
        private val frame = FrameLayout(context).apply {
            addView(previewView, FrameLayout.LayoutParams(-1, -1))
            addView(time, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply { setMargins(dp(8), dp(8), 0, 0) })
        }
        private val recordButton = button(R.drawable.ic_camera, "Gravar") { if (recording != null) stopRecording() else startRecording() }
        private val lightButton = button(R.drawable.ic_flash, "Luz da tela") { toggleLight() }
        private val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(colors.background.toArgb(), 16)
            clipToOutline = true
            addView(frame, LinearLayout.LayoutParams(dp(PopupSize.WIDTH), dp(176)))
            addView(LinearLayout(context).apply {
                listOf(recordButton, lightButton, button(R.drawable.ic_close, "Fechar câmera") { shutdown() })
                    .forEach { addView(it, LinearLayout.LayoutParams(0, dp(48), 1f)) }
            }, LinearLayout.LayoutParams(dp(PopupSize.WIDTH), -2))
        }
        private val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }

        init {
            val slop = ViewConfiguration.get(context).scaledTouchSlop
            var startX = 0; var startY = 0; var touchX = 0f; var touchY = 0f; var dragging = false
            previewView.contentDescription = "Prévia da câmera. Toque para abrir; arraste para mover."
            previewView.setOnClickListener { startActivity(DualCameraActivity.open(context)) }
            previewView.setOnTouchListener { view, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { startX = params.x; startY = params.y; touchX = e.rawX; touchY = e.rawY; dragging = false }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = e.rawX - touchX; val dy = e.rawY - touchY
                        if (!dragging && hypot(dx, dy) > slop) dragging = true
                        if (dragging) { homeX = startX + dx.roundToInt(); homeY = startY + dy.roundToInt(); place() }
                    }
                    MotionEvent.ACTION_UP ->
                        if (dragging) { homeX = params.x; homeY = params.y; prefs.edit().putInt("popupX", homeX).putInt("popupY", homeY).apply() }
                        else view.performClick()
                }
                true
            }
            position()
            wm.addView(root, params)
            refresh()
        }

        private fun rounded(fill: Int, radius: Int) = GradientDrawable().apply { setColor(fill); cornerRadius = dp(radius).toFloat() }

        private fun button(icon: Int, description: String, onClick: () -> Unit) = ImageButton(context).apply {
            setImageResource(icon); contentDescription = description
            imageTintList = ColorStateList.valueOf(colors.text.toArgb())
            background = RippleDrawable(ColorStateList.valueOf(colors.outline.toArgb()), null, null)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setOnClickListener { onClick() }
        }

        /** Keeps the window on screen and below the offer analysis while that is showing. */
        private fun position() {
            val metrics = resources.displayMetrics
            val height = root.height.takeIf { it > 0 } ?: dp(224)
            val top = if (busyTop > 0) busyTop + dp(8) else 0
            params.x = homeX.coerceIn(0, (metrics.widthPixels - dp(PopupSize.WIDTH)).coerceAtLeast(0))
            params.y = homeY.coerceAtLeast(top).coerceIn(0, (metrics.heightPixels - height).coerceAtLeast(0))
        }

        fun place() {
            val x = params.x; val y = params.y
            position()
            if (x != params.x || y != params.y) runCatching { wm.updateViewLayout(root, params) }
        }

        private fun toggleLight() {
            screenLight = !screenLight
            val pad = if (screenLight) dp(14) else 0
            frame.setPadding(pad, pad, pad, pad)
            frame.setBackgroundColor(if (screenLight) Color.WHITE else Color.TRANSPARENT)
            params.screenBrightness = if (screenLight) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL
            else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            runCatching { wm.updateViewLayout(root, params) }
            lightButton.imageTintList = ColorStateList.valueOf((if (screenLight) colors.accent else colors.text).toArgb())
        }

        fun refresh() {
            val s = _state.value
            time.visibility = if (s.recording) View.VISIBLE else View.GONE
            time.text = formatTime(s.seconds)
            if (recordButton.tag == s.recording) return
            recordButton.tag = s.recording
            recordButton.setImageResource(if (s.recording) R.drawable.ic_stop else R.drawable.ic_camera)
            recordButton.contentDescription = if (s.recording) "Parar gravação" else "Gravar"
            recordButton.imageTintList = ColorStateList.valueOf((if (s.recording) colors.negative else colors.text).toArgb())
        }

        fun dismiss() {
            runCatching { wm.removeView(root) }
        }
    }

    private object PopupSize { const val WIDTH = 144 }
}
