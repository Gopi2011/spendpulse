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

    /** One bank writes "XX612" in one alert and "XX5612" in the next. */
    @Test fun threeAndFourDigitsOfOneAccountAreOneCard() {
        val out = CardPairs.merge(listOf(card("612", Instrument.ACCOUNT), card("5612", Instrument.ACCOUNT)))
        assertEquals("acct|5612+612", out.single().key)
        assertEquals("5612", out.single().last4)
        assertEquals(200_00L, out.single().spentPaise)
        assertTrue(CardPairs.matches(out.single().key, "acct|612"))
    }

    @Test fun shortDigitsStayApartWhenTheyCouldBeAnyone() {
        val other = listOf(card("612", Instrument.ACCOUNT), card("5612", Instrument.ACCOUNT, "SBI"))
        assertEquals(2, CardPairs.merge(other).size)
        val two = listOf(card("612", Instrument.ACCOUNT), card("5612", Instrument.ACCOUNT), card("1612", Instrument.ACCOUNT))
        assertEquals(3, CardPairs.merge(two).size)
        val credit = listOf(card("612", Instrument.ACCOUNT), card("5612", Instrument.CREDIT_CARD))
        assertEquals(2, CardPairs.merge(credit).size)
    }

    /** Several banks on one SIM used to stop every one of them from pairing. */
    @Test fun pairsOneBankOnASimThatSeveralBanksUse() {
        val out = CardPairs.merge(listOf(
            card("3310", Instrument.ACCOUNT, "Indian Bank").copy(sim = 1), card("7781", Instrument.DEBIT_CARD, "Indian Bank").copy(sim = 1),
            card("203", Instrument.ACCOUNT, "ICICI Bank").copy(sim = 1), card("6621", Instrument.ACCOUNT, "Indian Bank").copy(sim = 2)
        ))
        assertEquals(setOf("acct|3310+7781", "acct|203", "acct|6621"), out.map { it.key }.toSet())
    }

    @Test fun onlyCardsWithABalanceAreShown() {
        val cards = listOf(
            card("203", Instrument.ACCOUNT, "ICICI Bank"), card("9104", Instrument.CREDIT_CARD, "ICICI Bank"),
            card("612", Instrument.ACCOUNT, "IDFC First"), card("5612", Instrument.ACCOUNT, "IDFC First"),
            card("3310", Instrument.ACCOUNT, "Indian Bank"), card("6621", Instrument.ACCOUNT, "Indian Bank"),
            card("7781", Instrument.DEBIT_CARD, "Indian Bank")
        )
        val known = setOf("203", "9104", "5612", "3310", "7781")
        val out = CardPairs.shown(cards) { c -> CardPairs.numbers(c).any { it in known } }
        assertEquals(setOf("acct|203", "acct|9104", "acct|5612+612", "acct|3310+7781"), out.map { it.key }.toSet())
    }

    /** Reading the list a second time must not hang another debit card on a finished pair. */
    @Test fun aFinishedPairTakesNoSecondDebitCard() {
        val once = CardPairs.merge(listOf(card("4821", Instrument.ACCOUNT), card("9013", Instrument.DEBIT_CARD)))
        assertEquals(2, CardPairs.merge(once + card("7777", Instrument.DEBIT_CARD)).size)
    }
}
