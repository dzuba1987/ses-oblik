package ua.deyesolar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.deyesolar.data.Energy
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun TodayScreen(
    state: UiState,
    onRefresh: () -> Unit,
    onUpdate: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Сьогодні, ${dayMonth(LocalDate.now())}", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                val sub = listOfNotNull(
                    state.stationName?.takeIf { it.isNotEmpty() },
                    state.todayUpdated?.let { "оновлено о ${it.format(DateTimeFormatter.ofPattern("HH:mm"))}" },
                ).joinToString(" · ")
                if (sub.isNotEmpty()) Text(sub, color = Palette.Muted, fontSize = 13.sp)
            }
            if (state.todayLoading) {
                CircularProgressIndicator(Modifier.size(28.dp).padding(2.dp), strokeWidth = 2.5.dp)
            } else {
                IconButton(onClick = onRefresh, enabled = state.configured) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Оновити")
                }
            }
        }

        UpdateBanner(state.update, onUpdate)

        if (!state.configured) {
            RoundCard {
                Text("Підключіть Deye Cloud", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Spacer(Modifier.height(6.dp))
                Text("Вкажіть App ID, App Secret, email і пароль від Deye Cloud.", color = Palette.Muted)
                Spacer(Modifier.height(12.dp))
                Button(onClick = onOpenSettings) { Text("До налаштувань") }
            }
            return@Column
        }

        state.todayError?.let { ErrorCard(it) }

        val today = state.today
        if (today == null) {
            if (!state.todayLoading) Text("Даних за сьогодні ще немає.", color = Palette.Muted)
            return@Column
        }
        val t = state.tariffs
        val m = Energy.money(today, state.profiles[today.date], t)

        RoundCard(color = Palette.Dark) {
            Text(
                if (m.balance >= 0) "Сьогодні ви заробили" else "Сьогодні треба доплатити",
                color = Palette.OnDarkMuted, fontSize = 15.sp,
            )
            Text(
                money(m.balance), color = if (m.balance >= 0) Color(0xFF6FD6A0) else Color(0xFFF2A15E),
                fontSize = 42.sp, fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DarkTile("Продано", money(m.earned)) {
                    DarkLine("${number(m.soldKwh, 1)} кВт·год × ${uah(t.sell)}")
                }
                DarkTile("Куплено", money(-m.purchaseCost)) {
                    DarkLine("ніч ${number(m.nightKwh, 1)} × ${uah(t.buyNight)}")
                    DarkLine("день ${number(m.dayKwh, 1)} × ${uah(t.buyDay)}")
                }
            }
            if (m.estimated) {
                Spacer(Modifier.height(10.dp))
                Text(
                    "Погодинних даних немає — купівлю пораховано за денним тарифом.",
                    color = Palette.OnDarkMuted, fontSize = 12.sp,
                )
            }
        }

        RoundCard { FlowDiagram(today, state.live) }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Вироблено", kwh(today.generation), Palette.Orange)
            StatTile("Спожив будинок", kwh(today.consumption), Palette.Dark)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Продано", kwh(today.sold), Palette.Green)
            StatTile("Куплено", kwh(today.purchased), Palette.Orange)
        }
    }
}

@Composable
private fun RowScope.DarkTile(title: String, amount: String, details: @Composable () -> Unit) {
    Column(
        Modifier
            .weight(1f)
            .clip(RoundedCornerShape(16.dp))
            .background(Palette.DarkTile)
            .padding(12.dp),
    ) {
        Text(title, color = Palette.OnDarkMuted, fontSize = 13.sp)
        Text(amount, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        details()
    }
}

@Composable
private fun DarkLine(text: String) = Text(text, color = Palette.OnDarkMuted, fontSize = 12.sp)

@Composable
private fun RowScope.StatTile(title: String, value: String, accent: Color) {
    Column(
        Modifier
            .weight(1f)
            .clip(RoundedCornerShape(20.dp))
            .background(Palette.Card)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(accent))
            Spacer(Modifier.size(6.dp))
            Text(title, color = Palette.Muted, fontSize = 13.sp)
        }
        Spacer(Modifier.height(6.dp))
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun ErrorCard(message: String) {
    RoundCard(color = Color(0xFFFBE7D6)) {
        Text(message, color = Color(0xFF8A4310), fontSize = 14.sp, modifier = Modifier.fillMaxWidth())
    }
}
