package cat.tiquetsdecasa.core

import java.text.Normalizer
import java.util.UUID

object Ids {
    fun new(): String = UUID.randomUUID().toString()
    /** Id determinista: dos mòbils que creen la mateixa regla offline generen el mateix registre. */
    fun of(prefix: String, text: String): String = prefix + "_" + UUID.nameUUIDFromBytes(text.toByteArray()).toString()
}

object TextMatch {
    fun fold(s: String): String =
        Normalizer.normalize(s.lowercase().replace("l·l", "ll"), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

    fun norm(s: String): String = fold(s).replace(Regex("[^a-z0-9]+"), " ").trim()

    private val stop = setOf("de", "d", "del", "la", "el", "les", "els", "los", "las", "i", "y", "a", "per", "para", "con", "amb", "al", "en", "sense", "sin", "the",
        "g", "gr", "kg", "ml", "cl", "l", "ud", "uds", "u", "bonpreu", "hacendado", "carrefour", "milbona", "bonarea", "dia", "aldi")

    /** Els tiquets solen ser en castellà; la llista, en català. Equivalències de paraules habituals. */
    private val synonyms: Map<String, String> = """
        leche=llet huevo=ou huevos=ou ous=ou pollo=pollastre pechuga=pit filete=filet filetes=filet filets=filet cerdo=porc lomo=llom patata=patata patatas=patata patates=patata
        tomate=tomaquet tomates=tomaquet tomaquets=tomaquet pepino=cogombre pepinos=cogombre cogombres=cogombre brocoli=broquil judia=mongeta judias=mongeta mongetes=mongeta verde=tendra verdes=tendra
        yogur=iogurt yogures=iogurt iogurts=iogurt griego=grec arroz=arros macarron=macarro macarrones=macarro macarrons=macarro aceite=oli oliva=oliva garbanzo=cigro garbanzos=cigro cigrons=cigro
        lenteja=llentia lentejas=llentia llenties=llentia queso=formatge requeson=mato pan=pa barra=pa integral=integral platano=platan platanos=platan platans=platan banana=platan cebolla=ceba cebollas=ceba cebes=ceba ajo=all ajos=all
        alls=all lechuga=enciam zanahoria=pastanaga zanahorias=pastanaga pastanagues=pastanaga champinon=xampinyo champinones=xampinyo xampinyons=xampinyo zumo=suc zumos=suc sucs=suc agua=aigua cafe=cafe miel=mel mermelada=melmelada
        nuez=nou nueces=nou nous=nou azucar=sucre sal=sal pimienta=pebre canela=canyella jamon=pernil bacon=baco beicon=baco carne=carn picada=picada ternera=vedella nata=nata mantequilla=mantega
        lejia=lleixiu suavizante=suavitzant detergente=detergent papel=paper higienico=higienic cocina=cuina servilletas=tovallo tovallons=tovallo panuelos=mocador mocadors=mocador champu=xampu
        jabon=sabo desodorante=desodorant bolsa=bossa bolsas=bossa bosses=bossa basura=escombraries pienso=pinso arena=sorra esponja=esponja esponjas=esponja esponges=esponja guantes=guants manzana=poma manzanas=poma pomes=poma
        naranja=taronja naranjas=taronja taronges=taronja pescado=peix atun=tonyina galletas=galeta galetes=galeta chocolate=xocolata cerveza=cervesa vino=vi refresco=refresc refrescos=refresc croissant=croissant cruasan=croissant croissants=croissant
        cuixes=cuixa muslo=cuixa muslos=cuixa costilla=costella costillas=costella costelles=costella col=col repollo=col perejil=julivert eneldo=anet pilas=pila piles=pila bombilla=bombeta bombillas=bombeta bombetes=bombeta
        entera=sencera desnatada=desnatada semidesnatada=semidesnatada almendra=ametlla almendras=ametlla ametlles=ametlla
    """.trim().split(Regex("\\s+")).associate { it.substringBefore('=') to it.substringAfter('=') }

    fun tokens(s: String): List<String> =
        norm(s).split(" ").filter { it.isNotEmpty() && it !in stop && !it.matches(Regex("\\d+(g|gr|kg|ml|cl|l|u|ud)?")) }.map { synonyms[it] ?: it }.filter { it !in stop }

    /** Paraules que no canvien de producte ("sencera", "verge extra", "malla"…). */
    private val neutral = "normal sencera semidesnatada desnatada semi natural fresc fresca frescos extra verge virgen malla granel tou rodo redondo redonda pit filet sencer entero fina talla mida gran grande petit m xl s".split(" ").toSet()
    private fun core(s: String) = tokens(s).let { t -> t.filter { it !in neutral }.ifEmpty { t } }

    /** Mateix producte genèric: coincideixen totes les paraules significatives. "Llet d'ametlles" no és "Llet". */
    fun same(a: String, b: String): Boolean { val x = core(a); val y = core(b); return x.isNotEmpty() && x.all { p -> y.any { tokenEq(p, it) } } && y.all { p -> x.any { tokenEq(p, it) } } }

    /** Clau per reconèixer el mateix producte escrit en singular o plural, en català o castellà i en qualsevol ordre. */
    fun key(name: String): Set<String> = tokens(name).map { if (it.length > 3 && it.endsWith("es")) it.dropLast(2) + "a" else if (it.length > 3 && it.endsWith("s")) it.dropLast(1) else it }.toSet()

    private fun tokenEq(a: String, b: String): Boolean = a == b || (minOf(a.length, b.length) >= 4 && (a.startsWith(b) || b.startsWith(a)))

    /** 0..1. La primera paraula de [wanted] (el nom del producte) ha de ser present. */
    fun score(wanted: String, found: String): Double {
        val a = core(wanted); val b = core(found)
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b) return 1.0
        if (b.none { tokenEq(it, a[0]) }) return 0.0
        val hits = a.count { x -> b.any { tokenEq(x, it) } }
        return hits.toDouble() / a.size * 0.8 + 0.2 * b.count { x -> a.any { tokenEq(x, it) } } / b.size
    }
}
