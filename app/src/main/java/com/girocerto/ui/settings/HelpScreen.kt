package com.girocerto.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.girocerto.app.R
import com.girocerto.app.theme.AppSpacing
import com.girocerto.ui.components.AppText
import com.girocerto.ui.components.NeobrutalButton
import com.girocerto.ui.components.ScreenTitle
import com.girocerto.ui.components.SectionCard

/** Plain-language answers, reachable at any time from Ajustes. */
@Composable
fun HelpScreen(onCopilot: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(AppSpacing.Screen),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Section)
    ) {
        ScreenTitle("Como usar o Giro Certo")
        SectionCard("O que cada aviso quer dizer", icon = R.drawable.ic_copilot) { VerdictLegend() }
        SectionCard("Os números da oferta", icon = R.drawable.ic_route_distance) {
            Answer("R$ por km", "O valor da corrida dividido por todos os km, contando a ida até o passageiro.")
            Answer("R$ por hora", "Quanto a corrida renderia em uma hora no mesmo ritmo.")
            Answer("Lucro", "O que sobra depois do combustível ou energia e do custo por km que você informou em Metas. Aluguel e gastos fixos são descontados no fim do dia.")
        }
        SectionCard("Registrar o dia", icon = R.drawable.ic_diary) {
            Answer("Corridas aceitas pelo Giro Certo", "Entram sozinhas em Ganhos. Se já registrou uma, não some de novo.")
            Answer("Corridas aceitas direto no app", "Não entram sozinhas. No fim do dia, abra Ganhos e confira o total de cada app.")
            Answer("Meu turno", "Marque o início e o fim. O Giro Certo soma as horas e os km do odômetro ao seu dia.")
        }
        SectionCard("Câmera", icon = R.drawable.ic_camera) {
            Answer("Gravar sem sair do app de corrida", "Toque no botão flutuante e em Gravar. Para encerrar, toque em Parar no mesmo lugar.")
            Answer("Onde ficam os vídeos", "Na galeria do celular, no álbum GiroCerto. Eles não são enviados para a nuvem.")
            Answer("Por que a gravação parou sozinha?", "O Giro Certo encerra e salva o vídeo se faltar espaço ou se o celular esquentar demais.")
        }
        SectionCard("A avaliação não aparece?", icon = R.drawable.ic_help) {
            Answer("1. Veja a situação do copiloto", "Se faltar uma permissão, ele mostra o botão para resolver.")
            Answer("2. Confira se o app está marcado", "Só os apps ligados na lista são acompanhados.")
            Answer("3. Alguns celulares fecham apps para poupar bateria", "Nos ajustes do Android, deixe a bateria do Giro Certo sem restrição.")
            NeobrutalButton(text = "Abrir Copiloto", onClick = onCopilot, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** The four verdicts, with the same symbols shown on the offer card. */
@Composable
fun VerdictLegend() {
    Verdict(R.drawable.ic_status_good, "Compensa", "Paga o que você precisa por km e por hora.")
    Verdict(R.drawable.ic_status_attention, "Atenção", "Está perto da sua meta. Olhe os números e decida.")
    Verdict(R.drawable.ic_status_bad, "Não compensa", "Paga pouco para o seu custo ou sua meta.")
    Verdict(R.drawable.ic_status_unknown, "Sem dados", "O app não mostrou o suficiente para calcular.")
}

@Composable
private fun Verdict(icon: Int, title: String, body: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), null, Modifier.size(36.dp), tint = Color.Unspecified)
        Answer(title, body, Modifier.weight(1f))
    }
}

@Composable
private fun Answer(title: String, body: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        AppText(title, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleSmall)
        AppText(body, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}
