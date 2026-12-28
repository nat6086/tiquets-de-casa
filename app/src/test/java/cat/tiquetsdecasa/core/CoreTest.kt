package cat.tiquetsdecasa.core

import org.junit.Test
import kotlin.test.*

/** Els números entre parèntesis corresponen a la llista de proves obligatòries dels requisits. */
class CoreTest {
    private val base = Seeds.snapshot()
    private fun with(vararg l: List<Synced>) = snapshotOf(Seeds.all() + l.flatMap { it })

    @Test fun formatEuropeu() {
        assertEquals("1.234,56 €", Money.format(123456)); assertEquals("-0,05 €", Money.format(-5)); assertEquals("1.000.000,00 €", Money.format(100000000))
        mapOf("1.234,56" to 123456L, "1234,56" to 123456L, "12.5" to 1250L, "1.234" to 123400L, "12" to 1200L, "-3,20 €" to -320L, "3,20-" to -320L, "0,1" to 10L).forEach { (t, c) -> assertEquals(c, Money.parse(t), t) }
        listOf("", "abc", "1,2,3", ",").forEach { assertNull(Money.parse(it), it) }
        assertEquals("05/03/2026", Dates.format(date("5/3/26")))
        for (c in listOf(0L, 1L, 99L, 123456L)) assertEquals(c, Money.parse(Money.input(c)))
    }

    @Test fun repartimentSensePerdreCentims() {
        for (t in listOf(-100L, 100L, 1L, -7L, 333L)) for (w in listOf(listOf(1L, 1L, 1L), listOf(299L, 1L, 50L), listOf(0L, 0L))) assertEquals(t, Money.allocate(t, w).sum(), "$t $w")
    }

    @Test fun despesaManualCrearEditarEliminar() { // (1) (2)
        val m = MemStore("a")
        m.save(manual(m.snapshot(), 1250, "cat_restaurants", "10/03/2026"))
        var s = m.snapshot(); assertEquals(1250, s.entries.total()); assertEquals("cat_restaurants", s.entries.single().categoryId)
        m.save(ExpenseOps.save(s, ExpenseOps.Manual(2000, "cat_oci", date = day("11/03/2026")), s.expenses.single()))
        s = m.snapshot(); assertEquals(1, s.expenses.size); assertEquals(2000, s.entries.total()); assertEquals("cat_oci", s.entries.single().categoryId)
        val del = ExpenseOps.delete(s, s.expenses.single()); m.save(del)
        assertEquals(0, m.snapshot().entries.size)
        m.save(ExpenseOps.restore(del)); assertEquals(2000, m.snapshot().entries.total())
        assertFails { ExpenseOps.save(s, ExpenseOps.Manual(0, "cat_oci", date = 1)) }
    }

    private val mercadona = """
        MERCADONA, S.A. A-46103834
        C/ MAJOR 12
        08000 BARCELONA
        TELÉFONO: 930000000
        12/03/2026 18:32 OP: 123456
        FACTURA SIMPLIFICADA: 1234-012-123456
        Descripción P. Unit Importe
        2 LECHE ENTERA 1L 0,95 1,90
        1 ARROZ REDONDO 1KG 1,30
        1 PATATA
        2,350 kg 1,29 €/kg 3,03
        1 HUEVOS L 12 2,40
        TOTAL (€) 8,63
        TARJETA BANCARIA 8,63
        IVA BASE IMPONIBLE (€) CUOTA (€)
        4% 8,30 0,33
        TOTAL 8,30 0,33
    """

    @Test fun tiquetAmbDiversosProductes() { // (3)
        val p = ReceiptParser.parse(rows(mercadona), base.stores, date("13/03/2026"))
        assertEquals("store_mercadona", p.storeId); assertEquals("Mercadona", p.parser); assertEquals(date("12/03/2026"), p.date); assertEquals(18 * 60 + 32, p.minute)
        assertEquals(863, p.total); assertEquals(4, p.lines.size, p.lines.toString()); assertEquals(0, p.difference); assertTrue(p.warnings.isEmpty(), p.warnings.toString())
        val (milk, rice, potato, eggs) = p.lines
        assertEquals("LECHE ENTERA 1L", milk.name); assertEquals(2.0, milk.qty); assertEquals(95, milk.unitCents); assertEquals(1.0, milk.netQty); assertEquals(MeasureUnit.L, milk.netUnit)
        assertEquals("ARROZ REDONDO 1KG", rice.name); assertEquals("PATATA", potato.name); assertEquals(2.35, potato.qty); assertEquals(MeasureUnit.KG, potato.unit); assertEquals("HUEVOS L 12", eggs.name)
        val d = ReceiptBuilder.draft(base, p, date("13/03/2026"), "per_home")
        val s = with(ReceiptBuilder.build(base, d, emptySet(), null))
        assertEquals(863, s.entries.total()); assertEquals("prod_patates", s.lines.first { it.name == "PATATA" }.productId); assertTrue(s.entries.all { it.categoryId == "cat_alimentacio" }, s.entries.map { it.name to it.categoryId }.toString())
        assertEquals(129, s.prices.first { it.productId == "prod_patates" }.perUnit.rounded); assertEquals(95, s.prices.first { it.productId == "prod_llet" }.perUnit.rounded)
    }

    @Test fun descomptes() { // (4)
        val p = ReceiptParser.parse(rows("""
            LIDL SUPERMERCADOS S.A.U.
            EUR
            Yogur griego 1kg 2,49 B
            Pechuga pollo 6,00 B
            0,800 kg x 7,50 EUR/kg
            Promo Lidl Plus -1,20
            Coca-Cola 2 x 1,50 3,00 A
            CUPO 10% -1,00
            Subtotal 9,29
            Total 9,29
            Entregado 10,00
            Cambio 0,71
            Total ahorro 2,20
            14.03.26 10:05
        """), base.stores, date("20/03/2026"))
        assertEquals("store_lidl", p.storeId); assertEquals(929, p.total); assertEquals(0, p.difference, p.lines.toString()); assertEquals(5, p.lines.size)
        assertEquals(0.8, p.lines[1].qty); assertEquals(1, p.lines[2].discountFor); assertEquals(-120, p.lines[2].cents); assertEquals(2.0, p.lines[3].qty)
        val s = with(ReceiptBuilder.build(base, ReceiptBuilder.draft(base, p, date("20/03/2026"), null), emptySet(), null))
        assertEquals(929, s.entries.total()); assertEquals(480, s.entries.first { it.name.startsWith("Pechuga") }.cents); assertEquals(600.0, s.prices.first { it.productId == "prod_pollastre" }.perUnit.cents)
    }

    @Test fun descompteGeneralEsReparteix() {
        val e = Expense("e", ExpenseKind.RECEIPT, null, 1, null, 899)
        val l = listOf(ExpenseLine("a", "e", 0, cents = 333), ExpenseLine("b", "e", 1, cents = 666), ExpenseLine("d", "e", 2, LineKind.DISCOUNT, cents = -100))
        assertEquals(899, Ledger.netAmounts(l).values.sum()); assertEquals(l, Ledger.balance(e, l))
        val b = Ledger.balance(e.copy(totalCents = 1000), l); assertEquals(1000, Ledger.lineSum(b)); assertEquals(LineKind.ADJUSTMENT, b.last().kind)
        assertEquals(1000, Ledger.lineSum(Ledger.balance(e.copy(totalCents = 1000), b)), "tornar a quadrar no acumula ajustos")
    }

    @Test fun devolucions() { // (5)
        val p = ReceiptParser.parse(rows("KIABI\n10/03/2026\nDEVOLUCION PANTALON NIÑA -12,99\nTOTAL -12,99"), base.stores, date("10/03/2026"))
        assertEquals(-1299, p.total); assertEquals(LineKind.PRODUCT, p.lines.single().kind)
        val d = ReceiptBuilder.draft(base, p, date("10/03/2026"), null); assertEquals(ExpenseKind.REFUND, d.expense.kind)
        val s = with(ReceiptBuilder.build(base, d, emptySet(), null), manual(base, 5000, "cat_roba", "09/03/2026"), ExpenseOps.save(base, ExpenseOps.Manual(1000, "cat_roba", date = day("11/03/2026"), refund = true)))
        assertEquals(5000 - 1299 - 1000, s.entries.total()); assertTrue(s.prices.isEmpty())
    }

    @Test fun duplicats() { // (6)
        val a = Expense("a", ExpenseKind.RECEIPT, "store_lidl", 100, 600, 2000)
        assertEquals(1, Ledger.duplicatesOf(a, listOf(a, a.copy("b"))).size); assertEquals(1, Ledger.duplicatesOf(a, listOf(a.copy("b", minute = null, storeId = null))).size)
        assertTrue(Ledger.duplicatesOf(a, listOf(a.copy("b", minute = 601), a.copy("c", date = 101), a.copy("d", totalCents = 2001), a.copy("e", storeId = "store_aldi"))).isEmpty())
    }

    @Test fun normalitzacioDUnitats() { // (7) (8) (9)
        assertEquals(500, Units.price(250, 500.0, MeasureUnit.G)!!.rounded); assertEquals(500, Units.price(250, 0.5, MeasureUnit.KG)!!.rounded)
        assertEquals("5,56 €/kg", Units.price(250, 450.0, MeasureUnit.G)!!.format()); assertEquals(200, Units.price(100, 500.0, MeasureUnit.ML)!!.rounded); assertEquals(200, Units.price(300, 1.5, MeasureUnit.L)!!.rounded)
        assertEquals(20, Units.price(240, 1.0, MeasureUnit.DOZEN)!!.rounded); assertNull(Units.price(100, 0.0, MeasureUnit.G)); assertNull(Units.convert(1.0, MeasureUnit.KG, MeasureUnit.L)); assertNull(Units.convert(1.0, MeasureUnit.PACK, MeasureUnit.JAR))
        assertEquals(1, Units.packsNeeded(320.0, MeasureUnit.G, 500.0, MeasureUnit.G)); assertEquals(2, Units.packsNeeded(1.0, MeasureUnit.KG, 500.0, MeasureUnit.G)); assertEquals(3, Units.packsNeeded(1001.0, MeasureUnit.G, 0.5, MeasureUnit.KG)); assertNull(Units.packsNeeded(1.0, MeasureUnit.PACK, 500.0, MeasureUnit.G))
    }

    private fun price(p: String, st: String, d: String, c: Long, q: Double, u: MeasureUnit, disc: Long = 0) = ManualPrice(Ids.new(), p, st, day(d), c, disc, q, u)

    @Test fun reduccioDEnvas() { // (10)
        val s = with(listOf(price("prod_macarrons", "store_lidl", "01/02/2026", 250, 500.0, MeasureUnit.G), price("prod_macarrons", "store_lidl", "01/03/2026", 250, 450.0, MeasureUnit.G)))
        val c = Prices.changes(s).single(); assertEquals(Prices.ChangeKind.SHRINK, c.kind)
        assertEquals("Macarrons continua costant 2,50 €, però ha passat de 500 g a 450 g. El preu per kg ha augmentat un 11,1%.", c.text)
        // Establiments diferents o magnituds diferents no són comparables.
        assertTrue(Prices.changes(with(listOf(price("prod_macarrons", "store_lidl", "01/02/2026", 250, 500.0, MeasureUnit.G), price("prod_macarrons", "store_aldi", "01/03/2026", 250, 450.0, MeasureUnit.G), price("prod_macarrons", "store_lidl", "02/03/2026", 250, 1.0, MeasureUnit.U)))).isEmpty())
        val f = with(listOf("01/01/2026", "01/02/2026").map { price("prod_llet", "store_lidl", it, 100, 1.0, MeasureUnit.L) } + price("prod_llet", "store_lidl", "01/03/2026", 130, 1.0, MeasureUnit.L, 30))
        assertEquals(listOf(Prices.ChangeKind.FAKE_OFFER), Prices.changes(f).map { it.kind })
        assertEquals(listOf(Prices.ChangeKind.UP), Prices.changes(with(listOf(price("prod_llet", "store_lidl", "01/01/2026", 100, 1.0, MeasureUnit.L), price("prod_llet", "store_lidl", "01/02/2026", 114, 1.0, MeasureUnit.L)))).map { it.kind })
    }

    @Test fun pressupostIRitme() { // (11) (12)
        val s = with(manual(base, 30000, "cat_alimentacio", "01/04/2026"), manual(base, 20000, "cat_oci", "10/04/2026"), manual(base, 9000, "cat_oci", "05/03/2026"))
        val p = Period.containing(date("10/04/2026"), 1); val r = Stats.pace(s.entries, p, p.previous(1), 180000, date("10/04/2026"))
        assertEquals(50000, r.spent); assertEquals(130000, r.available); assertEquals(60000, r.idealToDate); assertEquals(-10000, r.deviation); assertEquals(150000, r.forecast); assertEquals(5000, r.dailyAverage); assertEquals(21, r.daysLeft)
        assertEquals(130000L / 21, r.dailyAvailable); assertEquals(28, r.percent); assertEquals(10, r.actual.size); assertEquals(9000, r.previous.last()); assertEquals(31, r.previous.size); assertEquals(150000, r.forecastLine.last()); assertFalse(r.reliable, "només dos dies amb dades")
        assertNull(Stats.pace(s.entries, p, p.previous(1), 0, date("10/04/2026")).percent)
        val x = with(manual(base, 10000, "cat_alimentacio", "01/04/2026"), listOf<Synced>().let { ExpenseOps.save(base, ExpenseOps.Manual(60000, "cat_cotxe", date = day("02/04/2026"), extraordinary = true)) })
        assertEquals(60000 + 30000, Stats.pace(x.entries, p, p.previous(1), 1, date("10/04/2026")).forecast); assertEquals(210000, Stats.pace(x.entries, p, p.previous(1), 1, date("10/04/2026"), false).forecast)
    }

    @Test fun mesosDeDuradesDiferents() { // (13)
        assertEquals(28, Period.containing(date("10/02/2026"), 1).days); assertEquals(29, Period.containing(date("10/02/2028"), 1).days)
        val p = Period.containing(date("10/03/2026"), 31); assertEquals(date("28/02/2026"), p.start); assertEquals(date("31/03/2026"), p.endExclusive)
        var q = Period.containing(date("01/01/2026"), 30); repeat(24) { val n = q.next(30); assertEquals(q.endExclusive, n.start); assertEquals(q, n.previous(30)); q = n }
        val feb = Period.containing(date("28/02/2026"), 1); val s = with(manual(base, 1000, "cat_oci", "31/01/2026"), manual(base, 2800, "cat_oci", "03/02/2026"))
        val r = Stats.pace(s.entries, feb, feb.previous(1), 2800, date("28/02/2026")); assertEquals(2800, r.forecast); assertEquals(1, r.daysLeft); assertEquals(0, r.deviation); assertEquals(31, r.previous.size)
        // Final de mes de 31 dies contra febrer: es comparen mesos sencers.
        val d = Stats.deviations(with(manual(base, 2800, "cat_oci", "28/02/2026"), manual(base, 5000, "cat_oci", "31/03/2026")).entries, date("31/03/2026"), 1, 3).single(); assertEquals(2200, d.diff)
    }

    @Test fun mitjanesDe3i6Mesos() { // (14)
        val s = with(*(1..6).map { manual(base, it * 1000L, "cat_oci", "05/0$it/2026") }.toTypedArray(), manual(base, 9999, "cat_oci", "20/06/2026"), manual(base, 8000, "cat_oci", "05/07/2026"))
        val t = date("12/07/2026")
        assertEquals(5000, Stats.deviations(s.entries, t, 1, 3).single().average, "només els primers 12 dies"); assertEquals(3500, Stats.deviations(s.entries, t, 1, 6).single().average)
        val d = Stats.deviations(s.entries, t, 1, 3).single(); assertEquals(3000, d.diff); assertEquals(60.0, d.percent)
        assertEquals((4000 + 5000 + 6000 + 9999) / 3, Stats.average(s.entries, t, 1, 3)!!.toInt())
        val n = Stats.deviations(with(manual(base, 8000, "cat_oci", "05/07/2026")).entries, t, 1, 3).single(); assertNull(n.percent); assertEquals(0, n.months)
    }

    private fun coffees(n: Int, cents: Long = 150) = (1..n).map { manual(base, cents, "cat_restaurants", "%02d/03/2026".format(it * 2), "sub_cafeteries", "Cafè") }.flatten()

    @Test fun despesesFormiga() { // (15)
        val s = with(coffees(8)); val r = Ants.analyze(s, date("30/03/2026"))
        val f = r.findings.single(); assertEquals("Cafès", f.label); assertEquals(8, f.count); assertEquals(1200, f.cents); assertEquals(1200L * 365 / 30, f.yearly); assertEquals(f.yearly / 2, r.potential(50)); assertEquals(1200, r.detected)
        assertTrue(Ants.analyze(with(coffees(2, 800)), date("30/03/2026")).findings.isEmpty(), "menys de 3 repeticions"); assertTrue(Ants.analyze(with(coffees(3)), date("30/03/2026")).findings.isEmpty(), "menys de 10 €")
    }

    @Test fun exclouNecessaris() { // (16)
        val t = date("30/03/2026")
        val meds = (1..6).map { manual(base, 500, "cat_salut", "0$it/03/2026", "sub_medicaments", "Ibuprofè") + manual(base, 500, "cat_mascotes", "0$it/03/2026", "sub_antiparasitaris", "Pipeta") }.flatten()
        assertTrue(Ants.analyze(with(meds), t).findings.isEmpty())
        val nec = coffees(8).map { if (it is ExpenseLine) it.copy(necessity = Necessity.NECESSARY, necessityConfirmed = true) else it }; assertTrue(Ants.analyze(with(nec), t).findings.isEmpty())
        for (d in listOf(AntDecisionKind.NECESSARY, AntDecisionKind.NEVER)) assertTrue(Ants.analyze(with(coffees(8), listOf(AntDecision("ant_cafe", decision = d))), t).findings.isEmpty())
        assertEquals(1200, Ants.analyze(with(coffees(8), listOf(AntDecision("ant_cafe", decision = AntDecisionKind.REDUCE))), t).confirmedCents)
    }

    @Test fun noDuplicaEstalvi() { // (17): cafès a un basar, impulsius i fora de la llista alhora
        val all = coffees(8, 300).map { when (it) { is Expense -> it.copy(storeId = "store_basar"); is ExpenseLine -> it.copy(necessity = Necessity.IMPULSE, necessityConfirmed = true, offList = true); else -> it } }
        val s = with(all); val r = Ants.analyze(s, date("30/03/2026"))
        assertEquals(2400, r.findings.filter { !it.informative }.sumOf { it.cents }); assertEquals(s.entries.total(), r.detected); assertEquals(2400, r.confirmedCents)
        val ids = r.findings.filter { !it.informative }.flatMap { f -> f.entries.map { it.line.id } }; assertEquals(ids.size, ids.toSet().size)
    }

    @Test fun petitNoVolDirImpulsiu() { assertTrue(with(coffees(8)).entries.all { it.line.necessity == Necessity.NONE }) }

    @Test fun plantilles() { // (18) (19)
        assertEquals(2, base.templates.size); assertEquals(18, base.mainCategories.size); assertTrue(base.expenses.isEmpty() && base.manualPrices.isEmpty())
        val weekly = base.templateItems.filter { it.templateId == Seeds.WEEKLY }; assertEquals(62, weekly.size); assertEquals(57, base.templateItems.count { it.templateId == Seeds.HOUSE })
        assertEquals(4.5, weekly.first { it.name == "Fruita variada" }.qty); assertEquals(4, weekly.count { it.optional && !it.enabled })
        val chosen = weekly.filter { it.enabled }; val list = Seeds.ACTIVE_LIST
        val items = Shopping.applyTemplate(base, list, chosen, Shopping.OnDuplicate.MAX, "me", 1); assertEquals(58, items.size)
        val s = with(items); assertTrue(Shopping.applyTemplate(s, list, chosen, Shopping.OnDuplicate.MAX, "me", 2).isEmpty(), "repetir no duplica"); assertEquals(58, Shopping.conflicts(s.itemsOf(list), chosen).size)
        assertEquals(24.0, s.items.first { it.name == "Ous" }.qty)
        // Els opcionals keto es fusionen amb els existents.
        val keto = Shopping.applyTemplate(s, list, weekly.filter { it.name == "Mató" && it.optional }, Shopping.OnDuplicate.SUM, "me", 2).single(); assertEquals(1.15, keto.qty, 1e-9)
        val changed = with(items.map { it.copy(qty = 99.0) }); assertEquals(base.templateItems, changed.templateItems)
    }

    @Test fun compararSupermercats() { // (20) (21)
        val b = listOf(BasketItem("1", "prod_llet", 3.0, MeasureUnit.L), BasketItem("2", "prod_macarrons", 1.0, MeasureUnit.KG), BasketItem("3", "prod_ous", 12.0, MeasureUnit.U))
        val s = with(listOf(price("prod_llet", "store_lidl", "01/03/2026", 90, 1.0, MeasureUnit.L), price("prod_llet", "store_bonpreu", "01/03/2026", 600, 6.0, MeasureUnit.L), price("prod_macarrons", "store_lidl", "01/03/2026", 60, 500.0, MeasureUnit.G),
            price("prod_macarrons", "store_bonpreu", "02/03/2026", 65, 500.0, MeasureUnit.G), price("prod_ous", "store_bonpreu", "02/03/2026", 250, 1.0, MeasureUnit.DOZEN), price("prod_ous", "store_lidl", "01/01/2025", 100, 12.0, MeasureUnit.U)))
        val c = Prices.compareBasket(b, s.prices, listOf("store_bonpreu", "store_lidl", "store_aldi"), date("10/03/2026"), 90)
        assertEquals(listOf("store_lidl", "store_bonpreu"), c.stores.map { it.storeId }); assertEquals(2, c.common.size); assertEquals(390, c.stores[0].commonCents); assertEquals(430, c.stores[1].commonCents); assertEquals(40, c.diff(c.stores[1]))
        assertEquals("3", c.stores[0].missing.single().id); assertEquals(66, c.stores[0].coverage); assertFalse(c.complete); assertEquals(680, c.stores[1].cents)
        val i = ShoppingItem("x", Seeds.ACTIVE_LIST, "prod_cigrons", "Cigrons"); assertNull(Prices.estimate(s, i)); assertEquals(1, Shopping.costs(s, listOf(i)).unknown); assertEquals(0, Shopping.costs(s, listOf(i)).total)
        val m = Prices.estimate(s, ShoppingItem("y", "l", "prod_macarrons", "Macarrons", qty = 320.0, unit = MeasureUnit.G, storeId = "store_lidl"))!!; assertEquals(60, m.cents); assertEquals("1 × 500 g", m.packText)
        assertNull(Prices.compareBasket(b, emptyList(), listOf("store_lidl"), date("10/03/2026"), 90).cheapest)
    }

    @Test fun graficquesCoincideixenAmbLesDades() { // (28)
        val rnd = java.util.Random(7); val cats = base.mainCategories.map { it.id }; val all = mutableListOf<Synced>()
        repeat(400) { i -> all += ExpenseOps.save(base, ExpenseOps.Manual(1L + rnd.nextInt(9000), cats[rnd.nextInt(18)], date = day("01/01/2026") + rnd.nextInt(180), storeId = if (i % 3 == 0) "store_lidl" else null, refund = i % 17 == 0,
            necessity = Necessity.entries[rnd.nextInt(4)], planning = Planning.entries[rnd.nextInt(3)])) }
        repeat(30) { i -> val e = Expense("t$i", ExpenseKind.RECEIPT, "store_lidl", day("01/01/2026") + rnd.nextInt(180), null, 1000L + rnd.nextInt(5000)); all += e
            all += Ledger.balance(e, (0..4).map { ExpenseLine("t$i-$it", e.id, it, cents = 100L + rnd.nextInt(900), categoryId = cats[rnd.nextInt(18)]) } + ExpenseLine("t$i-d", e.id, 6, LineKind.DISCOUNT, cents = -77)) }
        val s = with(all); val raw = s.expenses.sumOf { it.totalCents }; assertEquals(raw, s.entries.total())
        val today = date("30/06/2026"); val periods = Stats.lastPeriods(today, 1, 6)
        periods.forEach { p ->
            val x = s.expenses.filter { it.date in p }.sumOf { it.totalCents }; val e = s.entries.between(p)
            assertEquals(x, Stats.pace(s.entries, p, p.previous(1), 1, today).spent); assertEquals(x, Stats.donut(e, emptyList()).total); assertEquals(x, Stats.donut(e, emptyList()).slices.sumOf { it.cents }); assertEquals(x, Stats.donut(e, emptyList()).slices.sumOf { sl -> sl.subs.sumOf { it.second } })
            assertEquals(x, Stats.heat(s.entries, p, today, null).days.values.sum()); assertEquals(x, Stats.necessity(s.entries, listOf(p)).single().total)
            assertEquals(s.expenses.filter { it.date in p && it.storeId == "store_lidl" }.sumOf { it.totalCents }, Stats.planning(s, s.entries, listOf(p)).single().total)
        }
        val p = periods.last(); val prev = p.previous(1)
        assertEquals(s.entries.between(p).total(), Stats.deviations(s.entries, today, 1, 3).sumOf { it.current })
        assertEquals(100.0, Stats.donut(s.entries.between(prev), emptyList()).slices.sumOf { it.percent }, 1e-6)
    }

    @Test fun calendariDeCalor() {
        val c = SharedConfig(); assertEquals(listOf(0, 1, 1, 2, 2, 3, 4), listOf(0L, 1L, 2000L, 2001L, 5000L, 10000L, 10001L).map { Stats.level(it, c) })
        val s = with(manual(base, 3000, "cat_oci", "07/03/2026"), manual(base, 1400, "cat_oci", "02/03/2026")); val h = Stats.heat(s.entries, Period.containing(date("07/03/2026"), 1), date("07/03/2026"), 1)
        assertEquals(5, h.zeroDays); assertEquals(6, h.topWeekday); assertEquals(280, h.weekdayAvg); assertEquals(1500, h.weekendAvg); assertEquals(4400L / 7, h.afterPayday)
    }

    private val catala = """
        MERGAD0NA, S.A.
        29/09/2026 20:30 OP:1000000
        Descripció P. Unit Imp.(€)
        1 LLET TROPICAL 1,20
        2 AIGUA 8L 0,95 1,90
        1 GEL WC 0,95
        1 XICLET 1,00
        2 PANET 11 UN 1,14 2,28
        1 COGOMBRE
        0,632 kg 1,70 €/kg 1,07
        1 PARQUING 0,00
        ENTRADA 19:59 SORTIDA 20:30
        TOTAL (€) 8,40
        LLIURAMENT EFECTIU 20,00
        DEVOLUCIÓ 11,60
        IVA BASE IMPOSABLE (€) QUOTA (€)
        4% 3,00 0,12
        10% 4,80 0,48
        TOTAL 7,80 0,60"""
    private fun cat(t: String, conf: Float = .4f) = ReceiptParser.parse(t.trimIndent().lines().map { TextRow(it, conf) }, base.stores, date("28/12/2026"))

    @Test fun elTotalNoEsLaBaseDeLIva() {
        cat(catala).let { p -> assertEquals("store_mercadona", p.storeId); assertEquals(840, p.total); assertTrue(p.totalSure); assertEquals(6, p.lines.size, p.lines.toString()); assertEquals("LLET TROPICAL", p.lines[0].name); assertEquals(0, p.lines.count { it.low }, "si tot quadra al cèntim no cal revisar línia per línia") }
        // Totes les maneres en què l'OCR pot espatllar la fila del total.
        for ((a, b) in listOf("TOTAL (€) 8,40" to "TOTAL (€)", "TOTAL (€) 8,40" to "T0TAI (€)\n        8,40", "TOTAL (€) 8,40" to "8,40", "TOTAL (€) 8,40\n" to "", "TOTAL (€) 8,40\n        LLIURAMENT EFECTIU 20,00\n        DEVOLUCIÓ 11,60" to "TOTAL (€)\n        LLIURAMENT EFECTIU")) {
            assertTrue(a in catala, a); val p = cat(catala.replace(a, b)); assertEquals(840, p.total, b); assertEquals(6, p.lines.size, "$b ${p.lines}") }
        // Només s'ha llegit la base: val més dir que no s'ha trobat que donar una xifra falsa.
        cat(catala.replace("TOTAL (€) 8,40\n        LLIURAMENT EFECTIU 20,00\n        DEVOLUCIÓ 11,60\n", "").replace("TOTAL 7,80 0,60", "TOTAL 7,80")).let { assertNull(it.total); assertFalse(it.totalSure) }
    }

    @Test fun elTotalSegueixLesLiniesRevisades() {
        val p = cat(catala); val d = ReceiptBuilder.draft(base, p.copy(total = 780, totalSure = false), date("28/12/2026"), null)
        assertEquals(780, d.expense.totalCents); assertEquals(840, d.totalAfterReview(d.lines, 780, false)); assertEquals(720, d.totalAfterReview(d.lines.drop(1), 840, false)); assertEquals(500, d.totalAfterReview(d.lines, 500, true), "el que escriu l'usuari mana")
        // Falta una línia, però el pagament confirma el total: es manté i es veu la diferència.
        val m = cat(catala.replace("        1 LLET TROPICAL 1,20\n", "")); assertEquals(840, m.total); assertTrue(m.totalSure); assertEquals(120, m.difference); val e = ReceiptBuilder.draft(base, m, date("28/12/2026"), null); assertEquals(840, e.totalAfterReview(e.lines, 840, false))
    }

    @Test fun categoriesDelTiquet() { val l = ReceiptBuilder.draft(base, cat(catala), date("28/12/2026"), null).lines.associate { it.line.name to (it.line.categoryId to it.line.subcategoryId) }; assertEquals("cat_neteja", l["GEL WC"]!!.first); assertEquals("cat_alimentacio" to "sub_dolcos", l["XICLET"]) }

    @Test fun textLliure() {
        fun t(x: String) = ShoppingText.line(x)!!.let { Triple(it.name, it.qty, it.unit) }
        assertEquals(Triple("Patates", 2.0, MeasureUnit.KG), t("2 kg de patates")); assertEquals(Triple("Llet", 3.0, MeasureUnit.L), t("llet 3 L")); assertEquals(Triple("Oli d'oliva", 470.0, MeasureUnit.ML), t("- Oli d'oliva: 470 ml"))
        assertEquals(Triple("Bacallà", 0.5, MeasureUnit.KG), t("mig quilo de bacallà")); assertEquals(Triple("Ous", 1.0, MeasureUnit.DOZEN), t("una dotzena d'ous")); assertEquals(Triple("Fruita variada", 4.5, MeasureUnit.KG), t("Fruita variada: 4,5 kg."))
        assertEquals(Triple("Iogurts", 4.0, MeasureUnit.U), t("4 iogurts")); assertEquals(Triple("Pa", 1.0, MeasureUnit.U), t("pa")); assertEquals(Triple("Nous pelades", 250.0, MeasureUnit.G), t("Nous pelades: 250 g")); assertEquals(Triple("Suc", 14.0, MeasureUnit.U), t("suc x14"))
        assertEquals(Triple("Tomàquet", 2.0, MeasureUnit.JAR), t("2 pots de tomàquet"))
        assertEquals(3, ShoppingText.parse("llet, pa, 2 kg de patates").size); assertEquals(2, ShoppingText.parse("[ ] Llet\nCOMPRA:\n• 1,5 kg pomes\n").size)
    }

    @Test fun filesDelOcr() {
        val w = listOf(OcrWord("2,49", 500, 12, 560, 30), OcrWord("LLET", 10, 10, 60, 30), OcrWord("SENCERA", 70, 11, 160, 31), OcrWord("PA", 10, 40, 40, 60), OcrWord("1,00", 500, 43, 560, 61))
        assertEquals(listOf("LLET SENCERA 2,49", "PA 1,00"), Rows.build(w).map { it.text })
        val a = rows("BONPREU\nLLET 1,00\nPA 2,00\nOUS 3,00"); val b = rows("PA 2,00\nOUS 3,00\nARROS 1,50\nTOTAL 7,50"); assertEquals(6, Rows.merge(listOf(a, b)).size)
        val p = ReceiptParser.parse(Rows.merge(listOf(a, b)), base.stores, date("01/01/2026")); assertEquals(0, p.difference); assertEquals("store_bonpreu", p.storeId)
    }

    @Test fun altresTiquets() {
        val t = date("20/03/2026")
        val gas = ReceiptParser.parse(rows("REPSOL ESTACION DE SERVICIO\n15/03/2026 08:10\nDIESEL E+ 35,20 L 1,559 €/L 54,88\nTOTAL 54,88 EUR\nIVA 21% 9,52"), base.stores, t); assertEquals(5488, gas.lines.single().cents); assertEquals(0, gas.difference); assertEquals(35.2, gas.lines.single().qty); assertEquals("store_gasolinera", gas.storeId)
        val res = ReceiptParser.parse(rows("RESTAURANT CAN PEP\n15-03-2026 14:30\n2 Menú migdia 14,50 29,00\n1 Cafè 1,40\nBase imposable 27,64\nIVA 10% 2,76\nTOTAL 30,40\nEFECTIU 50,00\nCANVI 19,60"), base.stores, t); assertEquals(0, res.difference, res.lines.toString()); assertEquals(2, res.lines.size)
        val bad = ReceiptParser.parse(rows("BONPREU\nLLET 1,00\nTOTAL 3,00"), base.stores, t); assertEquals(200, bad.difference); assertTrue(bad.warnings.any { "diferència" in it } && bad.warnings.any { "data" in it })
        val e = with(ReceiptBuilder.build(base, ReceiptBuilder.draft(base, bad, t, null), emptySet(), null)); assertEquals(300, e.entries.total(), "l'ajust fa quadrar el total")
        assertTrue(ReceiptParser.parse(emptyList(), base.stores, t).lines.isEmpty())
        val o = ReceiptParser.parse(rows("Consum\nLLET 1,O5\nTOTAL\n1,05"), base.stores, t); assertEquals(105, o.total); assertEquals(105, o.sum)
    }

    @Test fun tiquetIRelacioAmbLaLlista() {
        val items = listOf("Patates", "Llet normal", "Cigrons").mapIndexed { i, n -> ShoppingItem("i$i", Seeds.ACTIVE_LIST, null, n) }
        val s = with(items); val d = ReceiptBuilder.draft(s, ReceiptParser.parse(rows(mercadona), s.stores, date("13/03/2026")), date("13/03/2026"), null)
        assertEquals(setOf("i0", "i1"), d.lines.mapNotNull { it.matchedItemId }.toSet()); assertEquals(Seeds.ACTIVE_LIST, d.expense.listId); assertEquals(Planning.PLANNED, d.expense.planning); assertEquals(2, d.lines.count { it.line.offList })
        val out = ReceiptBuilder.build(s, d, setOf("i0"), "per_dona"); assertEquals(1, out.filterIsInstance<ShoppingItem>().size)
        // Marcar productes no crea cap despesa.
        assertTrue(with(items.map { it.copy(bought = true) }).entries.isEmpty())
    }

    @Test fun nomsDeProducte() {
        fun p(n: String) = ReceiptBuilder.productFor(base, n, null)
        assertEquals("prod_llet", p("LECHE ENTERA 1L")); assertEquals("prod_llet", p("Llet normal")); assertNull(p("Llet d'ametlles sense sucre")); assertNull(p("PATATAS FRITAS")); assertEquals("prod_oli_d_oliva", p("ACEITE OLIVA VIRGEN EXTRA 1L"))
        assertEquals("prod_iogurt_grec", p("YOGUR GRIEGO")); assertNull(p("Cuixes de pollastre"))
    }

    @Test fun apren() {
        val p = ReceiptParser.parse(rows("BASAR XINO\nCLAUER LED 3,00\nTOTAL 3,00"), base.stores, date("13/03/2026")); val d = ReceiptBuilder.draft(base, p, date("13/03/2026"), null)
        assertEquals("store_basar", d.expense.storeId); assertEquals(Ledger.OTHER, d.lines[0].line.categoryId)
        val fixed = d.copy(lines = d.lines.map { it.copy(line = it.line.copy(categoryId = "cat_manteniment", subcategoryId = "sub_eines"), categoryGuessed = false) })
        val s = with(ReceiptBuilder.build(base, fixed, emptySet(), null)); assertEquals("cat_manteniment", ReceiptBuilder.draft(s, p, date("13/03/2026"), null).lines[0].line.categoryId)
    }

    @Test fun fusioDeCategoriesConservaHistorial() {
        val s0 = with(manual(base, 1000, "cat_llar", "10/03/2026", "sub_mobles")); val out = ExpenseOps.mergeCategory(s0, s0.category("cat_llar")!!, s0.category("cat_manteniment")!!)
        val ids = out.map { it.id }.toSet(); val s = snapshotOf((Seeds.all() + s0.expenses + s0.lines).filter { it.id !in ids } + out)
        assertEquals(1000, s.entries.total()); assertEquals("cat_manteniment", s.entries.single().categoryId); assertEquals(17, s.mainCategories.size); assertEquals(1000, s.lines.single().cents)
    }

    @Test fun finalitzarCompra() {
        val s = with(listOf(ShoppingItem("a", Seeds.ACTIVE_LIST, name = "Pa", bought = true), ShoppingItem("b", Seeds.ACTIVE_LIST, name = "Llet"))); val out = Shopping.finish(s, s.activeList!!, true, 5)
        val l = out.filterIsInstance<ShoppingList>(); assertEquals(ListStatus.ARCHIVED, l[0].status); assertEquals(2, Shopping.planned(l[0]).size); assertEquals("Llet", out.filterIsInstance<ShoppingItem>().single().name); assertEquals(l[1].id, out.filterIsInstance<ShoppingItem>().single().listId)
    }

    @Test fun tiquetDespresDeFinalitzar() {
        val fin = date("12/03/2026").toEpochDay() * 86_400_000 + 1; val s0 = with(listOf(ShoppingItem("i0", Seeds.ACTIVE_LIST, name = "Patates", bought = true))); val out = Shopping.finish(s0, s0.activeList!!, true, fin)
        val s = snapshotOf(Seeds.all().filter { it.id != Seeds.ACTIVE_LIST } + s0.items + out); val d = ReceiptBuilder.draft(s, ReceiptParser.parse(rows(mercadona), s.stores, date("13/03/2026")), date("13/03/2026"), null)
        assertEquals(Seeds.ACTIVE_LIST, d.expense.listId); val saved = snapshotOf(Seeds.all().filter { it.id != Seeds.ACTIVE_LIST } + s0.items + out + ReceiptBuilder.build(s, d, emptySet(), null))
        val c = Shopping.compare(saved, saved.lists.first { it.status == ListStatus.ARCHIVED })!!; assertEquals(863, c.realCents); assertEquals(3, c.extra.size)
    }

    @Test fun alertes() {
        assertTrue(Alerts.build(base, date("20/03/2026")).isEmpty(), "sense dades no hi ha avisos inventats")
        val s = snapshotOf(Seeds.all().filter { it.id != Stats.FAMILY_BUDGET } + Budget(Stats.FAMILY_BUDGET, "Mensual", cents = 10000) + (1..10).flatMap { manual(base, 700, "cat_restaurants", "%02d/03/2026".format(it)) })
        val a = Alerts.build(s, date("10/03/2026")); assertTrue(a.any { it.key == "forecast" && "117 €" in it.text }, a.toString()); assertTrue(a.size <= 3)
    }

    @Test fun suggerimentDePlanificacio() {
        val e = Expense("e", ExpenseKind.RECEIPT, "store_lidl", 100, null, 500); assertEquals(Planning.URGENT, Stats.suggestPlanning(snapshotOf(Seeds.all() + e.copy("x", date = 98)), e, listOf(ExpenseLine("l", "e"))).planning)
        assertEquals(Planning.PLANNED, Stats.suggestPlanning(base, e, (1..12).map { ExpenseLine("l$it", "e") }).planning); assertEquals(Planning.NONE, Stats.suggestPlanning(base, e, listOf(ExpenseLine("l", "e"))).planning)
    }

    @Test fun exportacions() {
        val s = with(manual(base, 123456, "cat_oci", "10/03/2026", name = "Entrades; \"VIP\"")); val csv = Export.csv(s, s.entries); assertTrue("10/03/2026;" in csv && "1234,56" in csv && "\"Entrades; \"\"VIP\"\"\"" in csv)
        java.io.File(System.getProperty("java.io.tmpdir"), "tdc-test.xlsx").writeBytes(Export.xlsx(s, s.entries)); assertTrue(Export.monthly(s, Period.containing(date("10/03/2026"), 1), date("12/03/2026")).any { it.right == "1.234,56 €" })
    }
}
