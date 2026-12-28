package cat.tiquetsdecasa.core

import java.time.LocalDate
import kotlin.math.roundToLong

/** Detector local de despeses formiga, basat en regles configurables. Cada línia compta com a màxim en una detecció. */
object Ants {
    data class Finding(
        /** Clau estable: hi queda desada la decisió de l'usuari. */
        val key: String, val label: String, val reason: String, val entries: List<Entry>, val cents: Long, val yearly: Long,
        val decision: AntDecisionKind?, /** Només informa d'un patró; no suma a l'estalvi potencial. */ val informative: Boolean,
    ) {
        val count get() = entries.map { it.expense.id }.distinct().size
        fun stores(s: Snapshot) = entries.mapNotNull { it.expense.storeId }.distinct().map { s.storeName(it) }
    }
    data class Report(val findings: List<Finding>, val from: LocalDate, val to: LocalDate, val confirmed: List<Entry>, val days: Int) {
        /** Total detectat automàticament, sense duplicats. */
        val detected get() = findings.filter { !it.informative }.flatMap { it.entries }.distinctBy { it.line.id }.total()
        val detectedCount get() = findings.filter { !it.informative }.flatMap { it.entries }.distinctBy { it.expense.id }.size
        val confirmedCents get() = confirmed.total()
        val yearly get() = findings.filter { !it.informative }.sumOf { it.yearly }
        /** Estalvi potencial anual si es redueix el [percent] de tot el que s'ha detectat. No són diners estalviats. */
        fun potential(percent: Int) = (yearly * percent / 100.0).roundToLong()
    }

    private class Family(val key: String, val label: String, val subs: Set<String>, words: String) { val words = words.split(" ").map { TextMatch.tokens(it).firstOrNull() ?: it }.toSet() }
    private val families = listOf(
        Family("cafe", "Cafès", setOf("sub_cafeteries", "sub_bars"), "cafe cafes cappuccino tallat cortado espresso"),
        Family("brioix", "Brioixeria", setOf("sub_esmorzars"), "croissant brioix brioixeria bolleria napolitana donut donuts magdalena magdalenes ensaimada pasta"),
        Family("refresc", "Refrescos", emptySet(), "refresc coca-cola cocacola fanta pepsi aquarius nestea monster redbull"),
        Family("snack", "Snacks i dolços", setOf("sub_snacks", "sub_dolcos", "sub_gelateries"), "snack patatilles chips doritos llaminadures gominolas chuches xiclets chocolatina gelat helado"),
        Family("emportar", "Menjar per emportar", setOf("sub_emportar", "sub_domicili"), "glovo ubereats justeat"),
    )
    private val protectedSubs = setOf("sub_medicaments_m", "sub_antiparasitaris", "sub_vacunes", "sub_veterinari", "sub_proves", "sub_operacions")

    /** Despeses mèdiques o marcades com a essencials: mai no es proposa eliminar-les. */
    fun isProtected(s: Snapshot, e: Entry): Boolean =
        s.category(e.categoryId)?.essential == true || s.category(e.subcategoryId)?.essential == true || e.subcategoryId in protectedSubs ||
            s.productById[e.line.productId]?.essential == true || (e.line.necessity == Necessity.NECESSARY && e.line.necessityConfirmed) ||
            s.productById[e.line.productId]?.necessity == Necessity.NECESSARY

    private fun productKey(e: Entry) = e.line.productId?.let { "p:$it" } ?: TextMatch.tokens(e.name).joinToString(" ").takeIf { it.isNotBlank() }?.let { "n:$it" }

    fun analyze(s: Snapshot, today: LocalDate): Report {
        val c = s.config
        val to = today.toEpochDay(); val from = to - c.antDays + 1
        val hist = s.entries.filter { it.date <= to && it.cents > 0 && it.expense.kind != ExpenseKind.REFUND && !isProtected(s, it) }
        val window = hist.filter { it.date >= from }
        val decisions = s.decisions.associate { it.id to it.decision }
        val claimed = HashSet<String>()
        val out = mutableListOf<Finding>()
        fun year(cents: Long, days: Int = c.antDays) = (cents.toDouble() * 365 / days).roundToLong()

        fun add(key: String, label: String, reason: String, l: List<Entry>, minRepeats: Int = c.antMinRepeats, minTotal: Long = c.antMinTotalCents, yearly: Long? = null, info: Boolean = false) {
            val d = decisions["ant_$key"]
            val free = l.filter { it.line.id !in claimed }
            if (free.map { it.expense.id }.distinct().size < minRepeats || free.total() < minTotal) return
            // Una decisió "necessari" o "no suggerir" també reserva les línies: cap altra regla no les torna a proposar.
            if (!info) claimed += free.map { it.line.id }
            if (d == AntDecisionKind.NECESSARY || d == AntDecisionKind.NEVER) return
            out += Finding("ant_$key", label, reason, free.sortedByDescending { it.date }, free.total(), yearly ?: year(free.total()), d, info)
        }

        val small = window.filter { it.cents <= c.antMaxCents }
        // 1. Decisions ja preses sobre productes concrets, perquè passin davant de les famílies.
        window.groupBy { productKey(it) }.forEach { (k, l) -> if (k != null && decisions["ant_$k"] in setOf(AntDecisionKind.NECESSARY, AntDecisionKind.NEVER)) claimed += l.map { it.line.id } }
        // 2. Famílies habituals.
        families.forEach { f -> add(f.key, f.label, "Compres petites i repetides", small.filter { e -> e.subcategoryId in f.subs || (e.categoryId in setOf("cat_alimentacio", "cat_restaurants", Ledger.OTHER) && TextMatch.tokens(e.name).any { it in f.words }) }) }
        add("basar", "Basars", "Compres petites als basars", small.filter { s.storeById[it.expense.storeId]?.bazaar == true })
        // 3. Compres que l'usuari ha marcat com a impulsives, de qualsevol import.
        add("impulsiu", "Compres impulsives", "Les heu marcat com a impulsives", window.filter { it.line.necessity == Necessity.IMPULSE }, minRepeats = 2)
        // 4. Subscripcions: tenen regla pròpia (una al mes ja compta).
        window.filter { it.categoryId == "cat_subscripcions" }.groupBy { productKey(it) ?: "?" }.forEach { (k, l) ->
            add("sub:$k", l.first().name.ifBlank { "Subscripció" }, "Subscripció recurrent", l, minRepeats = 1, minTotal = 1, yearly = year(l.total()).let { y -> if (l.map { it.expense.id }.distinct().size == 1) l.total() * 12 else y })
        }
        // 5. Fora de la llista i repetit.
        add("offlist", "Fora de la llista", "Productes petits que no eren a la llista", small.filter { it.line.offList })
        // 6. Qualsevol altre producte petit repetit que no sigui alimentació bàsica.
        small.filter { it.categoryId != "cat_alimentacio" || it.line.necessity == Necessity.DISPENSABLE }.groupBy { productKey(it) }.forEach { (k, l) ->
            if (k != null) add(k, l.first().name, "Petita despesa repetida", l)
        }
        // 7. Patrons recurrents per sobre de l'import petit (regla independent): restaurants, oci, etc.
        window.filter { it.cents > c.antMaxCents && it.categoryId in setOf("cat_restaurants", "cat_oci", "cat_tecnologia", "cat_roba", "cat_llar") }
            .groupBy { it.categoryId to (it.expense.storeId ?: productKey(it)) }.forEach { (k, l) ->
                if (k.second != null) add("rec:${k.first}:${k.second}", s.categoryName(k.first) + " · " + (l.first().expense.storeId?.let { s.storeName(it) } ?: l.first().name), "Patró recurrent de més de ${Money.short(c.antMaxCents)}", l)
            }
        // 8. Patrons informatius: no sumen a l'estalvi per no comptar dues vegades la mateixa despesa.
        s.stores.filter { it.supermarket }.forEach { st ->
            val visits = window.filter { it.expense.storeId == st.id }
            val days = visits.map { it.date }.distinct().sorted()
            if (days.size >= 8) add("visites:${st.id}", "Visites a ${st.name}", "${days.size} visites en ${c.antDays} dies", visits, info = true)
            val close = days.zipWithNext().count { (a, b) -> b - a <= 2 }
            if (days.size < 8 && close >= 3) add("seguit:${st.id}", "Compres molt seguides a ${st.name}", "$close vegades hi heu tornat abans de 3 dies", visits, info = true)
        }
        val prior = (1..c.antHistoryMonths).map { m -> hist.filter { it.date in (from - m.toLong() * c.antDays) until (from - (m - 1L) * c.antDays) } }.reversed()
        window.groupBy { it.categoryId }.forEach { (cat, l) ->
            val series = prior.map { p -> p.filter { it.categoryId == cat }.total() } + l.total()
            if (series.size >= 3 && series.first() > 0 && series.zipWithNext().all { (a, b) -> b > a * 1.05 })
                add("puja:$cat", s.categoryName(cat), "Augmenta cada mes: ${series.joinToString(" → ") { Money.short(it) }}", l, minRepeats = 1, info = true)
        }
        val confirmed = window.filter { e -> (e.line.necessityConfirmed && e.line.necessity in setOf(Necessity.DISPENSABLE, Necessity.IMPULSE)) } +
            out.filter { it.decision == AntDecisionKind.REDUCE || it.decision == AntDecisionKind.ELIMINATE }.flatMap { it.entries }
        return Report(out.sortedWith(compareBy({ it.informative }, { -it.cents })), LocalDate.ofEpochDay(from), today, confirmed.distinctBy { it.line.id }, c.antDays)
    }

    /** Evolució mensual: s'aplica el mateix detector a cada finestra de dies. */
    fun history(s: Snapshot, today: LocalDate, months: Int = 6): List<Pair<LocalDate, Long>> = (0 until months).map { m ->
        val end = today.minusDays(m.toLong() * s.config.antDays)
        end to analyze(s, end).detected
    }.reversed()
}

/** Fins a tres avisos per a la pantalla d'inici, sempre calculats amb dades reals. */
object Alerts {
    data class Alert(val key: String, val text: String, val severity: Int, val route: String)

    fun build(s: Snapshot, today: LocalDate): List<Alert> {
        val out = mutableListOf<Alert>()
        val sd = s.config.periodStartDay
        val p = Period.containing(today, sd)
        val budget = Stats.familyBudget(s)
        val pace = Stats.pace(s.entries, p, p.previous(sd), budget, today)
        s.budgets.map { Stats.budgetState(s, it, today) }.forEach { b ->
            b.warning?.let { w -> out += Alert("b_${b.budget.id}_$w", if (w == 100) "Heu superat el pressupost «${b.budget.name}» (${b.percent}%)." else "Heu consumit el ${b.percent}% del pressupost «${b.budget.name}».", if (w == 100) 3 else 2, "budgets") }
        }
        if (budget > 0 && pace.reliable && pace.spent <= budget && pace.forecast > budget)
            out += Alert("forecast", "Si manteniu aquest ritme, superareu el pressupost en ${Money.short(pace.forecast - budget)}.", 3, "stats")
        Stats.deviations(s.entries, today, sd, 3).filter { it.months > 0 && it.average > 0 && it.diff >= 2000 && it.current > it.average * 1.15 }.take(2).forEach {
            out += Alert("d_${it.categoryId}", "Esteu gastant ${Money.short(it.diff)} més en ${s.categoryName(it.categoryId).lowercase()} que habitualment.", 2, "stats")
        }
        val ants = Ants.analyze(s, today)
        if (ants.detected >= s.config.antMinTotalCents) out += Alert("ants", "Heu acumulat ${Money.short(ants.detected)} en petites despeses potencialment prescindibles.", 1, "ants")
        Prices.changes(s).filter { it.date >= today.toEpochDay() - 30 && it.percent >= 5 && it.kind in setOf(Prices.ChangeKind.UP, Prices.ChangeKind.SHRINK) }.maxByOrNull { it.percent }?.let { out += Alert("price_${it.productId}", it.text, 1, "prices") }
        return out.sortedByDescending { it.severity }.distinctBy { it.key }.take(3)
    }
}
