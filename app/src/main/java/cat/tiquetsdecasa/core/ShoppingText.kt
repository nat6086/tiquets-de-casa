package cat.tiquetsdecasa.core

/** Interpreta text lliure (porta-retalls, veu, camp ràpid): "2 kg de patates", "llet 3 L", "mig quilo de bacallà"… */
object ShoppingText {
    data class Parsed(val name: String, val qty: Double, val unit: MeasureUnit, val hasQty: Boolean)

    private val units: Map<String, MeasureUnit> = buildMap {
        "g gr grs gram grams gramo gramos".split(" ").forEach { put(it, MeasureUnit.G) }
        "kg kgs kilo kilos quilo quilos quilogram quilograms kilogramos".split(" ").forEach { put(it, MeasureUnit.KG) }
        "ml mililitre mililitres mililitros".split(" ").forEach { put(it, MeasureUnit.ML) }
        "l lt litre litres litro litros".split(" ").forEach { put(it, MeasureUnit.L) }
        "u ud uds un unitat unitats unidad unidades x".split(" ").forEach { put(it, MeasureUnit.U) }
        "paquet paquets paquete paquetes caixa caixes bossa bosses".split(" ").forEach { put(it, MeasureUnit.PACK) }
        "pot pots bote botes llauna llaunes".split(" ").forEach { put(it, MeasureUnit.JAR) }
        "ampolla ampolles botella botellas".split(" ").forEach { put(it, MeasureUnit.BOTTLE) }
        "manat manats manojo manojos".split(" ").forEach { put(it, MeasureUnit.BUNCH) }
        "dotzena dotzenes docena docenas".split(" ").forEach { put(it, MeasureUnit.DOZEN) }
    }
    fun unitOf(foldedWord: String): MeasureUnit? = if (foldedWord == "x" || foldedWord == "un") null else units[foldedWord]
    private val words = mapOf("un" to 1.0, "una" to 1.0, "dos" to 2.0, "dues" to 2.0, "tres" to 3.0, "quatre" to 4.0, "cinc" to 5.0, "sis" to 6.0, "set" to 7.0, "vuit" to 8.0, "nou" to 9.0,
        "deu" to 10.0, "mig" to 0.5, "mitja" to 0.5)
    private const val N = "\\d+(?:[.,]\\d+)?|\\d+/\\d+"
    private val lead = Regex("^($N)\\s*(?:x\\s+)?([\\p{L}]+\\.?)?(?:\\s+(.*))?$", RegexOption.IGNORE_CASE)
    private val trail = Regex("^(.+?)[\\s:,(\\-–]+(?:x\\s*)?($N)\\s*([\\p{L}]+)?\\.?\\)?$", RegexOption.IGNORE_CASE)

    fun line(raw: String): Parsed? {
        var t = raw.trim().replace(Regex("^(?:[-*•·▪✓✔☐☑□]|\\[[ xX]?]|\\d+[.)]\\s)\\s*"), "").trim()
        if (t.isEmpty() || t.none { it.isLetter() } || t.endsWith(":")) return null
        val first = t.substringBefore(' ').lowercase()
        // "nou" vol dir 9 o una nou: només és número si el segueix una unitat o una altra paraula en plural.
        words[first]?.let { w -> t.substringAfter(' ', "").takeIf { it.isNotBlank() && (first != "nou" || it.substringBefore(' ').lowercase() in units) }?.let { t = Units.qty(w) + " " + it } }
        lead.find(t)?.let { m ->
            val q = Units.parseQty(m.groupValues[1]) ?: return@let
            val word = m.groupValues[2].trimEnd('.')
            val u = units[TextMatch.fold(word)]
            val rest = m.groupValues[3].trim()
            if (u != null && rest.isNotEmpty()) return make(clean(rest), q, u)
            if (u == null && word.isNotEmpty()) return make(clean("$word $rest"), q, MeasureUnit.U)
        }
        trail.find(t)?.let { m ->
            val q = Units.parseQty(m.groupValues[2]) ?: return@let
            val word = m.groupValues[3]
            val u = if (word.isEmpty()) MeasureUnit.U else units[TextMatch.fold(word)] ?: return@let
            return make(clean(m.groupValues[1]), q, u)
        }
        return Parsed(cap(t), 1.0, MeasureUnit.U, false)
    }

    private fun make(name: String, q: Double, u: MeasureUnit): Parsed? = if (name.isBlank() || q <= 0) null else Parsed(cap(name), q, u, true)
    private fun clean(s: String) = s.trim().replace(Regex("^(?:de |d'|d’|del )", RegexOption.IGNORE_CASE), "").trim(' ', ',', ':', '-', '–', '(', '.')
    private fun cap(s: String) = s.trim().replaceFirstChar { it.uppercase() }

    /** Llista sencera: una línia per producte, o separada per comes si només n'hi ha una. */
    fun parse(text: String): List<Parsed> {
        val lines = text.lines().filter { it.isNotBlank() }
        val parts = if (lines.size > 1) lines else text.split(Regex(";|,(?!\\d)|\\s+i\\s+(?=\\d)")) 
        return parts.mapNotNull { line(it) }
    }

    /** Text per compartir, agrupat per seccions. */
    fun share(s: Snapshot, list: ShoppingList, pendingOnly: Boolean = true): String = buildString {
        appendLine("🛒 ${list.name}")
        s.itemsOf(list.id).filter { !pendingOnly || !it.bought }.groupBy { it.section.ifBlank { "Altres" } }.toSortedMap(compareBy { Sections.order(it) }).forEach { (sec, l) ->
            appendLine(); appendLine("*$sec*")
            l.sortedBy { TextMatch.fold(it.name) }.forEach { appendLine("- ${it.name}: ${Units.format(it.qty, it.unit)}" + (if (it.brand.isNotBlank()) " (${it.brand})" else "")) }
        }
    }.trim()
}

/** Seccions del supermercat, en l'ordre habitual de recorregut. */
object Sections {
    val all = listOf("Fruita i verdura", "Carn, ous i xarcuteria", "Peix", "Pa i preparats", "Lactis i formatges", "Begudes i esmorzars", "Rebost i llegums", "Congelats", "Neteja de la llar", "Bugaderia",
        "Cuina", "Paper", "Higiene personal", "Llar", "Mascotes", "Cotxe", "Productes opcionals keto", "Altres")
    fun order(s: String) = all.indexOf(s).let { if (it < 0) 98 else it }

    private val words = mapOf(
        "Fruita i verdura" to "fruita platan patata broquil mongeta cogombre tomaquet col pastanaga xampinyo enciam ceba julivert anet all poma taronja pera maduixa carbasso alberginia pebrot llimona kiwi raim meló sindria espinac",
        "Carn, ous i xarcuteria" to "pollastre porc llom costella carn vedella pernil baco ou cuixa filet salsitxa llonganissa gall xai fuet xorico",
        "Peix" to "peix lluc salmo tonyina bacalla gamba sardina calamar", "Pa i preparats" to "pa sopa torradetes pizza croissant",
        "Lactis i formatges" to "mato iogurt nata gouda emmental mozzarella cheddar parmesa formatge mantega", "Begudes i esmorzars" to "llet suc colacao cafe nou mel melmelada aigua cervesa vi refresc galeta cereals",
        "Rebost i llegums" to "macarro arros cigro llentia oli eritritol estevia sucre canyella sal pebre farina espagueti vinagre xocolata", "Congelats" to "congelat gelat",
        "Neteja de la llar" to "lleixiu fregaterres desgreixant netejavidres netejador desinfectant anticalc baieta guants escombraries", "Bugaderia" to "detergent suavitzant llevataques",
        "Cuina" to "rentaplats abrillantador esponja fregall film", "Paper" to "paper tovallo mocador",
        "Higiene personal" to "gel xampu condicionador desodorant dents raspall sabo crema compresa maquineta cotó bastonets", "Mascotes" to "pinso crispies sorra premis antiparasitari", "Llar" to "pila bombeta recipient carmanyola ambientador", "Cotxe" to "parabrisa motor",
    ).flatMap { (s, w) -> w.split(" ").map { (TextMatch.tokens(it).firstOrNull() ?: TextMatch.norm(it)) to s } }.toMap()

    /** Productes que cal reconèixer per una paraula concreta, encara que n'hi hagi una altra de més general ("GEL WC", "TIRES MICROFIBRA"). */
    private val priority = mapOf("Neteja de la llar" to "wc parquet mobles mfibra microfibra lleixiu", "Lactis i formatges" to "kefir", "Fruita i verdura" to "iceberg pebrot", "Pa i preparats" to "panet panets").flatMap { (s, w) -> w.split(" ").map { it to s } }.toMap()
    private val sweets = "xiclet xiclets llaminadures llaminadura caramel caramels chicle gominolas golosines".split(" ").toSet()
    /** Categoria comptable suggerida pel nom del producte. */
    fun categoryOf(name: String): Pair<String?, String?> = if (TextMatch.norm(name).split(" ").any { it in sweets }) "cat_alimentacio" to "sub_dolcos" else category(guess(name))

    fun guess(name: String): String = TextMatch.norm(name).split(" ").firstNotNullOfOrNull { priority[it] } ?: TextMatch.tokens(name).firstNotNullOfOrNull { words[it] } ?: "Altres"

    /** Categoria i subcategoria comptables suggerides per secció. */
    fun category(section: String): Pair<String?, String?> = when (section) {
        "Fruita i verdura" -> "cat_alimentacio" to "sub_verdura"; "Carn, ous i xarcuteria" -> "cat_alimentacio" to "sub_carn"; "Peix" -> "cat_alimentacio" to "sub_peix"
        "Pa i preparats" -> "cat_alimentacio" to "sub_pa"; "Lactis i formatges" -> "cat_alimentacio" to "sub_lactis"; "Begudes i esmorzars" -> "cat_alimentacio" to "sub_begudes"
        "Rebost i llegums" -> "cat_alimentacio" to "sub_altres_aliments"; "Congelats" -> "cat_alimentacio" to "sub_congelats"
        "Neteja de la llar" -> "cat_neteja" to "sub_neteja_llar"; "Bugaderia" -> "cat_neteja" to "sub_bugaderia"; "Cuina" -> "cat_neteja" to "sub_cuina"; "Paper" -> "cat_neteja" to "sub_paper"
        "Higiene personal" -> "cat_higiene" to "sub_higiene_personal"; "Mascotes" -> "cat_mascotes" to null; "Llar" -> "cat_llar" to null; "Cotxe" -> "cat_cotxe" to null
        else -> null to null
    }
}
