package com.spendpulse

import com.spendpulse.data.Payee
import com.spendpulse.data.Source
import com.spendpulse.data.Txn
import com.spendpulse.parser.TxnParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PeopleTest {
    private fun read(sms: String, sender: String = "VM-ICICIT-S", category: String = "Other"): Txn {
        val p = TxnParser.parse(sms, sender)!!
        return Txn(
            amountPaise = p.amountPaise, isDebit = p.isDebit, merchant = p.merchant, utr = p.utr, timestamp = 0,
            category = category, source = Source.SMS, vpa = p.vpa, isPerson = p.isPerson, bank = p.bank, instrument = p.instrument
        )
    }
    private fun icici(name: String) = "ICICI Bank Acct XX821 debited for Rs 500.00 on 24-Dec-26; $name credited. UPI:412345678906."

    @Test fun aNameWithoutAUpiIdIsAPerson() {
        for (name in listOf("RAVI KUMAR", "K. Ramesh", "PRIYA", "MOHAMMED ALI KHAN")) assertTrue(name, Payee.isPerson(read(icici(name))))
        assertTrue(Payee.isPerson(read("Sent Rs.1500 from Kotak a/c XX2211 to 9876543210@ybl on 19-12-26. UPI Ref 223344556677", "VK-KOTAKB-S")))
    }

    @Test fun shopsAndBankWordingAreNot() {
        for (name in listOf("UBER", "SRI MURUGAN STORES", "ANBU TRADERS", "ACME PVT LTD", "RAZORPAY PAYMENTS", "CITY MOBILES"))
            assertFalse(name, Payee.isPerson(read(icici(name))))
    }

    @Test fun aNameTheUserFiledAsAShopIsNot() {
        assertFalse(Payee.isPerson(read(icici("KAVITHA"), category = "Groceries")))
        assertTrue(Payee.isPerson(read(icici("KAVITHA"), category = "Lending")))
    }

    @Test fun cardAndTypedPaymentsAreNot() {
        assertFalse(Payee.isPerson(read("INR 199 spent on your Axis Bank Credit Card XX5521 at RAVI KUMAR on 12-12-26", "AX-AXISBK-S")))
        assertFalse(Payee.isPerson(read(icici("RAVI KUMAR")).copy(source = Source.MANUAL)))
    }

    @Test fun oneSpellingWithAndOneWithoutAUpiIdAreOnePerson() {
        val a = read(icici("RAVI KUMAR"))
        val b = a.copy(merchant = "ravikumar@okaxis", vpa = "ravikumar@okaxis", isPerson = true)
        assertEquals(1, Payee.top(listOf(a, b), emptyMap(), Int.MAX_VALUE).size)
    }

    @Test fun aPayeeIsShownAsItIsUsuallyFiled() {
        val t = read(icici("RAVI KUMAR"))
        fun filed(vararg f: Pair<String, String?>) = Payee.usualFiling(f.map { t.copy(category = it.first, subCategory = it.second) })
        assertEquals("Investments" to "Stocks", filed("Investments" to "Stocks", "Investments" to "Stocks", "Other" to null))
        assertEquals("Shopping" to null, filed("Shopping" to "Clothes", "Shopping" to null, "Shopping" to null))
        assertEquals("Food" to null, filed("Other" to null, "Food" to null))
        assertEquals("Other" to null, filed("Other" to null, "Other" to null, "Food" to "Tea"))
    }
}
