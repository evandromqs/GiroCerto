package com.girocerto.camera

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.ConcurrentCamera
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import kotlin.math.roundToInt

/**
 * Câmera dupla (teste): traseira em tela cheia e frontal numa janela que o usuário
 * arrasta e redimensiona (pinça). Flash traseiro pela lanterna e flash frontal pela tela.
 * Se o aparelho não abrir as duas câmeras juntas, cai para uma câmera só com troca.
 */
class DualCameraActivity : ComponentActivity() {

    private enum class Mode { WAITING, DUAL, SINGLE, NO_PERMISSION, ERROR }

    private var mode by mutableStateOf(Mode.WAITING)
    private var notice by mutableStateOf<String?>(null)
    private var torchOn by mutableStateOf(false)
    private var frontFlashOn by mutableStateOf(false)
    private var swapped by mutableStateOf(false)
    private var singleFacingBack by mutableStateOf(true)
    private var backHasFlash by mutableStateOf(false)

    private lateinit var bigView: PreviewView
    private lateinit var smallView: PreviewView
    private var provider: ProcessCameraProvider? = null
    private var backPreview: Preview? = null
    private var frontPreview: Preview? = null
    private var backCamera: Camera? = null

    private val prefs by lazy { getSharedPreferences("dual_camera_v1", Context.MODE_PRIVATE) }

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startCamera() else mode = Mode.NO_PERMISSION
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        bigView = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
        smallView = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) { Screen() }
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onDestroy() {
        setScreenBrightness(false)
        super.onDestroy()
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                provider = future.get()
                bindCameras()
            } catch (e: Exception) {
                mode = Mode.ERROR
                notice = "Não consegui abrir a câmera: ${e.message}"
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun findConcurrentPair(p: ProcessCameraProvider): Pair<CameraInfo, CameraInfo>? {
        val hasFeature = packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_CONCURRENT)
        if (!hasFeature) return null
        val combos = try { p.availableConcurrentCameraInfos } catch (e: Exception) { emptyList() }
        for (combo in combos) {
            val back = CameraSelector.DEFAULT_BACK_CAMERA.filter(combo).firstOrNull()
            val front = CameraSelector.DEFAULT_FRONT_CAMERA.filter(combo).firstOrNull()
            if (back != null && front != null) return back to front
        }
        return null
    }

    private fun bindCameras() {
        val p = provider ?: return
        p.unbindAll()
        torchOn = false
        backCamera = null
        val pair = findConcurrentPair(p)
        if (pair != null) {
            try {
                val back = Preview.Builder().build()
                val front = Preview.Builder().build()
                backPreview = back
                frontPreview = front
                attachSurfaces()
                val backConfig = ConcurrentCamera.SingleCameraConfig(
                    pair.first.cameraSelector,
                    UseCaseGroup.Builder().addUseCase(back).build(),
                    this
                )
                val frontConfig = ConcurrentCamera.SingleCameraConfig(
                    pair.second.cameraSelector,
                    UseCaseGroup.Builder().addUseCase(front).build(),
                    this
                )
                val concurrent = p.bindToLifecycle(listOf(backConfig, frontConfig))
                backCamera = concurrent.cameras.firstOrNull { cam ->
                    CameraSelector.DEFAULT_BACK_CAMERA.filter(listOf(cam.cameraInfo)).isNotEmpty()
                }
                backHasFlash = backCamera?.cameraInfo?.hasFlashUnit() == true
                mode = Mode.DUAL
                notice = null
                return
            } catch (e: Exception) {
                p.unbindAll()
                notice = "Este celular recusou as duas câmeras juntas (${e.message}). Usando uma câmera por vez."
            }
        } else {
            notice = "Este celular não abre a câmera frontal e a traseira ao mesmo tempo. Usando uma câmera por vez."
        }
        bindSingle()
    }

    private fun bindSingle() {
        val p = provider ?: return
        p.unbindAll()
        torchOn = false
        val preview = Preview.Builder().build()
        preview.setSurfaceProvider(bigView.surfaceProvider)
        val selector = if (singleFacingBack) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
        try {
            val camera = p.bindToLifecycle(this, selector, preview)
            backCamera = if (singleFacingBack) camera else null
            backHasFlash = singleFacingBack && camera.cameraInfo.hasFlashUnit()
            mode = Mode.SINGLE
        } catch (e: Exception) {
            mode = Mode.ERROR
            notice = "Não consegui abrir a câmera: ${e.message}"
        }
    }

    private fun attachSurfaces() {
        val big = if (swapped) frontPreview else backPreview
        val small = if (swapped) backPreview else frontPreview
        big?.setSurfaceProvider(bigView.surfaceProvider)
        small?.setSurfaceProvider(smallView.surfaceProvider)
    }

    private fun toggleTorch() {
        val cam = backCamera
        if (cam == null || !backHasFlash) {
            Toast.makeText(this, "A câmera traseira não tem flash disponível agora", Toast.LENGTH_SHORT).show()
            return
        }
        val next = !torchOn
        cam.cameraControl.enableTorch(next)
        torchOn = next
    }

    private fun toggleFrontFlash() {
        frontFlashOn = !frontFlashOn
        setScreenBrightness(frontFlashOn)
    }

    private fun setScreenBrightness(max: Boolean) {
        val lp = window.attributes
        lp.screenBrightness = if (max) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL
        else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        window.attributes = lp
    }

    private fun swap() {
        when (mode) {
            Mode.DUAL -> { swapped = !swapped; attachSurfaces() }
            Mode.SINGLE -> { singleFacingBack = !singleFacingBack; bindSingle() }
            else -> Unit
        }
    }

    @Composable
    private fun Screen() {
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
            val density = LocalDensity.current
            val maxWpx = constraints.maxWidth.toFloat()
            val maxHpx = constraints.maxHeight.toFloat()
            val frontIsSmall = mode == Mode.DUAL && !swapped
            val frontIsBig = (mode == Mode.DUAL && swapped) || (mode == Mode.SINGLE && !singleFacingBack)
            val flashBorder = 18.dp

            // Prévia grande
            Box(
                Modifier
                    .fillMaxSize()
                    .then(if (frontFlashOn && frontIsBig) Modifier.border(flashBorder * 2, Color.White) else Modifier)
                    .padding(if (frontFlashOn && frontIsBig) flashBorder * 2 else 0.dp)
            ) {
                AndroidView(factory = { bigView }, modifier = Modifier.fillMaxSize())
            }

            // Janela pequena, arrastável e redimensionável
            if (mode == Mode.DUAL) {
                val defaultW = maxWpx * 0.34f
                var winW by remember { mutableFloatStateOf(prefs.getFloat("w", defaultW).coerceIn(maxWpx * 0.2f, maxWpx * 0.9f)) }
                var winX by remember { mutableFloatStateOf(prefs.getFloat("x", maxWpx - defaultW - 24f)) }
                var winY by remember { mutableFloatStateOf(prefs.getFloat("y", maxHpx * 0.12f)) }
                val winH = winW * 4f / 3f
                val shownX = winX.coerceIn(0f, (maxWpx - winW).coerceAtLeast(0f))
                val shownY = winY.coerceIn(0f, (maxHpx - winH).coerceAtLeast(0f))
                val wDp = with(density) { winW.toDp() }
                val hDp = with(density) { winH.toDp() }
                val ring = if (frontFlashOn && frontIsSmall) flashBorder else 2.dp
                Box(
                    Modifier
                        .offset { IntOffset(shownX.roundToInt(), shownY.roundToInt()) }
                        .size(wDp, hDp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (frontFlashOn && frontIsSmall) Color.White else Color.DarkGray)
                        .padding(ring)
                        .clip(RoundedCornerShape(12.dp))
                        .pointerInput(maxWpx, maxHpx) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                winW = (winW * zoom).coerceIn(maxWpx * 0.2f, maxWpx * 0.9f)
                                val h = winW * 4f / 3f
                                winX = (winX.coerceIn(0f, (maxWpx - winW).coerceAtLeast(0f)) + pan.x).coerceIn(0f, (maxWpx - winW).coerceAtLeast(0f))
                                winY = (winY.coerceIn(0f, (maxHpx - h).coerceAtLeast(0f)) + pan.y).coerceIn(0f, (maxHpx - h).coerceAtLeast(0f))
                                prefs.edit().putFloat("w", winW).putFloat("x", winX).putFloat("y", winY).apply()
                            }
                        }
                ) {
                    AndroidView(factory = { smallView }, modifier = Modifier.fillMaxSize())
                    // Camada transparente por cima para os gestos chegarem ao Compose.
                    Box(Modifier.fillMaxSize().pointerInput(Unit) {})
                }
            }

            // Avisos no topo
            Column(
                Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(12.dp).fillMaxWidth(),
                horizontalAlignment = Alignment.Start
            ) {
                val text = when (mode) {
                    Mode.WAITING -> "Abrindo câmeras..."
                    Mode.NO_PERMISSION -> "Preciso da permissão de câmera. Libere em Ajustes do Android > Apps > Giro Certo."
                    else -> notice
                }
                if (text != null) {
                    Text(
                        text,
                        color = Color.White,
                        modifier = Modifier
                            .background(Color(0xCC000000), RoundedCornerShape(10.dp))
                            .padding(10.dp)
                    )
                }
            }

            // Botões
            Row(
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
            ) {
                ControlButton(if (torchOn) "Flash tras.: ON" else "Flash tras.", torchOn) { toggleTorch() }
                ControlButton(if (frontFlashOn) "Flash tela: ON" else "Flash tela", frontFlashOn) { toggleFrontFlash() }
                ControlButton("Trocar", false) { swap() }
            }
            if (mode == Mode.NO_PERMISSION) {
                Button(
                    onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    modifier = Modifier.align(Alignment.Center)
                ) { Text("Permitir câmera") }
            }
        }
    }

    @Composable
    private fun ControlButton(label: String, active: Boolean, onClick: () -> Unit) {
        Button(
            onClick = onClick,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (active) Color(0xFFFFD54F) else Color(0xCC222222),
                contentColor = if (active) Color.Black else Color.White
            )
        ) { Text(label, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium) }
    }
}
