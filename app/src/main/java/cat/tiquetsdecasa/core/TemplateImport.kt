package cat.tiquetsdecasa.core

import kotlin.math.abs

/** Reconstrueix el text d'una pàgina a partir de la posició de les paraules, respectant columnes i targetes per dia. */
object PageLayout {
    private class Seg(val words: List<OcrWord>) {
        val left = words.minOf { it.left }; val top = words.minOf { it.top }; val bottom = words.maxOf { it.bottom }; val height = words.map { it.bottom - it.top }.sorted()[words.size / 2].coerceAtLeast(1)
        val text = words.joinToString(" ") { it.text }
        var column = 0
    }

    fun lines(words: List<OcrWord>): List<String> {
        val clean = words.filter { w -> w.text.any { it.isLetterOrDigit() } || w.text in setOf("·", "×", "x", "½", "¼", "/", "-", "–", ",") }
        if (clean.isEmpty()) return emptyList()
        val segs = Rows.group(clean).flatMap { r -> split(r.sortedBy { it.left }) }
        val h = segs.map { it.height }.sorted()[segs.size / 2]
        // Una columna comença on s'alineen a l'esquerra diversos noms. Les quantitats, alineades a la dreta, no en creen cap.
        // El títol d'un bloc comença una mica més a l'esquerra que els seus productes (on hi ha la casella): compten junts.
        class Start(val x: Int) { var n = 0; var titled = false }
        val starts = mutableListOf<Start>(); val names = segs.filter { isName(it.text) }
        names.sortedBy { it.left }.forEach { g -> val st = starts.lastOrNull()?.takeIf { g.left - it.x <= 3 * h } ?: Start(g.left).also { starts += it }; st.n++; if (TemplateImport.isTitle(g.text)) st.titled = true }
        // Amb un títol de secció o de dia n'hi ha prou amb un producte; si no, cal que es repeteixi.
        val cols = starts.filter { it.n >= maxOf(3, names.size / 12) || it.titled && it.n >= 2 }.map { it.x }.ifEmpty { listOf(segs.minOf { it.left }) }
        // Un sagnat dins de la mateixa columna no n'és una de nova: ha d'haver-hi text de l'anterior a la mateixa alçada.
        val real = cols.filterIndexed { i, x -> i == 0 || x - cols[i - 1] > 6 * h }
        segs.forEach { s -> s.column = real.indexOfLast { s.left >= it - h }.coerceAtLeast(0) }
        fun read(l: List<Seg>) = real.indices.flatMap { c -> Rows.group(l.filter { it.column == c }.flatMap { it.words }).sortedBy { r -> r.minOf { it.top } }.map { r -> r.sortedBy { it.left }.joinToString(" ") { it.text } } }
        val heads = segs.filter { TemplateImport.dayOf(it.text) != null }
        // Si els títols de dia són tots a la primera columna, abracen tota l'amplada: es llegeix franja per franja.
        return if (real.size > 1 && heads.isNotEmpty() && heads.all { it.column == 0 }) {
            val cuts = listOf(Int.MIN_VALUE) + heads.map { it.top - it.height / 2 }.sorted() + Int.MAX_VALUE
            cuts.zipWithNext().flatMap { (a, b) -> read(segs.filter { it.top in a until b }) }
        } else read(segs)
    }

    private fun split(r: List<OcrWord>): List<Seg> {
        val out = mutableListOf(mutableListOf(r.first()))
        r.drop(1).forEach { w -> val p = out.last().last(); if (w.left - p.right > 1.1 * maxOf(w.bottom - w.top, p.bottom - p.top)) out += mutableListOf(w) else out.last() += w }
        return out.map { Seg(it) }
    }
    private fun isName(t: String) = t.first().isLetter() && t.count { it.isLetter() } >= 2 && !TemplateImport.isFreeAmount(t)
}

/** Converteix una llista escrita, un TXT o un PDF en una o més plantilles per revisar. No desa res. */
object TemplateImport {
    data class Item(val id: String, val name: String, val qty: Double, val unit: MeasureUnit, val section: String, val notes: String = "", /** Desmarcat: queda a la plantilla però no s'afegeix sol a la compra. */ val enabled: Boolean = true, /** Convé revisar-lo (p. ex. sense quantitat). */ val doubt: Boolean = false)
    data class Group(val id: String, val name: String, val items: List<Item>, val include: Boolean = true)
    /** [ignored]: línies que no semblen productes. Es mostren perquè res no desaparegui sense avís. */
    data class Draft(val groups: List<Group>, val ignored: List<String>, val byDay: Boolean)

    const val PANTRY = "comprova el rebost"
    private val days = mapOf("dilluns" to "Dilluns", "dimarts" to "Dimarts", "dimecres" to "Dimecres", "dijous" to "Dijous", "divendres" to "Divendres", "dissabte" to "Dissabte", "diumenge" to "Diumenge",
        "lunes" to "Dilluns", "martes" to "Dimarts", "miercoles" to "Dimecres", "jueves" to "Dijous", "viernes" to "Divendres", "sabado" to "Dissabte", "domingo" to "Diumenge")
    private val meals = setOf("esmorzar", "mig mati", "dinar", "berenar", "sopar", "desayuno", "almuerzo", "comida", "merienda", "cena", "snack", "apats", "ressopo")
    private val headers: Map<String, String> = mapOf(
        "Fruita i verdura" to "fruita|verdura|verdures|fruites|fruita i verdures|fruites i verdures|hortalisses|verdures i hortalisses|fruta|frutas y verduras|fruta y verdura", "Carn, ous i xarcuteria" to "carn|carns|carnisseria|xarcuteria|carn i ous|carn i xarcuteria|proteines|proteina|carne|carnes",
        "Peix" to "peix|peixos|peixateria|peix i marisc|pescado", "Pa i preparats" to "pa|fleca|forn|pa i cereals|panaderia", "Lactis i formatges" to "lactis|formatges|lactis i ous|lactics|lacteos", "Begudes i esmorzars" to "begudes|esmorzars|bebidas",
        "Rebost i llegums" to "rebost|llegums|despensa|pasta i arros|conserves|cereals i llegums|secs", "Congelats" to "congelats|congelados", "Neteja de la llar" to "neteja|limpieza", "Higiene personal" to "higiene", "Altres" to "altres|otros|varis|diversos",
    ).flatMap { (s, w) -> w.split("|").map { it to s } }.toMap() + Sections.all.associateBy { TextMatch.norm(it) }
    /** Paraules de recompte sense unitat pròpia: es compten per unitats i la paraula queda com a nota. */
    private val counters = "pans racions racio cabeca cabeces llesca llesques rodanxa rodanxes fulla fulles dent dents grapat grapats cullerada cullerades culleradeta culleradetes rajoli polsim peca peces tall talls filet filets barra barres raciones lonchas rebanadas".split(" ").toSet()
    private val noise = Regex("\\b(persones|personas|persona|kcal|calories|pagina|proteines \\d|producte quantitat|quantitat)\\b|^\\d+ (de|/) \\d+$|^https?|^www ")
    private const val NUM = "\\d+(?:[.,]\\d+)?(?:/\\d+)?|[½¼¾]"
    private val amount = Regex("(?<![\\p{L}\\d.,])($NUM)\\s*(?:[x×]\\s*($NUM)\\s*)?(\\p{L}+(?:·\\p{L}+)?)?", RegexOption.IGNORE_CASE)
    private val free = Regex("^(al gust|a gust|opcional|una mica|un polsim|quantitat al gust|al gusto|c s)$")

    fun isTitle(t: String) = header(t) != null || dayOf(t) != null
    fun isFreeAmount(t: String) = free.matches(TextMatch.norm(t))

    /** Nom del dia si la línia és un títol de dia ("DILLUNS", "Dimarts 5 de gener", "Llista de dimecres", "Dia 3"). */
    fun dayOf(line: String): String? {
        val t = TextMatch.norm(line); val w = t.split(" ").filter { it.isNotEmpty() }
        Regex("^(?:dia|day) (\\d{1,2})$").find(t)?.let { return "Dia ${it.groupValues[1]}" }
        val found = w.filter { it in days }
        if (found.isEmpty() || w.size > 7 || Regex("(${days.keys.joinToString("|")}) (a|al|fins a|hasta) (${days.keys.joinToString("|")})").containsMatchIn(t)) return null
        val allowed = setOf("llista", "compra", "menu", "de", "del", "la", "per", "a", "al", "dia", "i", "y", "e", "lista", "productes", "cont", "continuacio") + Dates.months.map { TextMatch.norm(it) }
        if (w.any { it !in days && it !in allowed && !it.matches(Regex("\\d{1,4}")) }) return null
        return found.map { days.getValue(it) }.distinct().joinToString(" i ")
    }

    private fun num(s: String): Double? = when (s) { "½" -> .5; "¼" -> .25; "¾" -> .75; else -> Units.parseQty(s) }

    private class Parsed(val name: String, val qty: Double, val unit: MeasureUnit, val notes: String, val doubt: Boolean)

    private fun unit(word: String, q: Double, raw: String): Pair<Double, MeasureUnit>? {
        val w = TextMatch.fold(word)
        if (w == "cl") return q * 10 to MeasureUnit.ML
        if (w == "dl") return q * 100 to MeasureUnit.ML
        val u = ShoppingText.unitOf(w) ?: return null
        // "1.200 g" són mil dos-cents grams; "1.125 kg" és un quilo i escaig.
        val v = if (u in setOf(MeasureUnit.G, MeasureUnit.ML) && Regex("\\d{1,3}\\.\\d{3}").matches(raw)) raw.replace(".", "").toDouble() else q
        return v to u
    }

    /** Una línia de producte, amb la quantitat davant o darrere. null si no en té cap i no sembla un producte. */
    private fun product(raw: String): List<Parsed>? {
        val t = raw.trim().replace('’', '\'').replace(Regex("^(?:[-–—*•·▪◦○●✓✔☐☑□>]|\\[[ xX]?]|\\d{1,2}[.)]\\s)\\s*"), "").replace(Regex("\\s+"), " ").trim()
        if (t.count { it.isLetter() } < 2) return null
        if (t.first().isDigit() || t.first() in "½¼¾") {
            val m = amount.find(t)
            // "350 cl d'aigua", "½ kg de…" o "2 × 125 g de…": formes que el lector ràpid de la llista no cobreix.
            if (m != null && m.range.first == 0 && m.groupValues[3].isNotEmpty()) {
                val q = num(m.groupValues[1]); val rest = t.substring(m.range.last + 1).trim().replace(Regex("^(?:de |d')", RegexOption.IGNORE_CASE), "")
                val u = q?.let { unit(m.groupValues[3], it, m.groupValues[1]) }
                if (q != null && u != null && rest.count { it.isLetter() } >= 2) return listOf(if (m.groupValues[2].isNotEmpty()) Parsed(cap(rest), q, MeasureUnit.U, "de ${m.groupValues[2]} ${m.groupValues[3]}", false) else Parsed(cap(rest), u.first, u.second, "", false))
            }
            return ShoppingText.line(t)?.let { listOf(Parsed(it.name, it.qty, it.unit, "", !it.hasQty)) }
        }
        val hit = amount.findAll(t).firstOrNull { m ->
            if (m.range.first == 0) return@firstOrNull false
            val after = t.substring(m.range.last + 1).trimStart(); val w = m.groupValues[3]
            if (after.startsWith("%")) false
            else if (w.isEmpty()) after.isEmpty() || after.first() in "(·,;*"
            else ShoppingText.unitOf(TextMatch.fold(w)) != null || TextMatch.fold(w) in counters || TextMatch.fold(w) in setOf("cl", "dl")
        }
        if (hit == null) {
            val f = Regex("^(.+?)[\\s:,(–-]+(al gust|a gust|al gusto|opcional)\\)?\\.?$", RegexOption.IGNORE_CASE).find(t)
            return listOf(if (f != null) Parsed(name(f.groupValues[1]), 0.0, MeasureUnit.U, f.groupValues[2].lowercase(), false) else Parsed(name(t), 0.0, MeasureUnit.U, "", true))
        }
        val nm = name(t.substring(0, hit.range.first)); if (nm.count { it.isLetter() } < 2) return null
        val q = num(hit.groupValues[1]) ?: return null; val w = hit.groupValues[3]; val tail = t.substring(hit.range.last + 1).trim().trim('·', ',', ';', '.', '*').trim()
        val conv = if (w.isEmpty()) null else unit(w, q, hit.groupValues[1])
        val buy = Regex("compra'?n?e?(?:'n)?\\s+(\\d+)", RegexOption.IGNORE_CASE).find(tail)?.groupValues?.get(1)?.toDoubleOrNull()
        val note = tail.removeSurrounding("(", ")")
        val p = when {
            buy != null -> Parsed(nm, buy, conv?.second ?: MeasureUnit.U, "en calen ${Units.qty(q)}", false)
            hit.groupValues[2].isNotEmpty() -> Parsed(nm, q, MeasureUnit.U, "de ${hit.groupValues[2]} $w".trim() + if (note.isEmpty()) "" else " · $note", false)
            conv != null -> Parsed(nm, conv.first, conv.second, note, false)
            else -> Parsed(nm, q, MeasureUnit.U, listOf(w, note).filter { it.isNotBlank() }.joinToString(" · "), false)
        }
        // "Ceba tendra, julivert i anet: 1 manat de cada" són tres productes.
        if (Regex("^de cada( un| una)?$").matches(TextMatch.norm(note))) return nm.split(Regex(",| i ")).map { it.trim() }.filter { it.length > 1 }.map { Parsed(cap(it), p.qty, p.unit, "", false) }
        return listOf(p)
    }
    private fun name(s: String) = cap(s.trim().trim(':', ',', '-', '–', '—', '.', '(', '·', '|', '=', '…', '_', '/').trim())
    private fun cap(s: String): String { val x = if (s.length > 3 && s.none { it.isLowerCase() }) s.lowercase() else s; return x.replaceFirstChar { it.uppercase() } }

    private fun header(raw: String): String? {
        val n = TextMatch.norm(raw); if (raw.any { it.isDigit() } || n !in headers) return null
        val strong = raw.trim().endsWith(":") || raw.none { it.isLowerCase() } || " " in n
        return if (strong) headers[n] else null
    }

    fun parse(lines: List<String>, defaultName: String = "Plantilla nova"): Draft {
        class G(val name: String, var section: String? = null, val items: MutableList<Item> = mutableListOf())
        val groups = LinkedHashMap<String, G>(); val ignored = mutableListOf<String>()
        var title: String? = null; var week: String? = null; var g: G? = null; val before = G("")
        var lastBare: Pair<G, Item>? = null
        fun current() = g ?: before
        var rejected = false; var pantry = false
        fun reject(l: String) {
            rejected = true
            // Un títol sense quantitat just abans d'una frase és l'encapçalament d'una nota, no un producte.
            lastBare?.let { (x, i) -> if (x.items.lastOrNull()?.id == i.id) { x.items.removeAt(x.items.lastIndex); ignored += i.name } }; lastBare = null; ignored += l
        }
        fun handle(line: String) {
            val l = line.trim(); val n = TextMatch.norm(l); if (n.isEmpty()) return
            val continues = rejected && l.first().isLowerCase(); rejected = false
            // La continuació d'una frase descartada també ho és.
            if (continues) { reject(l); return }
            val parts = l.split("·", " | ").map { it.trim() }.filter { it.isNotEmpty() }
            if (pantry) {
                // "Comprova el rebost: Sal · Pebre…": s'importen desmarcats, perquè potser ja en teniu a casa.
                pantry = false
                if (parts.size > 1 || header(l) == null && dayOf(l) == null && product(l)?.all { it.qty == 0.0 } == true && !l.endsWith(".")) {
                    parts.flatMap { if (parts.size == 1) splitList(it) else listOf(it) }.forEach { x -> current().items += Item(Ids.new(), name(x), 0.0, MeasureUnit.U, "Rebost i llegums".takeIf { Sections.guess(x) == "Altres" } ?: Sections.guess(x), PANTRY, enabled = false) }
                    lastBare = null; return
                }
            }
            if (Regex("^(comprova|comproveu|revisa|reviseu|mira|mireu|revisar|comprovar)\\b.*\\b(rebost|casa|despensa)$").matches(n)) { pantry = true; lastBare = null; return }
            // "Ous 4 u · Llet 1 L" són dos productes; "4 pans · 360 g" no.
            if (parts.size > 1 && parts.all { p -> p.split(" ").count { w -> w.count { it.isLetter() } >= 3 && ShoppingText.unitOf(TextMatch.fold(w)) == null && TextMatch.fold(w) !in counters } > 0 } && l.none { it.isDigit() }.not() && parts.count { p -> p.any { it.isDigit() } } * 2 >= parts.size) { parts.forEach { handle(it) }; return }
            if (parts.size > 1 && l.none { it.isDigit() }) { reject(l); return }
            Regex("^setmana (\\d+)$").find(n)?.let { week = "Setmana ${it.groupValues[1]}"; lastBare = null; return }
            dayOf(l)?.let { d -> val nm = week?.let { "$it · $d" } ?: d; g = groups.getOrPut(nm) { G(nm) }.also { it.section = null }; lastBare = null; return }
            // "Dilluns: pit de pollastre 600 g, ous 4 u"
            Regex("^(\\p{L}+)\\s*[:|–-]\\s*(.+)$").find(l)?.let { m -> if (TextMatch.norm(m.groupValues[1]) in days) { handle(m.groupValues[1]); splitList(m.groupValues[2]).forEach { handle(it) }; return } }
            header(l)?.let { current().section = it; lastBare = null; return }
            if (n in meals) { current().section = null; lastBare = null; return }
            if (title == null && before.items.isEmpty() && groups.isEmpty() && Regex("^(la |el |nova )?(llista|compra|menu|plantilla|lista)\\b|\\bsetmanal\\b").containsMatchIn(n) && amount.findAll(l).none { ShoppingText.unitOf(TextMatch.fold(it.groupValues[3])) != null }) { title = name(l.replace(Regex("\\s+\\d+\\s.*$"), "")); return }
            if (noise.containsMatchIn(n)) { reject(l); return }
            val p = product(l)
            val words = p?.maxOfOrNull { TextMatch.norm(it.name).split(" ").size } ?: 99; val noteWords = p?.maxOfOrNull { TextMatch.norm(it.notes).split(" ").size } ?: 0
            val bare = p?.all { it.doubt || it.notes == "opcional" } == true
            if (p == null || words > 10 || noteWords > 5 || p.any { ". " in it.name } || (bare && (words > 6 || l.endsWith(".")))) { reject(l); return }
            val t = current()
            p.forEach { x -> t.items += Item(Ids.new(), x.name, x.qty, x.unit, t.section ?: Sections.guess(x.name), x.notes, doubt = x.doubt) }
            lastBare = if (bare) t to t.items.last() else null
        }
        lines.forEach { raw -> if (raw.isNotBlank()) handle(raw.replace('\u00a0', ' ').replace('\t', ' ')) }
        val main = title ?: defaultName
        val out = buildList {
            if (before.items.isNotEmpty()) add(Group(Ids.new(), if (groups.isEmpty()) main else "$main (sense dia)", merge(before.items)))
            groups.values.filter { it.items.isNotEmpty() }.forEach { add(Group(Ids.new(), it.name, merge(it.items))) }
        }
        return Draft(out, ignored.filter { x -> x.count { it.isLetter() } > 1 }.distinctBy { TextMatch.norm(it).replace(Regex("\\d+"), "").trim() }, groups.values.count { it.items.isNotEmpty() } > 1)
    }

    private fun splitList(t: String) = t.split(Regex(";|,(?!\\d)")).map { it.trim() }.filter { it.isNotEmpty() }

    /** Text enganxat o d'un fitxer. Una sola línia amb comes també és una llista. */
    fun parseText(text: String, defaultName: String = "Plantilla nova"): Draft {
        val l = text.lines().filter { it.isNotBlank() }
        return parse(if (l.size == 1 && dayOf(l[0]) == null && !Regex("^\\p{L}+\\s*:").containsMatchIn(l[0])) splitList(l[0]) else l, defaultName)
    }

    /** Accepta UTF-8 (amb BOM o sense), UTF-16 i els fitxers antics de Windows. */
    fun decode(b: ByteArray): String {
        fun at(i: Int) = b.getOrNull(i)?.toInt()?.and(0xFF)
        if (at(0) == 0xFF && at(1) == 0xFE) return String(b, 2, b.size - 2, Charsets.UTF_16LE)
        if (at(0) == 0xFE && at(1) == 0xFF) return String(b, 2, b.size - 2, Charsets.UTF_16BE)
        return try { Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(b)).toString().removePrefix("\uFEFF") } catch (e: java.nio.charset.CharacterCodingException) { String(b, charset("windows-1252")) }
    }

    /** Suma els productes repetits dins de la mateixa plantilla. */
    private fun merge(l: List<Item>): List<Item> = Shopping.combine(l.map { TemplateItem(it.id, "", it.name, it.section, it.qty, it.unit, it.notes, enabled = it.enabled) }).let { m -> val by = l.associateBy { it.id }
        m.map { c -> by.getValue(c.item.id).copy(qty = c.item.qty, unit = c.item.unit, notes = c.item.notes, enabled = c.item.enabled, doubt = c.item.qty == 0.0 && by.getValue(c.item.id).doubt) } }

    /** Totes les plantilles del borrador en una de sola. */
    fun joined(d: Draft, name: String): Group = Group(Ids.new(), name, merge(d.groups.flatMap { it.items }))

    /** Entitats per desar. No canvia cap plantilla existent: si el nom ja hi és, hi afegeix un número. */
    fun toEntities(s: Snapshot, groups: List<Group>): List<Synced> {
        val used = s.templates.map { TextMatch.norm(it.name) }.toMutableSet(); var sort = (s.templates.maxOfOrNull { it.sort } ?: 0) + 1
        return groups.filter { it.include && it.items.isNotEmpty() }.flatMap { g ->
            val base = g.name.trim().ifBlank { "Plantilla" }; var name = base; var n = 2
            while (!used.add(TextMatch.norm(name))) name = "$base (${n++})"
            val t = Template(Ids.new(), name, sort++)
            listOf<Synced>(t) + g.items.withIndex().sortedWith(compareBy({ Sections.order(it.value.section) }, { it.index })).mapIndexed { i, (_, x) -> TemplateItem(Ids.new(), t.id, x.name.trim(), x.section, x.qty, x.unit, x.notes, enabled = x.enabled, sort = i) }
        }
    }
}
