package com.girocerto.ui.home

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.girocerto.app.theme.AppSpacing
import com.girocerto.domain.model.*
import com.girocerto.domain.repository.ShiftTrackerRepository
import com.girocerto.domain.repository.WorkLedgerRepository
import com.girocerto.monitoring.GiroCertoAccessibilityService
import com.girocerto.navigation.Screen
import com.girocerto.ui.components.AppText
import com.girocerto.ui.components.Formatters
import com.girocerto.ui.components.NavigationGlyph
import com.girocerto.ui.components.NeobrutalButton
import com.girocerto.ui.components.NeobrutalCard
import com.girocerto.ui.components.PlatformIcon
import com.girocerto.ui.components.TrafficLightBadge
import com.girocerto.ui.components.rememberCurrentDay
import com.girocerto.ui.goals.MoneyField
import com.girocerto.ui.goals.SummaryLine
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val dayFormat = DateTimeFormatter.ofPattern("dd/MM/yyyy")

@Composable
fun WorkDashboard(
    workRepository: WorkLedgerRepository,
    shiftRepository: ShiftTrackerRepository,
    onRecord: () -> Unit,
    onGoals: () -> Unit,
    onCopilot: () -> Unit,
    onOffers: () -> Unit,
    onShift: () -> Unit = {}
) {
    val repo = workRepository
    val profile by repo.profile.collectAsStateWithLifecycle()
    val days by repo.days.collectAsStateWithLifecycle()
    val running by GiroCertoAccessibilityService.isServiceRunning.collectAsStateWithLifecycle()
    val currentDay = rememberCurrentDay()
    val today = days.firstOrNull { it.date == currentDay }
    val loading by repo.loading.collectAsStateWithLifecycle()
    val loadError by repo.loadError.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(AppSpacing.Screen),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Section),
        horizontalAlignment = Alignment.Start
    ) {
        com.girocerto.ui.components.ScreenTitle(profile?.let { "Olá, ${it.name}" } ?: "Olá!")
        val currentShift by shiftRepository.currentShift.collectAsStateWithLifecycle()
        CopilotSummary(running, onCopilot)

        if (loading) {
            DashboardSkeleton()
        } else if (profile == null) {
            NeobrutalCard(
                modifier = Modifier.fillMaxWidth(),
                backgroundColor = MaterialTheme.colorScheme.surface,
                borderColor = MaterialTheme.colorScheme.outline,
                borderWidth = AppSpacing.BorderThick,
                shape = RoundedCornerShape(AppSpacing.CornerCard)
            ) {
                Column(
                    modifier = Modifier.padding(AppSpacing.Content),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.Gap),
                    horizontalAlignment = Alignment.Start
                ) {
                    AppText(
                        text = "Comece pelo seu veículo",
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Start,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    AppText(
                        text = "São cinco perguntas. Com elas, o Giro Certo calcula quanto você precisa buscar por dia, por hora e por km.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    NeobrutalButton(
                        onClick = onGoals,
                        modifier = Modifier.fillMaxWidth(),
                        backgroundColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        shape = RoundedCornerShape(AppSpacing.CornerButton),
                        text = "Criar meu perfil",
                        leadingIcon = { Icon(androidx.compose.ui.res.painterResource(com.girocerto.app.R.drawable.ic_profile), null, tint = MaterialTheme.colorScheme.onPrimary) }
                    )
                }
            }
        } else {
            NeobrutalCard(
                modifier = Modifier.fillMaxWidth(),
                backgroundColor = MaterialTheme.colorScheme.surface,
                borderColor = MaterialTheme.colorScheme.outline,
                borderWidth = AppSpacing.BorderThick,
                shape = RoundedCornerShape(AppSpacing.CornerCard)
            ) {
                Column(
                    modifier = Modifier.padding(AppSpacing.Content),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.Gap),
                    horizontalAlignment = Alignment.Start
                ) {
                    val goal = today?.grossGoal ?: profile?.dailyGrossGoal ?: 0.0
                    val gap = today?.let { it.revenue - goal }

                    AppText(
                        text = "Hoje, ${currentDay.format(dayFormat)}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    AppText(
                        text = if (today == null) "Nenhum ganho registrado" else Formatters.formatCurrency(kotlin.math.abs(today.net)),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (today != null) {
                        AppText(
                            text = if (today.net < 0) "Faltou para cobrir os custos" else "Sobrou depois dos custos",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        SummaryLine("Você recebeu", Formatters.formatCurrency(today.revenue))
                        SummaryLine("Custos do dia", Formatters.formatCurrency(today.cost))
                    }
                    SummaryLine("Meta para receber hoje", Formatters.formatCurrency(goal))

                    if (gap != null && goal > 0) {
                        LinearProgressIndicator(
                            progress = { (today.revenue / goal).toFloat().coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(AppSpacing.CornerSmall))
                        )
                        AppText(
                            text = if (gap >= 0) "${Formatters.formatCurrency(gap)} acima da meta" else "Faltam ${Formatters.formatCurrency(-gap)}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    NeobrutalButton(
                        onClick = onRecord,
                        modifier = Modifier.fillMaxWidth(),
                        backgroundColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        shape = RoundedCornerShape(AppSpacing.CornerButton),
                        text = if (today == null) "Registrar meu dia" else "Editar meu dia",
                        leadingIcon = {
                            Icon(
                                androidx.compose.ui.res.painterResource(
                                    if (today == null) com.girocerto.app.R.drawable.ic_diary else com.girocerto.app.R.drawable.ic_edit
                                ),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    )
                }
            }
        }

        NeobrutalButton(
            text = currentShift?.takeIf { it.isActive }?.let { "Encerrar turno das ${it.startTime}" } ?: "Iniciar meu turno",
            onClick = onShift,
            modifier = Modifier.fillMaxWidth(),
            backgroundColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            borderColor = MaterialTheme.colorScheme.outline,
            leadingIcon = { Icon(androidx.compose.ui.res.painterResource(com.girocerto.app.R.drawable.ic_trip_clock), null) }
        )
        loadError?.let { AppText(it, color = MaterialTheme.colorScheme.error) }
        profile?.let { WeeklySummary(currentDay, days, it) }

        NeobrutalButton(
            onClick = onOffers,
            modifier = Modifier.fillMaxWidth(),
            backgroundColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            borderColor = MaterialTheme.colorScheme.outline,
            borderWidth = AppSpacing.BorderAction,
            shape = RoundedCornerShape(AppSpacing.CornerButton),
            text = "Ver ofertas avaliadas",
            leadingIcon = { NavigationGlyph(Screen.HISTORY, true) }
        )

        if (days.isNotEmpty()) {
            NeobrutalCard(
                modifier = Modifier.fillMaxWidth(),
                backgroundColor = MaterialTheme.colorScheme.surface,
                borderColor = MaterialTheme.colorScheme.outline,
                borderWidth = AppSpacing.BorderThick,
                shape = RoundedCornerShape(AppSpacing.CornerCard)
            ) {
                Column(
                    modifier = Modifier.padding(AppSpacing.Content),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppText(
                        text = "Últimos dias",
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Start,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    days.take(5).forEachIndexed { index, day ->
                        if (index > 0) HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                        SummaryLine(day.date.format(dayFormat), Formatters.formatCurrency(day.net))
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    AppText(
                        text = "Aqui entram os ganhos que você registrou e as corridas aceitas pelo Giro Certo. Ofertas só avaliadas não entram.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/** One line with the copilot state; tapping it opens the Copiloto tab, where any problem is solved. */
@Composable
private fun CopilotSummary(running: Boolean, onOpen: () -> Unit) {
    val context = LocalContext.current
    val hidden by com.girocerto.overlay.OverlayController.isHidden.collectAsStateWithLifecycle()
    var refresh by remember { mutableStateOf(0) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { refresh++; onPauseOrDispose {} }
    val (icon, text) = remember(refresh, running, hidden) {
        when {
            !com.girocerto.monitoring.CopilotPreferences(context).read().enabled ->
                com.girocerto.app.R.drawable.ic_status_unknown to "Copiloto pausado"
            !GiroCertoAccessibilityService.isAccessibilityEnabled(context) ||
                !com.girocerto.overlay.OverlayController.canDrawOverlays(context) || hidden ->
                com.girocerto.app.R.drawable.ic_status_attention to "Copiloto precisa de um ajuste"
            else -> com.girocerto.app.R.drawable.ic_status_good to "Copiloto pronto"
        }
    }
    Surface(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AppSpacing.CornerCard),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(Modifier.padding(AppSpacing.Content), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(androidx.compose.ui.res.painterResource(icon), null, Modifier.size(28.dp), tint = androidx.compose.ui.graphics.Color.Unspecified)
            AppText(text, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Icon(androidx.compose.ui.res.painterResource(com.girocerto.app.R.drawable.ic_chevron_right), null)
        }
    }
}

@Composable
private fun DashboardSkeleton() {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "dashboard_skeleton")
    val alpha by transition.animateFloat(
        initialValue = .42f,
        targetValue = .78f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(720),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
        ),
        label = "skeleton_alpha",
    )
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AppText("Carregando seu painel…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        repeat(3) { index ->
            Surface(
                modifier = Modifier.fillMaxWidth().height(if (index == 0) 132.dp else 82.dp),
                shape = RoundedCornerShape(AppSpacing.CornerCard),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = alpha),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.fillMaxWidth(if (index == 0) .46f else .62f).height(18.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.outline.copy(alpha = .22f)))
                    Box(Modifier.fillMaxWidth(if (index == 0) .78f else .88f).height(12.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.outline.copy(alpha = .14f)))
                    if (index == 0) Box(Modifier.fillMaxWidth().height(38.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = .12f)))
                }
            }
        }
    }
}

@Composable
fun WorkDiaryScreen(
    workRepository: WorkLedgerRepository,
    openTodayRequest: Int = 0,
    onProfile: () -> Unit
) {
    val repo = workRepository
    val profile by repo.profile.collectAsStateWithLifecycle()
    val days by repo.days.collectAsStateWithLifecycle()
    var selectedDate by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var showCalendar by rememberSaveable { mutableStateOf(false) }
    val viewModel: LedgerViewModel = androidx.lifecycle.viewmodel.compose.viewModel(
        factory = LedgerViewModel.Factory(
            repository = repo,
            draftStore = com.girocerto.data.repository.LedgerDraftStore(
                androidx.compose.ui.platform.LocalContext.current
            )
        )
    )
    val loading by repo.loading.collectAsStateWithLifecycle()
    val loadError by repo.loadError.collectAsStateWithLifecycle()
    val revision by repo.restoreRevision.collectAsStateWithLifecycle()
    val dayDrafts = key(revision) { androidx.compose.runtime.saveable.rememberSaveableStateHolder() }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    var consumedRequest by rememberSaveable { mutableStateOf(0) }
    var visited by rememberSaveable { mutableStateOf(arrayListOf<String>()) }

    LaunchedEffect(openTodayRequest) {
        if (openTodayRequest != consumedRequest) {
            selectedDate = LocalDate.now().toString()
            consumedRequest = openTodayRequest
            listState.scrollToItem(0)
        }
    }
    LaunchedEffect(selectedDate) {
        val recent = (visited - selectedDate) + selectedDate
        recent.dropLast(12).forEach { dayDrafts.removeState(it) }
        visited = ArrayList(recent.takeLast(12))
    }
    val date = remember(selectedDate) { LocalDate.parse(selectedDate) }
    val recordedDates = remember(days) { days.map { it.date }.toSet() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding(),
        state = listState,
        contentPadding = PaddingValues(AppSpacing.Screen),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Section),
        horizontalAlignment = Alignment.Start
    ) {
        item(key = "editor") {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                AppText(
                    text = "Meus ganhos",
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Start,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                AppText(
                    text = "Anote o que cada app pagou, já sem as taxas.",
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Start,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val todayDate = rememberCurrentDay()
                DiaryDateHeader(date = date, onOpenCalendar = { showCalendar = true })
                DiaryWeekSelector(
                    selected = date,
                    today = todayDate,
                    recorded = recordedDates,
                    onSelect = { selectedDate = it.toString() }
                )
                if (showCalendar) {
                    DiaryCalendarDialog(
                        initial = date,
                        today = todayDate,
                        recorded = recordedDates,
                        onSelect = { selectedDate = it.toString(); showCalendar = false },
                        onDismiss = { showCalendar = false }
                    )
                }
                WorkPlatformPicker(repo)
                loadError?.let {
                    AppText(it, color = MaterialTheme.colorScheme.error)
                    TextButton(
                        onClick = repo::retryLoad,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Icon(
                            painter = androidx.compose.ui.res.painterResource(com.girocerto.app.R.drawable.ic_refresh),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        AppText("Tentar recuperar")
                    }
                }
                if (loading || !viewModel.draftsLoaded) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(AppSpacing.CornerSmall))
                    )
                } else if (profile == null) {
                    AppText("Primeiro, informe os custos do seu veículo. Assim dá para calcular o que sobra.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    NeobrutalButton(
                        onClick = onProfile,
                        text = "Criar perfil",
                        modifier = Modifier.fillMaxWidth(),
                        backgroundColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        shape = RoundedCornerShape(AppSpacing.CornerButton),
                        leadingIcon = { NavigationGlyph(Screen.PROFILE, true) }
                    )
                } else {
                    profile?.let { activeProfile ->
                        dayDrafts.SaveableStateProvider(selectedDate) {
                            DayEditor(date, days.firstOrNull { it.date == date }, activeProfile, viewModel, repo)
                        }
                    }
                }
                AppText(
                    text = "Dias anteriores",
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Start,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (days.isEmpty()) AppText("Os dias que você salvar aparecem aqui.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                profile?.let { WeeklySummary(date, days, it) }
            }
        }
        items(days, key = { it.date.toString() }) { day ->
            TextButton(
                onClick = { selectedDate = day.date.toString() },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = AppSpacing.MinTouchTarget)
            ) {
                Icon(
                    painter = androidx.compose.ui.res.painterResource(com.girocerto.app.R.drawable.ic_calendar),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(8.dp))
                AppText(day.date.format(dayFormat), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
                AppText(Formatters.formatCurrency(day.net), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun DayEditor(
    date: LocalDate,
    existing: WorkDay?,
    profile: ElectricProfile,
    viewModel: LedgerViewModel,
    repo: WorkLedgerRepository
) {
    // Totals can change while this form is open: an accepted ride or a finished shift updates the day.
    val stored = remember(existing) { DayFields.stored(existing) }
    var edits by rememberSaveable { mutableStateOf(ArrayList(DayFields.restore(viewModel.draft(date)))) }
    fun field(index: Int) = DayFields.text(edits, stored, index)
    fun number(index: Int) = DayFields.number(edits, stored, index)

    LaunchedEffect(stored) { edits = ArrayList(DayFields.settle(edits, stored)) }
    LaunchedEffect(edits) { viewModel.cacheDraft(date, edits) }

    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    val operation by viewModel.operation.collectAsStateWithLifecycle()
    val busy = operation.busy
    var message by remember { mutableStateOf<String?>(null) }
    var deletePrompt by remember { mutableStateOf(false) }
    val selectedPlatforms by repo.selectedPlatforms.collectAsStateWithLifecycle()
    val allEntries = WorkPlatform.entries.mapIndexed { i, p -> PlatformWork(p, number(2 + i), number(2 + DayFields.platformCount + i), number(2 + 2 * DayFields.platformCount + i)) }
    fun edit(index: Int, value: String) { edits = ArrayList(edits).apply { set(index, value) }; message = null }
    val visiblePlatforms = platformsForDay(selectedPlatforms, allEntries)
    val entries = allEntries.filter { it.platform in visiblePlatforms }
    val draft = WorkDay(
        date, entries, number(0), number(1),
        existing?.fixedCost ?: profile.dailyFixedCost, existing?.variablePerKm ?: profile.variablePerKm,
        existing?.grossGoal ?: profile.dailyGrossGoal, if (existing != null) existing.weeklyRent else profile.weeklyRent
    )

    AppText(
        "Total do dia",
        modifier = Modifier.fillMaxWidth(),
        textAlign = androidx.compose.ui.text.style.TextAlign.Start,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface
    )
    MoneyField("Km rodados no dia", field(0), { edit(0, it) }, maximum = 2000.0)
    MoneyField("Horas trabalhadas no dia", field(1), { edit(1, it) }, maximum = 24.0)
    AppText("Conte também a espera e os km sem passageiro. Dois apps ligados juntos por 3 horas são 3 horas, não 6.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth())

    WorkPlatform.entries.forEachIndexed { i, platform ->
        if (platform !in visiblePlatforms) return@forEachIndexed
        NeobrutalCard(
            modifier = Modifier.fillMaxWidth(),
            backgroundColor = MaterialTheme.colorScheme.surface,
            borderColor = MaterialTheme.colorScheme.outline,
            borderWidth = AppSpacing.BorderThick,
            shape = RoundedCornerShape(AppSpacing.CornerCard)
        ) {
            Column(Modifier.padding(AppSpacing.Content), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (platform !in selectedPlatforms) {
                    AppText("Você desmarcou este app, mas há ganhos dele neste dia.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PlatformIcon(platform)
                    AppText(platform.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                }
                MoneyField("${platform.label} • recebido (R$)", field(2 + i), { edit(2 + i, it) })
                TextButton(
                    onClick = { expanded = if (expanded == platform.name) null else platform.name },
                    modifier = Modifier.heightIn(min = AppSpacing.MinTouchTarget)
                ) {
                    Icon(
                        painter = androidx.compose.ui.res.painterResource(
                            if (expanded == platform.name) com.girocerto.app.R.drawable.ic_expand_less
                            else com.girocerto.app.R.drawable.ic_expand_more
                        ),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    AppText(if (expanded == platform.name) "Ocultar detalhes" else "Km e horas em ${platform.label}", fontWeight = FontWeight.SemiBold)
                }
                if (expanded == platform.name) {
                    MoneyField("Km neste app", field(2 + DayFields.platformCount + i), { edit(2 + DayFields.platformCount + i, it) })
                    MoneyField("Horas neste app", field(2 + 2 * DayFields.platformCount + i), { edit(2 + 2 * DayFields.platformCount + i, it) })
                    AppText("Opcional. Esses detalhes não entram nos km e nas horas do dia.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }

    if (draft.valid()) {
        NeobrutalCard(
            modifier = Modifier.fillMaxWidth(),
            backgroundColor = MaterialTheme.colorScheme.surface,
            borderColor = MaterialTheme.colorScheme.outline,
            borderWidth = AppSpacing.BorderThick,
            shape = RoundedCornerShape(AppSpacing.CornerCard)
        ) {
            Column(Modifier.padding(AppSpacing.Content), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SummaryLine("Recebido", Formatters.formatCurrency(draft.revenue))
                SummaryLine("Aluguel e gastos fixos do dia", Formatters.formatCurrency(draft.fixedCost))
                SummaryLine("Custo dos km", Formatters.formatCurrency(draft.totalKm * draft.variablePerKm))
                HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                SummaryLine(if (draft.net < 0) "Faltou" else "Sobrou", Formatters.formatCurrency(kotlin.math.abs(draft.net)))
                SummaryLine("Recebido por hora", draft.grossPerHour?.let { Formatters.formatPerHour(it) } ?: "Sem horas")
                SummaryLine("Recebido por km", draft.grossPerKm?.let { Formatters.formatPerKm(it) } ?: "Sem km")
            }
        }
    } else {
        AppText("Preencha valores válidos: até 24 horas e 2.000 km no dia. Use zero quando não houver movimento.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    AppText("O aluguel e os gastos fixos da semana são divididos pelos dias que você planejou trabalhar.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    message?.let { AppText(it, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold) }
    if (operation.date == date) operation.message?.let { AppText(it) }

    LaunchedEffect(operation) {
        if (operation.date == date && operation.deleted) {
            edits = ArrayList(DayFields.none())
            viewModel.acknowledgeDelete()
        }
    }

    NeobrutalButton(
        onClick = { viewModel.save(draft) },
        enabled = draft.valid() && !busy,
        modifier = Modifier.fillMaxWidth(),
        backgroundColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        shape = RoundedCornerShape(AppSpacing.CornerButton),
        text = if (busy) "Salvando…" else "Salvar o dia",
        leadingIcon = {
            Icon(
                painter = androidx.compose.ui.res.painterResource(com.girocerto.app.R.drawable.ic_check),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary
            )
        }
    )

    if (existing != null) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            TextButton(
                onClick = { deletePrompt = true },
                enabled = !busy,
                modifier = Modifier.heightIn(min = AppSpacing.MinTouchTarget)
            ) {
                Icon(
                    painter = androidx.compose.ui.res.painterResource(com.girocerto.app.R.drawable.ic_trash),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.width(8.dp))
                AppText("Excluir este dia", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
            }
        }
    }

    if (deletePrompt) {
        AlertDialog(
            onDismissRequest = { deletePrompt = false },
            shape = MaterialTheme.shapes.medium,
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                AppText(
                    "Excluir este dia?",
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Start,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                AppText("Os ganhos registrados em ${date.format(dayFormat)} serão removidos.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.delete(date); deletePrompt = false },
                    enabled = !busy,
                    shape = RoundedCornerShape(AppSpacing.CornerButton)
                ) {
                    Icon(
                        painter = androidx.compose.ui.res.painterResource(com.girocerto.app.R.drawable.ic_trash),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.error
                    )
                    Spacer(Modifier.width(6.dp))
                    AppText("Excluir", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { deletePrompt = false },
                    enabled = !busy,
                    shape = RoundedCornerShape(AppSpacing.CornerButton)
                ) {
                    AppText("Cancelar", color = MaterialTheme.colorScheme.onSurface)
                }
            }
        )
    }
}

@Composable
private fun WorkPlatformPicker(repo: WorkLedgerRepository) {
    val selected by repo.selectedPlatforms.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var choices by remember { mutableStateOf(selected) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    NeobrutalButton(
        onClick = { choices = selected; error = null; open = true },
        modifier = Modifier.fillMaxWidth(),
        backgroundColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        borderColor = MaterialTheme.colorScheme.outline,
        borderWidth = AppSpacing.BorderAction,
        shape = RoundedCornerShape(AppSpacing.CornerButton),
        text = "Escolher meus apps",
        leadingIcon = { NavigationGlyph(Screen.SETTINGS, true) }
    )
    AppText(
        WorkPlatform.entries.filter { it in selected }.joinToString { it.label },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    if (open) {
        AlertDialog(
            onDismissRequest = { if (!saving) open = false },
            shape = MaterialTheme.shapes.medium,
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                AppText(
                    "Em quais apps você trabalha?",
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Start,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    AppText("Escolha pelo menos um. Ele aparece aqui em Ganhos. O que você já registrou continua guardado.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    val selectablePlatforms = WorkPlatform.entries
                    selectablePlatforms.forEach { platform ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = AppSpacing.MinTouchTarget)
                                .toggleable(
                                    value = platform in choices,
                                    enabled = !saving,
                                    role = Role.Checkbox,
                                    onValueChange = { choices = if (it) choices + platform else choices - platform }
                                ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = platform in choices, enabled = !saving, onCheckedChange = null)
                            PlatformIcon(platform)
                            Spacer(Modifier.width(12.dp))
                            AppText(platform.label, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    error?.let { AppText(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = choices.isNotEmpty() && !saving,
                    onClick = {
                        scope.launch {
                            saving = true
                            try { repo.saveSelectedPlatforms(choices); open = false }
                            catch (_: Exception) { error = "Não foi possível salvar. Tente novamente." }
                            finally { saving = false }
                        }
                    },
                    shape = RoundedCornerShape(AppSpacing.CornerButton)
                ) {
                    Icon(
                        painter = androidx.compose.ui.res.painterResource(com.girocerto.app.R.drawable.ic_check),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    AppText(if (saving) "Salvando…" else "Salvar apps", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !saving,
                    onClick = { open = false },
                    shape = RoundedCornerShape(AppSpacing.CornerButton)
                ) {
                    AppText("Cancelar", color = MaterialTheme.colorScheme.onSurface)
                }
            }
        )
    }
}

@Composable
private fun WeeklySummary(date: LocalDate, days: List<WorkDay>, profile: ElectricProfile) {
    val closing = remember(date, days, profile.weeklyRent, profile.weeklyFixedExpenses) {
        com.girocerto.domain.calculator.WeeklyLedger.calculate(
            date, days, profile.weeklyRent, profile.weeklyFixedExpenses
        )
    }
    NeobrutalCard(
        modifier = Modifier.fillMaxWidth(),
        backgroundColor = MaterialTheme.colorScheme.surface,
        borderColor = MaterialTheme.colorScheme.outline,
        borderWidth = AppSpacing.BorderThick,
        shape = RoundedCornerShape(AppSpacing.CornerCard)
    ) {
        Column(
            modifier = Modifier.padding(AppSpacing.Content),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AppText(
                "Semana de ${closing.start.format(dayFormat)}",
                modifier = Modifier.fillMaxWidth(),
                textAlign = androidx.compose.ui.text.style.TextAlign.Start,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            SummaryLine("Você recebeu", Formatters.formatCurrency(closing.revenue))
            SummaryLine("Aluguel ou parcela", Formatters.formatCurrency(closing.contract))
            if (closing.fixedExpenses > 0) {
                SummaryLine("Gastos fixos do veículo", Formatters.formatCurrency(closing.fixedExpenses))
            }
            SummaryLine("Custos dos km", Formatters.formatCurrency(closing.variableCost))
            SummaryLine(if (closing.net < 0) "Faltou na semana" else "Sobrou na semana", Formatters.formatCurrency(kotlin.math.abs(closing.net)))
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
            AppText("De segunda a domingo. O aluguel da semana entra inteiro, mesmo se você trabalhar menos dias. Dias registrados: ${closing.registeredDays}.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (closing.usedCurrentContract) {
                AppText("Ainda sem dias registrados nesta semana. A conta usa seu aluguel atual.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
