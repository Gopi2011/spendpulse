package com.spendpulse

import com.spendpulse.data.*
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

class ExcelReportTest {
    private val zone = ZoneId.of("Asia/Kolkata")

    private fun txn(name: String, paise: Long, debit: Boolean = true, note: String = "", excluded: Boolean = false) = Txn(
        amountPaise = paise, isDebit = debit, merchant = name, account = "0482", bank = "ICICI Bank", note = note, excluded = excluded,
        timestamp = LocalDateTime.of(2026, 12, 27, 1, 30).atZone(zone).toInstant().toEpochMilli(),
        category = "Home & Rent", subCategory = "House help", source = Source.SMS
    )

    /** Each file inside the workbook, checked to be well-formed XML. */
    private fun open(txns: List<Txn>, names: Map<String, String> = emptyMap()): Map<String, String> {
        val out = ByteArrayOutputStream()
        ExcelReport.write(out, txns, names, zone)
        val files = LinkedHashMap<String, String>()
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zip ->
            generateSequence { zip.nextEntry }.forEach { files[it.name] = String(zip.readBytes()) }
        }
        files.values.forEach { DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it.byteInputStream()) }
        return files
    }

    private fun sheet(vararg t: Txn, names: Map<String, String> = emptyMap()) = open(t.toList(), names)["xl/worksheets/sheet1.xml"]!!

    @Test fun amountsAndDatesAreNumbers() {
        val s = sheet(txn("DMART", 12_180_050), txn("SALARY", 500, debit = false))
        assertTrue(s.contains("""<c r="A2" s="2"><v>46383</v></c>"""))
        assertTrue(s.contains("""<c r="B2" s="3"><v>0.0625</v></c>"""))
        assertTrue(s.contains("""<c r="F2" s="4"><v>121800.50</v></c>"""))
        assertTrue(s.contains("""<c r="G3" s="4"><v>5.00</v></c>"""))
        assertFalse(s.contains("""r="F3""""))
    }

    @Test fun oddTextIsSafe() {
        val s = sheet(txn("A&B <Shop>", 100, note = "=1+1 \"tea\" \u0001\uD83C\uDF75 \u0BA4\u0BC7\u0BA8\u0BC0\u0BB0\u0BCD"))
        assertTrue(s.contains("A&amp;B &lt;Shop&gt;"))
        assertTrue(s.contains("""t="inlineStr"><is><t xml:space="preserve">=1+1 "tea" """))
        assertFalse(s.contains('\u0001'))
    }

    @Test fun namesAccountsAndLeftOutOnesAreShown() {
        val s = sheet(txn("RAVI KUMAR", 100, excluded = true), names = mapOf("ravi kumar" to "Anna"))
        assertTrue(s.contains(">Anna<"))
        assertTrue(s.contains(">0482<"))
        assertTrue(s.contains(""">No<"""))
    }

    @Test fun noPaymentsStillOpens() = assertEquals(6, open(emptyList()).size)
}
