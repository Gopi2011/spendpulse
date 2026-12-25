package com.spendpulse

import com.spendpulse.data.CardAccount
import com.spendpulse.data.CardPairs
import com.spendpulse.data.Instrument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CardPairsTest {
    private fun card(last4: String, kind: Instrument, bank: String = "HDFC Bank") =
        CardAccount("acct|$last4", bank, last4, kind, 100_00, 2)

    @Test fun joinsOneAccountWithItsOneDebitCard() {
        val out = CardPairs.merge(listOf(
            card("4821", Instrument.ACCOUNT), card("9013", Instrument.DEBIT_CARD), card("5521", Instrument.CREDIT_CARD)
        ))
        assertEquals(2, out.size)
        val both = out.single { it.debitLast4 == "9013" }
        assertEquals("acct|4821+9013", both.key)
        assertEquals(200_00L, both.spentPaise)
        assertEquals(4, both.count)
    }

    @Test fun leavesThemApartWhenItCannotTell() {
        val two = listOf(card("4821", Instrument.ACCOUNT), card("1111", Instrument.ACCOUNT), card("9013", Instrument.DEBIT_CARD))
        assertEquals(3, CardPairs.merge(two).size)
        val banks = listOf(card("4821", Instrument.ACCOUNT), card("9013", Instrument.DEBIT_CARD, "SBI"))
        assertEquals(2, CardPairs.merge(banks).size)
    }

    @Test fun pairsBySimEvenWithTwoAccountsInOneBank() {
        val out = CardPairs.merge(listOf(
            card("9620", Instrument.ACCOUNT).copy(sim = 1), card("8042", Instrument.ACCOUNT).copy(sim = 2),
            card("4375", Instrument.DEBIT_CARD).copy(sim = 1)
        ))
        assertEquals(listOf("acct|8042", "acct|9620+4375"), out.map { it.key })
    }

    @Test fun simJoinsNamesThatDiffer() {
        val out = CardPairs.merge(listOf(
            card("9620", Instrument.ACCOUNT, "Cbssbi").copy(sim = 1), card("4375", Instrument.DEBIT_CARD, "SBI").copy(sim = 1)
        ))
        assertEquals("acct|9620+4375", out.single().key)
    }

    @Test fun differentSimsStayApart() {
        val out = CardPairs.merge(listOf(
            card("8042", Instrument.ACCOUNT).copy(sim = 2), card("4375", Instrument.DEBIT_CARD).copy(sim = 1)
        ))
        assertEquals(2, out.size)
    }

    @Test fun tappingTheJoinedCardShowsBothNumbers() {
        assertTrue(CardPairs.matches("acct|4821+9013", "acct|9013"))
        assertTrue(CardPairs.matches("acct|4821+9013", "acct|4821"))
        assertFalse(CardPairs.matches("acct|4821+9013", "acct|5521"))
        assertFalse(CardPairs.matches("acct|4821", null))
    }
}
