package com.spendpulse

import com.spendpulse.data.*
import com.spendpulse.parser.CardBill
import com.spendpulse.parser.CardBillParser
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Paying the credit card bill settles the EMIs charged to that card. */
class CardBillTest {
    private val today = LocalDate.of(2026, 12, 27)
    private fun on(m: Int, d: Int, y: Int = 2026) = LocalDate.of(y, m, d)
    private fun read(s: String, sender: String) = CardBillParser.parse(s, sender, on(12, 6))

    private fun buy(id: Long, instrument: Instrument = Instrument.DEBIT_CARD, bank: String? = "ICICI Bank", account: String? = "1234") = Txn(
        id = id, amountPaise = 12_180_000, isDebit = true, merchant = "FLIPKART INTERN", account = account, bank = bank,
        timestamp = on(11, 20).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),
        category = "Shopping", source = Source.SMS, instrument = instrument, excluded = true
    )
    private fun emi(id: String, buy: Long, paise: Long = 2_030_000) = Emi(id, "FLIPKART INTERN", paise, 6, "Shopping", 2026, 11, buy, null, 0)
    private val from = 2026 * 12 + 11
    private fun data(vararg bills: CardBill, paid: Map<String, Boolean> = emptyMap()) =
        DueData(paid = paid, meta = mapOf("a" to EmiMeta(8, null, from), "b" to EmiMeta(8, null, from)), bills = bills.toList())
    private fun bill(paise: Long, d: LocalDate = on(12, 6), bank: String = "ICICI Bank", last4: String? = "1234") = CardBill(paise, d, bank, last4)
    private fun item(d: DueData, buy: Txn = buy(1), at: LocalDate = today) = DueStore.items(d, listOf(emi("a", 1)), listOf(buy), at).single()

    @Test fun banksWordItManyWays() {
        listOf(
            "Dear Customer, Payment of INR 25,000.00 has been received on your ICICI Bank Credit Card Account 4xxx1234 on 06-DEC-26.Thank you." to "VM-ICICIT-S",
            "Payment of Rs 25,000.00 has been received on your ICICI Bank Credit Card XX1234 through Bharat Bill Payment System on 06-DEC-26." to "VM-ICICIT-S",
            "Dear Customer, we have received payment of Rs.25,000.00 towards your ICICI Bank Credit Card XX1234 on 06-Dec-26." to "VM-ICICIB-S",
            "Rs.25000.00 debited from HDFC Bank a/c XX4821 towards ICICI Credit Card XX1234 bill" to "VM-HDFCBK-S"
        ).forEach { (s, from) -> assertEquals(s, bill(2_500_000), read(s, from)) }
        assertEquals("SBI Card", read("Payment of Rs.25,000.00 credited to your SBI Credit Card ending 4321 on 06/12/26. Available limit Rs.80,000", "VM-SBICRD-S")!!.bank)
        assertEquals("4321", read("Thank you for your payment of INR 25,000 for Axis Bank Credit Card no. XX4321 received on 06-12-26", "VM-AXISBK-S")!!.last4)
    }

    @Test fun otherCardMessagesAreNotABillPaid() {
        listOf(
            "Your ICICI Bank Credit Card XX1234 statement is ready. Total due Rs 25,000.00, min due Rs 1,250.00, pay by 08-DEC-26",
            "Your ICICI Bank Credit Card XX1234 payment of Rs 25,000 is due on 08-DEC-26. Pls ignore if already paid",
            "INR 25,000.00 spent using ICICI Bank Card XX1234 on 03-Dec-26 on FLIPKART INTERN. Avl Limit: INR 1,00,000.00.",
            "Refund of Rs 500.00 from AMAZON credited to your ICICI Bank Credit Card XX1234 on 06-DEC-26",
            "Payment of Rs 25,000.00 on your ICICI Bank Credit Card XX1234 has failed."
        ).forEach { assertNull(it, read(it, "VM-ICICIT-S")) }
        // Which card was paid is not said.
        assertNull(read("Rs.25000.00 debited from a/c XX4821 to CRED UPI cred.club@axisb Ref 412345678901", "VM-HDFCBK-S"))
    }

    @Test fun theBillClosesTheDue() {
        assertEquals(DueStatus.OVERDUE, item(data()).status)
        val paid = item(data(bill(2_500_000)))
        assertEquals(DueStatus.PAID, paid.status)
        assertEquals(0L, DueMath.stillToPay(listOf(paid), today, true))
        assertEquals(2_030_000L, DueMath.paidThisMonth(listOf(paid), today))
        // Paid late still counts, and January stays open.
        val late = item(data(bill(2_500_000, on(12, 26))))
        assertEquals(1, late.periods.count { it.paid })
        assertEquals(DueStatus.PENDING, item(data(bill(2_500_000)), at = on(1, 5, 2027)).status)
    }

    @Test fun eachBillClosesOneMonth() {
        val both = item(data(bill(2_500_000), bill(2_400_000, on(1, 6, 2027))), at = on(1, 9, 2027))
        assertEquals(2, both.periods.count { it.paid })
        assertEquals(1, item(data(bill(9_000_000)), at = on(1, 9, 2027)).periods.count { it.paid })
    }

    @Test fun aBillThatCannotHoldTheEmiDoesNotCloseIt() {
        listOf(
            bill(125_000),                       // the minimum due
            bill(2_500_000, bank = "HDFC Bank"), // another bank's card
            bill(2_500_000, last4 = "9999"),     // another card
            bill(2_500_000, on(11, 19))          // before the purchase
        ).forEach { assertEquals("$it", DueStatus.OVERDUE, item(data(it)).status) }
        // Bought from a bank account, not on a card.
        assertEquals(DueStatus.OVERDUE, item(data(bill(2_500_000)), buy(1, Instrument.ACCOUNT)).status)
    }

    @Test fun twoEmisShareOneBill() {
        fun paid(paise: Long) = DueStore.items(data(bill(paise)), listOf(emi("a", 1), emi("b", 2, 1_000_000)), listOf(buy(1), buy(2)), today)
            .count { it.status == DueStatus.PAID }
        assertEquals(2, paid(3_100_000))
        assertEquals(1, paid(2_500_000))
    }

    @Test fun whatThePersonSaidWins() {
        assertEquals(DueStatus.OVERDUE, item(data(bill(2_500_000), paid = mapOf("a|$from" to false))).status)
    }

    @Test fun oneBillReportedTwiceIsKeptOnce() {
        val before = DueStore.data.value.bills.size
        assertTrue(DueStore.addBill(bill(777_700)))
        assertFalse(DueStore.addBill(bill(777_700, on(12, 7), last4 = null)))
        assertTrue(DueStore.addBill(bill(777_700, on(1, 6, 2027))))
        assertEquals(before + 2, DueStore.data.value.bills.size)
    }

    @Test fun billsAreSavedAndOldDataStillOpens() {
        val d = data(bill(2_500_000), bill(1, last4 = null))
        assertEquals(d, DueStore.decode(DueStore.encode(d)))
        assertTrue(DueStore.decode("""{"dues":[],"paid":{},"meta":{}}""").bills.isEmpty())
    }
}
