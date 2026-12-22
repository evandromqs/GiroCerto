package com.girocerto.ui.home

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.girocerto.app.R
import com.girocerto.app.theme.AppSpacing
import com.girocerto.domain.model.ShiftRecord
import com.girocerto.domain.model.WorkDay
import com.girocerto.domain.model.addShift
import com.girocerto.domain.repository.ShiftTrackerRepository
import com.girocerto.domain.repository.WorkLedgerRepository
import com.girocerto.ui.components.AppText
import com.girocerto.ui.components.NeobrutalButton
import com.girocerto.ui.components.NeobrutalCard
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun ShiftDialog(
    shiftRepository: ShiftTrackerRepository,
    workRepository: WorkLedgerRepository,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val currentShift by shiftRepository.currentShift.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    val isActive = currentShift?.isActive == true
    var timeInput by remember(currentShift) { mutableStateOf(ShiftRecord.currentTimeString()) }
    var kmInput by remember(currentShift) { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        NeobrutalCard(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .padding(AppSpacing.Screen),
            backgroundColor = MaterialTheme.colorScheme.surface,
            borderColor = MaterialTheme.colorScheme.outline,
            borderWidth = AppSpacing.BorderThick,
            shadowOffset = AppSpacing.ShadowOffset,
            shape = RoundedCornerShape(AppSpacing.CornerCard)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(AppSpacing.Content),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppText(
                        text = if (!isActive) "Registrar Ponto • Início" else "Registrar Ponto • Encerramento",
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (!isActive) {
                    AppText(
                        text = "Inicie seu turno para acompanhar o tempo de trabalho e os quilômetros reais do odômetro.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    currentShift?.let { activeShift ->
                    AppText(
                        text = "Turno em andamento desde as ${activeShift.startTime}" +
                            (activeShift.startKm?.let { " (odômetro inicial: ${String.format(java.util.Locale.forLanguageTag("pt-BR"), "%.0f km", it)})" } ?: "") +
                            ".",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    }
                }

                OutlinedTextField(
                    value = timeInput,
                    onValueChange = { timeInput = it },
                    label = { AppText(if (!isActive) "Horário de início" else "Horário de término") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface
                    )
                )

                OutlinedTextField(
                    value = kmInput,
                    onValueChange = { kmInput = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' } },
                    label = { AppText(if (!isActive) "Km inicial do veículo (opcional)" else "Km final do odômetro") },
                    placeholder = { AppText("Ex: 45200") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface
                    )
                )

                errorMessage?.let { error ->
                    AppText(
                        text = error,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelMedium
                    )
                }

                Spacer(Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(painterResource(R.drawable.ic_close), contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        AppText("Cancelar")
                    }

                    NeobrutalButton(
                        text = if (!isActive) "Iniciar Turno" else "Encerrar Turno",
                        modifier = Modifier.weight(1.5f),
                        backgroundColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        leadingIcon = {
                            Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        enabled = !saving,
                        onClick = {
                            val time = ShiftRecord.normalizeTime(timeInput)
                            val kmValue = kmInput.replace(',', '.').toDoubleOrNull()
                            val today = workRepository.days.value.firstOrNull { it.date == LocalDate.now() }
                            val active = currentShift?.takeIf { it.isActive }
                            if (time == null) {
                                errorMessage = "Informe o horário no formato 08:30"
                            } else if (kmInput.isNotBlank() && kmValue == null) {
                                errorMessage = "Informe o km apenas com números"
                            } else if (active == null) {
                                shiftRepository.startShift(time, kmValue, today?.totalKm ?: 0.0)
                                Toast.makeText(context, "Turno iniciado às $time!", Toast.LENGTH_SHORT).show()
                                onDismiss()
                            } else if (active.startKm != null && kmValue != null && kmValue < active.startKm) {
                                errorMessage = "O km final não pode ser menor que o inicial (${active.startKm.toInt()} km)"
                            } else if (active.startKm != null && kmValue != null && kmValue - active.startKm > 2000) {
                                errorMessage = "O turno passaria de 2000 km. Confira o km final."
                            } else {
                                val finished = active.copy(endTime = time, endKm = kmValue, isActive = false)
                                val duration = finished.durationHours
                                val distance = finished.totalOdometerKm
                                saving = true
                                scope.launch {
                                    try {
                                        val profile = workRepository.profile.value
                                        val day = today ?: WorkDay(
                                            date = LocalDate.now(),
                                            entries = emptyList(),
                                            totalKm = 0.0,
                                            activeHours = 0.0,
                                            fixedCost = profile?.dailyFixedCost ?: 0.0,
                                            variablePerKm = profile?.variablePerKm ?: 0.0,
                                            grossGoal = profile?.dailyGrossGoal ?: 0.0,
                                            weeklyRent = profile?.weeklyRent
                                        )
                                        // A shift that crossed midnight has no earlier km on today's record.
                                        val before = if (finished.date == day.date) finished.dayKmAtStart else 0.0
                                        // Save before closing the shift so a failure can be retried.
                                        workRepository.saveDay(day.addShift(duration, distance, before))
                                        shiftRepository.endShift(time, kmValue)
                                        val pt = java.util.Locale.forLanguageTag("pt-BR")
                                        val message = "Turno encerrado! " +
                                            (duration?.let { String.format(pt, "%.1fh", it) } ?: "") +
                                            (distance?.let { " • " + String.format(pt, "%.1f km", it) } ?: "")
                                        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                                        onDismiss()
                                    } catch (error: kotlinx.coroutines.CancellationException) {
                                        throw error
                                    } catch (error: Exception) {
                                        errorMessage = "Não foi possível salvar o turno. Tente novamente."
                                        saving = false
                                    }
                                }
                            }
                        }
                    )
                }
            }
        }
    }
}
