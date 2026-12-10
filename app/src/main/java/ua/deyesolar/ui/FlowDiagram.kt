package ua.deyesolar.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Battery5Bar
import androidx.compose.material.icons.filled.ElectricalServices
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.deyesolar.data.DayEnergy
import ua.deyesolar.data.LivePower

private const val ACTIVE_W = 10.0

/** Direction of energy along a link drawn from its first node to its second. */
private enum class Flow { None, Forward, Backward }

/**
 * Sun on top; battery — house — grid below. Dashed links "flow" while power moves right now
 * (from /station/latest); without live power the links stay still.
 */
@Composable
fun FlowDiagram(today: DayEnergy, live: LivePower?) {
    val sun = if ((live?.generationW ?: 0.0) > ACTIVE_W) Flow.Forward else Flow.None
    val battery = when {
        (live?.dischargeW ?: 0.0) > ACTIVE_W -> Flow.Forward // battery → house
        (live?.chargeW ?: 0.0) > ACTIVE_W -> Flow.Backward
        else -> Flow.None
    }
    val grid = when {
        (live?.purchasedW ?: 0.0) > ACTIVE_W -> Flow.Backward // grid → house
        (live?.soldW ?: 0.0) > ACTIVE_W -> Flow.Forward
        else -> Flow.None
    }

    val phase by rememberInfiniteTransition(label = "flow").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )

    BoxWithConstraints(Modifier.fillMaxWidth().height(250.dp)) {
        val w = maxWidth
        val node = 58.dp
        val sunCenter = Pos(w / 2, 40.dp)
        val rowY = 160.dp
        val batteryCenter = Pos(w * 0.16f, rowY)
        val houseCenter = Pos(w / 2, rowY)
        val gridCenter = Pos(w * 0.84f, rowY)

        Canvas(Modifier.fillMaxSize()) {
            val dash = 10.dp.toPx()
            fun link(from: Pos, to: Pos, flow: Flow, color: Color) {
                val a = Offset(from.x.toPx(), from.y.toPx())
                val b = Offset(to.x.toPx(), to.y.toPx())
                val (start, end) = if (flow == Flow.Backward) b to a else a to b
                drawLine(
                    color = if (flow == Flow.None) Palette.Line else color,
                    start = start, end = end,
                    strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(
                        floatArrayOf(dash, dash),
                        if (flow == Flow.None) 0f else -phase * dash * 2,
                    ),
                )
            }
            link(sunCenter, houseCenter, sun, Palette.Orange)
            link(batteryCenter, houseCenter, battery, Palette.Green)
            link(houseCenter, gridCenter, grid, if (grid == Flow.Backward) Palette.Orange else Palette.Green)
        }

        Node(sunCenter, node, Icons.Filled.WbSunny, Palette.Orange, "Сонце",
            live?.generationW?.let(::power) ?: kwh(today.generation), labelAside = true)
        Node(batteryCenter, node, Icons.Filled.Battery5Bar, Palette.Green, "Батарея",
            live?.soc?.let { "${it.toInt()} %" } ?: "—")
        Node(houseCenter, node, Icons.Filled.Home, Palette.Dark, "Будинок",
            live?.consumptionW?.let(::power) ?: kwh(today.consumption))
        Node(gridCenter, node, Icons.Filled.ElectricalServices, Palette.Muted, "Мережа",
            "↑ ${number(today.sold, 1)}\n↓ ${number(today.purchased, 1)} кВт·год")
    }
}

private data class Pos(val x: Dp, val y: Dp)

@Composable
private fun Node(
    center: Pos, size: Dp, icon: ImageVector, tint: Color, title: String, value: String,
    /** Label to the right of the node instead of below, so it does not sit on the sun→house link. */
    labelAside: Boolean = false,
) {
    val labelWidth = 104.dp
    Box(
        Modifier
            .offset(center.x - size / 2, center.y - size / 2)
            .size(size)
            .clip(CircleShape)
            .background(Palette.Background),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = title, tint = tint, modifier = Modifier.size(30.dp))
    }
    Column(
        Modifier
            .offset(
                if (labelAside) center.x + size / 2 + 10.dp else center.x - labelWidth / 2,
                if (labelAside) center.y - 18.dp else center.y + size / 2 + 4.dp,
            )
            .width(labelWidth),
        horizontalAlignment = if (labelAside) Alignment.Start else Alignment.CenterHorizontally,
    ) {
        Text(title, fontSize = 12.sp, color = Palette.Muted)
        Text(
            value, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 15.sp,
            textAlign = if (labelAside) TextAlign.Start else TextAlign.Center,
        )
    }
}
