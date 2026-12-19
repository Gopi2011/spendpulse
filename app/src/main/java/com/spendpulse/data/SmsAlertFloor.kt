package com.spendpulse.data

import java.util.Calendar

/**
 * From 1 January 2027 the RBI only requires banks to text for transactions ABOVE Rs 500.
 * Below that each bank decides, and they have decided differently:
 *   HDFC   stops SMS for UPI of Rs 500 or less (1 Jan)
 *   ICICI  stops SMS for electronic banking of Rs 500 or less (7 Jan)
 *   Canara keeps SMS for debits above Rs 200
 *   IndusInd moves small transactions to email
 * So SMS alone stops being a complete record of small spending, and the notification
 * listener becomes the only live source for it. This is what the app warns about.
 */
object SmsAlertFloor {

    /** 1 January 2027, local time. */
    val effectiveFrom: Long = Calendar.getInstance().apply {
        clear(); set(2027, Calendar.JANUARY, 1)
    }.timeInMillis

    /** Rs 500 in paise: the level the RBI still requires banks to text above. */
    const val DEFAULT_PAISE = 50_000L

    private val floors = mapOf(
        "HDFC Bank" to 50_000L,
        "ICICI Bank" to 50_000L,
        "IndusInd" to 50_000L,
        "Canara Bank" to 20_000L
    )

    /** Below this, that bank may send nothing by SMS. */
    fun forBank(bank: String?): Long = floors[bank] ?: DEFAULT_PAISE

    fun inForce(now: Long = System.currentTimeMillis()) = now >= effectiveFrom

    /** True when this payment is one the bank is no longer obliged to text about. */
    fun mayGoUntexted(bank: String?, amountPaise: Long, now: Long = System.currentTimeMillis()) =
        inForce(now) && amountPaise <= forBank(bank)
}
