package com.baytna.domain

import com.baytna.domain.capture.AlertDirection
import com.baytna.domain.capture.AlertDirection.CREDIT
import com.baytna.domain.capture.AlertDirection.DEBIT
import com.baytna.domain.capture.AlertParser
import com.baytna.domain.capture.CaptureSource
import com.baytna.domain.money.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AlertParserTest {
    private fun check(
        text: String, source: CaptureSource, direction: AlertDirection, minor: Long,
        party: String? = null, last4: String? = null, balance: Long? = null,
    ) {
        val a = AlertParser.parse(text, source) ?: error("not parsed: $text")
        assertEquals(text, direction, a.direction)
        assertEquals(text, Money(minor), a.amount)
        assertEquals(text, "EGP", a.currency)
        if (party != null) assertEquals(text, party, a.counterparty)
        if (last4 != null) assertEquals(text, last4, a.last4)
        assertEquals(text, balance?.let(::Money), a.balance)
    }

    @Test fun cib() {
        check(
            "Your credit card ending with 1234 was charged for EGP 1,250.00 at CARREFOUR MAADI on 02/12/26 13:45. Available limit EGP 23,750.00",
            CaptureSource.CIB, DEBIT, 125_000, "CARREFOUR MAADI", "1234", 2_375_000,
        )
        check("Dear Customer, your account **5678 has been debited with EGP 500.00 for InstaPay transfer on 02/12/2026.", CaptureSource.CIB, DEBIT, 50_000, last4 = "5678")
        check("Your account **5678 has been credited with EGP 20,000.00 on 25/11/2026", CaptureSource.CIB, CREDIT, 2_000_000)
    }

    @Test fun nbeArabic() {
        check(
            "تم خصم مبلغ 350.00 جنيه من حسابكم رقم ***4321 لدى VODAFONE EG بتاريخ 02/12/2026. الرصيد المتاح 12,500.00 جنيه",
            CaptureSource.NBE, DEBIT, 35_000, "VODAFONE EG", "4321", 1_250_000,
        )
        check("تم إيداع مبلغ 15,000.00 ج.م في حسابكم رقم ***4321 بتاريخ 25/11/2026", CaptureSource.NBE, CREDIT, 1_500_000, last4 = "4321")
        check("تم خصم ٢٥٠٫٥٠ جنيه من بطاقتكم", CaptureSource.NBE, DEBIT, 25_050)
    }

    @Test fun banqueMisr() {
        check(
            "Purchase transaction with your card ending 9876 for EGP 89.50 at TALABAT on 02-12-2026. Balance: EGP 4,210.50",
            CaptureSource.BANQUE_MISR, DEBIT, 8_950, "TALABAT", "9876", 421_050,
        )
        check("ATM withdrawal of LE 2000 from card 9876", CaptureSource.BANQUE_MISR, DEBIT, 200_000, last4 = "9876")
    }

    @Test fun qnb() {
        check("QNB ALAHLI: A transaction of EGP 2,000.00 was made on your card ***1111 at AMAZON EG", CaptureSource.QNB, DEBIT, 200_000, "AMAZON EG", "1111")
        check("Your account 2222 was credited with EGP 30,000.00 Salary", CaptureSource.QNB, CREDIT, 3_000_000, last4 = "2222")
    }

    @Test fun instapay() {
        check("You have received EGP 750.00 from Ahmed Ali via InstaPay. Ref: 123456", CaptureSource.INSTAPAY, CREDIT, 75_000, "Ahmed Ali")
        check("You have sent EGP 1,000.00 to mohamed@instapay successfully.", CaptureSource.INSTAPAY, DEBIT, 100_000, "mohamed@instapay")
    }

    @Test fun vodafoneCash() {
        check(
            "تم استلام مبلغ 500 جنيه من رقم 01012345678؛ رصيدك الحالي 1,250.00 جنيه",
            CaptureSource.VODAFONE_CASH, CREDIT, 50_000, "01012345678", balance = 125_000,
        )
        check(
            "تم تحويل مبلغ 200.00 جنيه إلى رقم 01198765432 بنجاح. رصيدك الحالي 1,050.00 جنيه",
            CaptureSource.VODAFONE_CASH, DEBIT, 20_000, "01198765432", balance = 105_000,
        )
    }

    @Test fun ignoresCodesDeclinesAndChatter() {
        assertNull(AlertParser.parse("Your OTP for a transaction of EGP 500 at AMAZON is 123456"))
        assertNull(AlertParser.parse("Transaction of EGP 300 at ZARA was declined"))
        assertNull(AlertParser.parse("كود التحقق الخاص بك هو 4455"))
        assertNull(AlertParser.parse("Enjoy 20% off at Carrefour this weekend!"))
        assertNull(AlertParser.parse("See you at 5"))
    }

    @Test fun sources() {
        assertEquals(CaptureSource.CIB, AlertParser.sourceFor("CIB"))
        assertEquals(CaptureSource.QNB, AlertParser.sourceFor("QNB ALAHLI"))
        assertEquals(CaptureSource.NBE, AlertParser.sourceFor("NBE"))
        assertEquals(CaptureSource.BANQUE_MISR, AlertParser.sourceFor("BanqueMisr"))
        assertEquals(CaptureSource.VODAFONE_CASH, AlertParser.sourceFor("VF-Cash"))
        assertEquals(CaptureSource.INSTAPAY, AlertParser.sourceFor(null, "com.egyptianbanks.instapay"))
        assertNull(AlertParser.sourceFor("+201001234567"))
        assertEquals(CaptureSource.INSTAPAY, AlertParser.sourceFromText("You have received EGP 5 via InstaPay"))
    }
}
