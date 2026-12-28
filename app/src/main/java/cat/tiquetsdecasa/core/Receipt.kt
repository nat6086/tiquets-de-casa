package cat.tiquetsdecasa.core

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToLong

/** Paraula reconeguda per l'OCR amb la seva posició (píxels) i confiança (0..1). */
data class OcrWord(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int, val confidence: Float = 1f)
data class TextRow(val text: String, val confidence: Float = 1f)

object Rows {
    /** Reconstrueix les files: l'OCR separa la columna de noms de la de preus. Tolera una lleu inclinació. */
    fun build(words: List<OcrWord>): List<TextRow> =
        group(words).sortedBy { r -> r.map { it.top }.average() }.map { r -> r.sortedBy { it.left }.let { l -> TextRow(l.joinToString(" ") { it.text }, l.minOf { it.confidence }) } }

    fun group(words: List<OcrWord>): List<List<OcrWord>> {
        if (words.isEmpty()) return emptyList()
        val rows = mutableListOf<MutableList<OcrWord>>()
        for (w in words.sortedBy { (it.top + it.bottom) / 2 }) {
            val cy = (w.top + w.bottom) / 2.0
            val h = (w.bottom - w.top).coerceAtLeast(1)
            // Es compara amb la paraula de la fila més propera en horitzontal, no amb la mitjana.
            val row = rows.takeLast(4).filter { r ->
                val n = r.minBy { o -> maxOf(o.left - w.right, w.left - o.right, 0) }
                abs((n.top + n.bottom) / 2.0 - cy) < 0.5 * minOf(h, (n.bottom - n.top).coerceAtLeast(1)) && r.none { o -> minOf(o.right, w.right) - maxOf(o.left, w.left) > 0.5 * minOf(o.right - o.left, w.right - w.left) }
            }.minByOrNull { r -> abs(r.map { (it.top + it.bottom) / 2.0 }.average() - cy) }
            if (row != null) row += w else rows += mutableListOf(w)
        }
        return rows
    }

    /** Uneix les fotografies d'un tiquet llarg i elimina les files repetides per l'encavalcament. */
    fun merge(pages: List<List<TextRow>>): List<TextRow> = pages.filter { it.isNotEmpty() }.reduceOrNull { a, b ->
        fun eq(x: TextRow, y: TextRow): Boolean { val p = TextMatch.norm(x.text); val q = TextMatch.norm(y.text); return p == q || (p.length > 8 && similarity(p, q) >= 0.85) }
        val max = minOf(a.size, b.size, 40)
        val n = (max downTo 2).firstOrNull { k -> (0 until k).count { eq(a[a.size - k + it], b[it]) } >= k * 0.8 && eq(a.last(), b[k - 1]) } ?: 0
        a + b.drop(n)
    }.orEmpty()

    private fun similarity(a: String, b: String): Double {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) { val cur = IntArray(b.length + 1); cur[0] = i; for (j in 1..b.length) cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1); prev = cur }
        return 1 - prev[b.length].toDouble() / maxOf(a.length, b.length)
    }
}

data class ParsedLine(
    val name: String, val cents: Long, val qty: Double = 1.0, val unit: MeasureUnit = MeasureUnit.U, val unitCents: Long? = null, val kind: LineKind = LineKind.PRODUCT,
    val netQty: Double? = null, val netUnit: MeasureUnit? = null, val low: Boolean = false, /** Índex de la línia a què s'aplica un descompte. */ val discountFor: Int? = null,
)
data class ParsedReceipt(val storeId: String?, val parser: String, val date: LocalDate?, val minute: Int?, val lines: List<ParsedLine>, val total: Long?,
    /** El total està confirmat per una altra dada del tiquet (la suma de línies, el pagament menys el canvi, la targeta o l'IVA). */ val totalSure: Boolean = false) {
    val sum get() = lines.sumOf { it.cents }
    val difference get() = total?.let { it - sum }
    val warnings: List<String> get() = buildList {
        if (storeId == null) add("No s'ha reconegut l'establiment.")
        if (date == null) add("No s'ha trobat la data.")
        if (total == null) add("No s'ha trobat el total.")
        else if (difference != 0L) add("Les línies sumen ${Money.format(sum)} i el total és ${Money.format(total)}: hi ha ${Money.format(abs(difference!!))} de diferència.")
        lines.count { it.low }.let { if (it > 0) add("$it línies amb baixa confiança. Reviseu-les.") }
    }
}

/** Particularitats de cada cadena. La resta fa servir el genèric. */
private data class Profile(val name: String, /** Cada producte comença amb el nombre d'unitats. */ val leadingQty: Boolean)

object ReceiptParser {
    private val profiles = mapOf("store_mercadona" to Profile("Mercadona", true), "store_lidl" to Profile("Lidl", false))
    private const val P = "[-−]?\\s?\\d{1,4}(?:[.]\\d{3})?\\s?[,.]\\s?\\d{2}\\s?-?"
    private val endPrice = Regex("(?:^|\\s)($P)\\s*(?:€|EUR|eur)?\\s*(?:[A-H*]|\\d{1,2}\\s?%)?\\s*$")
    private val weight = Regex("(\\d{1,3}\\s?[.,]\\s?\\d{2,3})\\s*(kg|l|lt|litres|litros)\\b\\.?\\s*[xX*×]?\\s*(\\d{1,4}\\s?[.,]\\s?\\d{2,3})\\s*(?:€|EUR|eur)?\\s*/?\\s*(?:kg|l|lt)?", RegexOption.IGNORE_CASE)
    private val mult = Regex("(\\d{1,3})\\s*(?:u|ud|uds|un)?\\.?\\s*[xX*×]\\s*(\\d{1,4}\\s?[.,]\\s?\\d{2})\\b")
    private val stop = Regex("\\b(sub ?total|total|tarjeta|targeta|credit|debit|visa|mastercard|efectivo|efectiu|metalico|metal lic|cambio|canvi|entregado|entregat|lliurat|iva|base|cuota|quota|bizum|importe|import|a pagar|pagado|pagat|pagament|pago|" +
        "lliurament|entrega|puntos|punts|autoritzacio|autorizacion|contactless|operacio|operacion|nif|cif|telefon|telefono|tel|factura|ticket|tiquet|caixa|caja|impuestos|impostos|articulos|articles|arrodoniment|redondeo|saldo|num|p unit|descripcion|descripcio|gracias|gracies)\\b")
    private val saving = Regex("\\b(ha ahorrado|has ahorrado|ahorro total|total ahorro|total estalvi|estalvi total|heu estalviat|has estalviat|ha estalviat|total descuentos?|total descomptes?|total dto)\\b")
    private val discount = Regex("\\b(dto|dte|desc|descuento|descompte|promo|promocion|promocio|oferta|rebaja|rebaixa|cupon|cupo|vale|val|bonificacio|bonificacion|2a unitat|2a unidad|estalvi|ahorro|xec|cheque|lidl plus)\\b")
    private val net = Regex("(?:(\\d{1,2})\\s?[xX]\\s?)?(\\d{1,4}(?:[.,]\\d{1,3})?)\\s?(kg|grs?|g|ml|cl|lt|l)\\b", RegexOption.IGNORE_CASE)

    private fun price(s: String): Long? = Money.parse(s.replace(" ", "").replace('−', '-').let { t ->
        // En un tiquet, el separador de dues xifres sempre és decimal encara que sigui un punt.
        if (Regex("-?\\d+\\.\\d{2}-?").matches(t)) t.replace('.', ',') else t
    })
    private fun num(s: String) = s.replace(" ", "").replace(',', '.').toDoubleOrNull()

    fun parse(rows: List<TextRow>, stores: List<Store>, today: LocalDate): ParsedReceipt {
        val texts = rows.map { fixDigits(it.text) }
        val store = detectStore(texts, stores)
        val profile = profiles[store?.id]
        // Encara que no es reconegui la botiga, si gairebé tot comença amb un nombre d'unitats és que el tiquet va així.
        val priced = texts.filter { t -> endPrice.containsMatchIn(t) && t.count { it.isLetter() } >= 3 }
        val leading = profile?.leadingQty == true || priced.size >= 5 && priced.count { Regex("^\\s*\\d{1,2}\\s+\\p{L}").containsMatchIn(it) } >= priced.size * .6
        var lastProduct = -1
        val lines = mutableListOf<ParsedLine>()
        var pending: String? = null
        var pendingDetail: Pair<Double, MeasureUnit>? = null
        var closed = false
        var awaitingTotal = false

        rows.forEachIndexed { i, row ->
            val t = texts[i].trim()
            val n = TextMatch.norm(t)
            if (n.isEmpty()) return@forEachIndexed
            val m = endPrice.find(t)
            val cents = m?.let { price(it.groupValues[1]) }
            if (awaitingTotal) { awaitingTotal = false; if (cents != null && t.none { it.isLetter() && it !in "EUReur" }) return@forEachIndexed }
            if (saving.containsMatchIn(n)) return@forEachIndexed
            if (isTotal(n) && !n.contains("subtotal") && !n.contains("sub total") && !Regex("total (iva|base|cuota|quota|articles|articulos|unitats|unidades|impost)").containsMatchIn(n)) {
                if (cents == null) awaitingTotal = true
                if (cents != null || lines.isNotEmpty()) closed = true
                pending = null; return@forEachIndexed
            }
            if (closed) return@forEachIndexed
            val w = weight.find(t)
            val isDiscount = discount.containsMatchIn(n)
            // "DEVOLUCIÓ 33,93" sense res més és el canvi; "DEVOLUCIÓ PANTALÓ" és un producte retornat.
            if (change.matches(n.replace(Regex("[\\d ]+$"), ""))) { pending = null; return@forEachIndexed }
            if (!isDiscount && stop.containsMatchIn(n) && w == null) { pending = null; return@forEachIndexed }
            // Una data o una hora no és cap producte.
            if (Dates.parse(t) != null && Regex("\\d{1,2}[/.-]\\d{1,2}[/.-]\\d{2,4}").containsMatchIn(t) && w == null) { pending = null; return@forEachIndexed }

            // Línia de detall de pes o de quantitat, sense nom propi.
            if (w != null && TextMatch.norm(t.substring(0, w.range.first)).none { it.isLetter() }) {
                val q = num(w.groupValues[1]) ?: return@forEachIndexed
                val u = if (w.groupValues[2].startsWith("k", true)) MeasureUnit.KG else MeasureUnit.L
                val uc = num(w.groupValues[3])?.let { (it * 100).roundToLong() }
                val rest = endPrice.find(t.substring(w.range.last + 1))?.let { price(it.groupValues[1]) }
                val p = pending
                lastProduct = i
                if (rest != null && p != null) { lines += ParsedLine(p, rest, q, u, uc, low = row.confidence < 0.55f || uc == null || abs(q * uc - rest) > 2.5); pending = null }
                else if (lines.isNotEmpty() && uc != null && abs(q * uc - lines.last().cents) <= 2.5) lines[lines.lastIndex] = lines.last().copy(qty = q, unit = u, unitCents = uc, netQty = null, netUnit = null)
                else if (rest != null) lines += ParsedLine("Producte a pes sense nom", rest, q, u, uc, low = true)
                else pendingDetail = q to u
                return@forEachIndexed
            }
            val x = mult.find(t)
            if (x != null && TextMatch.norm(t.substring(0, x.range.first)).none { it.isLetter() }) {
                val q = x.groupValues[1].toDouble(); val uc = price(x.groupValues[2])!!
                val tail = t.substring(x.range.last + 1)
                val rest = endPrice.find(tail)?.let { price(it.groupValues[1]) }
                val nameHere = tail.replace(endPrice, "").trim()
                val p = pending
                if (nameHere.count { it.isLetter() } >= 3 && rest != null) lines += product(nameHere, rest, q, uc, row.confidence)
                else if (rest != null && p != null) { lines += product(p, rest, q, uc, row.confidence); pending = null }
                else if (lines.isNotEmpty() && abs(q * uc - lines.last().cents) <= 1) lines[lines.lastIndex] = lines.last().copy(qty = q, unitCents = uc)
                else pendingDetail = q to MeasureUnit.U
                return@forEachIndexed
            }
            // "ENTRADA 19:59 SORTIDA 20:30" no pot ser el nom d'un producte.
            if (cents == null && Regex("\\b\\d{1,2}:\\d{2}\\b").containsMatchIn(t)) { pending = null; return@forEachIndexed }
            if (cents == null) {
                if (t.count { it.isLetter() } >= 3) pending = if (leading) t.replace(Regex("^\\d{1,3}\\s+"), "") else t
                return@forEachIndexed
            }
            var name = t.substring(0, m!!.range.first).trim()
            if (name.count { it.isLetter() } < 2) {
                // Preu sol: pertany al nom de la fila anterior, si n'hi ha.
                val p = pending ?: return@forEachIndexed
                name = p
            }
            pending = null
            if (cents == 0L) return@forEachIndexed // "PÀRQUING 0,00"
            lastProduct = i
            if (isDiscount) {
                val target = lines.indexOfLast { it.kind == LineKind.PRODUCT }.takeIf { it == lines.lastIndex && it >= 0 && abs(cents) <= lines[it].cents }
                // Un descompte imprès en positiu es resta, però es marca perquè es revisi.
                lines += ParsedLine(name.trim(), -abs(cents), kind = LineKind.DISCOUNT, discountFor = target, low = cents > 0 || row.confidence < 0.55f)
                return@forEachIndexed
            }
            var qty = 1.0; var uc: Long? = null; var unit = MeasureUnit.U
            var strong = false
            w?.let { val q = num(it.groupValues[1]); if (q != null) { qty = q; unit = if (it.groupValues[2].startsWith("k", true)) MeasureUnit.KG else MeasureUnit.L; uc = num(it.groupValues[3])?.let { v -> (v * 100).roundToLong() }; name = name.replace(it.value.trim(), "").trim(); strong = true } }
            if (w == null && x != null) { qty = x.groupValues[1].toDouble(); uc = price(x.groupValues[2]); name = name.replace(x.value, "").trim(); strong = true }
            if (!strong) {
                val up = endPrice.find(name)?.let { price(it.groupValues[1]) to it.range.first }
                val lq = Regex("^(\\d{1,3})\\s+(?=\\p{L}|\\d{1,3}\\s?%)").find(name)
                val q = lq?.groupValues?.get(1)?.toDouble()
                if (up?.first != null && q != null && abs(q * up.first!! - cents) <= 1) { qty = q; uc = up.first; name = name.substring(0, up.second).trim().substring(lq.value.length) }
                else if (up?.first != null && up.first!! > 0 && cents % up.first!! == 0L && cents / up.first!! in 1..99) { qty = (cents / up.first!!).toDouble(); uc = up.first; name = name.substring(0, up.second).trim(); if (lq != null && leading) name = name.substring(lq.value.length) }
                else if (q != null && q > 0 && leading) { qty = q; name = name.substring(lq.value.length) }
            }
            pendingDetail?.let { (q, u) -> if (!strong && qty == 1.0) { qty = q; unit = u } }; pendingDetail = null
            lines += product(name, cents, qty, uc, row.confidence, unit)
        }

        val sum = lines.sumOf { it.cents }
        val (total, sure) = findTotal(texts, sum, lines.isNotEmpty(), lastProduct)
        val date = texts.firstNotNullOfOrNull { Dates.parse(it)?.takeIf { d -> d <= today.plusDays(1) && d.year >= today.year - 10 } }
        val minute = texts.firstNotNullOfOrNull { t -> Regex("(?<![\\d:])([01]?\\d|2[0-3]):([0-5]\\d)(?::[0-5]\\d)?(?![\\d])").find(t)?.let { it.groupValues[1].toInt() * 60 + it.groupValues[2].toInt() } }
        // Sense línies però amb total (gasolinera, restaurant…): una sola línia, marcada per revisar.
        val final = if (lines.isEmpty() && total != null) listOf(ParsedLine("Compra" + (store?.let { " a ${it.name}" } ?: ""), total, low = true))
            // Si tot quadra al cèntim amb el total, els preus són bons: només es demana revisar el que té un problema concret.
            else if (total == sum) lines.map { it.copy(low = suspicious(it)) } else lines
        return ParsedReceipt(store?.id, profile?.name ?: "Genèric", date, minute, final, total, sure)
    }

    private fun suspicious(l: ParsedLine) = l.name.count { it.isLetter() } < 3 || l.kind == LineKind.PRODUCT && l.unitCents != null && abs(l.qty * l.unitCents - l.cents) > 2.5
    private fun distance(a: String, b: String): Int { var p = IntArray(b.length + 1) { it }; for (i in 1..a.length) { val c = IntArray(b.length + 1); c[0] = i; for (j in 1..b.length) c[j] = minOf(p[j] + 1, c[j - 1] + 1, p[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1); p = c }; return p[b.length] }
    /** També "T0TAL" o "TOTAI", que l'OCR confon sovint amb lletres altes. */
    private fun isTotal(n: String) = n.split(" ").any { it == "total" || it.length in 5..6 && it.startsWith("t") && distance(it.replace('0', 'o').replace('1', 'l'), "total") <= 1 }
    private val change = Regex("^(devolucio|canvi|cambio|su cambio|el seu canvi|retorn|a devolver|a tornar)$")
    private val amounts = Regex("(?<![\\d.,])(\\d{1,3}(?:\\.\\d{3})+|\\d{1,4})\\s?[,.]\\s?\\d{2}(?![\\d.,]|\\s?%)")

    /**
     * Total del tiquet. La taula de l'IVA també té una fila "TOTAL", però amb la base sense impostos: no s'agafa mai com a total.
     * Es busca una xifra que confirmin dues dades independents; si no n'hi ha cap, retorna la millor i ho marca com a no segura.
     */
    private fun findTotal(texts: List<String>, sum: Long, hasLines: Boolean, lastProduct: Int): Pair<Long?, Boolean> {
        val norm = texts.map { TextMatch.norm(it) }
        fun prices(i: Int) = amounts.findAll(texts[i]).mapNotNull { m -> price(m.value)?.let { c -> if (texts[i].substring(0, m.range.first).trimEnd().endsWith("-") || texts[i].substring(m.range.last + 1).startsWith("-")) -c else c } }.toList()
        /** L'import de la fila o, si l'OCR l'ha separat, el de la fila següent que només té xifres. */
        fun at(i: Int): Long? = prices(i).lastOrNull() ?: (i + 1).takeIf { it < texts.size && texts[it].none { c -> c.isLetter() && c !in "EUReur" } }?.let { prices(it).firstOrNull() }
// Comença la taula de l'IVA: la capçalera (sense imports) o una fila "4% 18,57 0,74". Un "Base imposable 27,64" solt no n'és cap.
        val tax = norm.indices.firstOrNull { i -> i > lastProduct && (Regex("\\b(base|quota|cuota)\\b").containsMatchIn(norm[i]) && prices(i).isEmpty() || Regex("^\\s*\\d{1,2}([.,]\\d+)?\\s?%").containsMatchIn(texts[i]) && prices(i).size >= 2) } ?: texts.size
        val rows = norm.indices.filter { isTotal(norm[it]) && "subtotal" !in norm[it] && "sub total" !in norm[it] && !saving.containsMatchIn(norm[it]) && !Regex("total (iva|base|cuota|quota|articles|articulos|unitats|unidades|impost)").containsMatchIn(norm[it]) }
        val main = rows.filter { it < tax }.mapNotNull { at(it) }
        // Base + quota = total amb impostos.
        val withTax = rows.filter { it > tax }.firstNotNullOfOrNull { i -> prices(i).takeIf { it.size == 2 }?.sum() }
        fun find(r: String) = norm.indices.firstOrNull { it > lastProduct && it < tax && Regex(r).containsMatchIn(norm[it]) }?.let { at(it) }
        val paid = find("\\b(lliurament|lliurat|entregado|entregat|entrega|efectiu|efectivo)\\b"); val back = find("\\b(devolucio|canvi|cambio|retorn)\\b")
        val cash = if (paid != null && back != null && paid >= back) paid - back else null
        val card = find("\\b(tarjeta|targeta|visa|mastercard|bizum|credit|debit)\\b")
        val known = main.distinct() + listOfNotNull(withTax, cash, card)
        val loose = norm.indices.filter { it > lastProduct && it < tax }.flatMap { prices(it) }
        if (hasLines && sum != 0L && (sum in known || sum in loose)) return sum to true
        known.firstOrNull { c -> c != 0L && known.count { it == c } > 1 }?.let { return it to true }
        return (main.firstOrNull { it != 0L } ?: withTax ?: cash ?: card ?: main.firstOrNull()) to false
    }

    private fun product(name: String, cents: Long, qty: Double, uc: Long?, conf: Float, unit: MeasureUnit = MeasureUnit.U): ParsedLine {
        val clean = name.trim(' ', '.', '-', '*', ':').replace(Regex("\\s+"), " ")
        val c = netContent(clean)
        val low = conf < 0.55f || clean.count { it.isLetter() } < 3 || (uc != null && abs(qty * uc - cents) > 2.5)
        return ParsedLine(clean, cents, qty, unit, uc, netQty = if (unit == MeasureUnit.U) c?.first else null, netUnit = if (unit == MeasureUnit.U) c?.second else null, low = low)
    }

    /** Contingut net escrit al nom: "ARROZ 1KG", "AGUA 6X1,5L", "TONYINA 80 G". */
    fun netContent(name: String): Pair<Double, MeasureUnit>? {
        val m = net.findAll(name).lastOrNull() ?: return null
        val q = m.groupValues[2].replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 } ?: return null
        val k = m.groupValues[1].toDoubleOrNull() ?: 1.0
        return when (m.groupValues[3].lowercase()) { "kg" -> q * k to MeasureUnit.KG; "g", "gr", "grs" -> q * k to MeasureUnit.G; "ml" -> q * k to MeasureUnit.ML; "cl" -> q * k * 10 to MeasureUnit.ML; else -> q * k to MeasureUnit.L }
    }

    /** Confusions típiques de l'OCR, només dins d'un possible preu final: "1,O5" → "1,05". */
    private fun fixDigits(t: String) = Regex("(?<=\\s|^)([0-9OolI]{1,4}[,.][0-9OolI]{2})(?=\\s*(?:€|EUR|[A-H])?\\s*$)").replace(t) { m ->
        if (m.value.any { it.isDigit() }) m.value.replace('O', '0').replace('o', '0').replace('l', '1').replace('I', '1') else m.value
    }

    fun detectStore(texts: List<String>, stores: List<Store>): Store? {
        val head = texts.take(12).map { " " + TextMatch.norm(it) + " " }
        val all = texts.map { " " + TextMatch.norm(it) + " " }
        fun hits(src: List<String>) = stores.filter { !it.archived && !it.deleted }.mapNotNull { s ->
            val names = (s.aliases.split('|') + s.name).map { TextMatch.norm(it) }.filter { it.length >= 3 && it !in setOf("dia", "restaurant", "gasolinera") || it in s.aliases.split('|') && it.length >= 3 }
            val i = src.indexOfFirst { l -> names.any { " $it " in l } }
            if (i < 0) null else Triple(s, i, names.filter { n -> src.any { " $n " in it } }.maxOf { it.length })
        }
        // Amb el paper arrugat l'OCR pot fallar una o dues lletres, o separar-les.
        fun near(): Store? {
            if (texts.take(12).any { "46103834" in it.filter { c -> c.isDigit() } }) stores.firstOrNull { it.id == "store_mercadona" && !it.archived && !it.deleted }?.let { return it }
            val words = head.flatMap { it.trim().split(" ") } + head.map { it.replace(" ", "") }
            return stores.filter { it.supermarket && !it.archived && !it.deleted }.mapNotNull { s -> val n = TextMatch.norm(s.name).replace(" ", ""); if (n.length < 6) null else words.filter { abs(it.length - n.length) <= 2 }.minOfOrNull { distance(it, n) }?.takeIf { it <= if (n.length >= 8) 2 else 1 }?.let { s to it } }.minByOrNull { it.second }?.first
        }
        // Un nom propi mana sobre un tipus genèric ("bar", "farmàcia").
        val best = compareBy<Triple<Store, Int, Int>>({ if (it.first.supermarket) 0 else 1 }, { it.second }, { -it.third })
        val direct = hits(head).minWithOrNull(best)?.first
        return direct?.takeIf { it.supermarket } ?: near() ?: direct ?: hits(all).filter { it.first.supermarket }.minWithOrNull(best)?.first
    }
}

/** Línia editable a la pantalla de revisió. */
data class DraftLine(val line: ExpenseLine, val original: String, val matchedItemId: String? = null, val categoryGuessed: Boolean = true)
data class ReceiptDraft(val expense: Expense, val lines: List<DraftLine>, val parser: String, val total: Long?, val warnings: List<String>, val totalSure: Boolean = false, val dateFound: Boolean = true) {
    /**
     * Total que correspon després de revisar les línies: la seva suma, tret que l'usuari l'hagi escrit ([typed]) o que el tiquet el confirmi
     * per una altra banda. En aquest últim cas una diferència vol dir que encara hi ha alguna línia malament.
     */
    fun totalAfterReview(now: List<DraftLine>, current: Long?, typed: Boolean): Long? = if (typed || totalSure) current else now.sumOf { it.line.cents }
}

object ReceiptBuilder {
    fun draft(s: Snapshot, p: ParsedReceipt, today: LocalDate, payerId: String?, photo: String = ""): ReceiptDraft {
        val total = p.total ?: p.sum
        val ids = p.lines.map { Ids.new() }
        val day = (p.date ?: today).toEpochDay()
        // Primer la compra activa; si no hi coincideix res, la que s'hagi finalitzat fa poc (tiquet escanejat més tard).
        val recent = s.lists.filter { it.status == ListStatus.ARCHIVED && it.finishedAt != null && abs(it.finishedAt / 86_400_000 - day) <= 3 }.maxByOrNull { it.finishedAt!! }
        fun matches(l: ShoppingList?): Map<Int, ShoppingItem> {
            val pool = s.itemsOf(l?.id).toMutableList()
            return p.lines.mapIndexedNotNull { i, x -> if (x.kind != LineKind.PRODUCT || x.cents <= 0) null else matchItem(s, x.name, p.storeId, pool)?.let { pool.remove(it); i to it } }.toMap()
        }
        val active = matches(s.activeList)
        val old = if (active.isEmpty() && recent != null) matches(recent) else emptyMap()
        val list = if (old.isNotEmpty()) recent else s.activeList
        val found = active.ifEmpty { old }
        val e = Expense(Ids.new(), if (total < 0) ExpenseKind.REFUND else ExpenseKind.RECEIPT, p.storeId, (p.date ?: today).toEpochDay(), p.minute, total, payerId, "per_familia", photo = photo)
        val lines = p.lines.mapIndexed { i, l ->
            val item = found[i]
            val base = ExpenseLine(ids[i], e.id, i, l.kind, l.name, item?.productId, null, null, l.qty, l.unit, l.netQty, l.netUnit, l.cents, l.discountFor?.let { ids[it] }, lowConfidence = l.low)
            DraftLine(if (l.kind == LineKind.PRODUCT) classify(s, base, p.storeId) else base, l.name, item?.id)
        }
        val hadList = list != null && s.itemsOf(list.id).isNotEmpty()
        val marked = lines.map { it.copy(line = it.line.copy(offList = hadList && it.line.kind == LineKind.PRODUCT && it.matchedItemId == null)) }
        val linked = e.copy(listId = if (marked.any { it.matchedItemId != null }) list?.id else null)
        val plan = if (Stats.isShopping(s, linked)) Stats.suggestPlanning(s, linked, marked.map { it.line }).planning else Planning.NONE
        return ReceiptDraft(linked.copy(planning = plan), marked, p.parser, p.total, p.warnings, p.totalSure, p.date != null)
    }

    private fun matchItem(s: Snapshot, name: String, storeId: String?, items: List<ShoppingItem>): ShoppingItem? {
        val pid = productFor(s, name, storeId)
        items.firstOrNull { it.productId != null && it.productId == pid }?.let { return it }
        return items.map { it to maxOf(TextMatch.score(it.name, name), it.productId?.let { p -> s.productById[p]?.let { q -> TextMatch.score(q.name, name) } } ?: 0.0) }.filter { it.second >= 0.6 }.maxByOrNull { it.second }?.first
    }

    fun productFor(s: Snapshot, name: String, storeId: String?): String? {
        val n = TextMatch.norm(name)
        return s.rules.firstOrNull { it.text == n }?.productId?.takeIf { it in s.productById }
            ?: s.aliases.filter { it.text == n && it.productId in s.productById }.let { l -> l.firstOrNull { it.storeId == storeId } ?: l.firstOrNull() }?.productId
            ?: s.products.firstOrNull { TextMatch.norm(it.name) == n }?.id
            ?: s.products.firstOrNull { TextMatch.same(it.name, name) }?.id
    }

    /** Ordre: regla apresa → producte conegut → vocabulari → establiment → Altres. */
    fun classify(s: Snapshot, l: ExpenseLine, storeId: String?): ExpenseLine {
        val r = s.rules.firstOrNull { it.text == TextMatch.norm(l.name) }
        val pid = l.productId ?: productFor(s, l.name, storeId)
        val p = s.productById[pid]
        val sec = Sections.categoryOf(l.name)
        val store = s.storeById[storeId]?.categoryId
        val (c, sc) = when { r?.categoryId != null -> r.categoryId to r.subcategoryId; p?.categoryId != null -> p.categoryId to p.subcategoryId; sec.first != null -> sec; store != null -> store to null; else -> Ledger.OTHER to null }
        val nec = r?.necessity?.takeIf { it != Necessity.NONE } ?: p?.necessity ?: Necessity.NONE
        return l.copy(productId = pid, categoryId = c, subcategoryId = sc, necessity = nec)
    }

    /**
     * Entitats que cal desar: tiquet quadrat, productes nous del catàleg, àlies, regles apreses i elements de la llista marcats.
     * [markItems]: elements de la compra activa que l'usuari ha acceptat marcar.
     */
    fun build(s: Snapshot, d: ReceiptDraft, markItems: Set<String>, me: String?): List<Synced> {
        val out = mutableListOf<Synced>()
        val e = d.expense
        val newProducts = HashMap<String, Product>()
        val lines = d.lines.map { dl ->
            var l = dl.line.copy(expenseId = e.id)
            val n = TextMatch.norm(dl.original.ifBlank { l.name })
            if (l.kind == LineKind.PRODUCT && l.cents > 0 && n.any { it.isLetter() } && Stats.isShopping(s, e)) {
                val pid = l.productId ?: ("prod_" + TextMatch.norm(l.name).replace(' ', '_')).also { id ->
                    if (id !in s.productById) newProducts.getOrPut(id) { Product(id, l.name.lowercase().replaceFirstChar { it.uppercase() }, section = Sections.guess(l.name), categoryId = l.categoryId, subcategoryId = l.subcategoryId, necessity = l.necessity) }
                }
                l = l.copy(productId = pid)
                if (s.aliases.none { it.text == n && it.storeId == e.storeId && it.productId == pid }) out += ProductAlias(Ids.of("alias", "$n|${e.storeId}"), pid, e.storeId, n)
                val nq = l.netQty; val nu = l.netUnit
                if (nq != null && nu != null && s.formats.none { it.productId == pid && it.qty == nq && it.unit == nu && it.storeId == e.storeId })
                    out += ProductFormat(Ids.of("fmt", "$pid|${e.storeId}|$nq|$nu"), pid, e.storeId, nq, nu)
            }
            if (l.kind == LineKind.PRODUCT && !dl.categoryGuessed && n.any { it.isLetter() })
                out += ClassRule(Ids.of("rule", n), n, l.categoryId, l.subcategoryId, l.productId, if (l.necessityConfirmed) l.necessity else Necessity.NONE)
            l
        }
        out += e; out += Ledger.balance(e, lines); out += newProducts.values
        s.items.filter { it.id in markItems && !it.bought }.forEach { out += it.copy(bought = true, boughtBy = me) }
        return out.distinctBy { it::class to it.id }
    }
}
