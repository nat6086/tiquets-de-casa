package cat.tiquetsdecasa.core

import java.time.LocalDate
import java.util.Random

/** Dades fictícies. Només s'usen en el mode de demostració, que té una base de dades a part i no se sincronitza mai. */
object Demo {
    fun entities(today: LocalDate): List<Synced> {
        val r = Random(42); val out = mutableListOf<Synced>(); val base = Seeds.snapshot(); val t0 = today.toEpochDay()
        out += Budget(Stats.FAMILY_BUDGET, "Pressupost mensual familiar", cents = 180000)
        val goods = listOf(Triple("prod_llet", 95L, 1.0 to MeasureUnit.L), Triple("prod_ous", 245L, 12.0 to MeasureUnit.U), Triple("prod_macarrons", 85L, 500.0 to MeasureUnit.G), Triple("prod_arros", 130L, 1.0 to MeasureUnit.KG), Triple("prod_iogurt_grec", 249L, 1.0 to MeasureUnit.KG),
            Triple("prod_patates", 299L, 3.0 to MeasureUnit.KG), Triple("prod_pollastre", 690L, 1.0 to MeasureUnit.KG), Triple("prod_oli_d_oliva", 520L, 1.0 to MeasureUnit.L), Triple("prod_cigrons", 89L, 400.0 to MeasureUnit.G))
        val shops = listOf("store_bonpreu" to 1.08, "store_mercadona" to 1.0, "store_lidl" to .94)
        for (d in 150 downTo 0) {
            val day = t0 - d
            if (d % 4 == 0) {
                val (st, k) = shops[(d / 4) % 3]; val id = "demo_t$d"; val infl = 1 + (150 - d) * .0006
                val lines = goods.filter { r.nextInt(3) > 0 }.mapIndexed { i, (p, c, n) -> ExpenseLine("$id-$i", id, i, name = base.productById[p]!!.name, productId = p, categoryId = base.productById[p]!!.categoryId, subcategoryId = base.productById[p]!!.subcategoryId, netQty = if (p == "prod_macarrons" && d < 40) 450.0 else n.first, netUnit = n.second, cents = Math.round(c * k * infl), necessity = Necessity.NECESSARY, necessityConfirmed = true) }
                if (lines.isNotEmpty()) { out += Expense(id, ExpenseKind.RECEIPT, st, day, 1100, lines.sumOf { it.cents }, if (r.nextBoolean()) "per_dona" else "per_home", "per_familia", planning = if (r.nextInt(3) == 0) Planning.URGENT else Planning.PLANNED); out += lines }
            }
            fun m(c: Long, cat: String, sub: String?, name: String, st: String?, n: Necessity = Necessity.NONE) { out += ExpenseOps.save(base, ExpenseOps.Manual(c, cat, sub, name, st, day, 600 + r.nextInt(500), if (r.nextBoolean()) "per_dona" else "per_home", necessity = n)).filter { it !is ClassRule } }
            if (d % 3 == 1) m(140L + r.nextInt(60), "cat_restaurants", "sub_cafeteries", "Cafè", "store_cafeteria")
            if (d % 9 == 5) m(2500L + r.nextInt(3000), "cat_restaurants", "sub_restaurants", "Sopar", "store_restaurant", Necessity.DISPENSABLE)
            if (d % 14 == 2) m(5000L + r.nextInt(1500), "cat_cotxe", "sub_combustible", "Gasolina", "store_gasolinera", Necessity.NECESSARY)
            if (d % 11 == 6) m(300L + r.nextInt(600), "cat_llar", "sub_utensilis", "Compra al basar", "store_basar", Necessity.IMPULSE)
            if (d % 30 == 12) m(1299, "cat_subscripcions", "sub_audiovisuals", "Plataforma de sèries", null)
            if (d % 30 == 20) m(4200, "cat_mascotes", "sub_pinso", "Pinso", "store_mascotes", Necessity.NECESSARY)
        }
        listOf("Llet" to 3.0, "Patates" to 2.0, "Macarrons" to 1.0).forEachIndexed { i, (n, q) -> out += Shopping.newItem(base, Seeds.ACTIVE_LIST, ShoppingText.Parsed(n, q, when (n) { "Llet" -> MeasureUnit.L; "Patates" -> MeasureUnit.KG; else -> MeasureUnit.PACK }, true), "per_dona", i.toLong()) }
        return out
    }
}
