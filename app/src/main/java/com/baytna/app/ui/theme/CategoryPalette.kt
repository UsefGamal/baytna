package com.baytna.app.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * One color per category, reused for category icons, spending bars, breakdown charts and transaction icons.
 * Category colors identify a category only; income and expense status always uses [FinanceColors].
 */
object CategoryPalette {
    /** Default color for each system category, keyed by systemKey. */
    val bySystemKey: Map<String, Long> = mapOf(
        "housing" to 0xFF5B7DB1,
        "groceries" to 0xFF26966D,
        "utilities" to 0xFFC79A45,
        "transport" to 0xFF4A9FA2,
        "food_delivery" to 0xFFD08159,
        "health" to 0xFFCF6F7A,
        "shopping" to 0xFF9A7FB0,
        "entertainment" to 0xFFC16B98,
        "family" to 0xFF6A8F5A,
        "subscriptions" to 0xFF7F8FA8,
        "personal" to 0xFFA18A78,
        "savings_planning" to 0xFF2F7F8C,
        "other" to 0xFF8E968F,
        "salary" to 0xFF21865B,
        "other_income" to 0xFF5DA37A,
    )

    /** Swatches offered when creating or editing a category. */
    val swatches: List<Long> = listOf(
        0xFF26966D, 0xFF5B7DB1, 0xFFC79A45, 0xFF4A9FA2, 0xFFD08159, 0xFFCF6F7A,
        0xFF9A7FB0, 0xFFC16B98, 0xFF6A8F5A, 0xFF2F7F8C, 0xFFA18A78, 0xFF8E968F,
    )

    /** Tick drawn on the selected swatch; dark enough on every swatch. */
    val swatchCheck = Color(0xFF111111)

    // Colors stored before the Evergreen palette. Categories still holding one are shown in the new palette,
    // so existing households update without a database migration; a color the user picked since is kept.
    private val legacySeed: Map<String, Long> = mapOf(
        "housing" to 0xFF5B8DEF, "groceries" to 0xFF16A36A, "utilities" to 0xFFE6A23C, "transport" to 0xFF4FB3BF,
        "food_delivery" to 0xFFEF8A5B, "health" to 0xFFE36D6D, "shopping" to 0xFFB57EDC, "entertainment" to 0xFFD96BA0,
        "family" to 0xFF8C9EFF, "subscriptions" to 0xFF7986CB, "personal" to 0xFFA1887F, "savings_planning" to 0xFF26A69A,
        "other" to 0xFF90A4AE, "salary" to 0xFF16A36A, "other_income" to 0xFF43A047,
    )
    private val legacySwatch: Map<Long, Long> = listOf(
        0xFF16A36A, 0xFF5B8DEF, 0xFFE6A23C, 0xFF4FB3BF, 0xFFEF8A5B, 0xFFE36D6D,
        0xFFB57EDC, 0xFFD96BA0, 0xFF8C9EFF, 0xFF26A69A, 0xFFA1887F, 0xFF90A4AE,
    ).zip(swatches).toMap()

    fun resolve(systemKey: String?, stored: Long): Long {
        if (systemKey != null && legacySeed[systemKey] == stored) return bySystemKey.getValue(systemKey)
        return legacySwatch[stored] ?: stored
    }
}
