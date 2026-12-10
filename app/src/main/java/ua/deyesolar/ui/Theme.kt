package ua.deyesolar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

object Palette {
    val Background = Color(0xFFF3F4EF)
    val Dark = Color(0xFF17201B)
    val Green = Color(0xFF1F8A5B)
    val Orange = Color(0xFFE07A1F)
    val Card = Color.White
    val Muted = Color(0xFF6B726D)
    val Line = Color(0xFFD9DCD3)
    val OnDarkMuted = Color(0xFFA9B3AD)
    val DarkTile = Color(0xFF243029)
}

@Composable
fun DeyeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Palette.Green,
            onPrimary = Color.White,
            secondary = Palette.Orange,
            background = Palette.Background,
            surface = Palette.Background,
            onBackground = Palette.Dark,
            onSurface = Palette.Dark,
            surfaceContainer = Color.White,
            secondaryContainer = Color(0xFFDDEFE5),
        ),
        content = content,
    )
}

@Composable
fun RoundCard(
    modifier: Modifier = Modifier,
    color: Color = Palette.Card,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(color)
            .padding(18.dp),
        content = content,
    )
}

// ---- Ukrainian formatting ----

private val UK = Locale("uk", "UA")

/** «+48,63 ₴», «−12,40 ₴», «0,00 ₴». */
fun money(value: Double): String {
    val text = String.format(UK, "%.2f", abs(value))
    val sign = when {
        text.all { it == '0' || it == ',' } -> ""
        value > 0 -> "+"
        else -> "−"
    }
    return "$sign$text ₴"
}

/** Unsigned amount, for prices and costs shown as-is. */
fun uah(value: Double): String = String.format(UK, "%.2f", value) + " ₴"

fun kwh(value: Double): String = String.format(UK, "%.1f", value) + " кВт·год"

fun number(value: Double, digits: Int = 2): String = String.format(UK, "%.${digits}f", value)

fun power(watts: Double): String =
    if (abs(watts) >= 1000) String.format(UK, "%.1f кВт", watts / 1000) else String.format(UK, "%.0f Вт", watts)

fun dayMonth(date: LocalDate): String = date.format(DateTimeFormatter.ofPattern("d MMMM", UK))

fun monthTitle(month: YearMonth): String =
    month.month.getDisplayName(TextStyle.FULL_STANDALONE, UK).replaceFirstChar { it.titlecase(UK) } + " ${month.year}"

fun hour(h: Int): String = "%02d:00".format(h)
