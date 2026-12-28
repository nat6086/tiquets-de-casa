package cat.tiquetsdecasa.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToLong

/** Els imports sempre es guarden en cèntims (Long). Aquí només hi ha format i lectura. */
object Money {
    fun format(cents: Long, symbol: String = "€"): String {
        val a = abs(cents)
        val whole = (a / 100).toString().reversed().chunked(3).joinToString(".").reversed()
        val sign = if (cents < 0) "-" else ""
        return "$sign$whole,${(a % 100).toString().padStart(2, '0')} $symbol"
    }

    /** Sense decimals, per a textos i eixos. */
    fun short(cents: Long): String {
        val e = (cents / 100.0).roundToLong()
        val whole = abs(e).toString().reversed().chunked(3).joinToString(".").reversed()
        return "${if (e < 0) "-" else ""}$whole €"
    }

    fun signed(cents: Long): String = (if (cents > 0) "+" else "") + format(cents)

    /** Text per a camps d'edició: "12,50". */
    fun input(cents: Long): String = format(cents, "").trim().replace(".", "")

    /**
     * Accepta "1.234,56", "1234,56", "12.5", "12", "-3,20 €", "3,20-".
     * Un punt seguit d'exactament tres xifres es llegeix com a separador de milers.
     */
    fun parse(text: String): Long? {
        var s = text.replace("€", "").replace("EUR", "", ignoreCase = true).replace("\u00a0", "").replace(" ", "")
        if (s.isEmpty()) return null
        val neg = s.startsWith("-") || s.startsWith("−") || s.endsWith("-")
        s = s.trim('-', '−', '+')
        if (!Regex("[0-9.,]+").matches(s) || s.none { it.isDigit() }) return null
        val comma = s.lastIndexOf(',')
        val dot = s.lastIndexOf('.')
        val normalized = when {
            comma >= 0 && dot >= 0 ->
                if (comma > dot) s.replace(".", "").replace(',', '.') else s.replace(",", "")
            comma >= 0 -> if (s.count { it == ',' } > 1) return null else s.replace(',', '.')
            dot >= 0 -> if (Regex("\\d{1,3}(\\.\\d{3})+").matches(s)) s.replace(".", "") else s
            else -> s
        }
        val v = normalized.toBigDecimalOrNull() ?: return null
        if (v > BigDecimal("9999999")) return null
        val c = v.movePointRight(2).setScale(0, RoundingMode.HALF_UP).toLong()
        return if (neg) -c else c
    }

    /** Reparteix un import proporcionalment sense perdre ni un cèntim (residu més gran). */
    fun allocate(total: Long, weights: List<Long>): List<Long> {
        if (weights.isEmpty()) return emptyList()
        val w = weights.map { abs(it) }
        val sum = w.sum()
        if (sum == 0L) return List(w.size) { i -> total / w.size + if (i < abs(total % w.size)) (if (total < 0) -1 else 1) else 0 }
        val sign = if (total < 0) -1L else 1L
        val t = abs(total)
        val base = w.map { it * t / sum }.toMutableList()
        val rem = w.map { it * t % sum }
        var left = t - base.sum()
        for (i in rem.indices.sortedByDescending { rem[it] }) { if (left <= 0) break; base[i]++; left-- }
        return base.map { it * sign }
    }
}

object Dates {
    private val F = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    fun format(d: LocalDate): String = d.format(F)
    fun format(epochDay: Long): String = format(LocalDate.ofEpochDay(epochDay))
    fun parse(s: String): LocalDate? {
        val m = Regex("(\\d{1,2})[/\\-.](\\d{1,2})[/\\-.](\\d{4}|\\d{2})").find(s) ?: return null
        val (d, mo, y) = m.destructured
        val year = y.toInt().let { if (it < 100) 2000 + it else it }
        return runCatching { LocalDate.of(year, mo.toInt(), d.toInt()) }.getOrNull()
    }
    fun time(minute: Int): String = "%02d:%02d".format(java.util.Locale.ROOT, minute / 60, minute % 60)
    val months = listOf("gener", "febrer", "març", "abril", "maig", "juny", "juliol", "agost", "setembre", "octubre", "novembre", "desembre")
    val weekdays = listOf("dilluns", "dimarts", "dimecres", "dijous", "divendres", "dissabte", "diumenge")
    fun monthName(d: LocalDate) = months[d.monthValue - 1].replaceFirstChar { it.uppercase() } + " " + d.year
    fun monthShort(d: LocalDate) = months[d.monthValue - 1].take(3)
    fun ago(from: LocalDate, today: LocalDate): String = when (val n = today.toEpochDay() - from.toEpochDay()) {
        0L -> "avui"; 1L -> "ahir"
        in 2..60 -> "fa $n dies"
        else -> "fa ${n / 30} mesos"
    }
}

/** Període pressupostari. startDay=1 és el mes natural; startDay=25 va del 25 al 24. */
data class Period(val start: LocalDate, val endExclusive: LocalDate) {
    val days: Int get() = (endExclusive.toEpochDay() - start.toEpochDay()).toInt()
    val last: LocalDate get() = endExclusive.minusDays(1)
    operator fun contains(epochDay: Long) = epochDay >= start.toEpochDay() && epochDay < endExclusive.toEpochDay()
    operator fun contains(d: LocalDate) = d.toEpochDay() in this

    /** Dies transcorreguts comptant avui; 0 si encara no ha començat, tots si ja ha acabat. */
    fun elapsed(today: LocalDate): Int =
        (today.toEpochDay() - start.toEpochDay() + 1).coerceIn(0, days.toLong()).toInt()

    fun label(startDay: Int): String =
        if (startDay <= 1) Dates.monthName(start) else Dates.format(start).take(5) + " – " + Dates.format(last)

    companion object {
        private fun at(year: Int, month: Int, day: Int): LocalDate {
            val first = LocalDate.of(year, month, 1)
            return first.withDayOfMonth(day.coerceIn(1, first.lengthOfMonth()))
        }
        fun containing(d: LocalDate, startDay: Int): Period {
            var s = at(d.year, d.monthValue, startDay)
            if (d < s) d.minusMonths(1).let { s = at(it.year, it.monthValue, startDay) }
            val n = LocalDate.of(s.year, s.monthValue, 1).plusMonths(1)
            return Period(s, at(n.year, n.monthValue, startDay))
        }
    }
    fun previous(startDay: Int) = containing(start.minusDays(1), startDay)
    fun next(startDay: Int) = containing(endExclusive, startDay)
}
