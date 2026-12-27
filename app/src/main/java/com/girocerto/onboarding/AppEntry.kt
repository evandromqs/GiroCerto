package com.girocerto.onboarding

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.girocerto.app.GiroCertoApp
import com.girocerto.app.R
import com.girocerto.app.theme.Motion
import com.girocerto.monitoring.GiroCertoAccessibilityService
import com.girocerto.navigation.AppNavigation
import com.girocerto.overlay.OverlayController
import com.girocerto.ui.components.AppText as Text
import com.girocerto.ui.components.NeobrutalButton
import com.girocerto.ui.components.NeobrutalCard
import com.girocerto.ui.components.ScreenTitle
import com.girocerto.ui.copilot.ReadingDisclosureDialog
import com.girocerto.ui.settings.VerdictLegend

@Composable
fun AppEntry() {
    if (com.girocerto.app.RuntimeMode.bypassOnboarding) {
        AppNavigation()
        return
    }
    var showingSplash by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(600); showingSplash = false }
    if (showingSplash) {
        SplashLoadingScreen()
        return
    }
    val app = GiroCertoApp.instance
    val auth by app.auth.state.collectAsStateWithLifecycle()
    val profile by app.workRepository.profile.collectAsStateWithLifecycle()
    val loading by app.workRepository.loading.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val onboardingPrefs = remember { context.getSharedPreferences("onboarding_v1", Context.MODE_PRIVATE) }
    var profileOwner by remember(auth.user?.id) { mutableStateOf(onboardingPrefs.getString("profile_owner", null)) }
    var tutorialDone by remember { mutableStateOf(onboardingPrefs.getBoolean("tutorial_done", false)) }
    var permissionsDone by remember { mutableStateOf(onboardingPrefs.getBoolean("permissions_done", false)) }

    when {
        auth.user == null -> LoginScreen(
            loading = auth.loading,
            error = auth.error,
            onGoogle = { app.auth.startGoogleLogin(context) },
            onSignIn = app.auth::signIn,
            onSignUp = app.auth::signUp,
            onClearError = app.auth::clearError,
            onGuest = app.auth::signInAsGuest,
        )
        loading -> LoadingScreen()
        // Outside the tabs nothing else keeps this screen clear of the status bar and keyboard.
        profile == null || profileOwner != auth.user?.id -> Box(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding().imePadding()
        ) {
            com.girocerto.ui.goals.ElectricProfileScreen(onDone = {
                val owner = auth.user?.id ?: return@ElectricProfileScreen
                onboardingPrefs.edit().putString("profile_owner", owner).apply()
                profileOwner = owner
            })
        }
        !tutorialDone || !permissionsDone -> WelcomeScreen(
            onCompleted = {
                onboardingPrefs.edit()
                    .putBoolean("tutorial_done", true)
                    .putBoolean("permissions_done", true)
                    .apply()
                tutorialDone = true
                permissionsDone = true
            }
        )
        else -> {
            AppNavigation()
            com.girocerto.update.AppUpdatePrompt()
        }
    }
}

@Composable
private fun LoginScreen(
    loading: Boolean,
    error: String?,
    onGoogle: () -> Unit,
    onSignIn: (String, String) -> Unit,
    onSignUp: (String, String, String) -> Unit,
    onClearError: () -> Unit,
    onGuest: () -> Unit,
) {
    var createAccount by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    val valid = email.contains('@') && email.substringAfter('@').contains('.') && password.length >= 8 && (!createAccount || name.trim().length >= 2)
    Box(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).systemBarsPadding().imePadding().padding(horizontal = 22.dp, vertical = 28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            modifier = Modifier.fillMaxWidth().widthIn(max = 460.dp),
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            Image(painterResource(R.drawable.ic_girocerto_brand), null, Modifier.size(96.dp))
            Text("Giro Certo", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            Text(
                "Saiba se a corrida compensa e quanto sobra no fim do dia.",
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.height(2.dp))
            if (com.girocerto.app.BuildConfig.DEBUG) OutlinedButton(
                onClick = onGuest, enabled = !loading, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
            ) { Text("Entrar como convidado (teste)", fontWeight = FontWeight.Bold) }
            Button(onClick = onGoogle, enabled = !loading, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Image(painterResource(R.drawable.ic_google_g), null, Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Text(if (loading) "Abrindo Google…" else "Continuar com Google", fontWeight = FontWeight.Bold)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                HorizontalDivider(Modifier.weight(1f))
                Text("ou entre com e-mail", Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall)
                HorizontalDivider(Modifier.weight(1f))
            }
            Text(if (createAccount) "Criar uma conta" else "Entrar com e-mail", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (createAccount) OutlinedTextField(
                value = name, onValueChange = { name = it.take(60); onClearError() },
                label = { Text("Nome") }, singleLine = true, enabled = !loading, modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = email, onValueChange = { email = it.take(160); onClearError() },
                label = { Text("E-mail") }, singleLine = true, enabled = !loading,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Email),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = password, onValueChange = { password = it.take(128); onClearError() },
                label = { Text("Senha") }, singleLine = true, enabled = !loading,
                visualTransformation = if (passwordVisible) androidx.compose.ui.text.input.VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                trailingIcon = { TextButton(onClick = { passwordVisible = !passwordVisible }) { Text(if (passwordVisible) "Ocultar" else "Mostrar") } },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password),
                supportingText = { Text("Pelo menos 8 letras, números ou símbolos") }, modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = { if (createAccount) onSignUp(name, email, password) else onSignIn(email, password) },
                enabled = !loading && valid, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)
            ) { Text(if (loading) "Aguarde…" else if (createAccount) "Criar conta" else "Entrar", fontWeight = FontWeight.Bold) }
            TextButton(onClick = { createAccount = !createAccount; onClearError() }, enabled = !loading) {
                Text(if (createAccount) "Já tenho uma conta" else "Ainda não tenho conta")
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
            Text(
                "Em seguida, vamos perguntar sobre seu veículo e seus custos.",
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
    }
}

@Composable
private fun SplashLoadingScreen() {
    val transition = rememberInfiniteTransition(label = "splash_dots")
    val phases = List(3) { index ->
        transition.animateFloat(
            initialValue = .35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(Motion.EMPHASIZED * 2, delayMillis = index * 130, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "dot_$index",
        )
    }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(22.dp)) {
            Image(painterResource(R.drawable.ic_girocerto_brand), "Giro Certo", Modifier.size(132.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                phases.forEach { alpha ->
                    Box(Modifier.size(10.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = alpha.value), CircleShape))
                }
            }
            Text("Abrindo…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable private fun LoadingScreen() = SplashLoadingScreen()

/** Four short pages. Permissions are asked for, explained and never required to continue. */
@Composable
private fun WelcomeScreen(onCompleted: () -> Unit) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    val overlay = remember(refresh) { OverlayController.canDrawOverlays(context) }
    val accessibility = remember(refresh) { GiroCertoAccessibilityService.isAccessibilityEnabled(context) }
    var page by rememberSaveable { mutableIntStateOf(0) }
    var showDisclosure by remember { mutableStateOf(false) }
    val lastPage = 3
    androidx.activity.compose.BackHandler(page > 0) { page-- }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) refresh++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("${page + 1} de ${lastPage + 1}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LinearProgressIndicator(
            progress = { (page + 1f) / (lastPage + 1) },
            modifier = Modifier.fillMaxWidth().height(6.dp),
            drawStopIndicator = {}
        )
        // Each page gets its own subtree: reusing nodes across pages crashed Compose.
        key(page) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                when (page) {
                    0 -> {
                        ScreenTitle("Saiba na hora se a corrida compensa",
                            "Quando chega uma oferta, o Giro Certo faz a conta com os seus custos e mostra uma destas respostas:")
                        VerdictLegend()
                    }
                    1 -> {
                        ScreenTitle("No fim do dia, veja o que sobrou",
                            "O Giro Certo desconta seus custos do que você recebeu e compara com a sua meta.")
                        Point(R.drawable.ic_diary, "Ganhos", "Quanto entrou em cada app, por dia.")
                        Point(R.drawable.ic_goals, "Metas", "Quanto buscar por dia, por hora e por km.")
                        Point(R.drawable.ic_trip_clock, "Meu turno", "Horas e km contados do início ao fim do trabalho.")
                    }
                    2 -> {
                        ScreenTitle("Grave seu dia sem largar o app de corrida",
                            "A câmera fica junto do copiloto. Usar é opcional.")
                        Point(R.drawable.ic_copilot, "Um toque para gravar", "Toque no botão flutuante e em Gravar. Faça isso com o carro parado.")
                        Point(R.drawable.ic_camera_flip, "Frontal e traseira", "As duas no mesmo vídeo, se o celular permitir. Senão, uma de cada vez.")
                        Point(R.drawable.ic_floating_window, "A oferta vem primeiro", "A janela da câmera se afasta quando chega uma avaliação.")
                        Point(R.drawable.ic_info, "Avise quem está no carro", "Antes de gravar, conte ao passageiro e peça permissão. O vídeo fica só no seu celular.")
                    }
                    else -> {
                        ScreenTitle("Ligue o copiloto",
                            "São duas permissões do Android. Você pode fazer isso agora ou depois, na aba Copiloto.")
                        PermissionStep("Ler as ofertas", "Para enxergar valor, distância e tempo.", accessibility) { showDisclosure = true }
                        PermissionStep("Mostrar aviso na tela", "Para a avaliação aparecer por cima do app de corrida.", overlay) {
                            context.startActivity(OverlayController.createOverlayPermissionIntent(context))
                        }
                        Text("Ganhos e Metas funcionam mesmo sem essas permissões.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        val ready = overlay && accessibility
        NeobrutalButton(
            text = when {
                page < lastPage -> "Continuar"
                ready -> "Começar"
                else -> "Fazer isso depois"
            },
            onClick = { if (page < lastPage) page++ else onCompleted() },
            modifier = Modifier.fillMaxWidth()
        )
        if (page > 0) TextButton(onClick = { page-- }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Voltar") }
    }
    if (showDisclosure) ReadingDisclosureDialog(onDismiss = { showDisclosure = false })
}

@Composable
private fun Point(icon: Int, title: String, body: String, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), null, Modifier.size(32.dp), MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PermissionStep(title: String, body: String, granted: Boolean, onAllow: () -> Unit) {
    NeobrutalCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (granted) Image(painterResource(R.drawable.ic_status_good), "Permitido", Modifier.size(32.dp))
            }
            if (!granted) NeobrutalButton(text = "Permitir", onClick = onAllow, modifier = Modifier.fillMaxWidth())
        }
    }
}
