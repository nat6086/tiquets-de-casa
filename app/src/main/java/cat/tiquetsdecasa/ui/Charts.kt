package cat.tiquetsdecasa.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cat.tiquetsdecasa.core.*
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

/** Punts (x, y) amb y en cèntims. */
data class Series(val name: String, val color: Color, val points: List<Pair<Float, Float>>, val dashed: Boolean = false, val dots: Boolean = false, val width: Float = 2.5f)

private fun ticks(max: Float, min: Float = 0f): List<Float> {
    val span = (max - min).coerceAtLeast(1f)
    val raw = span / 3; val mag = 10f.pow(floor(log10(raw))); val step = listOf(1f, 2f, 2.5f, 5f, 10f).first { it * mag >= raw } * mag
    val from = floor(min / step).toInt(); val to = ceil(max / step).toInt()
    return (from..to).map { it * step }
}

/** Línies amb selecció tàctil: es pot tocar o arrossegar per consultar un valor de l'eix X. */
@Composable fun LineChart(series: List<Series>, xRange: ClosedFloatingPointRange<Float>, xLabel: (Float) -> String, description: String, modifier: Modifier = Modifier, selected: Float? = null, yLabel: (Float) -> String = { Money.short(it.toLong()) }, zeroBased: Boolean = true, xTicks: List<Float>, onSelect: (Float) -> Unit) {
    val tm = rememberTextMeasurer(); val style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val grid = MaterialTheme.colorScheme.outlineVariant; val mark = MaterialTheme.colorScheme.onSurface; val surface = MaterialTheme.colorScheme.surfaceContainerLow
    val ys = series.flatMap { s -> s.points.map { it.second } }
    val yt = ticks((ys.maxOrNull() ?: 100f).coerceAtLeast(1f), if (zeroBased) minOf(0f, ys.minOrNull() ?: 0f) else (ys.minOrNull() ?: 0f) * .95f)
    val left = with(androidx.compose.ui.platform.LocalDensity.current) { (yt.maxOf { tm.measure(yLabel(it), style).size.width } + 8.dp.toPx()) }
    val select by rememberUpdatedState(onSelect)
    val span = (xRange.endInclusive - xRange.start).coerceAtLeast(1f)
    Canvas(modifier.fillMaxWidth().height(210.dp).semantics { contentDescription = description }
        .pointerInput(xRange, left) { detectTapGestures { p -> select(xRange.start + ((p.x - left) / (size.width - left)).coerceIn(0f, 1f) * span) } }
        .pointerInput(xRange, left) { detectHorizontalDragGestures { c, _ -> select(xRange.start + ((c.position.x - left) / (size.width - left)).coerceIn(0f, 1f) * span) } }) {
        val lh = tm.measure("0", style).size.height
        val top = lh / 2f; val bottom = size.height - lh - 8.dp.toPx(); val right = size.width - 6.dp.toPx()
        val lo = yt.first(); val hi = yt.last().let { if (it == lo) lo + 1 else it }
        fun x(v: Float) = left + (v - xRange.start) / span * (right - left)
        fun y(v: Float) = bottom - (v - lo) / (hi - lo) * (bottom - top)
        yt.forEach { t -> drawLine(grid, Offset(left, y(t)), Offset(right, y(t)), 1f); val m = tm.measure(yLabel(t), style); drawText(m, topLeft = Offset(left - m.size.width - 8.dp.toPx(), y(t) - m.size.height / 2f)) }
        xTicks.forEach { t -> val m = tm.measure(xLabel(t), style); drawText(m, topLeft = Offset((x(t) - m.size.width / 2f).coerceIn(0f, size.width - m.size.width), bottom + 6.dp.toPx())) }
        selected?.let { drawLine(mark.copy(alpha = .35f), Offset(x(it), top), Offset(x(it), bottom), 1.5f) }
        series.forEach { s ->
            if (s.points.size > 1) {
                val p = Path(); s.points.forEachIndexed { i, (a, b) -> if (i == 0) p.moveTo(x(a), y(b)) else p.lineTo(x(a), y(b)) }
                drawPath(p, s.color, style = Stroke(s.width.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = if (s.dashed) PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx())) else null))
            }
            if (s.dots || s.points.size == 1) s.points.forEach { (a, b) -> drawCircle(surface, 6.dp.toPx(), Offset(x(a), y(b))); drawCircle(s.color, 4.dp.toPx(), Offset(x(a), y(b))) }
            selected?.let { sel -> s.points.minByOrNull { abs(it.first - sel) }?.takeIf { abs(it.first - sel) < .5f }?.let { (a, b) -> drawCircle(surface, 7.dp.toPx(), Offset(x(a), y(b))); drawCircle(s.color, 5.dp.toPx(), Offset(x(a), y(b))) } }
        }
    }
}

@Composable fun Legend(items: List<Pair<String, Color>>) { FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { items.forEach { (t, c) -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { Dot(c); Hint(t) } } } }

/** Gràfica 1, compartida per Inici i Estadístiques. */
@Composable fun PaceChart(ui: Ui, p: Stats.Pace, showForecast: Boolean, drill: Drill) {
    val sig = LocalSignal.current; val c = MaterialTheme.colorScheme
    var day by remember(p.period) { mutableStateOf(p.elapsed.coerceAtLeast(1)) }
    val over = p.budget > 0 && p.spent > p.idealToDate
    val main = if (over) sig.bad else c.primary
    fun pts(l: List<Long>, offset: Int = 1) = l.mapIndexed { i, v -> (i + offset).toFloat() to v.toFloat() }
    val series = buildList {
        add(Series("Mes anterior", c.outline, pts(p.previous.take(p.period.days)), width = 1.8f))
        if (p.budget > 0) add(Series("Ritme ideal", sig.good, pts(p.ideal), dashed = true, width = 1.8f))
        if (showForecast && p.elapsed in 1 until p.period.days) add(Series("Previsió", sig.warn, pts(p.forecastLine, p.elapsed), dashed = true))
        add(Series("Despesa real", main, pts(p.actual), width = 3.5f))
    }
    val d = p.period.start.plusDays(day - 1L)
    LineChart(series, 1f..p.period.days.toFloat(), { p.period.start.plusDays(it.toLong() - 1).dayOfMonth.toString() }, "Ritme de despesa. Gastat ${Money.format(p.spent)}, ritme ideal ${Money.format(p.idealToDate)}, previsió ${Money.format(p.forecast)}.",
        selected = day.toFloat(), xTicks = (1..p.period.days step 7).map { it.toFloat() }) { day = it.roundToInt().coerceIn(1, p.period.days) }
    Legend(series.reversed().map { it.name to it.color })
    Row(Modifier.fillMaxWidth().background(c.surfaceContainerHigh, RoundedCornerShape(12.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(Dates.format(d), style = MaterialTheme.typography.labelLarge)
            Hint(listOfNotNull(p.actual.getOrNull(day - 1)?.let { "Real ${Money.format(it)}" }, if (p.budget > 0) "Ideal ${Money.format(p.ideal[day - 1])}" else null, p.previous.getOrNull(day - 1)?.let { "Mes anterior ${Money.format(it)}" },
                if (showForecast && day > p.elapsed) p.forecastLine.getOrNull(day - p.elapsed)?.let { "Previst ${Money.format(it)}" } else null).joinToString(" · "))
        }
        TextButton({ drill.show("Fins al ${Dates.format(d)}", ui.s.entries.filter { it.date in p.period && it.date <= d.toEpochDay() }) }) { Text("Veure") }
    }
}

/** Barres horitzontals amb el zero al centre. */
@Composable fun DivergingBars(rows: List<Triple<String, Long, String>>, onClick: (Int) -> Unit) {
    val max = rows.maxOfOrNull { abs(it.second) }?.coerceAtLeast(1) ?: return
    val sig = LocalSignal.current; val axis = MaterialTheme.colorScheme.outlineVariant
    rows.forEachIndexed { i, (name, v, detail) ->
        Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { onClick(i) }.padding(vertical = 4.dp)) {
            Row { Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium); Text(detail, style = MaterialTheme.typography.bodyMedium, color = if (v > 0) sig.bad else sig.good, textAlign = TextAlign.End) }
            Canvas(Modifier.fillMaxWidth().height(14.dp).padding(top = 4.dp)) {
                val mid = size.width / 2; val w = (abs(v).toFloat() / max * mid).coerceAtLeast(2f)
                drawRoundRect(if (v > 0) sig.bad else sig.good, Offset(if (v > 0) mid else mid - w, 0f), Size(w, size.height), CornerRadius(4.dp.toPx())); drawLine(axis, Offset(mid, -4f), Offset(mid, size.height + 4f), 2f)
            }
        }
    }
}

@Composable fun DonutChart(slices: List<Triple<String, Long, Color>>, center: String, sub: String, selected: Int?, onSelect: (Int) -> Unit) {
    val total = slices.sumOf { it.second }.coerceAtLeast(1).toFloat(); val gap = MaterialTheme.colorScheme.surfaceContainerLow
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(220.dp).semantics { contentDescription = "Distribució de la despesa: " + slices.joinToString { "${it.first} ${(it.second / total * 100).roundToInt()}%" } }.pointerInput(slices) {
            detectTapGestures { p ->
                val dx = p.x - size.width / 2; val dy = p.y - size.height / 2; val r = hypot(dx, dy)
                if (r > size.width * .22f && r < size.width * .55f) {
                    var a = Math.toDegrees(atan2(dy, dx).toDouble()).toFloat() + 90f; if (a < 0) a += 360f
                    var acc = 0f; slices.forEachIndexed { i, s -> val sw = s.second / total * 360; if (a >= acc && a < acc + sw) { onSelect(i); return@detectTapGestures }; acc += sw }
                }
            }
        }) {
            var start = -90f
            slices.forEachIndexed { i, s ->
                val sweep = s.second / total * 360; val w = (if (i == selected) 40 else 32).dp.toPx(); val inset = 22.dp.toPx()
                drawArc(s.third, start, sweep, false, Offset(inset, inset), Size(size.width - 2 * inset, size.height - 2 * inset), style = Stroke(w))
                if (slices.size > 1) drawArc(gap, start - .6f, 1.2f, false, Offset(inset, inset), Size(size.width - 2 * inset, size.height - 2 * inset), style = Stroke(w + 2))
                start += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) { Text(center, style = MaterialTheme.typography.titleLarge); Hint(sub) }
    }
}

/** Barres mensuals apilades. [values]: per a cada mes, els valors en l'ordre de [colors]. */
@Composable fun StackedBars(labels: List<String>, values: List<List<Long>>, colors: List<Color>, description: String, selected: Int?, onSelect: (Int) -> Unit) {
    val tm = rememberTextMeasurer(); val style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val grid = MaterialTheme.colorScheme.outlineVariant; val hl = MaterialTheme.colorScheme.surfaceContainerHigh; val gap = MaterialTheme.colorScheme.surfaceContainerLow
    val yt = ticks(values.maxOfOrNull { l -> l.sumOf { it.coerceAtLeast(0) } }?.toFloat()?.coerceAtLeast(100f) ?: 100f)
    Canvas(Modifier.fillMaxWidth().height(200.dp).semantics { contentDescription = description }.pointerInput(labels) {
        val left = yt.maxOf { tm.measure(Money.short(it.toLong()), style).size.width } + 8.dp.toPx()
        detectTapGestures { p -> if (labels.isNotEmpty() && p.x > left) onSelect(((p.x - left) / (size.width - left) * labels.size).toInt().coerceIn(labels.indices)) }
    }) {
        val left = yt.maxOf { tm.measure(Money.short(it.toLong()), style).size.width } + 8.dp.toPx(); val lh = tm.measure("0", style).size.height
        val top = lh / 2f; val bottom = size.height - lh - 8.dp.toPx(); val slot = (size.width - left) / labels.size.coerceAtLeast(1); val bw = (slot * .6f).coerceAtMost(44.dp.toPx())
        fun y(v: Float) = bottom - v / yt.last() * (bottom - top)
        selected?.let { drawRoundRect(hl, Offset(left + slot * it, 0f), Size(slot, size.height), CornerRadius(8.dp.toPx())) }
        yt.forEach { t -> drawLine(grid, Offset(left, y(t)), Offset(size.width, y(t)), 1f); val m = tm.measure(Money.short(t.toLong()), style); drawText(m, topLeft = Offset(left - m.size.width - 8.dp.toPx(), y(t) - m.size.height / 2f)) }
        labels.forEachIndexed { i, l ->
            var acc = 0f; val x = left + slot * i + (slot - bw) / 2
            values[i].forEachIndexed { k, v -> if (v > 0) { val y1 = y(acc + v); val y0 = y(acc); drawRoundRect(colors[k], Offset(x, y1), Size(bw, (y0 - y1).coerceAtLeast(1f)), CornerRadius(3.dp.toPx())); if (acc > 0) drawLine(gap, Offset(x, y0), Offset(x + bw, y0), 3f); acc += v } }
            val m = tm.measure(l, style); drawText(m, topLeft = Offset(left + slot * i + (slot - m.size.width) / 2, bottom + 6.dp.toPx()))
        }
    }
}

@Composable fun HeatCalendar(period: Period, days: Map<LocalDate, Long>, config: SharedConfig, onDay: (LocalDate) -> Unit) {
    val sig = LocalSignal.current; val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth()) { listOf("dl", "dt", "dc", "dj", "dv", "ds", "dg").forEach { Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, color = c.onSurfaceVariant) } }
    val all = List(period.start.dayOfWeek.value - 1) { null } + (0 until period.days).map { period.start.plusDays(it.toLong()) }
    all.chunked(7).forEach { week ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            (0..6).forEach { i ->
                val d = week.getOrNull(i); val v = d?.let { days[it] }
                Box(Modifier.weight(1f).heightIn(min = 44.dp).then(if (d == null) Modifier else Modifier.background(if (v == null) Color.Transparent else sig.heat.getOrElse(Stats.level(v, config)) { Color.Gray }, RoundedCornerShape(8.dp))
                    .then(if (v == null) Modifier else Modifier.clickable(role = Role.Button) { onDay(d) }.semantics { contentDescription = "${Dates.format(d)}: ${Money.format(v)}" })), contentAlignment = Alignment.Center) {
                    if (d != null) Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("${d.dayOfMonth}", style = MaterialTheme.typography.labelMedium, color = if (v == null) c.outline else c.onSurface); if (v != null && v != 0L) Text(Money.short(v).removeSuffix(" €"), style = MaterialTheme.typography.labelSmall, color = c.onSurface) }
                }
            }
        }
    }
    Legend(listOf("0 €" to sig.heat[0], "fins a ${Money.short(config.heat1)}" to sig.heat[1], "fins a ${Money.short(config.heat2)}" to sig.heat[2], "fins a ${Money.short(config.heat3)}" to sig.heat[3], "més" to sig.heat[4]))
}
