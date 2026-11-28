package com.baytna.app.data.repo

import com.baytna.app.ui.theme.CategoryPalette
import com.baytna.domain.model.CategoryType

/** Default categories from the product spec. Names are localized in the UI by [key]. */
data class SeedCategory(val key: String, val icon: String, val color: Long, val type: CategoryType)

object Seed {
    val categories = listOf(
        SeedCategory("housing", "home", CategoryPalette.bySystemKey.getValue("housing"), CategoryType.EXPENSE),
        SeedCategory("groceries", "cart", CategoryPalette.bySystemKey.getValue("groceries"), CategoryType.EXPENSE),
        SeedCategory("utilities", "bolt", CategoryPalette.bySystemKey.getValue("utilities"), CategoryType.EXPENSE),
        SeedCategory("transport", "car", CategoryPalette.bySystemKey.getValue("transport"), CategoryType.EXPENSE),
        SeedCategory("food_delivery", "food", CategoryPalette.bySystemKey.getValue("food_delivery"), CategoryType.EXPENSE),
        SeedCategory("health", "health", CategoryPalette.bySystemKey.getValue("health"), CategoryType.EXPENSE),
        SeedCategory("shopping", "bag", CategoryPalette.bySystemKey.getValue("shopping"), CategoryType.EXPENSE),
        SeedCategory("entertainment", "movie", CategoryPalette.bySystemKey.getValue("entertainment"), CategoryType.EXPENSE),
        SeedCategory("family", "family", CategoryPalette.bySystemKey.getValue("family"), CategoryType.EXPENSE),
        SeedCategory("subscriptions", "subscriptions", CategoryPalette.bySystemKey.getValue("subscriptions"), CategoryType.EXPENSE),
        SeedCategory("personal", "person", CategoryPalette.bySystemKey.getValue("personal"), CategoryType.EXPENSE),
        SeedCategory("savings_planning", "savings", CategoryPalette.bySystemKey.getValue("savings_planning"), CategoryType.EXPENSE),
        SeedCategory("other", "other", CategoryPalette.bySystemKey.getValue("other"), CategoryType.EXPENSE),
        SeedCategory("salary", "salary", CategoryPalette.bySystemKey.getValue("salary"), CategoryType.INCOME),
        SeedCategory("other_income", "money", CategoryPalette.bySystemKey.getValue("other_income"), CategoryType.INCOME),
    )
}
