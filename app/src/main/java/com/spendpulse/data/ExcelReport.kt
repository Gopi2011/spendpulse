package com.spendpulse.data

import java.io.OutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Every payment as an Excel workbook: one row each, with real dates and amounts so the sheet can be
 * sorted, filtered and added up. An .xlsx is a zip of small XML files, so no library is needed.
 */
object ExcelReport {
    const val MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

    /** Heading and column width. */
    private val columns = listOf(
        "Date" to 13, "Time" to 11, "Paid to / from" to 30, "Category" to 18, "Sub-category" to 18,
        "Spent (\u20B9)" to 15, "Received (\u20B9)" to 15, "Bank" to 18, "Account" to 10, "Counted" to 10, "Note" to 40
    )

    // The order of the cell styles in styles.xml.
    private const val HEAD = 1
    private const val DATE = 2
    private const val TIME = 3
    private const val MONEY = 4
    private const val HEAD_MONEY = 5

    fun write(out: OutputStream, txns: List<Txn>, names: Map<String, String>, zone: ZoneId = ZoneId.systemDefault()) {
        ZipOutputStream(out).use { zip ->
            fun file(name: String, body: (Appendable) -> Unit) {
                zip.putNextEntry(ZipEntry(name))
                val w = zip.writer(Charsets.UTF_8)
                w.write("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" + "\n")
                body(w)
                w.flush()
                zip.closeEntry()
            }
            file("[Content_Types].xml") { it.append(TYPES) }
            file("_rels/.rels") { it.append(ROOT_RELS) }
            file("xl/workbook.xml") { it.append(workbook(txns.size + 1)) }
            file("xl/_rels/workbook.xml.rels") { it.append(BOOK_RELS) }
            file("xl/styles.xml") { it.append(STYLES) }
            file("xl/worksheets/sheet1.xml") { sheet(it, txns, names, zone) }
        }
    }

    private fun sheet(o: Appendable, txns: List<Txn>, names: Map<String, String>, zone: ZoneId) {
        val last = "${'A' + columns.size - 1}${txns.size + 1}"
        o.append("""<worksheet xmlns="$MAIN"><dimension ref="A1:$last"/><sheetViews><sheetView workbookViewId="0">""")
        o.append("""<pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews><cols>""")
        columns.forEachIndexed { i, c -> o.append("""<col min="${i + 1}" max="${i + 1}" width="${c.second}" customWidth="1"/>""") }
        o.append("</cols><sheetData><row r=\"1\">")
        columns.forEachIndexed { i, c -> text(o, i, 1, c.first, if (i == 5 || i == 6) HEAD_MONEY else HEAD) }
        o.append("</row>")
        txns.forEachIndexed { k, t ->
            val r = k + 2
            val at = Instant.ofEpochMilli(t.timestamp).atZone(zone)
            o.append("""<row r="$r">""")
            number(o, 0, r, ChronoUnit.DAYS.between(DAY_ZERO, at.toLocalDate()).toString(), DATE)
            number(o, 1, r, ((at.hour * 60 + at.minute) / 1440.0).toString(), TIME)
            text(o, 2, r, Payee.label(t, names) ?: Payee.clean(t.merchant))
            text(o, 3, r, t.category)
            text(o, 4, r, t.subCategory)
            number(o, if (t.isDebit) 5 else 6, r, t.amountPaise.toBigDecimal().movePointLeft(2).toPlainString(), MONEY)
            text(o, 7, r, t.bank)
            // As text, or an account ending 0482 would lose its zero.
            text(o, 8, r, t.account)
            text(o, 9, r, if (t.excluded) "No" else "Yes")
            text(o, 10, r, t.note)
            o.append("</row>")
        }
        o.append("""</sheetData><autoFilter ref="A1:$last"/></worksheet>""")
    }

    private fun number(o: Appendable, col: Int, row: Int, value: String, style: Int) {
        o.append("""<c r="${'A' + col}$row" s="$style"><v>$value</v></c>""")
    }

    private fun text(o: Appendable, col: Int, row: Int, value: String?, style: Int = 0) {
        if (value.isNullOrBlank()) return
        o.append("""<c r="${'A' + col}$row" s="$style" t="inlineStr"><is><t xml:space="preserve">${escape(value)}</t></is></c>""")
    }

    /** XML has no way to hold most control characters, and Excel refuses a cell over 32,767 characters. */
    private fun escape(s: String): String = s.take(32_000)
        .filter { it >= ' ' && it != '\uFFFE' && it != '\uFFFF' || it == '\n' || it == '\t' }
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    /** Excel counts days from here. */
    private val DAY_ZERO: LocalDate = LocalDate.of(1899, 12, 30)

    private const val MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    private const val OFFICE = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val PACKAGE = "http://schemas.openxmlformats.org/package/2006"
    private const val PART = "application/vnd.openxmlformats-officedocument.spreadsheetml"

    private const val TYPES = """<Types xmlns="$PACKAGE/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="$PART.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="$PART.worksheet+xml"/><Override PartName="/xl/styles.xml" ContentType="$PART.styles+xml"/></Types>"""
    private const val ROOT_RELS = """<Relationships xmlns="$PACKAGE/relationships"><Relationship Id="rId1" Type="$OFFICE/officeDocument" Target="xl/workbook.xml"/></Relationships>"""
    private const val BOOK_RELS = """<Relationships xmlns="$PACKAGE/relationships"><Relationship Id="rId1" Type="$OFFICE/worksheet" Target="worksheets/sheet1.xml"/><Relationship Id="rId2" Type="$OFFICE/styles" Target="styles.xml"/></Relationships>"""

    private fun workbook(rows: Int) = """<workbook xmlns="$MAIN" xmlns:r="$OFFICE"><sheets><sheet name="Payments" sheetId="1" r:id="rId1"/></sheets><definedNames><definedName name="_xlnm._FilterDatabase" localSheetId="0" hidden="1">Payments!${'$'}A${'$'}1:${'$'}${'A' + columns.size - 1}${'$'}$rows</definedName></definedNames></workbook>"""

    /** Amounts are grouped the Indian way: 1,21,800.00. */
    private const val STYLES = """<styleSheet xmlns="$MAIN"><numFmts count="3"><numFmt numFmtId="164" formatCode="dd\ mmm\ yyyy"/><numFmt numFmtId="165" formatCode="hh:mm\ AM/PM"/><numFmt numFmtId="166" formatCode="[&gt;=10000000]##\,##\,##\,##0.00;[&gt;=100000]##\,##\,##0.00;##,##0.00"/></numFmts><fonts count="2"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font></fonts><fills count="3"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill><fill><patternFill patternType="solid"><fgColor rgb="FF14211B"/><bgColor indexed="64"/></patternFill></fill></fills><borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders><cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="6"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"/><xf numFmtId="164" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1" applyAlignment="1"><alignment horizontal="left"/></xf><xf numFmtId="165" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1" applyAlignment="1"><alignment horizontal="left"/></xf><xf numFmtId="166" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1" applyAlignment="1"><alignment horizontal="right" indent="1"/></xf><xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment horizontal="right" indent="1"/></xf></cellXfs><cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>"""
}
