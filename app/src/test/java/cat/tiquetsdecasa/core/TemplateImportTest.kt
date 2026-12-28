package cat.tiquetsdecasa.core

import org.junit.Test
import kotlin.test.*

class TemplateImportTest {
    private val base = Seeds.snapshot()
    private fun one(l: String) = TemplateImport.parse(listOf(l)).groups.single().items.single()
    private fun check(l: String, name: String, q: Double, u: MeasureUnit, sec: String? = null) { val i = runCatching { one(l) }.getOrElse { throw AssertionError("$l -> ${TemplateImport.parse(listOf(l))}") }; assertEquals(Triple(name, q, u), Triple(i.name, i.qty, i.unit), l); if (sec != null) assertEquals(sec, i.section, l) }

    @Test fun exemplesDeLaPeticio() {
        check("* Pit de pollastre 600 g", "Pit de pollastre", 600.0, MeasureUnit.G, "Carn, ous i xarcuteria"); check("* Ous 4 u", "Ous", 4.0, MeasureUnit.U, "Carn, ous i xarcuteria")
        check("* Llet normal 350 ml", "Llet normal", 350.0, MeasureUnit.ML, "Begudes i esmorzars"); check("* Mató 150 g", "Mató", 150.0, MeasureUnit.G, "Lactis i formatges")
    }

    @Test fun quantitatsIUnitats() {
        check("600 g de pit de pollastre", "Pit de pollastre", 600.0, MeasureUnit.G); check("4 ous", "Ous", 4.0, MeasureUnit.U); check("Patates: 1,5 kg.", "Patates", 1.5, MeasureUnit.KG); check("Aigua 50 cl", "Aigua", 500.0, MeasureUnit.ML)
        check("Arròs 1.200 g", "Arròs", 1200.0, MeasureUnit.G); check("Cogombres 1.125 kg", "Cogombres", 1.125, MeasureUnit.KG); check("Nata per cuinar al 20% 80 ml", "Nata per cuinar al 20%", 80.0, MeasureUnit.ML); check("Ous 21 (compra’n 24)", "Ous", 24.0, MeasureUnit.U)
        check("Iogurt natural 2 × 125 g", "Iogurt natural", 2.0, MeasureUnit.U); check("Llimona ½", "Llimona", .5, MeasureUnit.U); check("Pizza 4 formatges 400 g", "Pizza 4 formatges", 400.0, MeasureUnit.G); check("Julivert 1 manat", "Julivert", 1.0, MeasureUnit.BUNCH)
        check("PIT DE POLLASTRE 600 G", "Pit de pollastre", 600.0, MeasureUnit.G); check("Tomàquet triturat - 2 pots", "Tomàquet triturat", 2.0, MeasureUnit.JAR); check("Ous 1 dotzena", "Ous", 1.0, MeasureUnit.DOZEN); check("Oli d’oliva 430 g (aprox. 470 ml)", "Oli d'oliva", 430.0, MeasureUnit.G)
        one("Cafè 14 racions").let { assertEquals(14.0, it.qty); assertEquals("racions", it.notes) }; one("Sal al gust").let { assertEquals(0.0, it.qty); assertEquals("al gust", it.notes); assertFalse(it.doubt) }; assertTrue(one("Pa integral").doubt, "sense quantitat: cal revisar-lo, no inventar-la")
        assertEquals(listOf("Ceba tendra", "Julivert", "Anet"), TemplateImport.parse(listOf("Ceba tendra, julivert i anet 1 manat de cada")).groups.single().items.map { it.name })
    }

    @Test fun seccionsTitolIRepetits() {
        val d = TemplateImport.parseText("Llista de la setmana\n\nFRUITA\n- Pomes 6 u\n- Poma 2 u\n\nLactis:\nLlet 1 L\nLlet 500 ml\nCAFÈ 250 g\n\nPàgina 1\nRecordeu de mirar primer el que ja hi ha a la nevera.")
        val g = d.groups.single(); assertEquals("Llista de la setmana", g.name); assertEquals(listOf("Pomes" to 8.0, "Llet" to 1.5, "Cafè" to 250.0), g.items.map { it.name to it.qty }); assertEquals("Lactis i formatges", g.items[1].section); assertEquals(2, d.ignored.size, "res no desapareix sense avís")
        assertEquals(3, TemplateImport.parseText("llet 1 l, pa, 2 kg de patates").groups.single().items.size); assertTrue(TemplateImport.parseText("  \n ").groups.isEmpty())
    }

    @Test fun diesEnText() {
        val d = TemplateImport.parseText("DILLUNS\nEsmorzar\nOus 2 u\nLlet normal 350 ml\nSopar\nOus 2 u\nDimarts 5 de gener:\nPit de pollastre 600 g\nDIMECRES (cont.)\nMató 150 g\nDijous: ous 4 u, enciam 1 u")
        assertTrue(d.byDay); assertEquals(listOf("Dilluns", "Dimarts", "Dimecres", "Dijous"), d.groups.map { it.name }); assertEquals(4.0, d.groups[0].items.first { it.name == "Ous" }.qty); assertEquals(2, d.groups[0].items.size); assertEquals(2, d.groups[3].items.size)
        assertNull(TemplateImport.dayOf("Quantitats per a tot el menú de dilluns a diumenge")); assertNull(TemplateImport.dayOf("Compra de dilluns a divendres")); assertNull(TemplateImport.dayOf("Sopa de dilluns 250 ml"))
        assertEquals(listOf("Setmana 1 · Dilluns", "Setmana 2 · Dilluns"), TemplateImport.parseText("Setmana 1\nDilluns\nPa 1 u\nSetmana 2\nDilluns\nPa 2 u").groups.map { it.name })
    }

    /** Pàgina simulada: (x, y, text), amb les quantitats en un fragment a part, com en un PDF. */
    private fun page(vararg t: Triple<Int, Int, String>) = t.flatMap { (x, y, s) -> var cx = x; s.split(" ").map { w -> OcrWord(w, cx, y, cx + w.length * 60, y + 100).also { cx += w.length * 60 + 40 } } }
    private fun col(x: Int, y0: Int, head: String, vararg p: Pair<String, String>) = arrayOf(Triple(x, y0, head)) + p.flatMapIndexed { i, (n, q) -> listOf(Triple(x, y0 + 200 * (i + 1), n), Triple(x + 2300 - q.length * 60, y0 + 200 * (i + 1), q)) }
    private val a = arrayOf("Pit de pollastre" to "600 g", "Ous" to "4 u", "Llet normal" to "350 ml"); private val b = arrayOf("Mató" to "150 g", "Ous" to "2 u", "Pa integral" to "80 g")

    @Test fun pdfAmbTargetesPerDiaEnDuesColumnes() {
        val w = page(*col(300, 500, "Dilluns", *a), *col(3000, 510, "Dimarts", *b), *col(300, 1500, "Dimecres", *b), *col(3000, 1530, "Dijous", *a))
        val d = TemplateImport.parse(PageLayout.lines(w)); assertEquals(setOf("Dilluns", "Dimarts", "Dimecres", "Dijous"), d.groups.map { it.name }.toSet()); d.groups.forEach { assertEquals(3, it.items.size, it.toString()) }
        assertEquals(listOf("Pit de pollastre", "Ous", "Llet normal"), d.groups.first { it.name == "Dilluns" }.items.map { it.name }); assertEquals(150.0, d.groups.first { it.name == "Dimarts" }.items[0].qty)
    }

    @Test fun pdfAmbDiesQueOcupenTotaLAmplada() {
        fun two(y: Int, d: String, q: Int) = page(Triple(300, y, d)) + page(*(0..2).flatMap { i -> listOf(Triple(300, y + 200 + 200 * i, a[i].first), Triple(2200, y + 200 + 200 * i, a[i].second), Triple(3000, y + 200 + 200 * i, listOf("Arròs", "Enciam", "Gouda")[i]), Triple(5000, y + 200 + 200 * i, "$q g")) }.toTypedArray())
        val d = TemplateImport.parse(PageLayout.lines(two(500, "DILLUNS", 100) + two(1500, "DIMARTS", 200))); assertEquals(listOf("Dilluns", "Dimarts"), d.groups.map { it.name }); d.groups.forEach { assertEquals(6, it.items.size) }; assertEquals(200.0, d.groups[1].items.first { it.name == "Gouda" }.qty)
    }

    @Test fun columnaAmbPocsProductes() {
        fun block(x: Int, y: Int, t: String, vararg p: Pair<String, String>) = arrayOf(Triple(x, y, t)) + p.flatMapIndexed { i, (n, q) -> listOf(Triple(x + 160, y + 250 * (i + 1), n), Triple(x + 2600 - q.length * 60, y + 250 * (i + 1), q)) }
        val w = page(Triple(270, 300, "Dimarts"), *block(340, 1000, "Fruita i verdura", "Patates" to "250 g", "Enciam" to "30 g"), *block(3120, 1000, "Lactis i formatges", "Mató" to "150 g"))
        val g = TemplateImport.parse(PageLayout.lines(w)).groups.single(); assertEquals(listOf("Patates" to "Fruita i verdura", "Enciam" to "Fruita i verdura", "Mató" to "Lactis i formatges"), g.items.map { it.name to it.section })
    }

    @Test fun setmanaSenceraDeDiesUnSotaLAltre() {
        val names = listOf("Dilluns", "Dimarts", "Dimecres", "Dijous", "Divendres", "Dissabte", "Diumenge")
        val d = TemplateImport.parse(names.chunked(3).flatMap { pg -> PageLayout.lines(page(*pg.flatMapIndexed { i, n -> col(300, 300 + i * 1000, n, *a).toList() }.toTypedArray())) }); assertEquals(names, d.groups.map { it.name }); assertTrue(d.groups.all { it.items.size == 3 })
        val out = TemplateImport.toEntities(base, d.groups.map { if (it.name == "Dijous") it.copy(include = false) else it }); assertEquals(6, out.filterIsInstance<Template>().size); assertEquals(18, out.filterIsInstance<TemplateItem>().size)
        val s = snapshotOf(Seeds.all() + out); assertEquals(base.templateItems, s.templateItems.filter { it.templateId in setOf(Seeds.WEEKLY, Seeds.HOUSE) }, "les plantilles existents no canvien"); assertEquals("Dilluns (2)", TemplateImport.toEntities(s, d.groups.take(1)).filterIsInstance<Template>().single().name)
    }

    private fun two(): Pair<Snapshot, List<String>> { val out = TemplateImport.toEntities(base, TemplateImport.parseText("Dilluns\nPit de pollastre 600 g\nOus 4 u\nLlet normal 350 ml\nEnciam 1 u\nSal al gust\nDimarts\npit de pollastre 0,5 kg\nOu 2 u\nLlet normal 1 L\nEnciam 110 g\nSal al gust\nMató 150 g").groups); return snapshotOf(Seeds.all() + out) to out.filterIsInstance<Template>().map { it.id } }

    @Test fun combinarPlantillesSumaSenseDuplicar() {
        val (s, ids) = two(); val c = Shopping.combineTemplates(s, ids); fun g(n: String) = c.filter { TextMatch.key(it.item.name) == TextMatch.key(n) }
        assertEquals(1.1 to MeasureUnit.KG, g("Pit de pollastre").single().item.let { it.qty to it.unit }); assertEquals(6.0, g("Ous").single().item.qty); assertEquals(1.35 to MeasureUnit.L, g("Llet normal").single().item.let { it.qty to it.unit }); assertEquals(listOf("Dilluns", "Dimarts"), g("Ous").single().sources)
        assertEquals(2, g("Enciam").size, "1 u i 110 g no es poden sumar"); assertTrue(g("Enciam").all { it.mixed }); assertEquals(1, g("Sal").size)
        // Llista nova: arxiva l'actual i conté una sola línia per producte.
        val s2 = snapshotOf(Seeds.all().filter { it.id != Seeds.ACTIVE_LIST } + s.templates.filter { it.id in ids } + s.templateItems.filter { it.templateId in ids } + Shopping.startNew(s, c.map { it.item }, "me", 5)); assertEquals(c.size, s2.itemsOf(s2.activeList!!.id).size); assertEquals(1, s2.lists.count { it.status == ListStatus.ARCHIVED })
        // Sumar a la compra que ja hi ha.
        val cur = s.copy(items = listOf(ShoppingItem("o", Seeds.ACTIVE_LIST, name = "Ous", qty = 1.0), ShoppingItem("e", Seeds.ACTIVE_LIST, name = "Enciam", qty = 1.0)))
        val r = Shopping.applyTemplate(cur, Seeds.ACTIVE_LIST, c.map { it.item }, Shopping.OnDuplicate.SUM, "me", 6); assertEquals(7.0, r.single { it.id == "o" }.qty); assertEquals(2.0, r.single { it.id == "e" }.qty); assertEquals(110.0, r.single { it.name == "Enciam" && it.id != "e" }.qty); assertEquals(c.size, r.size)
        assertTrue(Shopping.combineTemplates(s, listOf(Seeds.WEEKLY)).none { it.item.optional })
    }

    @Test fun rebostINotes() {
        val d = TemplateImport.parseText("COMPRA FAMILIAR / 3 PERSONES 01 / 07\nDilluns\nOus 3 u\nComprova el rebost\nSal · Pebre · Eritritol o estèvia\nBegudes de la nena\nColaCao al matí i dos sucs. Si esmorza suc, resta 200 ml de llet.\nKeto opcional · Si té molta gana, tria una ració\n30 g de formatge, 100 g de mató, 1 ou o 10–15 g de fruits secs.\nCarn en cru · Pasta en sec")
        val g = d.groups.single(); assertEquals(listOf("Ous", "Sal", "Pebre", "Eritritol o estèvia"), g.items.map { it.name }); assertEquals(listOf(true, false, false, false), g.items.map { it.enabled }); assertTrue(d.ignored.any { "30 g" in it }, "el que és opcional no s'afegeix sol")
        assertEquals(2, TemplateImport.parseText("Ous 4 u · Llet 1 L").groups.single().items.size)
    }

    @Test fun codificacions() { val t = "Mató 150 g"; for (b in listOf(t.toByteArray(), "\uFEFF$t".toByteArray(), byteArrayOf(-1, -2) + t.toByteArray(Charsets.UTF_16LE), t.toByteArray(charset("windows-1252")))) assertEquals(t, TemplateImport.decode(b)) }

    @Test fun se_sincronitzen() {
        val x = MemStore("dona"); val y = MemStore("home"); val r = MemRemote(); var cx: String? = null; var cy: String? = null
        fun sync() = blocking { cx = SyncEngine(x, r, x.clock).sync(cx).cursor; cy = SyncEngine(y, r, y.clock).sync(cy).cursor; cx = SyncEngine(x, r, x.clock).sync(cx).cursor }
        x.save(TemplateImport.toEntities(x.snapshot(), TemplateImport.parseText("Dilluns\nOus 4 u\nDimarts\nMató 150 g").groups)); sync(); val s = y.snapshot(); assertEquals(4, s.templates.size); val i = s.templateItems.single { it.name == "Mató" && it.qty == 150.0 }; y.save(i.copy(qty = 200.0)); y.save(s.templates.single { it.name == "Dilluns" }.copy(deleted = true)); sync()
        assertEquals(200.0, x.snapshot().templateItems.single { it.id == i.id }.qty); assertEquals(3, x.snapshot().templates.size); assertEquals(x.entities().sortedBy { it.id }, y.entities().sortedBy { it.id })
    }
}
