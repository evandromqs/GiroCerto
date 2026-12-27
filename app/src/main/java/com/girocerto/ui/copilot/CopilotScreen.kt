package com.girocerto.ui.copilot

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.girocerto.app.GiroCertoApp
import com.girocerto.app.R
import com.girocerto.app.theme.AppSpacing
import com.girocerto.camera.DualCameraActivity
import com.girocerto.camera.VlogCameraService
import com.girocerto.domain.model.WorkPlatform
import com.girocerto.monitoring.CopilotPolicy
import com.girocerto.monitoring.CopilotPreferences
import com.girocerto.monitoring.GiroCertoAccessibilityService
import com.girocerto.monitoring.ReaderDiagnostics
import com.girocerto.overlay.OverlayController
import com.girocerto.overlay.OverlayCorner
import com.girocerto.ui.components.AppText
import com.girocerto.ui.components.NeobrutalButton
import com.girocerto.ui.components.ScreenTitle
import com.girocerto.ui.components.SectionCard
import com.girocerto.ui.components.SettingSwitch
import com.girocerto.voice.VoiceCommandService
import java.util.Locale
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val PtBr: Locale = Locale.forLanguageTag("pt-BR")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CopilotScreen() {
    val context = LocalContext.current
    val preferences = remember(context) { CopilotPreferences(context) }
    var policy by remember { mutableStateOf(preferences.read()) }
    val settingsRepository = GiroCertoApp.instance.settingsRepository
    val settings by settingsRepository.settings.collectAsStateWithLifecycle()
    val connected by GiroCertoAccessibilityService.isServiceRunning.collectAsStateWithLifecycle()
    val hidden by OverlayController.isHidden.collectAsStateWithLifecycle()
    val reader by GiroCertoAccessibilityService.readerStatus.collectAsStateWithLifecycle()
    val observation by GiroCertoAccessibilityService.readerObservation.collectAsStateWithLifecycle()
    val voiceRunning by VoiceCommandService.running.collectAsStateWithLifecycle()
    var overlayAllowed by remember { mutableStateOf(OverlayController.canDrawOverlays(context)) }
    var readingAllowed by remember { mutableStateOf(GiroCertoAccessibilityService.isAccessibilityEnabled(context)) }
    var microphoneDenied by rememberSaveable { mutableStateOf(false) }
    var notificationsDenied by rememberSaveable { mutableStateOf(false) }
    var showMore by rememberSaveable { mutableStateOf(false) }
    var showDisclosure by remember { mutableStateOf(false) }

    fun update(value: CopilotPolicy) {
        preferences.write(value)
        policy = value
        if (!value.enabled) OverlayController.hideOverlay(context)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                policy = preferences.read()
                overlayAllowed = OverlayController.canDrawOverlays(context)
                readingAllowed = GiroCertoAccessibilityService.isAccessibilityEnabled(context)
                OverlayController.syncCopilot(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // Voice commands can also be turned off from their notification.
    LaunchedEffect(voiceRunning) { policy = preferences.read() }

    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationsDenied = !granted
        update(policy.copy(notifyOffers = granted))
    }
    val microphonePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        microphoneDenied = !granted
        update(policy.copy(voiceCommandsEnabled = granted))
        if (granted) VoiceCommandService.start(context)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(AppSpacing.Screen),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Section)
    ) {
        ScreenTitle("Copiloto", "Avisa se a corrida compensa enquanto você usa os apps.")

        CopilotStatus(
            enabled = policy.enabled,
            readingAllowed = readingAllowed || connected,
            overlayAllowed = overlayAllowed,
            hidden = hidden,
            onAllowReading = { showDisclosure = true },
            onAllowOverlay = { context.startActivity(OverlayController.createOverlayPermissionIntent(context)) },
            onShowBubble = { OverlayController.restore(context) },
            onToggle = { update(policy.copy(enabled = it)) }
        )

        SectionCard("Apps que o copiloto acompanha", icon = R.drawable.ic_platform_other) {
            SettingSwitch("Uber e Uber Eats", policy.uber, platform = WorkPlatform.UBER) { update(policy.copy(uber = it)) }
            SettingSwitch("99 e 99Food", policy.ninetyNine, platform = WorkPlatform.NINETY_NINE) { update(policy.copy(ninetyNine = it)) }
            SettingSwitch("iFood", policy.ifood, platform = WorkPlatform.IFOOD) { update(policy.copy(ifood = it)) }
            SettingSwitch("Keeta", policy.keeta, platform = WorkPlatform.KEETA) { update(policy.copy(keeta = it)) }
            SettingSwitch("inDrive", policy.inDrive, platform = WorkPlatform.OTHER) { update(policy.copy(inDrive = it)) }
        }

        SectionCard("Avisos por voz", icon = R.drawable.ic_voice, description = "Ouça a avaliação sem olhar para a tela.") {
            SettingSwitch("Falar a avaliação das ofertas", settings.isVoiceEnabled) {
                settingsRepository.updateSettings(settings.copy(isVoiceEnabled = it))
            }
            if (settings.isVoiceEnabled) {
                SettingSwitch("Quando compensa", policy.speakGreen) { update(policy.copy(speakGreen = it)) }
                SettingSwitch("Quando pede atenção", policy.speakYellow) { update(policy.copy(speakYellow = it)) }
                SettingSwitch("Quando não compensa", policy.speakRed) { update(policy.copy(speakRed = it)) }
                AppText("Velocidade da fala: ${"%.1f".format(PtBr, settings.speechRate)}x", style = MaterialTheme.typography.bodyLarge)
                Slider(
                    value = settings.speechRate,
                    onValueChange = { settingsRepository.updateSettings(settings.copy(speechRate = it)) },
                    valueRange = 0.5f..2f
                )
            }
            HorizontalDivider()
            SettingSwitch(
                "Comandos de voz",
                policy.voiceCommandsEnabled && voiceRunning,
                description = "O microfone fica ligado enquanto isto estiver ativo."
            ) { enabled ->
                when {
                    !enabled -> {
                        update(policy.copy(voiceCommandsEnabled = false))
                        VoiceCommandService.stop(context)
                    }
                    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> {
                        update(policy.copy(voiceCommandsEnabled = true))
                        VoiceCommandService.start(context)
                    }
                    else -> microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
            if (microphoneDenied) DeniedNotice("O microfone está bloqueado. Para usar comandos de voz, libere em Ajustes do Android > Apps > Giro Certo > Permissões.")
            AppText(
                "Diga “aceitar corrida”, “recusar corrida”, “gravar vídeo”, “parar gravação”, “desconectar Uber” ou “abrir Google Maps”. Antes de aceitar, recusar ou desconectar, o Giro Certo pede confirmação.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium
            )
        }

        SectionCard("Aviso na tela", icon = R.drawable.ic_bell) {
            AppText("Tempo de cada oferta na tela", style = MaterialTheme.typography.bodyLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(15, 30).forEach { seconds ->
                    Choice("$seconds segundos", settings.cardDurationSeconds == seconds) {
                        settingsRepository.updateSettings(settings.copy(cardDurationSeconds = seconds))
                    }
                }
            }
            AppText("Onde fica o botão flutuante", style = MaterialTheme.typography.bodyLarge)
            CornerPicker(policy.restingCorner) { update(policy.copy(restingCorner = it)) }
            AppText(
                "Você também pode arrastar o botão. Se soltar na lixeira, ele some e o aviso na tela para até você tocar em Mostrar botão aqui.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium
            )
            SettingSwitch("Avisar também por notificação", policy.notifyOffers) { enabled ->
                if (enabled && Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                else update(policy.copy(notifyOffers = enabled))
            }
            if (notificationsDenied) DeniedNotice("As notificações estão bloqueadas. Libere em Ajustes do Android > Apps > Giro Certo > Notificações.")
        }

        CameraSection(policy, overlayAllowed, ::update)

        NeobrutalButton(
            onClick = { showMore = !showMore },
            modifier = Modifier.fillMaxWidth(),
            text = if (showMore) "Ocultar mais opções" else "Mais opções",
            backgroundColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            borderColor = MaterialTheme.colorScheme.outline,
            leadingIcon = {
                Icon(painterResource(if (showMore) R.drawable.ic_expand_less else R.drawable.ic_expand_more), null)
            }
        )

        if (showMore) {
            SectionCard("Regras das ofertas", icon = R.drawable.ic_settings) {
                AppText("Avisar se a nota do passageiro for menor que", style = MaterialTheme.typography.bodyLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0.0, 4.0, 4.5, 4.8, 5.0, policy.minimumPassengerRating).distinct().sorted().forEach { rating ->
                        Choice(if (rating == 0.0) "Desligado" else "%.1f".format(PtBr, rating), policy.minimumPassengerRating == rating) {
                            update(policy.copy(minimumPassengerRating = rating))
                        }
                    }
                }
                SettingSwitch("Somar 5 minutos ao tempo", policy.addFiveMinutes,
                    description = "Dá uma folga para trânsito e espera na Uber e na 99.") { update(policy.copy(addFiveMinutes = it)) }
                SettingSwitch("Recusar sozinho o que não compensa", policy.autoRejectLoss,
                    description = "O Giro Certo toca em Recusar por você. Isso pode baixar sua taxa de aceitação no app.") {
                    update(policy.copy(autoRejectLoss = it))
                }
            }

            SectionCard("Leitura e registro", icon = R.drawable.ic_history) {
                SettingSwitch("Guardar todas as ofertas", policy.autoSave,
                    description = "Salva cada oferta avaliada no histórico, mesmo sem você aceitar.") { update(policy.copy(autoSave = it)) }
                if (Build.VERSION.SDK_INT >= 30) {
                    SettingSwitch("Ler pela imagem da tela", policy.ocrEnabled,
                        description = "Usado quando o app não mostra o texto da oferta. A imagem não é salva nem enviada.") { update(policy.copy(ocrEnabled = it)) }
                    SettingSwitch("Guardar foto da oferta", policy.captureOfferScreenshot,
                        description = "Salva a tela em Imagens/GiroCerto, no máximo uma a cada 30 segundos.") { update(policy.copy(captureOfferScreenshot = it)) }
                } else {
                    AppText("Ler pela imagem e guardar foto precisam do Android 11 ou mais novo.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                }
            }

            SectionCard("Algo não está funcionando?", icon = R.drawable.ic_help,
                description = "Copie estas informações e envie para o suporte.") {
                AppText(observation, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                AppText(reader, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                NeobrutalButton(
                    text = "Copiar informações",
                    modifier = Modifier.fillMaxWidth(),
                    backgroundColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    leadingIcon = { Icon(painterResource(R.drawable.ic_copy), null) },
                    onClick = {
                        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName
                        val details = "Giro Certo $version • Android ${Build.VERSION.RELEASE}\n" +
                            "Aparelho: ${Build.MANUFACTURER} ${Build.MODEL} • API ${Build.VERSION.SDK_INT}\n" +
                            "Leitor conectado: $connected • Copiloto ativo: ${policy.enabled} • OCR: ${policy.ocrEnabled}\n" +
                            "$observation\n$reader\n" + ReaderDiagnostics.lastFailure
                        (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                            .setPrimaryClip(ClipData.newPlainText("Diagnóstico Giro Certo", details))
                        Toast.makeText(context, "Informações copiadas", Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }
    }

    if (showDisclosure) ReadingDisclosureDialog(onDismiss = { showDisclosure = false })
}

/** Says what is happening and offers only the next step, instead of a list of permissions. */
@Composable
private fun CopilotStatus(
    enabled: Boolean,
    readingAllowed: Boolean,
    overlayAllowed: Boolean,
    hidden: Boolean,
    onAllowReading: () -> Unit,
    onAllowOverlay: () -> Unit,
    onShowBubble: () -> Unit,
    onToggle: (Boolean) -> Unit
) {
    val state = when {
        !enabled -> StatusCopy(R.drawable.ic_status_unknown, "Pausado", "Nenhuma oferta está sendo avaliada.")
        !readingAllowed -> StatusCopy(R.drawable.ic_status_attention, "Falta permitir a leitura",
            "Sem ela, o copiloto não enxerga as ofertas.", "Permitir leitura", onAllowReading)
        !overlayAllowed -> StatusCopy(R.drawable.ic_status_attention, "Falta permitir o aviso na tela",
            "Sem ela, a avaliação não aparece por cima do app de corrida.", "Permitir aviso na tela", onAllowOverlay)
        hidden -> StatusCopy(R.drawable.ic_status_attention, "Botão flutuante escondido",
            "Enquanto ele estiver escondido, a avaliação não aparece na tela.", "Mostrar botão", onShowBubble)
        else -> StatusCopy(R.drawable.ic_status_good, "Tudo pronto", "Abra seu app de corrida. A avaliação aparece quando chegar uma oferta.")
    }
    SectionCard("Situação") {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(state.icon), null, Modifier.size(40.dp), tint = androidx.compose.ui.graphics.Color.Unspecified)
            Column(Modifier.weight(1f)) {
                AppText(state.title, style = MaterialTheme.typography.titleLarge)
                AppText(state.body, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
        state.action?.let { NeobrutalButton(text = it, onClick = state.onAction, modifier = Modifier.fillMaxWidth()) }
        HorizontalDivider()
        SettingSwitch("Copiloto ligado", enabled, onCheckedChange = onToggle)
    }
}

/** The camera is part of the copilot: opened here or recorded from the floating menu. */
@Composable
private fun CameraSection(policy: CopilotPolicy, overlayAllowed: Boolean, update: (CopilotPolicy) -> Unit) {
    val context = LocalContext.current
    // Only what this card shows: the recording clock changes every second and must not redraw the screen.
    val recording by remember { VlogCameraService.state.map { it.recording }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(false)
    SectionCard("Câmera", icon = R.drawable.ic_camera,
        description = "Grave seu vlog com a frontal e a traseira sem sair do app de corrida.") {
        NeobrutalButton(
            text = if (recording) "Parar gravação" else "Abrir câmera",
            modifier = Modifier.fillMaxWidth(),
            backgroundColor = if (recording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            contentColor = if (recording) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary,
            leadingIcon = { Icon(painterResource(if (recording) R.drawable.ic_stop else R.drawable.ic_camera), null) },
            onClick = {
                if (recording) VlogCameraService.instance?.finishRecording()
                else context.startActivity(DualCameraActivity.open(context))
            }
        )
        SettingSwitch("Gravar pelo botão flutuante", policy.cameraShortcut,
            description = "Mostra Gravar no menu do botão flutuante.") { update(policy.copy(cameraShortcut = it)) }
        AppText("Enquanto grava, fora da câmera", style = MaterialTheme.typography.bodyLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice("Janela pequena", policy.cameraFloating) { update(policy.copy(cameraFloating = true)) }
            Choice("Segundo plano", !policy.cameraFloating) { update(policy.copy(cameraFloating = false)) }
        }
        AppText(
            when {
                policy.cameraFloating && !overlayAllowed -> "A janela pequena precisa da permissão de aviso na tela. Sem ela, a câmera segue em segundo plano."
                policy.cameraFloating -> "A janela se afasta quando chega uma oferta. Toque nela para abrir a câmera."
                else -> "O botão flutuante ganha uma marca vermelha e a notificação mostra o tempo de gravação."
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium
        )
        AppText("Avise e peça permissão a quem estiver no carro antes de gravar.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}

private class StatusCopy(val icon: Int, val title: String, val body: String, val action: String? = null, val onAction: () -> Unit = {})

@Composable
private fun DeniedNotice(text: String) =
    AppText(text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { AppText(label, style = MaterialTheme.typography.labelLarge) },
        modifier = Modifier.heightIn(min = AppSpacing.MinTouchTarget),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
        )
    )
}

@Composable
private fun CornerPicker(selected: OverlayCorner, onSelect: (OverlayCorner) -> Unit) {
    val names = mapOf(
        OverlayCorner.TOP_LEFT to "Em cima, à esquerda", OverlayCorner.TOP_RIGHT to "Em cima, à direita",
        OverlayCorner.BOTTOM_LEFT to "Embaixo, à esquerda", OverlayCorner.BOTTOM_RIGHT to "Embaixo, à direita"
    )
    names.entries.chunked(2).forEach { row ->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { (corner, name) ->
                val active = corner == selected
                val content = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                Surface(
                    selected = active,
                    onClick = { onSelect(corner) },
                    modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 56.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                    contentColor = content,
                    border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
                ) {
                    Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(20.dp, 32.dp).border(1.5.dp, content, RoundedCornerShape(4.dp)).padding(4.dp),
                            contentAlignment = when (corner) {
                                OverlayCorner.TOP_LEFT -> Alignment.TopStart
                                OverlayCorner.TOP_RIGHT -> Alignment.TopEnd
                                OverlayCorner.BOTTOM_LEFT -> Alignment.BottomStart
                                OverlayCorner.BOTTOM_RIGHT -> Alignment.BottomEnd
                            }
                        ) { Box(Modifier.size(6.dp).background(content, RoundedCornerShape(3.dp))) }
                        AppText(name, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
