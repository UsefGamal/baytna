package com.baytna.domain.zakat

import com.baytna.domain.money.Money
import com.baytna.domain.money.Rates
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField
import java.time.temporal.ChronoUnit

/** What a counted item is, in display order. */
enum class ZakatKind { EVERYDAY, SAVINGS, CERTIFICATE, CASH_FUND, FUND, STOCK, GOLD, FOREIGN_CURRENCY }

/** The two views Egypt's Dar al-Ifta scholars give for bank certificates. */
enum class CertificateRule {
    /** 2.5% of the certificate's value, like any other savings. */
    VALUE,
    /** 10% of the interest and nothing on the principal, for people who live on the interest. */
    INTEREST,
}

/**
 * Something zakat may be due on. [value] is in EGP, null when its price or rate is missing. [ownerId] is the member it
 * belongs to, null when the household shares it. [yearlyInterest] is only used for certificates.
 */
data class ZakatAsset(
    val id: String,
    val kind: ZakatKind,
    val name: String,
    val value: Money?,
    val ownerId: String? = null,
    val yearlyInterest: Money = Money.ZERO,
)

/** Money owed to others, in EGP; null when its rate is missing. */
data class ZakatDebt(val id: String, val name: String, val amount: Money?, val ownerId: String? = null)

data class ZakatEstimate(
    /** Everything counted, before debts. */
    val counted: Money,
    val debts: Money,
    /** [counted] minus [debts], never below zero. This is what is compared with [nisab]. */
    val net: Money,
    /** Null when there is no gold price to work it out from. */
    val nisab: Money?,
    /** The part of [net] that 2.5% is taken from: all of it, less certificates counted by their interest. */
    val wealthCounted: Money,
    /** Interest that 10% is taken from; zero under [CertificateRule.VALUE]. */
    val interestCounted: Money,
    /** Zero below the nisab; null when the nisab is unknown. */
    val zakat: Money?,
    /** Items that would count but have no price or rate. */
    val unpriced: Int,
) {
    val reachesNisab: Boolean get() = nisab != null && net >= nisab
}

/**
 * Yearly zakat on money as Egypt's Dar al-Ifta describes it: 2.5% of the whole amount once it reaches the value of
 * 85 grams of 21K gold and a lunar year has passed, after debts. Fatwa numbers are in docs/DECISIONS.md.
 */
object ZakatCalculator {
    private const val NISAB_GRAMS = 85L
    private const val NISAB_KARAT = 21L
    private val WEALTH_RATE = BigDecimal("0.025")
    private val INTEREST_RATE = BigDecimal("0.10")

    /** 85 g of 21K gold at the household's price; worked out from 24K or 18K when 21K has no price. */
    fun nisab(rates: Rates): Money? {
        val (karat, gram) = listOf(21L to "GOLD21", 24L to "GOLD24", 18L to "GOLD18")
            .firstNotNullOfOrNull { (k, code) -> rates.rate(code)?.let { k to it } } ?: return null
        val minor = BigDecimal.valueOf(gram).multiply(BigDecimal.valueOf(NISAB_GRAMS * NISAB_KARAT))
            .divide(BigDecimal.valueOf(karat), 0, RoundingMode.HALF_EVEN)
        return Money(minor.longValueExact())
    }

    /**
     * [personId] limits the estimate to one member: their own items plus an equal share of shared ones, split between
     * [members] people. Null pools the whole household. Items whose id is in [excluded] are left out.
     */
    fun estimate(
        assets: List<ZakatAsset>,
        debts: List<ZakatDebt>,
        nisab: Money?,
        excluded: Set<String> = emptySet(),
        certificateRule: CertificateRule = CertificateRule.VALUE,
        personId: String? = null,
        members: Int = 1,
    ): ZakatEstimate {
        fun share(amount: Money, ownerId: String?) = shareOf(amount, ownerId, personId, members)
        val included = assets.filter { it.id !in excluded && belongsTo(it.ownerId, personId) }
        val counted = Money(included.sumOf { a -> a.value?.let { share(it, a.ownerId).minor } ?: 0L })
        val includedDebts = debts.filter { it.id !in excluded && belongsTo(it.ownerId, personId) }
        val owed = Money(includedDebts.sumOf { d -> d.amount?.let { share(it, d.ownerId).minor } ?: 0L })
        val net = maxOf(counted - owed, Money.ZERO)

        val byInterest = if (certificateRule == CertificateRule.INTEREST) included.filter { it.kind == ZakatKind.CERTIFICATE } else emptyList()
        val principal = Money(byInterest.sumOf { a -> a.value?.let { share(it, a.ownerId).minor } ?: 0L })
        val interest = Money(byInterest.sumOf { share(it.yearlyInterest, it.ownerId).minor })
        val wealth = maxOf(net - principal, Money.ZERO)
        val zakat = when {
            nisab == null -> null
            net < nisab -> Money.ZERO
            else -> wealth * WEALTH_RATE + interest * INTEREST_RATE
        }
        val unpriced = included.count { it.value == null } + includedDebts.count { it.amount == null }
        return ZakatEstimate(counted, owed, net, nisab, wealth, interest, zakat, unpriced)
    }

    fun belongsTo(ownerId: String?, personId: String?): Boolean = personId == null || ownerId == null || ownerId == personId

    /** The part of a shared amount that one of [members] people answers for; the whole amount otherwise. */
    fun shareOf(amount: Money, ownerId: String?, personId: String?, members: Int): Money =
        if (personId == null || ownerId != null || members <= 1) amount
        else Money(BigDecimal.valueOf(amount.minor).divide(BigDecimal.valueOf(members.toLong()), 0, RoundingMode.HALF_EVEN).longValueExact())

    private operator fun Money.times(rate: BigDecimal) =
        Money(BigDecimal.valueOf(minor).multiply(rate).setScale(0, RoundingMode.HALF_EVEN).longValueExact())
}

/**
 * The day zakat falls due each lunar year. It keeps the Hijri day, so it moves about 11 days earlier in the Gregorian
 * calendar every year. Uses the Umm al-Qura calendar, which can differ from Egypt's by a day.
 */
data class ZakatDay(val month: Int, val day: Int) {
    fun encode(): String = "$month-$day"

    /** The first due date on or after [today]. A 30th falls on the 29th in a short month. */
    fun next(today: LocalDate): LocalDate {
        val year = HijrahDate.from(today).get(ChronoField.YEAR)
        return (year..year + 1).map(::inYear).first { !it.isBefore(today) }
    }

    fun daysLeft(today: LocalDate): Long = ChronoUnit.DAYS.between(today, next(today))

    private fun inYear(year: Int): LocalDate {
        val first = HijrahDate.of(year, month, 1)
        return LocalDate.from(HijrahDate.of(year, month, minOf(day, first.lengthOfMonth())))
    }

    companion object {
        fun of(date: LocalDate): ZakatDay = HijrahDate.from(date).let {
            ZakatDay(it.get(ChronoField.MONTH_OF_YEAR), it.get(ChronoField.DAY_OF_MONTH))
        }

        fun decode(text: String?): ZakatDay? {
            val (m, d) = text?.split('-')?.takeIf { it.size == 2 }?.map { it.toIntOrNull() ?: return null } ?: return null
            return ZakatDay(m, d).takeIf { m in 1..12 && d in 1..30 }
        }
    }
}
