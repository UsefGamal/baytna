package com.baytna.domain.finance

import com.baytna.domain.model.LedgerEntry
import com.baytna.domain.money.Money

/** A null [accountId] covers all accounts, or those without a limit of their own for the category. */
data class DraftLimit(val categoryId: String, val amount: Money, val accountId: String? = null)

/** A suggested budget built from what really happened in another month. Nothing is saved until the user confirms it. */
data class BudgetDraft(
    val income: Money,
    /** Largest first; only categories with money left after refunds. */
    val limits: List<DraftLimit>,
    val savings: Money,
    /** Spending that can't become a category limit: uncategorized, or in a category that can no longer be used. */
    val leftOut: Money,
) {
    companion object {
        /**
         * [entries] is the full ledger of the month to learn from. Income and spending follow the Budgets screen's
         * rules (savings accounts left out, refunds netted); savings is the net amount moved into savings accounts,
         * or zero when more came out than went in. Only [usableCategoryIds] can get a limit. With [splitAccountIds], each
         * category gets one limit per account in it that was spent from; spending from any other account shares one limit.
         */
        fun fromMonth(
            entries: List<LedgerEntry>, savingsAccountIds: Set<String>, usableCategoryIds: Set<String>, splitAccountIds: Set<String> = emptySet(),
        ): BudgetDraft {
            val spendable = CashFlowCalculator.spendable(entries, savingsAccountIds)
            val (usable, other) = CashFlowCalculator.spendingByCategory(spendable).entries
                .filter { it.value.isPositive }
                .partition { it.key in usableCategoryIds }.let { (a, b) -> a.map { it.key }.toSet() to b }
            val limits = spendable.groupBy { e -> e.accountId.takeIf { it in splitAccountIds } }.flatMap { (account, own) ->
                CashFlowCalculator.spendingByCategory(own).filter { it.key in usable && it.value.isPositive }
                    .map { DraftLimit(it.key!!, it.value, account) }
            }
            return BudgetDraft(
                income = CashFlowCalculator.summarize(spendable).income,
                limits = limits.sortedByDescending { it.amount.minor },
                savings = Money(CashFlowCalculator.movedToSavings(entries, savingsAccountIds).minor.coerceAtLeast(0L)),
                leftOut = Money(other.sumOf { it.value.minor }),
            )
        }
    }
}
