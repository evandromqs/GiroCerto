package com.girocerto.camera

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.girocerto.app.R
import com.girocerto.app.theme.AppSpacing
import com.girocerto.app.theme.DarkColors
import com.girocerto.app.theme.GiroCertoTheme
import com.girocerto.app.theme.Motion
import com.girocerto.ui.components.AppText
import com.girocerto.ui.components.NeobrutalButton
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Tela da câmera do vlog: traseira e frontal juntas num vídeo só (quando o celular deixa).
 * Sempre escura, para a imagem ser a única coisa clara. Ao sair gravando, a câmera continua na
 * janela flutuante ou em segundo plano, conforme a escolha no Copiloto.
 */
class DualCameraActivity : ComponentActivity() {

    /** One button goes through every light: rear flash, white border and fully white screen. */
    private enum class Light(val label: String) { OFF("Flash"), REAR("Traseiro"), BORDER("Borda"), SCREEN("Tela") }

    private lateinit var previewView: PreviewView
    private var attached = false
    private var asking = false
    private var permissionDenied by mutableStateOf(false)
    private var light by mutableStateOf(Light.OFF)

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            asking = false
            permissionDenied = !hasCamera()
            if (!permissionDenied) begin()
        }

    private fun hasCamera() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun missingPermissions(): Array<String> {
        val list = mutableListOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) list += Manifest.permission.POST_NOTIFICATIONS
        if (Build.VERSION.SDK_INT < 29) list += Manifest.permission.WRITE_EXTERNAL_STORAGE
        return list.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }.toTypedArray()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        previewView = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FIT_CENTER
        }
        setContent {
            GiroCertoTheme {
                SideEffect {
                    val dark = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    enableEdgeToEdge(dark, dark)
                }
                CameraScreen()
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                VlogCameraService.state.collect { s ->
                    if (s.running && !attached && !isFinishing) VlogCameraService.instance?.let { service ->
                        service.attachScreen(previewView.surfaceProvider)
                        attached = true
                    }
                }
            }
        }
        val missing = missingPermissions()
        if (savedInstanceState == null && missing.isNotEmpty()) { asking = true; permissionLauncher.launch(missing) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        if (asking) return
        permissionDenied = !hasCamera()
        if (!permissionDenied) begin()
    }

    /** Android only lets the camera service start while this screen is visible. */
    private fun begin() {
        if (isFinishing) return
        if (intent.getBooleanExtra(EXTRA_QUICK, false)) {
            intent.removeExtra(EXTRA_QUICK)
            VlogCameraService.start(this, VlogCameraService.outsideMode(this), record = true)
            finish()
        } else VlogCameraService.start(this, VlogMode.SCREEN)
    }

    override fun onStop() {
        attached = false
        light = Light.OFF
        setBrightness(false)
        VlogCameraService.instance?.let { service ->
            val s = VlogCameraService.state.value
            service.detachScreen()
            if (s.mode == VlogMode.SCREEN) {
                if (s.recording) service.setMode(VlogCameraService.outsideMode(this)) else service.shutdown()
            }
        }
        super.onStop()
    }

    private fun setBrightness(max: Boolean) {
        val lp = window.attributes
        lp.screenBrightness = if (max) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL
        else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        window.attributes = lp
    }

    private fun nextLight() {
        val service = VlogCameraService.instance ?: return
        if (light == Light.REAR && VlogCameraService.state.value.torch) service.toggleTorch()
        light = when (light) {
            // Without a rear flash on the camera in use, goes straight to the screen light.
            Light.OFF -> if (service.hasTorch() && service.toggleTorch()) Light.REAR else Light.BORDER
            Light.REAR -> Light.BORDER
            Light.BORDER -> Light.SCREEN
            Light.SCREEN -> Light.OFF
        }
        setBrightness(light == Light.BORDER || light == Light.SCREEN)
    }

    private fun swap() {
        if (light == Light.REAR) light = Light.OFF
        VlogCameraService.instance?.swap()
    }

    private fun leaveTo(mode: VlogMode) {
        if (mode == VlogMode.POPUP && !Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        VlogCameraService.instance?.setMode(mode)
        finish()
    }

    @Composable
    private fun CameraScreen() {
        val s by VlogCameraService.state.collectAsStateWithLifecycle()
        val ready = s.running && (s.camMode == CamMode.DUAL || s.camMode == CamMode.SINGLE)
        val screenLight = light == Light.BORDER || light == Light.SCREEN
        val border by animateDpAsState(if (light == Light.BORDER) 28.dp else 0.dp, label = "screen_light")
        Box(Modifier.fillMaxSize().background(if (screenLight) Color.White else Color.Black)) {
            AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize().padding(border))
            if (light == Light.SCREEN) Box(Modifier.fillMaxSize().background(Color.White))

            Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding().padding(12.dp)) {
                Box(
                    Modifier.size(48.dp).clip(CircleShape).background(Scrim)
                        .clickable(role = Role.Button) { finish() }.semantics { contentDescription = "Sair da câmera" },
                    contentAlignment = Alignment.Center
                ) { Icon(painterResource(R.drawable.ic_close), null, Modifier.size(24.dp), DarkColors.text) }
                if (s.recording) Row(
                    Modifier.align(Alignment.Center).clip(CircleShape).background(Scrim).padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(10.dp).background(DarkColors.negative, CircleShape))
                    AppText("%02d:%02d".format(s.seconds / 60, s.seconds % 60), color = DarkColors.text, style = MaterialTheme.typography.titleMedium)
                }
            }

            Column(
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (permissionDenied) PermissionNotice() else Message(s)
                if (s.camMode == CamMode.DUAL && !s.recording) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LayoutChip(R.drawable.ic_move, "Mover quadro") { VlogCameraService.instance?.nextCorner() }
                    LayoutChip(R.drawable.ic_resize, "Tamanho") { VlogCameraService.instance?.nextSize() }
                }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Scrim).padding(horizontal = 4.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Tool(R.drawable.ic_flash, light.label, ready, light != Light.OFF) { nextLight() }
                    Tool(R.drawable.ic_camera_flip, "Trocar", ready && !(s.recording && s.camMode == CamMode.DUAL)) { swap() }
                    Shutter(s.recording, ready)
                    Tool(R.drawable.ic_floating_window, "Flutuar", ready) { leaveTo(VlogMode.POPUP) }
                    Tool(R.drawable.ic_background, "2º plano", ready) { leaveTo(VlogMode.HIDDEN) }
                }
            }
        }
    }

    /** Messages leave by themselves so they do not cover the image. */
    @Composable
    private fun Message(s: VlogState) {
        val text = if (!s.running || s.camMode == CamMode.STARTING) "Abrindo a câmera…" else s.notice ?: s.lastSaved
        var visible by remember(text) { mutableStateOf(true) }
        LaunchedEffect(text, s.camMode) { if (s.camMode == CamMode.DUAL || s.camMode == CamMode.SINGLE) { delay(5_000); visible = false } }
        if (text != null && visible) AppText(
            text, Modifier.clip(RoundedCornerShape(AppSpacing.CornerButton)).background(Scrim).padding(horizontal = 14.dp, vertical = 10.dp),
            DarkColors.text, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center
        )
    }

    @Composable
    private fun PermissionNotice() = Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(AppSpacing.CornerCard)).background(DarkColors.surface).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AppText("A câmera está bloqueada. Libere em Permissões > Câmera.", color = DarkColors.text, style = MaterialTheme.typography.bodyLarge)
        NeobrutalButton(
            text = "Abrir permissões", modifier = Modifier.fillMaxWidth(),
            backgroundColor = DarkColors.accent, contentColor = DarkColors.onAccent,
            onClick = { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
        )
    }

    @Composable
    private fun RowScope.Tool(icon: Int, label: String, enabled: Boolean, active: Boolean = false, onClick: () -> Unit) {
        val color = if (active) DarkColors.accent else DarkColors.text
        Column(
            Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .heightIn(min = 56.dp).alpha(if (enabled) 1f else .4f).padding(vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(painterResource(icon), null, Modifier.size(24.dp), color)
            AppText(label, color = color, maxLines = 1, style = MaterialTheme.typography.labelMedium)
        }
    }

    @Composable
    private fun RowScope.Shutter(recording: Boolean, enabled: Boolean) {
        val size by animateDpAsState(if (recording) 28.dp else 54.dp, androidx.compose.animation.core.tween(Motion.STANDARD), label = "shutter")
        val corner by animateDpAsState(if (recording) 6.dp else 27.dp, androidx.compose.animation.core.tween(Motion.STANDARD), label = "shutter_corner")
        Box(Modifier.weight(1.2f), contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(68.dp).alpha(if (enabled) 1f else .4f).clip(CircleShape).border(3.dp, DarkColors.text, CircleShape)
                    .clickable(enabled = enabled, role = Role.Button) { VlogCameraService.instance?.toggleRecording() }
                    .semantics { contentDescription = if (recording) "Parar gravação" else "Gravar vídeo" },
                contentAlignment = Alignment.Center
            ) { Box(Modifier.size(size).background(DarkColors.negative, RoundedCornerShape(corner))) }
        }
    }

    @Composable
    private fun LayoutChip(icon: Int, label: String, onClick: () -> Unit) = Row(
        Modifier.clip(CircleShape).background(Scrim).clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = AppSpacing.MinTouchTarget).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(painterResource(icon), null, Modifier.size(20.dp), DarkColors.text)
        AppText(label, color = DarkColors.text, style = MaterialTheme.typography.labelLarge)
    }

    companion object {
        private const val EXTRA_QUICK = "quick_record"
        private val Scrim = DarkColors.background.copy(alpha = .78f)

        fun open(context: Context): Intent = Intent(context, DualCameraActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        /** Starts recording right away and returns to the app that was open. */
        fun quickRecord(context: Context): Intent = open(context).putExtra(EXTRA_QUICK, true)
    }
}
