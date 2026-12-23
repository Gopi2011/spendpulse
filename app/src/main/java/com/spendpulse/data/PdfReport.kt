package com.spendpulse.data

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.spendpulse.ui.indianGroup
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A printable A4 report of the payments: totals, spending by category, then every payment.
 * Uses Android's own PDF writer, so it adds nothing to the size of the app. Amounts are always
 * written in full here, even when the screen is hiding them: the person asked for the file.
 */
object PdfReport {
    private const val W = 595
    private const val H = 842
    private const val LEFT = 36f
    private const val RIGHT = 559f
    private const val BOTTOM = 800f
    private const val GREEN = 0xFF217A57.toInt()
    private const val INK = 0xFF1B2430.toInt()
    private const val GREY = 0xFF6E766E.toInt()
    private const val LINE = 0xFFE3E0D8.toInt()

    private fun money(paise: Long) =
        "\u20B9" + indianGroup(paise / 100) + "." + (paise % 100).toString().padStart(2, '0')

    private fun paint(size: Float, color: Int = INK, bold: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun Canvas.right(text: String, y: Float, p: Paint, x: Float = RIGHT) =
        drawText(text, x - p.measureText(text), y, p)

    private fun fit(text: String, width: Float, p: Paint): String {
        if (p.measureText(text) <= width) return text
        val n = p.breakText(text, true, width - p.measureText("\u2026"), null)
        return text.take(n) + "\u2026"
    }

    fun write(out: OutputStream, txns: List<Txn>, period: String, names: Map<String, String>) {
        val rows = txns.sortedByDescending { it.timestamp }
        val counted = rows.filter { !it.excluded }
        val spent = counted.filter { it.isDebit }
        val day = SimpleDateFormat("dd MMM yyyy", Locale.US)

        val doc = PdfDocument()
        try {
            var number = 0
            lateinit var page: PdfDocument.Page
            lateinit var c: Canvas
            var y = 0f
            fun open() {
                page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, ++number).create())
                c = page.canvas
                y = 48f
            }
            fun close() {
                c.right("Page $number", 824f, paint(9f, GREY))
                doc.finishPage(page)
            }
            fun room(height: Float, header: () -> Unit = {}) {
                if (y + height <= BOTTOM) return
                close(); open(); header()
            }
            fun rule() = c.drawLine(LEFT, y, RIGHT, y, Paint().apply { color = LINE; strokeWidth = 1f })

            open()
            c.drawText("SpendPulse", LEFT, y, paint(22f, GREEN, true))
            c.right("Made on " + day.format(Date()), y, paint(9f, GREY))
            y += 20f
            c.drawText("Payments report \u00B7 $period", LEFT, y, paint(12f, GREY))
            y += 34f

            listOf(
                "Spent" to money(spent.sumOf { it.amountPaise }),
                "Received" to money(counted.filter { !it.isDebit }.sumOf { it.amountPaise }),
                "Payments" to rows.size.toString()
            ).forEachIndexed { i, (label, value) ->
                val x = LEFT + i * 180f
                c.drawText(label, x, y, paint(10f, GREY))
                c.drawText(value, x, y + 20f, paint(16f, INK, true))
            }
            y += 46f

            val byCategory = spent.groupBy { it.category }
                .map { (name, list) -> name to list.sumOf { it.amountPaise } }
                .sortedByDescending { it.second }
            if (byCategory.isNotEmpty()) {
                c.drawText("Spending by category", LEFT, y, paint(12f, INK, true))
                y += 18f
                byCategory.forEach { (name, total) ->
                    room(16f)
                    c.drawText(fit(name, 300f, paint(10f)), LEFT, y, paint(10f))
                    c.right(money(total), y, paint(10f))
                    y += 16f
                }
                y += 16f
            }

            fun heading() {
                val p = paint(9f, GREY, true)
                c.drawText("Date", LEFT, y, p)
                c.drawText("Paid to / from", 110f, y, p)
                c.drawText("Category", 340f, y, p)
                c.right("Amount", y, p)
                y += 7f; rule(); y += 15f
            }
            room(60f)
            heading()
            val text = paint(10f)
            rows.forEach { t ->
                room(18f) { heading() }
                c.drawText(day.format(Date(t.timestamp)), LEFT, y, text)
                val name = (names[t.vpa ?: t.merchant.lowercase()] ?: t.merchant) + if (t.excluded) " (not counted)" else ""
                c.drawText(fit(name, 220f, text), 110f, y, text)
                c.drawText(fit(t.category, 110f, text), 340f, y, text)
                val amount = if (t.isDebit) money(t.amountPaise) else "+" + money(t.amountPaise)
                c.right(amount, y, if (t.isDebit) text else paint(10f, GREEN, true))
                y += 18f
            }
            if (rows.isEmpty()) c.drawText("No payments in this period.", LEFT, y, text)
            close()
            doc.writeTo(out)
        } finally {
            doc.close()
        }
    }
}
