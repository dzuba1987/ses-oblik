package ua.deyesolar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Shown on «Сьогодні» only while there is a newer release to act on. */
@Composable
fun UpdateBanner(update: UpdateState, onUpdate: () -> Unit) {
    val release = when (update) {
        is UpdateState.Available -> update.release
        is UpdateState.Downloading -> update.release
        is UpdateState.NeedsPermission -> update.release
        is UpdateState.Failed -> update.release
        else -> null
    } ?: return
    RoundCard(color = Color(0xFFDDEFE5)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Доступна версія ${release.version}", Modifier.weight(1f),
                fontWeight = FontWeight.SemiBold, color = Palette.Dark,
            )
            if (update !is UpdateState.Downloading) {
                Button(onClick = onUpdate, colors = ButtonDefaults.buttonColors(containerColor = Palette.Green)) {
                    Text(if (update is UpdateState.Failed) "Ще раз" else "Оновити")
                }
            }
        }
        UpdateDetails(update)
    }
}

/** «Оновлення» section of Settings: current version, status and the manual check. */
@Composable
fun UpdateCard(state: UiState, onCheck: () -> Unit, onUpdate: () -> Unit) {
    val update = state.update
    RoundCard {
        Text("Оновлення", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
        Text("Встановлена версія ${state.appVersion}", color = Palette.Muted, fontSize = 13.sp)
        UpdateDetails(update)
        when (update) {
            is UpdateState.UpToDate -> Text("Це остання версія.", color = Palette.Green, fontSize = 13.sp)
            is UpdateState.Checking -> Text("Перевіряю…", color = Palette.Muted, fontSize = 13.sp)
            else -> Unit
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val release = (update as? UpdateState.Available)?.release
                ?: (update as? UpdateState.NeedsPermission)?.release
                ?: (update as? UpdateState.Failed)?.release
            if (release != null) {
                Button(onClick = onUpdate) { Text("Оновити до ${release.version}") }
            }
            OutlinedButton(
                onClick = onCheck,
                enabled = update !is UpdateState.Checking && update !is UpdateState.Downloading,
            ) { Text("Перевірити оновлення") }
        }
    }
}

@Composable
private fun UpdateDetails(update: UpdateState) {
    when (update) {
        is UpdateState.Downloading -> {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(progress = { update.progress }, modifier = Modifier.fillMaxWidth())
            Text("Завантажую…", color = Palette.Muted, fontSize = 12.sp)
        }
        is UpdateState.NeedsPermission -> {
            Spacer(Modifier.height(6.dp))
            Text(
                "Дозвольте «СЕС Облік» встановлювати додатки (перемикач у налаштуваннях, що відкрилися) і поверніться — встановлення продовжиться.",
                color = Palette.Muted, fontSize = 12.sp,
            )
        }
        is UpdateState.Failed -> {
            Spacer(Modifier.height(6.dp))
            Text(update.message, color = Color(0xFFB4541A), fontSize = 12.sp)
        }
        else -> Unit
    }
}
