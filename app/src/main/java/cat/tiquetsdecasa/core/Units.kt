package cat.tiquetsdecasa.core

import kotlin.math.ceil
import kotlin.math.roundToLong

enum class Dim(val base: String) { MASS("kg"), VOLUME("L"), COUNT("u"), CONTAINER("envàs") }

/** [toBase]: quantes unitats base (kg, L, u) hi ha en una unitat. */
enum class MeasureUnit(val symbol: String, val label: String, val dim: Dim, val toBase: Double) {
    G("g", "Grams", Dim.MASS, 0.001),
    KG("kg", "Quilograms", Dim.MASS, 1.0),
    ML("ml", "Mil·lilitres", Dim.VOLUME, 0.001),
    L("L", "Litres", Dim.VOLUME, 1.0),
    U("u", "Unitats", Dim.COUNT, 1.0),
    PACK("paquet", "Paquets", Dim.CONTAINER, 1.0),
    JAR("pot", "Pots", Dim.CONTAINER, 1.0),
    BOTTLE("ampolla", "Ampolles", Dim.CONTAINER, 1.0),
    BUNCH("manat", "Manats", Dim.CONTAINER, 1.0),
    DOZEN("dotzena", "Dotzenes", Dim.COUNT, 12.0);

    fun step(): Double = when (this) { G, ML -> 50.0; KG, L -> 0.25; else -> 1.0 }
}

/** Preu per unitat base. [cents] conserva els decimals; només s'arrodoneix en mostrar-lo. */
data class UnitPrice(val cents: Double, val dim: Dim) {
    val rounded: Long get() = cents.roundToLong()
    fun format(): String = Money.format(rounded).removeSuffix(" €") + " €/" + dim.base
}

object Units {
    fun price(cents: Long, qty: Double, unit: MeasureUnit): UnitPrice? =
        if (qty <= 0.0 || cents < 0) null else UnitPrice(cents / (qty * unit.toBase), unit.dim)

    fun convert(qty: Double, from: MeasureUnit, to: MeasureUnit): Double? =
        if (from.dim != to.dim || (from.dim == Dim.CONTAINER && from != to)) null else qty * from.toBase / to.toBase

    /** Envasos sencers que cal comprar per cobrir la necessitat; null si no es poden comparar. */
    fun packsNeeded(need: Double, needUnit: MeasureUnit, packQty: Double, packUnit: MeasureUnit): Int? {
        if (packQty <= 0 || need <= 0 || needUnit.dim == Dim.CONTAINER) return null
        val n = convert(need, needUnit, packUnit) ?: return null
        return ceil(n / packQty - 1e-9).toInt().coerceAtLeast(1)
    }

    fun qty(q: Double): String {
        val r = (q * 1000).roundToLong()
        val whole = r / 1000
        val frac = (kotlin.math.abs(r) % 1000).toString().padStart(3, '0').trimEnd('0')
        return if (frac.isEmpty()) "$whole" else "$whole,$frac"
    }

    fun format(q: Double, u: MeasureUnit): String {
        val name = when (u) {
            MeasureUnit.PACK, MeasureUnit.JAR, MeasureUnit.BUNCH -> if (q == 1.0) u.symbol else u.symbol + "s"
            MeasureUnit.BOTTLE -> if (q == 1.0) "ampolla" else "ampolles"
            MeasureUnit.DOZEN -> if (q == 1.0) "dotzena" else "dotzenes"
            else -> u.symbol
        }
        return "${qty(q)} $name"
    }

    fun parseQty(s: String): Double? {
        val t = s.trim()
        Regex("^(\\d+)/(\\d+)$").find(t)?.let { m ->
            val d = m.groupValues[2].toDouble(); return if (d == 0.0) null else m.groupValues[1].toDouble() / d
        }
        return t.replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 && it < 1e7 }
    }
}
