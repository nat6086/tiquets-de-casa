package cat.tiquetsdecasa.core

import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object Export {
    private val header = listOf("Data", "Hora", "Tipus", "Establiment", "Concepte", "Categoria", "Subcategoria", "Quantitat", "Unitat", "Import (€)", "Total despesa (€)", "Ha pagat", "Per a", "Pagament", "Necessitat", "Planificació", "Notes", "ID despesa")

    private fun rows(s: Snapshot, entries: List<Entry>): List<List<Any?>> = entries.map { e ->
        val x = e.expense
        listOf(LocalDate.ofEpochDay(x.date), x.minute?.let { Dates.time(it) } ?: "", x.kind.label, x.storeId?.let { s.storeName(it) } ?: "", e.name, s.categoryName(e.categoryId), e.subcategoryId?.let { s.categoryName(it) } ?: "",
            e.line.qty, e.line.unit.symbol, Cents(e.cents), Cents(x.totalCents), s.personName(x.payerId), s.personName(e.beneficiaryId), x.payMethod.label, e.line.necessity.label, x.planning.label, x.notes, x.id)
    }
    private data class Cents(val v: Long)

    /** CSV per a Excel en català: separador ";", coma decimal i BOM UTF-8. */
    fun csv(s: Snapshot, entries: List<Entry>): String = "\uFEFF" + (listOf(header) + rows(s, entries)).joinToString("\r\n") { r ->
        r.joinToString(";") { v ->
            val t = when (v) { is LocalDate -> Dates.format(v); is Double -> Units.qty(v); is Cents -> Money.input(v.v); else -> v.toString().let { if (it.firstOrNull() in setOf('=', '+', '-', '@')) "'$it" else it } }
            if (t.any { it in ";\"\n\r" }) "\"" + t.replace("\"", "\"\"") + "\"" else t
        }
    }

    /** Fitxer .xlsx mínim i vàlid, sense dependències externes. Dates i imports són números de debò. */
    fun xlsx(s: Snapshot, entries: List<Entry>): ByteArray {
        val byCat = entries.groupBy { it.categoryId }.map { listOf<Any?>(s.categoryName(it.key), Cents(it.value.total())) }.sortedByDescending { (it[1] as Cents).v }
        val sheets = listOf("Despeses" to (listOf(header) + rows(s, entries)), "Per categoria" to (listOf(listOf("Categoria", "Import (€)")) + byCat + listOf(listOf("Total", Cents(entries.total())))))
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            fun put(n: String, t: String) { z.putNextEntry(ZipEntry(n)); z.write(("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n$t").toByteArray()); z.closeEntry() }
            put("[Content_Types].xml", """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>${sheets.indices.joinToString("") { """<Override PartName="/xl/worksheets/sheet${it + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""" }}</Types>""")
            put("_rels/.rels", """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
            put("xl/workbook.xml", """<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>${sheets.mapIndexed { i, x -> """<sheet name="${x.first}" sheetId="${i + 1}" r:id="rId${i + 1}"/>""" }.joinToString("")}</sheets></workbook>""")
            put("xl/_rels/workbook.xml.rels", """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">${sheets.indices.joinToString("") { """<Relationship Id="rId${it + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet${it + 1}.xml"/>""" }}<Relationship Id="rId9" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>""")
            put("xl/styles.xml", """<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><numFmts count="2"><numFmt numFmtId="164" formatCode="dd/mm/yyyy"/><numFmt numFmtId="165" formatCode="#,##0.00"/></numFmts><fonts count="2"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><name val="Calibri"/></font></fonts><fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills><borders count="1"><border/></borders><cellStyleXfs count="1"><xf/></cellStyleXfs><cellXfs count="4"><xf xfId="0"/><xf numFmtId="164" xfId="0" applyNumberFormat="1"/><xf numFmtId="165" xfId="0" applyNumberFormat="1"/><xf fontId="1" xfId="0" applyFont="1"/></cellXfs><cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>""")
            sheets.forEachIndexed { i, (_, rows) ->
                val b = StringBuilder("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews><cols><col min="1" max="18" width="16" customWidth="1"/></cols><sheetData>""")
                rows.forEachIndexed { r, row ->
                    b.append("<row r=\"${r + 1}\">")
                    row.forEachIndexed { c, v ->
                        val ref = "${'A' + c}${r + 1}"
                        when (v) {
                            is LocalDate -> b.append("<c r=\"$ref\" s=\"1\"><v>${v.toEpochDay() + 25569}</v></c>")
                            is Cents -> b.append("<c r=\"$ref\" s=\"2\"><v>${java.math.BigDecimal(v.v).movePointLeft(2).toPlainString()}</v></c>")
                            is Number -> b.append("<c r=\"$ref\"><v>$v</v></c>")
                            else -> b.append("<c r=\"$ref\"${if (r == 0) " s=\"3\"" else ""} t=\"inlineStr\"><is><t xml:space=\"preserve\">${esc(v.toString())}</t></is></c>")
                        }
                    }
                    b.append("</row>")
                }
                put("xl/worksheets/sheet${i + 1}.xml", b.append("</sheetData></worksheet>").toString())
            }
        }
        return out.toByteArray()
    }
    private fun esc(s: String) = s.filter { it >= ' ' || it == '\n' || it == '\t' }.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    /** Contingut de l'informe mensual: (estil, esquerra, dreta). El dibuix en PDF és a la capa Android. */
    data class ReportRow(val style: Int, val left: String, val right: String = "")
    fun monthly(s: Snapshot, p: Period, today: LocalDate): List<ReportRow> {
        val sd = s.config.periodStartDay
        val e = s.entries.between(p); val prev = p.previous(sd)
        val pace = Stats.pace(s.entries, p, prev, Stats.familyBudget(s), today)
        val donut = Stats.donut(e, s.entries.between(prev))
        fun H(t: String) = ReportRow(1, t)
        fun R(a: String, b: String) = ReportRow(2, a, b)
        return buildList {
            add(ReportRow(0, "Informe de despeses", p.label(sd)))
            add(H("Resum")); add(R("Total gastat", Money.format(e.total())))
            if (pace.budget > 0) { add(R("Pressupost", Money.format(pace.budget))); add(R("Disponible", Money.format(pace.available))) }
            add(R("Període anterior", Money.format(s.entries.between(prev).total()))); add(R("Mitjana diària", Money.format(pace.dailyAverage)))
            add(H("Per categoria")); donut.slices.forEach { add(R(s.categoryName(it.categoryId), "${Money.format(it.cents)}  (${Prices.pct(it.percent)})")) }
            add(H("Per persona que paga")); e.groupBy { it.expense.payerId }.forEach { (k, l) -> add(R(s.personName(k).ifBlank { "Sense indicar" }, Money.format(l.total()))) }
            add(H("Per necessitat")); e.groupBy { it.line.necessity }.toSortedMap().forEach { (k, l) -> add(R(k.label, Money.format(l.total()))) }
            add(H("Despeses")); s.expenses.filter { it.date in p }.sortedBy { it.date }.forEach { x -> add(R("${Dates.format(x.date)}  ${title(s, x)}", Money.format(x.totalCents))) }
        }
    }

    fun title(s: Snapshot, e: Expense): String = e.storeId?.let { s.storeName(it) } ?: s.linesByExpense[e.id]?.firstOrNull()?.let { l -> l.name.ifBlank { s.categoryName(l.subcategoryId ?: l.categoryId) } } ?: e.kind.label
}
