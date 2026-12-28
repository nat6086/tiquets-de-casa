package cat.tiquetsdecasa.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.security.MessageDigest

/** Còpia de seguretat versionada (JSON). La versió és la del format, independent de la de l'aplicació. */
object Backup {
    const val FORMAT = "tiquets-de-casa"
    const val VERSION = 1

    @Serializable data class File(val format: String, val version: Int, val app: String, val createdAt: Long, val sha256: String, val data: Map<String, List<JsonObject>>, /** Casa compartida d'origen; buit si no en tenia. */ val house: String = "")

    /** Passos de migració de format: clau = versió d'origen. Les versions futures hi afegiran entrades. */
    private val migrations: Map<Int, (Map<String, List<JsonObject>>) -> Map<String, List<JsonObject>>> = emptyMap()

    private fun hash(data: Map<String, List<JsonObject>>): String {
        val text = data.toSortedMap().entries.joinToString("\n") { (k, l) -> k + ":" + l.sortedBy { it["id"].toString() }.joinToString("\n") { o -> o.toSortedMap().toString() } }
        return MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
    }

    fun create(entities: List<Synced>, app: String, now: Long, house: String = ""): String {
        val data = entities.groupBy { Types.of(it) }.map { (t, l) -> t.name to l.map { t.encode(it) } }.toMap()
        return Types.json.encodeToString(File.serializer(), File(FORMAT, VERSION, app, now, hash(data), data, house))
    }

    sealed interface Check {
        data class Ok(val entities: List<Synced>, val createdAt: Long, val app: String, val summary: Map<String, Int>, val house: String = "") : Check
        data class Invalid(val reason: String) : Check
    }

    /** Comprova format, versió, integritat i coherència econòmica. No modifica res. */
    fun validate(text: String): Check {
        val f = runCatching { Types.json.decodeFromString(File.serializer(), text) }.getOrElse { return Check.Invalid("El fitxer no és una còpia de Tiquets de casa o està malmès.") }
        if (f.format != FORMAT) return Check.Invalid("El fitxer no és una còpia de Tiquets de casa.")
        if (f.version > VERSION) return Check.Invalid("La còpia és d'una versió més nova de l'aplicació. Actualitzeu-la abans de restaurar.")
        if (hash(f.data) != f.sha256) return Check.Invalid("La còpia està incompleta o s'ha modificat: la suma de comprovació no coincideix.")
        var d = f.data
        for (v in f.version until VERSION) d = (migrations[v] ?: return Check.Invalid("No es pot llegir el format de còpia $v."))(d)
        val list = runCatching { d.flatMap { (n, l) -> val t = Types.byName(n) ?: return@flatMap emptyList(); l.map { t.decode(it) as Synced } } }.getOrElse { return Check.Invalid("La còpia conté dades que no es poden llegir.") }
        if (list.any { it.id.isBlank() }) return Check.Invalid("La còpia conté registres sense identificador.")
        val lines = list.filterIsInstance<ExpenseLine>().filter { !it.deleted }.groupBy { it.expenseId }
        val bad = list.filterIsInstance<Expense>().count { !it.deleted && Ledger.lineSum(lines[it.id].orEmpty()) != it.totalCents }
        if (bad > 0) return Check.Invalid("$bad despeses de la còpia no quadren amb les seves línies.")
        return Check.Ok(list, f.createdAt, f.app, list.filter { !it.deleted }.groupingBy { Types.of(it).name }.eachCount(), f.house)
    }
}
