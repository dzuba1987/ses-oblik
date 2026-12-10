package ua.deyesolar.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.deyesolar.data.Energy
import ua.deyesolar.data.Money
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun MonthScreen(state: UiState, onMonth: (YearMonth) -> Unit, modifier: Modifier = Modifier) {
    val t = state.tariffs
    val moneyByDay: Map<LocalDate, Money> = state.monthDays.associate { it.date to Energy.money(it, state.profiles[it.date], t) }
    val total = moneyByDay.values.fold(Money.ZERO, Money::plus)
    var selected by remember(state.month) { mutableStateOf<LocalDate?>(null) }
    val canGoForward = state.month < YearMonth.now()

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onMonth(state.month.minusMonths(1)) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Попередній місяць")
            }
            Text(
                monthTitle(state.month), modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center, fontSize = 22.sp, fontWeight = FontWeight.Bold,
            )
            IconButton(onClick = { onMonth(state.month.plusMonths(1)) }, enabled = canGoForward) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Наступний місяць")
            }
        }

        if (!state.configured) {
            Text("Спершу підключіть Deye Cloud у Налаштуваннях.", color = Palette.Muted)
            return@Column
        }
        state.monthError?.let { ErrorCard(it) }
        if (state.monthLoading || state.monthProfilesPending > 0) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            if (state.monthProfilesPending > 0) {
                Text("Погодинні дані для ніч/день: ще ${state.monthProfilesPending} дн.", color = Palette.Muted, fontSize = 12.sp)
            }
        }

        RoundCard {
            val pick = selected?.let { date -> moneyByDay[date]?.let { date to it } }
            Text(
                pick?.let { (date, m) -> "${dayMonth(date)}: ${money(m.balance)}" } ?: "Баланс по днях",
                fontWeight = FontWeight.SemiBold,
                color = when {
                    pick == null -> Palette.Dark
                    pick.second.balance >= 0 -> Palette.Green
                    else -> Palette.Orange
                },
            )
            Spacer(Modifier.height(10.dp))
            BalanceChart(state.month, moneyByDay, selected) { selected = if (selected == it) null else it }
        }

        RoundCard {
            Text("Підсумок місяця", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Spacer(Modifier.height(8.dp))
            SummaryRow("Вироблено", kwh(state.monthDays.sumOf { it.generation }))
            SummaryRow("Спожито", kwh(state.monthDays.sumOf { it.consumption }))
            SummaryRow("Продано: ${kwh(total.soldKwh)} × ${uah(t.sell)}", money(total.earned))
            SummaryRow("Куплено вночі: ${kwh(total.nightKwh)} × ${uah(t.buyNight)}", money(-total.nightCost))
            SummaryRow("Куплено вдень: ${kwh(total.dayKwh)} × ${uah(t.buyDay)}", money(-total.dayCost))
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Palette.Line)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Баланс", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(
                    money(total.balance), fontWeight = FontWeight.Bold, fontSize = 20.sp,
                    color = if (total.balance >= 0) Palette.Green else Palette.Orange,
                )
            }
            if (total.estimated && state.monthProfilesPending == 0) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Для частини днів погодинних даних немає — їхню купівлю пораховано за денним тарифом.",
                    color = Palette.Muted, fontSize = 12.sp,
                )
            }
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = Palette.Muted, fontSize = 14.sp)
        Text(value, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
    }
}

/** One bar per day of the month around a zero line: green above for profit, orange below for loss. */
@Composable
private fun BalanceChart(month: YearMonth, byDay: Map<LocalDate, Money>, selected: LocalDate?, onTap: (LocalDate) -> Unit) {
    val days = month.lengthOfMonth()
    val maxUp = byDay.values.maxOfOrNull { it.balance }?.coerceAtLeast(0.0) ?: 0.0
    val maxDown = byDay.values.minOfOrNull { it.balance }?.coerceAtMost(0.0)?.let { -it } ?: 0.0
    val range = (maxUp + maxDown).takeIf { it > 0 } ?: 1.0

    Canvas(
        Modifier
            .fillMaxWidth()
            .height(170.dp)
            .pointerInput(month, days) {
                detectTapGestures { pos ->
                    val day = (pos.x / (size.width.toFloat() / days)).toInt().coerceIn(0, days - 1) + 1
                    onTap(month.atDay(day))
                }
            },
    ) {
        val slot = size.width / days
        val barWidth = slot * 0.66f
        val zeroY = (size.height * (maxUp / range)).toFloat()
        drawLine(Palette.Line, Offset(0f, zeroY), Offset(size.width, zeroY), strokeWidth = 1.dp.toPx())
        for (d in 1..days) {
            val m = byDay[month.atDay(d)] ?: continue
            val h = (kotlin.math.abs(m.balance) / range * size.height).toFloat().coerceAtLeast(2.dp.toPx())
            val up = m.balance >= 0
            val base = if (up) Palette.Green else Palette.Orange
            val isSelected = selected == month.atDay(d)
            drawRoundRect(
                color = if (selected == null || isSelected) base else base.copy(alpha = 0.35f),
                topLeft = Offset((d - 1) * slot + (slot - barWidth) / 2, if (up) zeroY - h else zeroY),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 3),
            )
        }
    }
    // Day numbers centred under their bars.
    BoxWithConstraints(Modifier.fillMaxWidth().height(16.dp)) {
        val labelWidth = 24.dp
        listOf(1, 10, 20, days).forEach { d ->
            Text(
                "$d", fontSize = 11.sp, color = Palette.Muted, textAlign = TextAlign.Center,
                modifier = Modifier
                    .width(labelWidth)
                    .offset(x = maxWidth * ((d - 0.5f) / days) - labelWidth / 2),
            )
        }
    }
}

