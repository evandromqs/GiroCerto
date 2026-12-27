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
import android.graphics.Color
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
 * para a gravação continuar com o app em segundo plano (modo oculto) ou com a janela
 * flutuante de prévia (modo pop-up). No modo câmera dupla, o CameraX junta a traseira e a
 * frontal num único vídeo (picture-in-picture).
 */
class VlogCameraService : LifecycleService() {

    companion object {
        private const val CHANNEL = "vlog_camera"
        private const val NOTIFICATION_ID = 4711
        const val EXTRA_MODE = "mode"
        const val ACTION_STOP = "com.girocerto.camera.STOP"
        const val ACTION_TOGGLE_RECORD = "com.girocerto.camera.TOGGLE_RECORD"

        val SIZES = floatArrayOf(0.26f, 0.34f, 0.44f)
        val CORNER_NAMES = arrayOf("canto 1", "canto 2", "canto 3", "canto 4")

        private val _state = MutableStateFlow(VlogState())
        val state: StateFlow<VlogState> = _state

        @Volatile
        var instance: VlogCameraService? = null
            private set

        fun start(context: Context, mode: VlogMode) {
            val intent = Intent(context, VlogCameraService::class.java).putExtra(EXTRA_MODE, mode.name)
            ContextCompat.startForegroundService(context, intent)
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
            ACTION_TOGGLE_RECORD -> { toggleRecording(); return START_NOT_STICKY }
        }
        val requested = intent?.getStringExtra(EXTRA_MODE)?.let { runCatching { VlogMode.valueOf(it) }.getOrNull() }
        if (requested != null) _state.update { it.copy(mode = requested) }
        if (provider == null) {
            val future = ProcessCameraProvider.getInstance(this)
            future.addListener({
                try {
                    provider = future.get()
                    bind()
                } catch (e: Exception) {
                    _state.update { it.copy(camMode = CamMode.ERROR, notice = "Não consegui abrir a câmera: ${e.message}") }
                }
            }, ContextCompat.getMainExecutor(this))
        } else {
            applySurface()
        }
        return START_NOT_STICKY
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
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle(if (s.recording) "Gravando vlog ${formatTime(s.seconds)}" else "Câmera do Giro Certo ligada")
            .setContentText("Toque para abrir a câmera")
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, if (s.recording) "Parar gravação" else "Gravar", toggle)
            .addAction(0, "Fechar câmera", stop)
            .build()
    }

    private fun refreshNotification() {
        if (Build.VERSION.SDK_INT >= 33 && !hasPermission(Manifest.permission.POST_NOTIFICATIONS)) return
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification())
    }

    fun shutdown() {
        recording?.stop()
        recording = null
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

    private fun bind() {
        val p = provider ?: return
        p.unbindAll()
        cameras = emptyList()
        val ratio = ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
            .build()
        val newPreview = Preview.Builder().setResolutionSelector(ratio).build()
        val recorder = Recorder.Builder()
            .setQualitySelector(QualitySelector.from(Quality.HD, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)))
            .build()
        val newVideo = VideoCapture.withOutput(recorder)
        preview = newPreview
        videoCapture = newVideo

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
                notice = "Este celular recusou as duas câmeras juntas (${e.message}). Gravando com uma câmera por vez."
            }
        } else {
            notice = "Este celular não abre a frontal e a traseira ao mesmo tempo. Gravando com uma câmera por vez (use Trocar)."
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
                    _state.update { it.copy(mode = VlogMode.HIDDEN, notice = "Sem permissão de janela flutuante. Gravando no modo oculto.") }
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

    fun toggleTorch(): Boolean {
        val withFlash = cameras.filter { it.cameraInfo.hasFlashUnit() }
        if (withFlash.isEmpty()) {
            _state.update { it.copy(torch = false, notice = "A câmera ligada agora não tem flash. Deixe a traseira grande e tente de novo.") }
            return false
        }
        val next = !_state.value.torch
        withFlash.forEach { it.cameraControl.enableTorch(next) }
        _state.update { it.copy(torch = next) }
        return true
    }

    fun swap() {
        _state.update { it.copy(frontBig = !it.frontBig, torch = false) }
        prefs.edit().putBoolean("frontBig", _state.value.frontBig).apply()
        bind()
    }

    fun nextCorner() {
        _state.update { it.copy(corner = (it.corner + 1) % 4) }
        prefs.edit().putInt("corner", _state.value.corner).apply()
        if (_state.value.camMode == CamMode.DUAL) bind()
    }

    fun nextSize() {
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
                            refreshNotification(); popup?.refresh()
                        }
                    }
                    is VideoRecordEvent.Finalize -> {
                        recording = null
                        val ok = !event.hasError() || event.error == VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE
                        _state.update {
                            it.copy(
                                recording = false,
                                lastSaved = if (ok) "Vídeo salvo em Filmes/GiroCerto ($name.mp4)" else null,
                                notice = if (ok) it.notice else "A gravação falhou (erro ${event.error})."
                            )
                        }
                        refreshNotification(); popup?.refresh()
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

    private fun formatTime(seconds: Long) = "%02d:%02d".format(seconds / 60, seconds % 60)

    // ---------- Janela flutuante (pop-up) ----------

    private inner class VlogPopup {
        private val wm = getSystemService(WindowManager::class.java)
        private val density = resources.displayMetrics.density
        private fun dp(v: Int) = (v * density).roundToInt()

        val previewView = PreviewView(this@VlogCameraService).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
        private var flashOn = false
        private val frame = FrameLayout(this@VlogCameraService).apply { setBackgroundColor(Color.DKGRAY) }
        private val recordButton = button("● Gravar") { toggleRecording() }
        private val flashButton = button("Flash") { toggleFlash() }
        private val root = LinearLayout(this@VlogCameraService).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            addView(frame, LinearLayout.LayoutParams(dp(132), dp(234)))
            val row = LinearLayout(this@VlogCameraService).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(recordButton, LinearLayout.LayoutParams(0, dp(36), 1f))
                addView(flashButton, LinearLayout.LayoutParams(0, dp(36), 1f))
                addView(button("✕") { shutdown() }, LinearLayout.LayoutParams(dp(36), dp(36)))
            }
            addView(row, LinearLayout.LayoutParams(dp(132), LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        private val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt("popupX", dp(16))
            y = prefs.getInt("popupY", dp(120))
        }

        init {
            frame.addView(previewView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            var startX = 0; var startY = 0; var touchX = 0f; var touchY = 0f
            val drag = View.OnTouchListener { _, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { startX = params.x; startY = params.y; touchX = e.rawX; touchY = e.rawY; true }
                    MotionEvent.ACTION_MOVE -> {
                        params.x = startX + (e.rawX - touchX).roundToInt()
                        params.y = startY + (e.rawY - touchY).roundToInt()
                        runCatching { wm.updateViewLayout(root, params) }
                        true
                    }
                    MotionEvent.ACTION_UP -> { prefs.edit().putInt("popupX", params.x).putInt("popupY", params.y).apply(); true }
                    else -> false
                }
            }
            previewView.setOnTouchListener(drag)
            frame.setOnTouchListener(drag)
            wm.addView(root, params)
            refresh()
        }

        private fun button(label: String, onClick: () -> Unit) = TextView(this@VlogCameraService).apply {
            text = label
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            textSize = 13f
            setOnClickListener { onClick() }
        }

        private fun toggleFlash() {
            flashOn = !flashOn
            val pad = if (flashOn) dp(14) else 0
            frame.setPadding(pad, pad, pad, pad)
            frame.setBackgroundColor(if (flashOn) Color.WHITE else Color.DKGRAY)
            params.screenBrightness = if (flashOn) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL
            else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            runCatching { wm.updateViewLayout(root, params) }
            refresh()
        }

        fun refresh() {
            val s = _state.value
            recordButton.text = if (s.recording) "■ ${formatTime(s.seconds)}" else "● Gravar"
            recordButton.setTextColor(if (s.recording) Color.RED else Color.WHITE)
            flashButton.setTextColor(if (flashOn) Color.YELLOW else Color.WHITE)
        }

        fun dismiss() {
            runCatching { wm.removeView(root) }
        }
    }
}
