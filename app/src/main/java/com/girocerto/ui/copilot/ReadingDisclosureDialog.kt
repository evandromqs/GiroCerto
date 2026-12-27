package com.girocerto.ui.copilot

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.girocerto.ui.components.AppText
import com.girocerto.ui.components.NeobrutalButton

/** Must be shown every time before sending the driver to Android's accessibility settings. */
@Composable
fun ReadingDisclosureDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { AppText("Como o Giro Certo lê as ofertas", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Topic("O que ele lê", "Usando o serviço de acessibilidade do Android, lê valor, distância, tempo, endereços e nota do passageiro nos apps de corrida que você escolher. Quando o texto não está disponível, lê a imagem da tela no próprio celular (OCR). Você pode desligar isso em Mais opções.")
                Topic("Onde fica guardado", "A leitura acontece no celular. Ofertas salvas e corridas aceitas pelo Giro Certo vão para o seu histórico, que entra no backup em nuvem.")
                Topic("Quando ele toca na tela", "Só quando você usa Aceitar, confirma um comando de voz ou liga a recusa automática, que vem desligada.")
                Topic("Como ativar", "Na próxima tela, procure Giro Certo em Apps instalados ou Serviços baixados e ligue a chave.")
                AppText("Ganhos e metas funcionam sem essa permissão. Você pode desligar quando quiser nos ajustes do Android.",
                    style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = {
            NeobrutalButton(text = "Entendi, abrir ajustes", onClick = {
                onDismiss()
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            })
        },
        dismissButton = { TextButton(onClick = onDismiss) { AppText("Agora não") } }
    )
}

@Composable
private fun Topic(title: String, body: String) {
    Column {
        AppText(title, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleSmall)
        AppText(body, style = MaterialTheme.typography.bodyMedium)
    }
}
