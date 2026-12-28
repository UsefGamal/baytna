package com.baytna.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.baytna.app.R
import com.baytna.app.data.db.CategoryEntity
import com.baytna.app.ui.house.Ph
import com.baytna.app.ui.theme.CategoryPalette

object CategoryIcons {
    val all: List<Pair<String, ImageVector>> = listOf(
        "home" to Ph.House,
        "cart" to Ph.Basket,
        "bolt" to Ph.Lightning,
        "car" to Ph.Car,
        "food" to Ph.ForkKnife,
        "health" to Ph.FirstAid,
        "bag" to Ph.TShirt,
        "movie" to Ph.Popcorn,
        "family" to Ph.UsersThree,
        "subscriptions" to Ph.Repeat,
        "person" to Ph.User,
        "savings" to Ph.PiggyBank,
        "salary" to Ph.Money,
        "money" to Ph.Coins,
        "other" to Ph.SquaresFour,
    )
    private val byKey = all.toMap()
    fun of(key: String): ImageVector = byKey[key] ?: Ph.SquaresFour

    val palette: List<Long> get() = CategoryPalette.swatches
}

/** The category's color in the Evergreen category palette (see [CategoryPalette]). */
fun CategoryEntity.colorValue() = Color(resolvedColor())

fun CategoryEntity.resolvedColor(): Long = CategoryPalette.resolve(systemKey, color)

private fun systemNameRes(key: String): Int? = when (key) {
    "housing" -> R.string.cat_housing
    "groceries" -> R.string.cat_groceries
    "utilities" -> R.string.cat_utilities
    "transport" -> R.string.cat_transport
    "food_delivery" -> R.string.cat_food_delivery
    "health" -> R.string.cat_health
    "shopping" -> R.string.cat_shopping
    "entertainment" -> R.string.cat_entertainment
    "family" -> R.string.cat_family
    "subscriptions" -> R.string.cat_subscriptions
    "personal" -> R.string.cat_personal
    "savings_planning" -> R.string.cat_savings_planning
    "other" -> R.string.cat_other
    "salary" -> R.string.cat_salary
    "other_income" -> R.string.cat_other_income
    else -> null
}

@Composable
fun CategoryEntity.displayName(): String = systemKey?.let { systemNameRes(it) }?.let { stringResource(it) } ?: name

fun CategoryEntity.displayName(context: android.content.Context): String =
    systemKey?.let { systemNameRes(it) }?.let { context.getString(it) } ?: name
