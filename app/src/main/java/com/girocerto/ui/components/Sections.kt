package com.girocerto.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.girocerto.app.theme.AppSpacing
import com.girocerto.domain.model.WorkPlatform

/** Every screen opens the same way: its name and, when useful, one sentence saying what it is for. */
@Composable
fun ScreenTitle(title: String, description: String? = null, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        AppText(title, Modifier.semantics { heading() }, MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.headlineMedium)
        description?.let {
            AppText(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** A titled group of related controls. [description] explains the group in plain words. */
@Composable
fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    icon: Int? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    NeobrutalCard(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(AppSpacing.Content), verticalArrangement = Arrangement.spacedBy(AppSpacing.Gap)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                icon?.let { Icon(painterResource(it), null, Modifier.size(24.dp), MaterialTheme.colorScheme.primary) }
                AppText(title, Modifier.semantics { heading() }, MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium)
            }
            description?.let { AppText(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
            content()
        }
    }
}

/** On/off setting. The whole row is the touch target, not only the switch. */
@Composable
fun SettingSwitch(
    label: String,
    checked: Boolean,
    modifier: Modifier = Modifier,
    description: String? = null,
    platform: WorkPlatform? = null,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .heightIn(min = 56.dp)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        platform?.let { PlatformIcon(it) }
        Column(Modifier.weight(1f)) {
            AppText(label, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyLarge)
            description?.let { AppText(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                uncheckedBorderColor = MaterialTheme.colorScheme.onSurfaceVariant
            )
        )
    }
}
