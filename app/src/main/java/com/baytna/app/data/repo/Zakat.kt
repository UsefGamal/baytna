package com.baytna.app.data.repo

import com.baytna.app.data.db.DebtEntity
import com.baytna.app.data.db.DebtPaymentEntity
import com.baytna.app.data.db.GameyaEntity
import com.baytna.app.data.db.HoldingEntity
import com.baytna.domain.invest.HoldingKind
import com.baytna.domain.invest.Portfolio
import com.baytna.domain.model.AccountType
import com.baytna.domain.money.CurrencyCode
import com.baytna.domain.money.Money
import com.baytna.domain.planning.DebtDirection
import com.baytna.domain.zakat.ZakatAsset
import com.baytna.domain.zakat.ZakatDebt
import com.baytna.domain.zakat.ZakatKind
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Everything in the app that zakat may be due on. A Savings account's balance includes the money put into its
 * investments, so their cost is taken out of it and each investment counts once, at today's value.
 */
fun HouseholdSnapshot.zakatAssets(holdings: List<HoldingEntity>): List<ZakatAsset> {
    val held = holdings.filter { it.closedAt == null && it.deletedAt == null && it.kindOrNull() != null }
    val investedByAccount = held.groupBy { it.accountId }.mapValues { (_, list) -> list.sumOf { it.costMinor } }
    val fromAccounts = accounts.filter { it.isActive && it.type != AccountType.CREDIT_CARD }.mapNotNull { a ->
        val balance = balanceInBase(a.id)
        val invested = if (a.type == AccountType.SAVINGS) investedByAccount[a.id] ?: 0L else 0L
        val value = balance?.let { Money((it.minor - invested).coerceAtLeast(0)) }
        if (value == Money.ZERO || balances[a.id]?.isPositive != true) return@mapNotNull null
        val currency = CurrencyCode.of(a.currency)
        val kind = when {
            currency?.isGold == true -> ZakatKind.GOLD
            currency != CurrencyCode.EGP -> ZakatKind.FOREIGN_CURRENCY
            a.type == AccountType.SAVINGS -> ZakatKind.SAVINGS
            else -> ZakatKind.EVERYDAY
        }
        ZakatAsset(a.id, kind, a.name, value, a.ownerUserId.takeUnless { a.isShared })
    }
    val shares = stockPrices(autoPriceRows)
    val fromHoldings = held.mapNotNull { h ->
        val input = h.toInput(shares) ?: return@mapNotNull null
        val interest = if (input.kind == HoldingKind.CERTIFICATE) yearlyInterest(h) else Money.ZERO
        ZakatAsset(h.id, input.kind.zakatKind(), h.name, Portfolio.value(input, rates), h.ownerUserId, interest)
    }
    return (fromAccounts + fromHoldings).sortedBy { it.kind }
}

/**
 * What the household owes: credit cards, money borrowed, and the rounds left in a gam'eya whose pot was already taken.
 * [gameyaName] labels the last one.
 */
fun HouseholdSnapshot.zakatDebts(
    debts: List<DebtEntity>,
    payments: List<DebtPaymentEntity>,
    gameyas: List<GameyaEntity>,
    gameyaName: (String) -> String = { it },
): List<ZakatDebt> {
    val cards = accounts.filter { it.isActive && it.type == AccountType.CREDIT_CARD }.mapNotNull { a ->
        val balance = balances[a.id] ?: Money.ZERO
        if (!balance.isNegative) null
        else ZakatDebt(a.id, a.name, rates.toBase(-balance.minor, a.currency)?.let(::Money), a.ownerUserId.takeUnless { a.isShared })
    }
    val paid = payments.filter { it.deletedAt == null }.groupBy { it.debtId }.mapValues { (_, list) -> list.sumOf { it.amountMinor } }
    val borrowed = debts.filter { it.deletedAt == null && it.direction == DebtDirection.BORROWED }.mapNotNull { d ->
        val left = d.amountMinor - (paid[d.id] ?: 0L)
        if (left <= 0) null else ZakatDebt(d.id, d.personName, rates.toBase(left, d.currency)?.let(::Money), d.ownerUserId)
    }
    val circles = gameyas.filter { it.deletedAt == null && it.payoutReceived }.mapNotNull { g ->
        val rounds = g.members - com.baytna.domain.planning.Gameyas.decodeRounds(g.paidRounds).count { it in 1..g.members }
        if (rounds <= 0) null
        else ZakatDebt(g.id, gameyaName(g.name), rates.toBase(g.contributionMinor * rounds, g.currency)?.let(::Money), g.ownerUserId)
    }
    return cards + borrowed + circles
}

private fun yearlyInterest(h: HoldingEntity): Money = Money(
    BigDecimal.valueOf(h.principalMinor).multiply(BigDecimal.valueOf((h.rateBps ?: 0).toLong()))
        .divide(BigDecimal.valueOf(10_000), 0, RoundingMode.HALF_EVEN).longValueExact(),
)

private fun HoldingKind.zakatKind() = when (this) {
    HoldingKind.CERTIFICATE -> ZakatKind.CERTIFICATE
    HoldingKind.MONEY_MARKET -> ZakatKind.CASH_FUND
    HoldingKind.FUND -> ZakatKind.FUND
    HoldingKind.STOCK -> ZakatKind.STOCK
    HoldingKind.GOLD -> ZakatKind.GOLD
    HoldingKind.FOREIGN_CURRENCY -> ZakatKind.FOREIGN_CURRENCY
}
