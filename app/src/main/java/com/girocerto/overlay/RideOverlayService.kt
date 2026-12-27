package com.girocerto.overlay

import android.app.Service
import android.util.Log
import android.content.Intent
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.girocerto.app.GiroCertoApp
import com.girocerto.app.MainActivity
import com.girocerto.app.theme.DarkColors
import com.girocerto.app.theme.LightColors
import com.girocerto.app.theme.Motion
import com.girocerto.domain.usecase.AnalyzeRideOffer
import com.girocerto.domain.model.RideAnalysis
import com.girocerto.domain.model.RideOffer
import com.girocerto.domain.model.TrafficLightStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import com.girocerto.camera.DualCameraActivity
import com.girocerto.camera.VlogCameraService
import com.girocerto.monitoring.CopilotPreferences
import java.util.Locale

/**
 * Serviço de Janela Flutuante (Overlay) do Giro Certo.
 *
 * Suporta três modos visuais:
 * 1. [Mode.BUBBLE]: Botão flutuante compacto e permanente na lateral da tela ("GC" com indicador verde).
 * 2. [Mode.OFFER_CARD]: Card completo de análise expandido automaticamente ao receber oferta da Uber, 99, iFood, etc.
 * 3. [Mode.QUICK_MENU]: Painel rápido de status e atalhos exibido ao tocar na bolha.
 */
class RideOverlayService : Service() {

    private enum class Mode {
        BUBBLE,
        OFFER_CARD,
        QUICK_MENU
    }

    private lateinit var windowHost: OverlayWindowHost
    private var currentView: View? = null
    private var currentMode: Mode = Mode.BUBBLE
    private var trashTarget: FrameLayout? = null
    private var trashHovered = false
    private var params: WindowManager.LayoutParams? = null
    // Posição na tela (persistida durante a sessão)
    private var posX: Int = 30
    private var posY: Int = 300
    private var dockRight = true

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val autoDismissHandler = Handler(Looper.getMainLooper())
    private var currentAnalysis: RideAnalysis? = null
    // A card that ran out of time must not come back while the driver app still shows the offer.
    private val recentOffers = RecentOffers(onExpired = { rejectedOffers.add(it, android.os.SystemClock.elapsedRealtime()) })
    private val analyzeRideOffer = AnalyzeRideOffer()
    private val expiryTick = object : Runnable {
        override fun run() {
            val entries = recentOffers.active(android.os.SystemClock.elapsedRealtime())
            currentAnalysis = entries.firstOrNull()?.analysis
            if (currentMode == Mode.OFFER_CARD) {
                if (entries.isEmpty()) switchToBubble() else renderRecentOffers()
            }
            if (entries.isNotEmpty()) autoDismissHandler.postDelayed(this, if (currentMode == Mode.OFFER_CARD) TICK_MILLIS else 1000)
        }
    }

    inner class LocalBinder : android.os.Binder() { val service get() = this@RideOverlayService }
    override fun onBind(intent: Intent?): IBinder = LocalBinder()
    fun ensureBubble() { if (!OverlayController.hidden(this) && currentView?.isAttachedToWindow != true) showBubbleMode() }
    fun updateReaderStatus(message: String) {
        // Technical reader details remain in Copilot diagnostics, outside the driving panel.
    }
    fun dismiss() { removeOverlay(); stopSelf() }


    override fun onCreate() {
        super.onCreate()
        windowHost = OverlayWindowHost(this)
        readRestingCorner()
        serviceScope.launch {
            VlogCameraService.state.map { it.recording }.distinctUntilChanged().drop(1).collect {
                // The bubble carries the recording mark; the menu carries the record/stop button.
                if (currentView?.isAttachedToWindow == true) when (currentMode) {
                    Mode.BUBBLE -> showBubbleMode()
                    Mode.QUICK_MENU -> showQuickMenuMode()
                    Mode.OFFER_CARD -> Unit
                }
            }
        }
        Log.i("GiroOverlay", "Overlay service created")
    }

    /** Applies a corner chosen in the app while the bubble is already on screen. */
    fun moveToRestingCorner() {
        readRestingCorner()
        if (currentMode == Mode.BUBBLE && currentView != null) showBubbleMode()
    }

    private fun readRestingCorner() {
        val corner = CopilotPreferences(this).read().restingCorner
        dockRight = corner == OverlayCorner.TOP_RIGHT || corner == OverlayCorner.BOTTOM_RIGHT
        posX = if (corner == OverlayCorner.TOP_RIGHT || corner == OverlayCorner.BOTTOM_RIGHT)
            resources.displayMetrics.widthPixels - bubbleSize() - dpToPx(12) else dpToPx(12)
        posY = if (corner == OverlayCorner.BOTTOM_LEFT || corner == OverlayCorner.BOTTOM_RIGHT)
            resources.displayMetrics.heightPixels - bubbleSize() - dpToPx(80) else dpToPx(100)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) return START_NOT_STICKY

        when (intent.action) {
            ACTION_STOP -> {
                removeOverlay()
                stopSelf()
            }
            ACTION_START_BUBBLE -> {
                showBubbleMode()
            }
            ACTION_SHOW -> {
                Log.i("GiroOverlay", "Offer service request received")
                val reason = intent.getStringExtra(EXTRA_REASON) ?: ""
                val appName = intent.getStringExtra(EXTRA_APP_NAME) ?: "Giro Certo"
                val destination = intent.getStringExtra(EXTRA_DESTINATION) ?: ""
                val fare = intent.getDoubleExtra(EXTRA_FARE, 0.0)
                val distance = intent.getDoubleExtra(EXTRA_DISTANCE, 0.0)
                val duration = intent.getIntExtra(EXTRA_DURATION, 0)

                val offer = RideOffer(
                    fare = fare,
                    distanceKm = distance,
                    durationMinutes = duration,
                    appName = appName,
                    destinationAddress = destination,
                    pickupDistanceKm = intent.getDoubleExtra("pickup_distance", 0.0),
                    pickupAddress = intent.getStringExtra("pickup_address") ?: "",
                    category = intent.getStringExtra("category") ?: "Corrida",
                    passengerRating = if (intent.hasExtra("rating")) intent.getDoubleExtra("rating", 0.0) else null,
                    sourcePackage = intent.getStringExtra("source_package") ?: "",
                    addedMinutes = intent.getIntExtra("added_minutes", 0)
                )
                val settings = GiroCertoApp.instance.settingsRepository.settings.value
                if (rejectedOffers.contains(offer, android.os.SystemClock.elapsedRealtime())) {
                    Log.i("GiroOverlay", "Offer rejected moments ago; not showing it again")
                    ensureBubble()
                    return START_NOT_STICKY
                }
                currentAnalysis = analyzeRideOffer(offer, settings).let { analysis ->
                    // The reader applied the driver's own rules; keep its verdict.
                    val status = intent.getStringExtra(EXTRA_STATUS)
                        ?.let { runCatching { TrafficLightStatus.valueOf(it) }.getOrNull() }
                        ?: analysis.trafficLight
                    analysis.copy(trafficLight = status, decisionReason = reason.ifBlank { analysis.decisionReason })
                }

                if (recentOffers.add(checkNotNull(currentAnalysis), android.os.SystemClock.elapsedRealtime(), if (settings.cardDurationSeconds == 30) 30_000L else 15_000L)) {
                    showOfferCardMode()
                    autoDismissHandler.removeCallbacks(expiryTick)
                    autoDismissHandler.postDelayed(expiryTick, TICK_MILLIS)
                }
            }
        }

        return START_NOT_STICKY
    }

    // ──────────────────────────────────────────────────────────────────────────
    // 1. MODO BOLHA FLUTUANTE PERMANENTE
    // ──────────────────────────────────────────────────────────────────────────

    private fun showBubbleMode() {
        if (OverlayController.hidden(this)) { dismiss(); return }
        if (!OverlayController.canDrawOverlays(this)) {
            Log.w("GiroOverlay", "Window blocked: overlay permission missing")
            stopSelf()
            return
        }

        currentMode = Mode.BUBBLE
        removeCurrentViewOnly()

        val bubble = createBubbleView()
        currentView = bubble
        posX = if (dockRight) (resources.displayMetrics.widthPixels - bubbleSize() - dpToPx(12)).coerceAtLeast(0) else dpToPx(12)

        val layoutParams = getWindowLayoutParams(
            width = bubbleSize(),
            height = bubbleSize(),
            x = posX,
            y = posY
        )
        params = layoutParams

        try {
            windowHost.attach(bubble, layoutParams)
            OverlayController.setOverlayActive(true)
            Log.i("GiroOverlay", "Window attached: " + currentMode.name)
        } catch (error: Exception) {
            Log.e("GiroOverlay", "Window attachment failed: " + currentMode.name + " / " + error.javaClass.simpleName)
            removeOverlay()
            stopSelf()
        }
    }

    private fun createBubbleView(): View {
        return BubbleViewFactory(
            this,
            ::dpToPx,
            ::bubbleSize,
            { com.girocerto.app.theme.AppearancePreferences.bubbleOpacity.value },
            if (VlogCameraService.state.value.recording) colors.negative.toArgb() else null,
            object : BubbleViewFactory.Callbacks {
            override fun onClick() {
                currentAnalysis = recentOffers.active(android.os.SystemClock.elapsedRealtime()).firstOrNull()?.analysis
                if (currentAnalysis != null) showOfferCardMode() else showQuickMenuMode()
            }
            override fun layoutParams() = params
            override fun onDragStarted() = showTrashTarget()
            override fun onDrag(view: View, layout: WindowManager.LayoutParams) {
                layout.x = layout.x.coerceIn(0, (resources.displayMetrics.widthPixels - view.width).coerceAtLeast(0))
                layout.y = layout.y.coerceIn(0, (resources.displayMetrics.heightPixels - view.height).coerceAtLeast(0))
                runCatching { windowHost.update(view, layout) }
                updateTrashHover(isOverTrash(view)); view.alpha = if (trashHovered) .65f else 1f
            }
            override fun onDrop(view: View, layout: WindowManager.LayoutParams, initialX: Int, initialY: Int) {
                val remove = isOverTrash(view); hideTrashTarget(); view.alpha = 1f
                if (remove) {
                    posX = initialX; posY = initialY
                    OverlayController.hideByUser(this@RideOverlayService)
                    Toast.makeText(this@RideOverlayService, "Janela ocultada. Para voltar, abra Copiloto.", Toast.LENGTH_SHORT).show()
                } else {
                    val edge = dpToPx(12)
                    dockRight = layout.x + view.width / 2 >= resources.displayMetrics.widthPixels / 2
                    layout.x = if (!dockRight) edge else (resources.displayMetrics.widthPixels - view.width - edge).coerceAtLeast(0)
                    posX = layout.x; posY = layout.y
                    runCatching { windowHost.update(view, layout) }
                }
            }
            override fun onDragCancelled(view: View, layout: WindowManager.LayoutParams, initialX: Int, initialY: Int) {
                hideTrashTarget(); view.alpha = 1f; layout.x = initialX; layout.y = initialY
                runCatching { windowHost.update(view, layout) }
            }
        }).create()
    }

    private fun showTrashTarget() {
        if (trashTarget != null) return
        val target = FrameLayout(this).apply {
            contentDescription = "Solte aqui para ocultar"
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }
        val icon = android.widget.ImageView(this).apply {
            tag = "trashIcon"
            setImageResource(com.girocerto.app.R.drawable.ic_trash)
            setPadding(dpToPx(16), dpToPx(16), dpToPx(16), dpToPx(16))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            imageTintList = tint(colors.text.toArgb())
            background = circle(colors.surface.toArgb(), colors.accent.toArgb(), 2)
            elevation = dpToPx(8).toFloat()
        }
        target.addView(icon, FrameLayout.LayoutParams(dpToPx(64), dpToPx(64), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dpToPx(8) })
        target.addView(TextView(this).apply {
            tag = "trashLabel"; text = "Solte para ocultar"; gravity = Gravity.CENTER
            textSize = scaled(12f); typeface = BOLD
            setTextColor(colors.text.toArgb())
            background = rounded(colors.surface.toArgb(), 8, colors.outline.toArgb())
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, dpToPx(32), Gravity.BOTTOM))
        val bottomInset = windowHost.navigationBarInset(dpToPx(24))
        val layout = getWindowLayoutParams(dpToPx(144), dpToPx(112), 0, 0).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            x = 0; y = bottomInset + dpToPx(16)
        }
        try { windowHost.attach(target, layout); trashTarget = target }
        catch (_: Exception) { trashTarget = null }
    }

    private fun isOverTrash(bubble: View): Boolean {
        val target = trashTarget ?: return false
        val location = IntArray(2); target.getLocationOnScreen(location)
        val bubbleLocation = IntArray(2); bubble.getLocationOnScreen(bubbleLocation)
        return BubbleDropZone.contains(bubbleLocation[0] + bubble.width / 2f, bubbleLocation[1] + bubble.height / 2f,
            location[0] + target.width / 2f, location[1] + dpToPx(40).toFloat(), dpToPx(50).toFloat())
    }

    private fun updateTrashHover(hovered: Boolean) {
        if (trashHovered == hovered) return
        trashHovered = hovered
        trashTarget?.findViewWithTag<View>("trashIcon")?.apply {
            animate().scaleX(if (hovered) 1.22f else 1f).scaleY(if (hovered) 1.22f else 1f).setDuration(Motion.FAST.toLong()).start()
            background = if (hovered) circle(colors.negative.toArgb(), colors.negative.toArgb(), 3)
                else circle(colors.surface.toArgb(), colors.accent.toArgb(), 2)
            (this as android.widget.ImageView).imageTintList = tint(if (hovered) onNegative() else colors.text.toArgb())
            if (hovered) {
                // Vibração física tátil
                val vibrator = getSystemService(android.os.Vibrator::class.java)
                if (vibrator != null && vibrator.hasVibrator()) {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                        vibrator.vibrate(android.os.VibrationEffect.createOneShot(45, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
                    } else {
                        @Suppress("DEPRECATION")
                        vibrator.vibrate(45)
                    }
                }
                performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
            }
        }
        trashTarget?.findViewWithTag<TextView>("trashLabel")?.apply {
            text = if (hovered) "Solte agora" else "Solte para ocultar"
            setTextColor(if (hovered) onNegative() else colors.text.toArgb())
            background = if (hovered) rounded(colors.negative.toArgb(), 8, colors.negative.toArgb())
                else rounded(colors.surface.toArgb(), 8, colors.outline.toArgb())
        }
    }

    private fun hideTrashTarget() {
        trashTarget?.let { runCatching { windowHost.remove(it) } }
        trashTarget = null; trashHovered = false
    }

    fun refreshAppearance() {
        if (currentView == null) return
        val mode = currentMode
        removeCurrentViewOnly()
        when (mode) {
            Mode.BUBBLE -> ensureBubble()
            Mode.QUICK_MENU -> showQuickMenuMode()
            Mode.OFFER_CARD -> if (recentOffers.active(android.os.SystemClock.elapsedRealtime()).isEmpty()) showBubbleMode() else showOfferCardMode()
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        refreshAppearance()
    }

    // ──────────────────────────────────────────────────────────────────────────
    // 2. MODO MENU RÁPIDO DO COPILOTO (Ao tocar na bolha)
    // ──────────────────────────────────────────────────────────────────────────

    private fun showQuickMenuMode() {
        if (!OverlayController.canDrawOverlays(this)) {
            Log.w("GiroOverlay", "Window blocked: overlay permission missing")
            return
        }

        currentMode = Mode.QUICK_MENU
        removeCurrentViewOnly()

        val card = createQuickMenuView()
        currentView = card

        val layoutParams = getWindowLayoutParams(
            width = panelWidth(),
            height = WindowManager.LayoutParams.WRAP_CONTENT,
            x = 0,
            y = 0
        ).also { windowHost.pinToTop(it, panelTop()) }
        params = layoutParams

        try {
            windowHost.attach(card, layoutParams)
            OverlayController.setOverlayActive(true)
            Log.i("GiroOverlay", "Window attached: " + currentMode.name)
        } catch (error: Exception) {
            Log.e("GiroOverlay", "Window attachment failed: " + currentMode.name + " / " + error.javaClass.simpleName)
            switchToBubble()
        }
    }

    private fun createQuickMenuView(): View {
        val root = FrameLayout(this).apply {
            contentDescription = "Menu rápido do Giro Certo"
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = panelSurface()
            elevation = dpToPx(12).toFloat()
            setPadding(dpToPx(12), dpToPx(8), dpToPx(12), dpToPx(12))
        }

        // Header Compacto: Ícone do app à esquerda, Título "Giro Certo", Botão recolher à direita
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dpToPx(6))
        }

        // 1. Ícone do app à esquerda (40x40dp)
        val appIcon = FrameLayout(this).apply {
            elevation = dpToPx(4).toFloat()
            background = null
            isClickable = true
            isFocusable = true
            contentDescription = "Abrir Giro Certo em primeiro plano"
            setOnClickListener {
                val intent = Intent(this@RideOverlayService, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                startActivity(intent)
                switchToBubble()
            }
        }
        appIcon.addView(android.widget.ImageView(this).apply {
            setImageResource(com.girocerto.app.R.drawable.ic_girocerto_brand)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, FrameLayout.LayoutParams(dpToPx(32), dpToPx(32), Gravity.CENTER))
        headerRow.addView(appIcon, LinearLayout.LayoutParams(dpToPx(48), dpToPx(48)))

        // 2. Título "Giro Certo" limpo ao lado do ícone (sem bola verde piscante)
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpToPx(6), 0, dpToPx(6), 0)
        }
        titleCol.addView(label("Giro Certo", 16f, BOLD))
        titleCol.addView(label(if (CopilotPreferences(this).read().enabled) "Copiloto ligado" else "Copiloto pausado", 12f).apply {
            setTextColor(colors.textMuted.toArgb())
        })
        headerRow.addView(titleCol, LinearLayout.LayoutParams(0, -2, 1f))

        // 3. Recolher não é uma ação perigosa: sem vermelho
        val closeBtn = FrameLayout(this).apply {
            elevation = dpToPx(4).toFloat()
            background = rounded(colors.surfaceVariant.toArgb(), 14)
            isClickable = true
            isFocusable = true
            contentDescription = "Recolher painel"
            setOnClickListener { switchToBubble() }
        }
        closeBtn.addView(android.widget.ImageView(this).apply {
            setImageResource(com.girocerto.app.R.drawable.ic_close_panel)
            imageTintList = tint(colors.text.toArgb())
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, FrameLayout.LayoutParams(dpToPx(20), dpToPx(20), Gravity.CENTER))
        headerRow.addView(closeBtn, LinearLayout.LayoutParams(dpToPx(48), dpToPx(48)))

        card.addView(headerRow)

        // Summary Data (Meta do dia, Total feito, Kms rodados)
        val today = GiroCertoApp.instance.workRepository.days.value.firstOrNull { it.date == java.time.LocalDate.now() }
        val profile = GiroCertoApp.instance.workRepository.profile.value
        val goal = today?.grossGoal ?: profile?.dailyGrossGoal ?: 0.0
        val revenue = today?.revenue ?: 0.0
        val km = today?.totalKm ?: 0.0

        val summaryContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dpToPx(2), 0, dpToPx(10))
        }

        val metricsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        fun summaryCol(title: String, value: String, highlight: Boolean = false): LinearLayout {
            return LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                addView(label(value, 15f, BOLD).apply {
                    if (highlight) setTextColor(colors.accent.toArgb())
                    gravity = Gravity.CENTER
                })
                addView(label(title, 12f).apply {
                    setTextColor(colors.textMuted.toArgb())
                    gravity = Gravity.CENTER
                })
            }
        }

        val goalStr = if (goal > 0) String.format(Locale.GERMANY, "R$ %.0f", goal) else "—"
        val revStr = String.format(Locale.GERMANY, "R$ %.2f", revenue)
        val kmStr = String.format(Locale.GERMANY, "%.1f km", km)

        metricsRow.addView(summaryCol("Meta do dia", goalStr), LinearLayout.LayoutParams(0, -2, 1f))
        metricsRow.addView(summaryCol("Recebido hoje", revStr, highlight = true), LinearLayout.LayoutParams(0, -2, 1f))
        metricsRow.addView(summaryCol("Km rodados", kmStr), LinearLayout.LayoutParams(0, -2, 1f))
        summaryContainer.addView(metricsRow)

        val progress = if (goal > 0) (revenue / goal).toFloat().coerceIn(0f, 1f) else 0f
        summaryContainer.addView(android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            setProgress((progress * 1000).toInt())
            progressTintList = tint(colors.accent.toArgb())
            progressBackgroundTintList = tint(colors.outline.toArgb())
        }, LinearLayout.LayoutParams(-1, dpToPx(5)).apply { topMargin = dpToPx(10) })
        card.addView(summaryContainer)

        // Divider
        card.addView(View(this).apply {
            setBackgroundColor(colors.outline.toArgb())
        }, LinearLayout.LayoutParams(-1, dpToPx(1)).apply { topMargin = dpToPx(2); bottomMargin = dpToPx(10) })

        // Shortcuts aligned horizontally centered
        val buttonsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val brand = colors.accent.toArgb()
        fun menuButton(iconRes: Int, text: String, fill: Int = brand, iconColor: Int = colors.onAccent.toArgb(), onClick: () -> Unit): LinearLayout {
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                isClickable = true
                isFocusable = true
                setOnClickListener { onClick() }
            }
            val iconBtn = android.widget.ImageView(this).apply {
                setImageResource(iconRes)
                imageTintList = tint(iconColor)
                setPadding(dpToPx(12), dpToPx(12), dpToPx(12), dpToPx(12))
                background = circle(fill, colors.outline.toArgb(), 1)
                elevation = dpToPx(3).toFloat()
            }
            col.addView(iconBtn, LinearLayout.LayoutParams(dpToPx(48), dpToPx(48)))
            col.addView(label(text, 12f).apply {
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dpToPx(4) })
            return col
        }

        // Button 1: Registrar Ponto
        buttonsRow.addView(menuButton(com.girocerto.app.R.drawable.ic_trip_clock, "Meu turno") {
            val intent = Intent(this@RideOverlayService, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra("target_screen", "SHIFT")
            }
            startActivity(intent)
            switchToBubble()
        }, LinearLayout.LayoutParams(0, -2, 1f))

        // Button 2: Histórico de Corridas
        buttonsRow.addView(menuButton(com.girocerto.app.R.drawable.ic_history, "Histórico") {
            val intent = Intent(this@RideOverlayService, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra("target_screen", "HISTORY")
            }
            startActivity(intent)
            switchToBubble()
        }, LinearLayout.LayoutParams(0, -2, 1f))

        // Camera: one tap starts recording over the driver app, another one stops it.
        val policy = CopilotPreferences(this).read()
        val recordingVideo = VlogCameraService.state.value.recording
        if (policy.cameraShortcut || recordingVideo) {
            buttonsRow.addView(menuButton(
                if (recordingVideo) com.girocerto.app.R.drawable.ic_stop else com.girocerto.app.R.drawable.ic_camera,
                if (recordingVideo) "Parar" else "Gravar",
                if (recordingVideo) colors.negative.toArgb() else brand,
                if (recordingVideo) onNegative() else colors.onAccent.toArgb()
            ) {
                if (recordingVideo) VlogCameraService.instance?.finishRecording()
                else startActivity(DualCameraActivity.quickRecord(this))
                switchToBubble()
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }

        // Button 3: Ativar / Desativar Cálculo
        val prefs = CopilotPreferences(this)
        val isCalcEnabled = prefs.read().enabled
        val calcBg = if (isCalcEnabled) brand else colors.surfaceVariant.toArgb()
        val calcIconColor = if (isCalcEnabled) colors.onAccent.toArgb() else colors.text.toArgb()
        val calcLabel = if (isCalcEnabled) "Pausar" else "Ligar"
        buttonsRow.addView(menuButton(com.girocerto.app.R.drawable.ic_copilot, calcLabel, calcBg, calcIconColor) {
            val current = prefs.read()
            val toggled = !current.enabled
            prefs.write(current.copy(enabled = toggled))
            Toast.makeText(this@RideOverlayService, if (toggled) "Copiloto ligado" else "Copiloto pausado. Toque em Ligar para voltar.", Toast.LENGTH_SHORT).show()
            showQuickMenuMode()
        }, LinearLayout.LayoutParams(0, -2, 1f))

        card.addView(buttonsRow)

        root.addView(card, FrameLayout.LayoutParams(-1, -2))
        return root
    }

    // ──────────────────────────────────────────────────────────────────────────
    // 3. MODO CARD COMPLETO DE OFERTA (Ao receber chamada de corrida)
    // ──────────────────────────────────────────────────────────────────────────

    private fun showOfferCardMode() {
        if (!OverlayController.canDrawOverlays(this)) return

        if (currentMode == Mode.OFFER_CARD && currentView?.isAttachedToWindow == true) {
            // A new offer may arrive while the card is fading out: cancelling keeps it on screen.
            currentView?.run { animate().cancel(); alpha = 1f; translationY = 0f }
            renderRecentOffers()
            return
        }

        currentMode = Mode.OFFER_CARD
        removeCurrentViewOnly()

        val card = createOfferCardView()
        currentView = card

        val layoutParams = getWindowLayoutParams(
            width = panelWidth(),
            height = WindowManager.LayoutParams.WRAP_CONTENT,
            x = 0,
            y = 0
        ).also { windowHost.pinToTop(it, panelTop()) }
        params = layoutParams

        try {
            windowHost.attach(card, layoutParams)
            OverlayController.setOverlayActive(true)
            Log.i("GiroOverlay", "Window attached: " + currentMode.name)
        } catch (error: Exception) {
            Log.e("GiroOverlay", "Window attachment failed: " + currentMode.name + " / " + error.javaClass.simpleName)
            removeOverlay()
            stopSelf()
            return
        }

        renderRecentOffers()
        card.alpha = 0f; card.translationY = dpToPx(8).toFloat()
        card.animate().alpha(1f).translationY(0f).setDuration(Motion.STANDARD.toLong()).start()
    }

    private fun panelTop(): Int {
        val fallback = resources.getIdentifier("status_bar_height", "dimen", "android")
            .let { if (it > 0) resources.getDimensionPixelSize(it) else dpToPx(24) }
        val inset = windowHost.topSystemInset(fallback)
        return inset + dpToPx(4)
    }

    /** The floating panels take 80% of the width and of the height limit they once had. */
    private fun panelWidth() = (dpToPx(440).coerceAtMost(resources.displayMetrics.widthPixels - dpToPx(24)) * PANEL_SCALE).toInt()

    private fun panelHeight() = ((resources.displayMetrics.heightPixels - panelTop()) * .50f * PANEL_SCALE).toInt()

    private val colors get() = if (com.girocerto.app.theme.AppearancePreferences.isDark(this)) DarkColors else LightColors

    /** Text on a [com.girocerto.app.theme.GiroColors.negative] fill. */
    private fun onNegative() = colors.onStatus.toArgb()

    private fun tint(color: Int) = android.content.res.ColorStateList.valueOf(color)

    private fun rounded(fill: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dpToPx(radius).toFloat()
        stroke?.let { setStroke(dpToPx(1), it) }
    }

    private fun circle(fill: Int, stroke: Int, strokeWidth: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(fill)
        setStroke(dpToPx(strokeWidth), stroke)
    }

    private fun panelSurface() = rounded(colors.background.toArgb(), 20, colors.outline.toArgb())

    private fun offerSurface() = rounded(colors.surface.toArgb(), 20, colors.outline.toArgb())

    private fun scaled(size: Float) = size * com.girocerto.app.theme.AppearancePreferences.fontScale.value.factor

    private fun label(value: String, size: Float = 12f, face: Typeface = Typeface.DEFAULT) = TextView(this).apply {
        text = value; textSize = scaled(size); includeFontPadding = false
        typeface = face
        setTextColor(colors.text.toArgb())
    }

    private fun iconAction(icon: Int, description: String, click: () -> Unit) = android.widget.ImageButton(this).apply {
        setImageResource(icon); contentDescription = description
        imageTintList = tint(colors.text.toArgb())
        setPadding(dpToPx(12), dpToPx(12), dpToPx(12), dpToPx(12))
        background = android.graphics.drawable.RippleDrawable(tint(colors.outline.toArgb()), rounded(colors.surfaceVariant.toArgb(), 14), null)
        setOnClickListener { click() }
    }

    private fun createOfferCardView(): LinearLayout {
        val root = object : LinearLayout(this) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(panelHeight(), View.MeasureSpec.AT_MOST))
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(4), dpToPx(4), dpToPx(4), dpToPx(4))
            contentDescription = "Análise da oferta"
            background = panelSurface(); elevation = dpToPx(14).toFloat()
            // The camera window moves out of the way instead of covering the analysis.
            addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ -> VlogCameraService.keepBelow(panelTop() + bottom - top) }
        }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; tag = "recentOffers" }
        root.addView(android.widget.ScrollView(this).apply { addView(list); isFillViewport = false }, LinearLayout.LayoutParams(-1, -2))
        return root
    }

    /** Closing is a decision about this trip: it stays closed while the driver app keeps showing it. */
    private fun closeOffer(offer: RideOffer) {
        val now = android.os.SystemClock.elapsedRealtime()
        rejectedOffers.add(offer, now)
        recentOffers.remove(offer)
        // Offers from the other apps stay on screen.
        if (recentOffers.active(now).isEmpty()) switchToBubble() else renderRecentOffers()
    }

    private var renderedEntries: List<RecentOffers.Entry> = emptyList()
    private fun renderRecentOffers() {
        val list = currentView?.findViewWithTag<LinearLayout>("recentOffers") ?: return
        val now = android.os.SystemClock.elapsedRealtime()
        val entries = recentOffers.active(now)
        if (entries != renderedEntries || list.childCount == 0) {
            list.removeAllViews()
            entries.forEach { entry -> list.addView(offerRow(entry), LinearLayout.LayoutParams(-1, -2).apply { if (list.childCount > 0) topMargin = dpToPx(4) }) }
            renderedEntries = entries
        }
        entries.forEachIndexed { index, entry ->
            list.getChildAt(index)?.findViewWithTag<android.widget.ProgressBar>("offerLifetime")?.progress = (entry.remainingFraction(now) * 1000).toInt()
        }
    }

    private fun offerRow(entry: RecentOffers.Entry): View {
        val analysis = entry.analysis
        val offer = analysis.offer
        val gain = colors.positive.toArgb()
        val loss = colors.negative.toArgb()
        val warning = colors.warning.toArgb()
        val decisionColor = when (analysis.trafficLight) {
            TrafficLightStatus.GREEN -> gain
            TrafficLightStatus.RED -> loss
            TrafficLightStatus.YELLOW -> warning
            TrafficLightStatus.INVALID -> colors.textMuted.toArgb()
        }
        val decision = when (analysis.trafficLight) {
            TrafficLightStatus.GREEN -> "Compensa"
            TrafficLightStatus.RED -> "Não compensa"
            TrafficLightStatus.YELLOW -> "Atenção"
            TrafficLightStatus.INVALID -> "Sem dados"
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = offerSurface()
            setPadding(dpToPx(10), dpToPx(2), dpToPx(10), dpToPx(8))
        }
        // The verdict comes first and is never color alone: symbol, outline and word say the same.
        val verdictIcon = when (analysis.trafficLight) {
            TrafficLightStatus.GREEN -> com.girocerto.app.R.drawable.ic_status_good
            TrafficLightStatus.YELLOW -> com.girocerto.app.R.drawable.ic_status_attention
            TrafficLightStatus.RED -> com.girocerto.app.R.drawable.ic_status_bad
            TrafficLightStatus.INVALID -> com.girocerto.app.R.drawable.ic_status_unknown
        }
        val heading = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val verdict = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            contentDescription = "Avaliação: $decision"
        }
        verdict.addView(android.widget.ImageView(this).apply {
            setImageResource(verdictIcon); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dpToPx(24), dpToPx(24)).apply { rightMargin = dpToPx(8) })
        verdict.addView(label(decision, 16f, BOLD).apply { maxLines = 2 }, LinearLayout.LayoutParams(0, -2, 1f))
        heading.addView(verdict, LinearLayout.LayoutParams(0, -2, 1f))
        heading.addView(label(String.format(Locale.GERMANY, "R$ %.2f", offer.fare), 20f, BOLD).apply { maxLines = 1 },
            LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dpToPx(6) })
        heading.addView(android.widget.ImageButton(this).apply {
            setImageResource(com.girocerto.app.R.drawable.ic_close); contentDescription = "Fechar análise"
            imageTintList = tint(colors.textMuted.toArgb())
            background = android.graphics.drawable.RippleDrawable(tint(colors.outline.toArgb()), null, null)
            setPadding(dpToPx(14), dpToPx(14), dpToPx(14), dpToPx(14))
            setOnClickListener { closeOffer(offer) }
        }, LinearLayout.LayoutParams(dpToPx(48), dpToPx(48)).apply { rightMargin = -dpToPx(10) })
        card.addView(heading, LinearLayout.LayoutParams(-1, -2))

        val icon = when {
            offer.appName.contains("uber", true) -> com.girocerto.app.R.drawable.platform_uber
            offer.appName.contains("99") || offer.appName.contains("didi", true) -> com.girocerto.app.R.drawable.platform_ninety_nine
            offer.appName.contains("ifood", true) -> com.girocerto.app.R.drawable.platform_ifood
            offer.appName.contains("keeta", true) -> com.girocerto.app.R.drawable.platform_keeta
            else -> com.girocerto.app.R.drawable.ic_platform_other
        }
        val time = if (offer.durationMinutes <= 0) "— min" else if (offer.addedMinutes > 0)
            "${offer.durationMinutes - offer.addedMinutes}+${offer.addedMinutes} min" else "${offer.durationMinutes} min"
        val trip = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        trip.addView(android.widget.ImageView(this).apply {
            setImageResource(icon); contentDescription = "Aplicativo detectado: ${offer.appName}"
        }, LinearLayout.LayoutParams(dpToPx(20), dpToPx(20)).apply { rightMargin = dpToPx(8) })
        trip.addView(label(String.format(Locale.GERMANY, "%.1f km · %s", analysis.totalDistanceKm, time), 14f, BOLD))
        if (offer.destinationAddress.isNotBlank()) {
            trip.addView(label(offer.destinationAddress, 12f).apply {
                setTextColor(colors.textMuted.toArgb()); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
                contentDescription = "Destino: ${offer.destinationAddress}"
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dpToPx(8) })
        }
        card.addView(trip, LinearLayout.LayoutParams(-1, -2))
        if (CopilotPreferences(this).read().isBelowPreferredRating(offer.passengerRating)) {
            card.addView(label(String.format(Locale.GERMANY, "Nota do passageiro: %.1f, abaixo do que você escolheu", offer.passengerRating), 12f, BOLD).apply {
                setTextColor(warning)
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dpToPx(4) })
        }

        val metrics = LinearLayout(this)
        val amounts = listOf(String.format(Locale.GERMANY, "%.2f", analysis.grossPerKm),
            if (offer.durationMinutes > 0) String.format(Locale.GERMANY, "%.2f", analysis.grossPerHour) else "—",
            String.format(Locale.GERMANY, "%.2f", analysis.estimatedProfit))
        listOf("R$ por km", "R$ por hora", "Lucro (R$)").forEachIndexed { index, title ->
            val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            column.setPadding(dpToPx(6), dpToPx(5), dpToPx(6), dpToPx(5))
            column.background = rounded(colors.surfaceVariant.toArgb(), 8)
            column.addView(label(amounts[index], 16f, BOLD).apply {
                setTextColor(if (index != 2) decisionColor else if (analysis.estimatedProfit > 0) gain else if (analysis.estimatedProfit < 0) loss else warning)
                contentDescription = listOf("Ganho por quilômetro", "Rendimento por hora", "Lucro estimado")[index]
            })
            column.addView(label(title, 12f).apply { setTextColor(colors.textMuted.toArgb()) }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dpToPx(2) })
            metrics.addView(column, LinearLayout.LayoutParams(0, -2, 1f).apply { if (index > 0) leftMargin = dpToPx(4) })
        }
        card.addView(metrics, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dpToPx(8) })

        // Botão Aceitar Corrida com clique automatizado e registro contábil imediato
        val isLoss = analysis.trafficLight == TrafficLightStatus.RED
        val actions = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        actions.addView(Button(this).apply {
            text = "Aceitar corrida"
            isAllCaps = false
            textSize = scaled(15f); typeface = BOLD
            setTextColor(if (isLoss) colors.text.toArgb() else colors.onAccent.toArgb())
            setPadding(dpToPx(8), 0, dpToPx(8), 0)
            background = if (isLoss) rounded(colors.surface.toArgb(), 14, colors.textMuted.toArgb()) else rounded(colors.accent.toArgb(), 14)
            stateListAnimator = null
            setOnClickListener { acceptAndRecordOffer(analysis) }
        }, LinearLayout.LayoutParams(0, dpToPx(48), 1f))
        actions.addView(iconAction(com.girocerto.app.R.drawable.ic_open_app, "Abrir ${offer.appName}") { openPlatform(offer) },
            LinearLayout.LayoutParams(dpToPx(48), dpToPx(48)).apply { leftMargin = dpToPx(6) })
        card.addView(actions, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dpToPx(8) })
        card.addView(android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            tag = "offerLifetime"; max = 1000; progress = 1000
            progressTintList = tint(colors.accent.toArgb())
            progressBackgroundTintList = tint(colors.outline.toArgb())
            contentDescription = "Tempo restante da oferta"
        }, LinearLayout.LayoutParams(-1, dpToPx(3)).apply { topMargin = dpToPx(6) })
        return card
    }

    private fun acceptAndRecordOffer(analysis: RideAnalysis) {
        rejectedOffers.add(analysis.offer, android.os.SystemClock.elapsedRealtime())
        recentOffers.remove(analysis.offer)
        openPlatform(analysis.offer)
        Toast.makeText(this, "Aceitando corrida...", Toast.LENGTH_SHORT).show()
        switchToBubble()
        val context = applicationContext
        acceptanceScope.launch {
            val message = when (acceptance.accept(analysis)) {
                OfferAcceptance.Result.ACCEPTED -> "Corrida aceita e registrada"
                OfferAcceptance.Result.CLICK_FAILED -> "Não consegui aceitar. Toque no botão do aplicativo; nada foi registrado."
                OfferAcceptance.Result.SAVE_FAILED -> "Corrida aceita, mas não foi possível registrar os ganhos"
                OfferAcceptance.Result.DUPLICATE -> "Essa corrida já foi aceita"
            }
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    private fun openPlatform(offer: RideOffer) {
        val candidates = buildList {
            if (offer.sourcePackage.isNotBlank()) add(offer.sourcePackage)
            addAll(when {
                offer.appName.contains("uber", true) -> listOf("com.ubercab.driver", "com.ubermoto.driver", "com.ubereats.driver")
                offer.appName.contains("99") || offer.appName.contains("didi", true) -> listOf("com.taxis99", "com.app99.driver", "com.didiglobal.food.driver", "com.didiglobal.driver")
                offer.appName.contains("ifood", true) -> listOf("br.com.ifood.driver.app", "br.com.ifood.driver")
                offer.appName.contains("indrive", true) -> listOf("sinet.startup.inDriver")
                else -> emptyList()
            })
        }.distinct()
        for (pkg in candidates) {
            // 1. Try standard launcher intent (which works for Uber, 99, etc.)
            try {
                val launch = packageManager.getLaunchIntentForPackage(pkg)
                if (launch != null) {
                    startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
                    switchToBubble()
                    return
                }
            } catch (error: Exception) {
                com.girocerto.monitoring.ReaderDiagnostics.record("Abrir plataforma launchIntent $pkg", error)
            }
            // 2. Try LaunchIntentSender (Android 13+)
            try {
                if (Build.VERSION.SDK_INT >= 33) {
                    val sender = packageManager.getLaunchIntentSenderForPackage(pkg)
                    if (sender != null) {
                        val options = if (Build.VERSION.SDK_INT >= 34) android.app.ActivityOptions.makeBasic().apply {
                            setPendingIntentBackgroundActivityStartMode(if (Build.VERSION.SDK_INT >= 36)
                                android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE
                            else android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                        }.toBundle() else null
                        startIntentSender(sender, null, 0, 0, 0, options)
                        switchToBubble()
                        return
                    }
                }
            } catch (error: Exception) {
                com.girocerto.monitoring.ReaderDiagnostics.record("Abrir plataforma intentSender $pkg", error)
            }
        }
        Toast.makeText(this, "Não foi possível abrir ${offer.appName}. Confira se o aplicativo está instalado.", Toast.LENGTH_LONG).show()
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Helpers e Ciclo de Vida
    // ──────────────────────────────────────────────────────────────────────────

    private fun switchToBubble() {
        val card = currentView
        if (currentMode == Mode.BUBBLE || card?.isAttachedToWindow != true) {
            showBubbleMode()
            return
        }
        card.animate().alpha(0f).translationY(dpToPx(8).toFloat()).setDuration(Motion.FAST.toLong())
            // Skip if something else replaced the panel while it was fading.
            .withEndAction { if (currentView === card) showBubbleMode() }
            .start()
    }

    private fun getWindowLayoutParams(width: Int, height: Int, x: Int, y: Int): WindowManager.LayoutParams {
        return windowHost.layoutParams(width, height, x, y, bubbleSize(), dpToPx(180))
    }

    private fun removeCurrentViewOnly() {
        hideTrashTarget()
        VlogCameraService.keepBelow(0)
        if (currentView != null) {
            try {
                currentView?.let(windowHost::remove)
            } catch (e: Exception) {
                android.util.Log.w("RideOverlayService", "Failed to remove overlay view", e)
            }
            currentView = null
        }
    }

    private fun removeOverlay() {
        autoDismissHandler.removeCallbacks(expiryTick)
        recentOffers.clear(); currentAnalysis = null
        removeCurrentViewOnly()
        OverlayController.setOverlayActive(false)
    }

    override fun onDestroy() {
        super.onDestroy()
        removeOverlay()
        serviceScope.cancel()
    }

    private fun dpToPx(dp: Int): Int {
        val density = resources.displayMetrics.density
        return (dp * density).toInt()
    }

    private fun bubbleSize() = dpToPx(com.girocerto.app.theme.AppearancePreferences.bubbleSize.value.dp)

    companion object {
        /** Process-wide so a rejection survives the service being stopped and started again. */
        internal val rejectedOffers = RejectedOffers()

        // Outlives the overlay: hiding the window must not cancel an acceptance being recorded.
        private val acceptanceScope = kotlinx.coroutines.MainScope()

        internal val acceptance by lazy {
            val recorder = AcceptedRideRecorder(
                GiroCertoApp.instance.rideRepository,
                GiroCertoApp.instance.workRepository
            )
            OfferAcceptance(
                click = com.girocerto.monitoring.GiroCertoAccessibilityService::requestAcceptOffer,
                record = { kotlinx.coroutines.withContext(Dispatchers.IO) { recorder.record(it) } },
                now = android.os.SystemClock::elapsedRealtime
            )
        }

        private val BOLD = Typeface.DEFAULT_BOLD
        private const val PANEL_SCALE = .8f
        private const val TICK_MILLIS = 250L

        const val ACTION_START_BUBBLE = "com.girocerto.overlay.ACTION_START_BUBBLE"
        const val ACTION_SHOW = "com.girocerto.overlay.ACTION_SHOW"
        const val ACTION_STOP = "com.girocerto.overlay.ACTION_STOP"

        const val EXTRA_KM_RATE = "extra_km_rate"
        const val EXTRA_HOUR_RATE = "extra_hour_rate"
        const val EXTRA_PROFIT = "extra_profit"
        const val EXTRA_STATUS = "extra_status"
        const val EXTRA_REASON = "extra_reason"
        const val EXTRA_APP_NAME = "extra_app_name"
        const val EXTRA_DESTINATION = "extra_destination"
        const val EXTRA_FARE = "extra_fare"
        const val EXTRA_DISTANCE = "extra_distance"
        const val EXTRA_DURATION = "extra_duration"
    }
}

