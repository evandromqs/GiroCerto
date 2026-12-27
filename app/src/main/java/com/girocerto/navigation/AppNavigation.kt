package com.girocerto.navigation

import com.girocerto.ui.components.AppText as Text

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.LaunchedEffect

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import kotlin.math.abs

import android.content.Context
import com.girocerto.ui.copilot.CopilotScreen
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.girocerto.ui.components.NavigationGlyph
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.girocerto.app.theme.BackgroundDark
import com.girocerto.app.theme.Motion
import com.girocerto.app.theme.PrimaryBlue
import com.girocerto.app.theme.SurfaceDark
import com.girocerto.app.theme.TextPrimary
import com.girocerto.app.theme.TextSecondary
import com.girocerto.domain.model.RideAnalysis
import com.girocerto.overlay.OverlayController
import com.girocerto.ui.history.HistoryScreen

@Composable
fun AppNavigation() {
    val context = LocalContext.current
    val app = context.applicationContext as com.girocerto.app.GiroCertoApp
    var currentScreen by rememberSaveable { mutableStateOf(Screen.HOME) }
    var navigationHistory by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var todayRequest by rememberSaveable { mutableStateOf(0) }
    fun navigate(screen: Screen) {
        if (currentScreen != screen) { navigationHistory = ArrayList(navigationHistory + currentScreen.name); currentScreen = screen }
    }
    var pendingOverlayAnalysis by remember { mutableStateOf<RideAnalysis?>(null) }
    var showPermissionRationale by remember { mutableStateOf(false) }

    fun handleShowOverlay(analysis: RideAnalysis) {
        if (OverlayController.canDrawOverlays(context)) {
            OverlayController.showOverlay(context, analysis)
        } else {
            pendingOverlayAnalysis = analysis
            showPermissionRationale = true
        }
    }

    var showShiftDialog by remember { mutableStateOf(false) }
    val requestedTarget by com.girocerto.app.MainActivity.targetScreen.collectAsStateWithLifecycle()
    LaunchedEffect(requestedTarget) {
        when (requestedTarget) {
            "SHIFT", "PONTO" -> {
                showShiftDialog = true
                com.girocerto.app.MainActivity.targetScreen.value = null
            }
            "HISTORY" -> {
                navigate(Screen.HISTORY)
                com.girocerto.app.MainActivity.targetScreen.value = null
            }
            "DIARY" -> {
                navigate(Screen.DIARY)
                com.girocerto.app.MainActivity.targetScreen.value = null
            }
            "COPILOT" -> {
                navigate(Screen.COPILOT)
                com.girocerto.app.MainActivity.targetScreen.value = null
            }
        }
    }

    val stateHolder = rememberSaveableStateHolder()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, pendingOverlayAnalysis) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && OverlayController.canDrawOverlays(context)) {
                pendingOverlayAnalysis?.let { OverlayController.showOverlay(context, it) }
                pendingOverlayAnalysis = null
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun goBack() {
        currentScreen = navigationHistory.lastOrNull()?.let { Screen.valueOf(it) } ?: Screen.HOME
        navigationHistory = ArrayList(navigationHistory.dropLast(1))
    }
    BackHandler(currentScreen != Screen.HOME) { goBack() }
    val rootTabs = listOf(Screen.HOME, Screen.DIARY, Screen.COPILOT, Screen.GOALS, Screen.SETTINGS)
    val swipeThreshold = with(androidx.compose.ui.platform.LocalDensity.current) { 96.dp.toPx() }
    var swipeDistance by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    Scaffold(
        bottomBar = {
            if (currentScreen in rootTabs) {
                Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.navigationBarsPadding()) {
                        androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth().height(68.dp)
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            rootTabs.forEach { screen ->
                                val selected = currentScreen == screen
                                val tint by animateColorAsState(
                                    targetValue = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    animationSpec = tween(Motion.FAST),
                                    label = "tab_tint"
                                )
                                val container by animateColorAsState(
                                    targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else Color.Transparent,
                                    animationSpec = tween(Motion.FAST),
                                    label = "tab_container"
                                )

                                // Icon above the name: five destinations fit without cutting words.
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(container)
                                        .selectable(
                                            selected = selected,
                                            role = Role.Tab,
                                            onClick = {
                                                navigationHistory = arrayListOf()
                                                currentScreen = screen
                                            }
                                        ),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    com.girocerto.ui.components.NavigationGlyph(screen, selected, tint = tint)
                                    Text(
                                        text = screen.title,
                                        color = tint,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(BackgroundDark)
                .padding(innerPadding)
        ) {
            if (currentScreen !in rootTabs) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { goBack() },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(
                            painter = painterResource(com.girocerto.app.R.drawable.ic_chevron_left),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Voltar")
                    }
                }
            }
            AnimatedContent(
                modifier = Modifier
                    .weight(1f)
                    .pointerInput(currentScreen) {
                        if (currentScreen in rootTabs) {
                            detectHorizontalDragGestures(
                                onDragStart = { swipeDistance = 0f },
                                onDragCancel = { swipeDistance = 0f },
                                onDragEnd = {
                                    val index = rootTabs.indexOf(currentScreen)
                                    if (abs(swipeDistance) > swipeThreshold) {
                                        val next = if (swipeDistance < 0) index + 1 else index - 1
                                        rootTabs.getOrNull(next)?.let {
                                            navigationHistory = arrayListOf()
                                            currentScreen = it
                                        }
                                    }
                                    swipeDistance = 0f
                                },
                            ) { change, amount ->
                                change.consume()
                                swipeDistance += amount
                            }
                        }
                    },
                targetState = currentScreen,
                label = "Troca de tela",
                transitionSpec = {
                    val forward = targetState.position >= initialState.position
                    val direction = if (forward) 1 else -1
                    (fadeIn(animationSpec = tween(Motion.STANDARD, easing = FastOutSlowInEasing)) +
                        slideInHorizontally(
                            animationSpec = tween(Motion.EMPHASIZED, easing = FastOutSlowInEasing)
                        ) { fullWidth -> fullWidth * direction }) togetherWith
                        (fadeOut(animationSpec = tween(Motion.FAST, easing = FastOutSlowInEasing)) +
                        slideOutHorizontally(
                            animationSpec = tween(Motion.EMPHASIZED, easing = FastOutSlowInEasing)
                        ) { fullWidth -> -fullWidth * direction / 3 })
                }
            ) { screen ->
            stateHolder.SaveableStateProvider(screen.name) {
            when (screen) {
                Screen.HOME -> com.girocerto.ui.home.WorkDashboard(
                    workRepository = app.workRepository,
                    shiftRepository = app.shiftRepository,
                    onRecord = { todayRequest++; navigate(Screen.DIARY) },
                    onGoals = { navigate(Screen.GOALS) },
                    onCopilot = { navigate(Screen.COPILOT) },
                    onOffers = { navigate(Screen.HISTORY) },
                    onShift = { showShiftDialog = true }
                )
                Screen.DIARY -> com.girocerto.ui.home.WorkDiaryScreen(
                    workRepository = app.workRepository,
                    openTodayRequest = todayRequest,
                    onProfile = { navigate(Screen.GOALS) }
                )
                Screen.HISTORY -> HistoryScreen(
                    onShowOverlay = { handleShowOverlay(it) },
                    onNavigateToCopilot = { navigate(Screen.COPILOT) }
                )
                Screen.PROFILE -> com.girocerto.ui.goals.ElectricProfileScreen(onDone = { todayRequest++; navigate(Screen.DIARY) })
                Screen.SETTINGS -> com.girocerto.ui.settings.SimpleSettingsScreen(
                    onHistory = { navigate(Screen.HISTORY) },
                    onHelp = { navigate(Screen.HELP) })
                Screen.HELP -> com.girocerto.ui.settings.HelpScreen(onCopilot = { navigate(Screen.COPILOT) })
                Screen.GOALS -> com.girocerto.ui.goals.ElectricProfileScreen(onDone = { todayRequest++; navigate(Screen.DIARY) })
                Screen.COPILOT -> CopilotScreen()
            }
            }
            }
        }
    }

    if (showShiftDialog) {
        com.girocerto.ui.home.ShiftDialog(
            shiftRepository = app.shiftRepository,
            workRepository = app.workRepository,
            onDismiss = { showShiftDialog = false }
        )
    }

    if (showPermissionRationale) {
        AlertDialog(
            onDismissRequest = { showPermissionRationale = false; pendingOverlayAnalysis = null },
            containerColor = SurfaceDark,
            title = {
                Text(text = "Permitir aviso na tela", color = TextPrimary)
            },
            text = {
                Text(
                    text = "O Android pede sua autorização para a avaliação aparecer por cima do app de corrida. Na próxima tela, procure Giro Certo e ligue a chave.",
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showPermissionRationale = false
                        val intent = OverlayController.createOverlayPermissionIntent(context)
                        context.startActivity(intent)
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = PrimaryBlue)
                ) {
                    Text("Abrir ajustes", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showPermissionRationale = false; pendingOverlayAnalysis = null },
                    colors = ButtonDefaults.textButtonColors(contentColor = TextSecondary)
                ) {
                    Text("Agora não")
                }
            }
        )
    }
}

private val Screen.position: Int
    get() = when (this) {
        Screen.HOME -> 0
        Screen.DIARY -> 1
        Screen.COPILOT -> 2
        Screen.GOALS -> 3
        Screen.SETTINGS -> 4
        else -> 5
    }
