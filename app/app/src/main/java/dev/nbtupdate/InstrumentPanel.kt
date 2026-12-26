package dev.nbtupdate

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

enum class Wire { Off, Reaching, Linked, Sending, Broken }

private val Wire.spoken get() = when (this) {
    Wire.Off -> tr("Телефон не подключён к машине", "The phone is not connected to the car")
    Wire.Reaching -> tr("Телефон подключён к машине, голова пока не отвечает",
        "The phone is connected to the car, the head unit does not answer yet")
    Wire.Linked -> tr("Телефон на связи с головой", "The phone is talking to the head unit")
    Wire.Sending -> tr("Файлы передаются на голову", "Files are being sent to the head unit")
    Wire.Broken -> tr("Связь с головой прервана", "The link to the head unit is broken")
}

private val steps get() = listOf(tr("Связь", "Link"), tr("Установка", "Install"), tr("Запуск", "Start"))

/** The phone, the cable and the head unit, and how far the update is. [step]: 0..2, 3 when all is done; [stopped]: it went wrong there. */
@Composable
fun InstrumentPanel(
    wire: Wire, step: Int, stopped: Boolean, phone: String, head: String, modifier: Modifier = Modifier,
) {
    val spoken = wire.spoken + if (step < steps.size) tr(". Шаг ${step + 1} из ${steps.size}: ${steps[step]}",
        ". Step ${step + 1} of ${steps.size}: ${steps[step]}") else ""
    Column(
        modifier.fillMaxWidth()
            .background(Panel.back, MaterialTheme.shapes.extraLarge)
            .padding(horizontal = 18.dp, vertical = 20.dp)
            .clearAndSetSemantics { contentDescription = spoken },
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Node(R.drawable.ic_phone, tr("Телефон", "Phone"), phone, when (wire) {
                Wire.Off -> Panel.muted
                Wire.Linked -> Panel.green
                else -> Panel.amber
            })
            Cable(wire, Modifier.weight(1f).height(56.dp).padding(horizontal = 4.dp))
            Node(R.drawable.ic_head, tr("Голова", "Head unit"), head, when (wire) {
                Wire.Linked -> Panel.green
                Wire.Sending -> Panel.amber
                Wire.Broken -> Panel.red
                else -> Panel.muted
            })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            steps.forEachIndexed { index, name -> Step(name, index, step, stopped, Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun Node(@DrawableRes icon: Int, name: String, detail: String, light: Color) {
    val color by animateColorAsState(light, tween(300), label = "node")
    // An address has to fit with a large font too
    val width = 96.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.4f)
    Column(Modifier.width(width), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(56.dp).background(Panel.tile, RoundedCornerShape(17.dp)),
            contentAlignment = Alignment.Center,
        ) { Icon(painterResource(icon), null, Modifier.size(28.dp), tint = color) }
        Text(name, Modifier.padding(top = 8.dp), color = Panel.ink, style = MaterialTheme.typography.labelMedium)
        Text(
            detail, color = Panel.muted, style = MaterialTheme.typography.labelSmall, maxLines = 1,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Cable(wire: Wire, modifier: Modifier) {
    val run by rememberInfiniteTransition(label = "cable").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1_400, easing = LinearEasing)), label = "run",
    )
    Canvas(modifier) {
        when (wire) {
            Wire.Off -> strand(0f, 1f, Panel.idle, dashed = true)
            Wire.Reaching -> {
                strand(0f, 1f, Panel.idle, dashed = true)
                strand(0f, 0.4f, Panel.amber)
                light(run, Panel.amber.copy(alpha = 1f - run))
            }
            Wire.Linked -> strand(0f, 1f, Panel.green)
            Wire.Sending -> {
                strand(0f, 1f, Panel.amber.copy(alpha = 0.35f))
                repeat(3) { light((run + it / 3f) % 1f, Panel.amber) }
            }
            Wire.Broken -> {
                strand(0f, 0.36f, Panel.amber)
                strand(0.64f, 1f, Panel.idle, dashed = true)
                val arm = 5.dp.toPx()
                for (side in listOf(-1f, 1f)) {
                    drawLine(Panel.red, Offset(center.x - arm, center.y - arm * side),
                        Offset(center.x + arm, center.y + arm * side), 3.dp.toPx(), StrokeCap.Round)
                }
            }
        }
    }
}

private fun DrawScope.strand(from: Float, to: Float, color: Color, dashed: Boolean = false) = drawLine(
    color, Offset(size.width * from, center.y), Offset(size.width * to, center.y), 3.dp.toPx(), StrokeCap.Round,
    if (dashed) PathEffect.dashPathEffect(floatArrayOf(1f, 9.dp.toPx())) else null,
)

private fun DrawScope.light(at: Float, color: Color) =
    drawCircle(color, 5.dp.toPx(), Offset(size.width * at, center.y))

@Composable
private fun Step(name: String, index: Int, step: Int, stopped: Boolean, modifier: Modifier) {
    val color by animateColorAsState(
        when {
            index < step -> Panel.green
            index > step -> Panel.idle
            stopped -> Panel.red
            else -> Panel.amber
        },
        tween(300), label = "step",
    )
    Column(modifier, verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(Modifier.fillMaxWidth().height(4.dp).background(color, CircleShape))
        Text(name, color = if (index <= step) Panel.ink else Panel.muted, style = MaterialTheme.typography.labelMedium)
    }
}
