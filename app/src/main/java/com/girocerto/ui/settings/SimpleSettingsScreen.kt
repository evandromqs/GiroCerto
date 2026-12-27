package com.girocerto.ui.settings

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.girocerto.app.theme.AppSpacing
import com.girocerto.app.theme.ThemeMode
import com.girocerto.app.theme.FontScale
import com.girocerto.app.theme.FloatingIconSize
import com.girocerto.navigation.Screen
import com.girocerto.ui.components.AppText
import com.girocerto.ui.components.NavigationGlyph
import com.girocerto.ui.components.NeobrutalCard

@Composable
fun SimpleSettingsScreen(onHistory: () -> Unit, onHelp: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(AppSpacing.Screen),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Section),
        horizontalAlignment = Alignment.Start
    ) {
        com.girocerto.ui.components.ScreenTitle("Ajustes")
        SettingsLink(Screen.HELP, "Como usar o Giro Certo", "O que cada aviso e cada número quer dizer", onHelp)
        SettingsLink(Screen.HISTORY, "Ofertas avaliadas", "As ofertas que você salvou ou aceitou", onHistory)
        AppearancePicker()
        DataExportSection()
        AccountSection()
        com.girocerto.update.AppUpdateSettings()
        VersionHistorySection()
    }
}

@Composable
private fun AccountSection() {
    val auth = com.girocerto.app.GiroCertoApp.instance.auth
    val state by auth.state.collectAsStateWithLifecycle()
    val user = state.user ?: return
    var confirming by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    com.girocerto.ui.components.SectionCard("Sua conta", icon = com.girocerto.app.R.drawable.ic_profile) {
        Column {
            AppText(user.name, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            AppText(user.email, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        com.girocerto.ui.components.NeobrutalButton(
            text = "Sair da conta",
            onClick = { confirming = true },
            modifier = Modifier.fillMaxWidth(),
            backgroundColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurface,
            leadingIcon = { Icon(androidx.compose.ui.res.painterResource(com.girocerto.app.R.drawable.ic_logout), null) }
        )
    }
    if (confirming) AlertDialog(
        onDismissRequest = { confirming = false },
        containerColor = MaterialTheme.colorScheme.surface,
        title = { AppText("Sair da conta?", style = MaterialTheme.typography.titleLarge) },
        text = { AppText("Seus ganhos continuam guardados neste celular. Quem entrar com outra conta neste aparelho também poderá ver esses dados.") },
        confirmButton = { TextButton(onClick = { confirming = false; auth.signOut() }) { AppText("Sair", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirming = false }) { AppText("Cancelar") } }
    )
}

@Composable
private fun SettingsLink(icon: Screen, title: String, subtitle: String, action: () -> Unit) {
    NeobrutalCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = action),
        backgroundColor = MaterialTheme.colorScheme.surface,
        borderColor = MaterialTheme.colorScheme.outline,
        borderWidth = AppSpacing.BorderThick,
        shape = RoundedCornerShape(AppSpacing.CornerCard)
    ) {
        Row(
            modifier = Modifier.padding(AppSpacing.Content),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.Content),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NavigationGlyph(icon, true)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.Start) {
                AppText(
                    title,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Start,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                AppText(subtitle, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Start, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppearancePicker() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val mode by com.girocerto.app.theme.AppearancePreferences.mode.collectAsStateWithLifecycle()
    val fontScale by com.girocerto.app.theme.AppearancePreferences.fontScale.collectAsStateWithLifecycle()
    val bubbleSize by com.girocerto.app.theme.AppearancePreferences.bubbleSize.collectAsStateWithLifecycle()
    val bubbleOpacity by com.girocerto.app.theme.AppearancePreferences.bubbleOpacity.collectAsStateWithLifecycle()
    NeobrutalCard(
        modifier = Modifier.fillMaxWidth(),
        backgroundColor = MaterialTheme.colorScheme.surface,
        borderColor = MaterialTheme.colorScheme.outline,
        borderWidth = AppSpacing.BorderThick,
        shape = RoundedCornerShape(AppSpacing.CornerCard)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(AppSpacing.Content),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.Start
        ) {
            AppText(
                "Aparência",
                modifier = Modifier.fillMaxWidth(),
                textAlign = androidx.compose.ui.text.style.TextAlign.Start,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ThemeChoice(
                    label = "Claro",
                    icon = com.girocerto.app.R.drawable.ic_sun,
                    selected = mode == ThemeMode.LIGHT,
                    modifier = Modifier.weight(1f),
                    onClick = { com.girocerto.app.theme.AppearancePreferences.set(context, ThemeMode.LIGHT) }
                )
                ThemeChoice(
                    label = "Escuro",
                    icon = com.girocerto.app.R.drawable.ic_moon,
                    selected = mode == ThemeMode.DARK,
                    modifier = Modifier.weight(1f),
                    onClick = { com.girocerto.app.theme.AppearancePreferences.set(context, ThemeMode.DARK) }
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            AppText("Tamanho das letras", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FontScale.entries.forEach { option ->
                    FilterChip(
                        selected = fontScale == option,
                        onClick = { com.girocerto.app.theme.AppearancePreferences.setFontScale(context, option) },
                        label = { AppText(option.label, maxLines = 1) },
                        modifier = Modifier.heightIn(min = AppSpacing.MinTouchTarget),
                    )
                }
            }
            AppText("Tamanho do botão flutuante", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FloatingIconSize.entries.forEach { option ->
                    FilterChip(
                        selected = bubbleSize == option,
                        onClick = { com.girocerto.app.theme.AppearancePreferences.setBubbleSize(context, option) },
                        label = { AppText(option.label, maxLines = 1) },
                        modifier = Modifier.heightIn(min = AppSpacing.MinTouchTarget),
                    )
                }
            }
            AppText("Transparência do botão flutuante: ${100 - (bubbleOpacity * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = bubbleOpacity,
                onValueChange = { com.girocerto.app.theme.AppearancePreferences.setBubbleOpacity(context, it) },
                valueRange = .45f..1f,
                steps = 10,
            )
        }
    }
}

@Composable
private fun ThemeChoice(
    label: String,
    icon: Int,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val container by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
        else MaterialTheme.colorScheme.surface,
        animationSpec = tween(180),
        label = "theme_choice_container"
    )
    val content by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(180),
        label = "theme_choice_content"
    )
    val border by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        animationSpec = tween(180),
        label = "theme_choice_border"
    )
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 76.dp),
        shape = RoundedCornerShape(AppSpacing.CornerSmall),
        color = container,
        contentColor = content,
        border = BorderStroke(AppSpacing.BorderAction, border),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                painter = androidx.compose.ui.res.painterResource(icon),
                contentDescription = null,
                modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.height(6.dp))
            AppText(
                label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}
