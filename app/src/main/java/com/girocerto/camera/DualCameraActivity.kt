package com.girocerto.camera

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch

/**
 * Tela da câmera do vlog: traseira e frontal juntas num vídeo só (quando o celular deixa),
 * flash traseiro (lanterna), flash de tela para a frontal (borda branca ou tela toda branca,
 * com brilho máximo, bom em telas AMOLED) e três modos de gravação: tela principal,
 * janela flutuante com a prévia e oculto (segundo plano).
 */
class DualCameraActivity : ComponentActivity() {

    private lateinit var previewView: PreviewView
    private var attached = false
    private var permissionDenied by mutableStateOf(false)
    private var flashLevel by mutableIntStateOf(0)

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            if (result[Manifest.permission.CAMERA] == true || hasCamera()) {
                permissionDenied = false
                VlogCameraService.start(this, VlogMode.SCREEN)
            } else {
                permissionDenied = true
            }
        }

    private fun hasCamera() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun neededPermissions(): Array<String> {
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
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { CameraScreen() } }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                VlogCameraService.state.collect { s ->
                    if (s.running && !attached) {
                        VlogCameraService.instance?.let { svc ->
                            svc.attachScreen(previewView.surfaceProvider)
                            attached = true
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val missing = neededPermissions()
        if (!hasCamera()) {
            permissionLauncher.launch(missing)
        } else {
            VlogCameraService.start(this, VlogMode.SCREEN)
            if (missing.isNotEmpty()) permissionLauncher.launch(missing)
        }
    }

    override fun onStop() {
        attached = false
        setBrightness(false)
        val svc = VlogCameraService.instance
        if (svc != null) {
            val s = VlogCameraService.state.value
            svc.detachScreen()
            if (s.mode == VlogMode.SCREEN) {
                if (s.recording) svc.setMode(VlogMode.HIDDEN) else svc.shutdown()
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

    private fun cycleFrontFlash() {
        flashLevel = (flashLevel + 1) % 3
        setBrightness(flashLevel > 0)
    }

    private fun goPopup() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        VlogCameraService.instance?.setMode(VlogMode.POPUP)
        finish()
    }

    private fun goHidden() {
        VlogCameraService.instance?.setMode(VlogMode.HIDDEN)
        finish()
    }

    @Composable
    private fun CameraScreen() {
        val s by VlogCameraService.state.collectAsState()
        val border = if (flashLevel == 1) 28.dp else 0.dp
        Box(Modifier.fillMaxSize().background(if (flashLevel > 0) Color.White else Color.Black)) {
            AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize().padding(border))

            if (flashLevel == 2) {
                Box(Modifier.fillMaxSize().background(Color.White), contentAlignment = Alignment.Center) {
                    Text("Flash de tela total\n(a gravação continua)", color = Color.Gray, textAlign = TextAlign.Center)
                }
            }

            Column(
                Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(12.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (s.recording) Pill("● REC %02d:%02d".format(s.seconds / 60, s.seconds % 60), Color(0xFFD32F2F))
                val status = when {
                    permissionDenied -> "Preciso da permissão de câmera. Libere em Ajustes do Android > Apps > Giro Certo."
                    !s.running || s.camMode == CamMode.STARTING -> "Abrindo câmeras..."
                    else -> s.notice
                }
                status?.let { Pill(it, Color(0xCC000000)) }
                s.lastSaved?.let { Pill(it, Color(0xCC1B5E20)) }
            }

            Column(
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(10.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Control("Tela", s.mode == VlogMode.SCREEN) { }
                    Control("Pop-up", false) { goPopup() }
                    Control("Oculto", false) { goHidden() }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Control(if (s.torch) "Flash tras. ON" else "Flash tras.", s.torch) { VlogCameraService.instance?.toggleTorch() }
                    Control(
                        when (flashLevel) { 1 -> "Flash tela: borda"; 2 -> "Flash tela: total"; else -> "Flash tela" },
                        flashLevel > 0
                    ) { cycleFrontFlash() }
                    Control("Trocar", false) { VlogCameraService.instance?.swap() }
                }
                if (s.camMode == CamMode.DUAL) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Control("Mover janela", false) { VlogCameraService.instance?.nextCorner() }
                        Control("Tamanho", false) { VlogCameraService.instance?.nextSize() }
                    }
                }
                Button(
                    onClick = { VlogCameraService.instance?.toggleRecording() },
                    enabled = s.running && (s.camMode == CamMode.DUAL || s.camMode == CamMode.SINGLE),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (s.recording) Color(0xFFD32F2F) else Color.White,
                        contentColor = if (s.recording) Color.White else Color.Black
                    ),
                    modifier = Modifier.fillMaxWidth(0.7f).height(56.dp)
                ) {
                    Text(if (s.recording) "■ Parar gravação" else "● Gravar vlog", fontWeight = FontWeight.Bold)
                }
                if (permissionDenied) {
                    Button(onClick = { permissionLauncher.launch(neededPermissions()) }) { Text("Permitir câmera") }
                }
            }
        }
    }

    @Composable
    private fun Pill(text: String, color: Color) {
        Text(
            text,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.background(color, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }

    @Composable
    private fun Control(label: String, active: Boolean, onClick: () -> Unit) {
        Button(
            onClick = onClick,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (active) Color(0xFFFFD54F) else Color(0xCC222222),
                contentColor = if (active) Color.Black else Color.White
            )
        ) { Text(label, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium) }
    }
}
