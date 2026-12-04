package com.lifora.core.data.finance

import com.lifora.core.model.finance.CategoryKind

/** Built-in starting data. Names are shown in the app language until the user renames them. */
internal object Seeds {
    data class CategorySeed(val key: String, val kind: CategoryKind, val icon: String, val color: Long, val children: List<String> = emptyList())

    const val BU_PERSONAL = "bu_personal"
    const val ACC_CASH = "acc_cash"

    val expense = listOf(
        CategorySeed("food", CategoryKind.EXPENSE, "restaurant", 0xFFF97316, listOf("groceries", "restaurant", "snacks")),
        CategorySeed("household", CategoryKind.EXPENSE, "home", 0xFF8B5CF6, listOf("rent", "household_items", "domestic_help")),
        CategorySeed("transport", CategoryKind.EXPENSE, "car", 0xFF0EA5E9, listOf("rickshaw", "cng", "bus", "ride_share", "fuel")),
        CategorySeed("utilities", CategoryKind.EXPENSE, "bolt", 0xFFEAB308, listOf("electricity", "gas", "water", "internet", "mobile_recharge")),
        CategorySeed("health", CategoryKind.EXPENSE, "health", 0xFFF43F5E, listOf("medicine", "doctor", "medical_tests")),
        CategorySeed("education", CategoryKind.EXPENSE, "school", 0xFF6366F1, listOf("tuition", "books")),
        CategorySeed("shopping", CategoryKind.EXPENSE, "bag", 0xFFEC4899, listOf("clothing", "electronics")),
        CategorySeed("maintenance", CategoryKind.EXPENSE, "build", 0xFF64748B),
        CategorySeed("business_exp", CategoryKind.EXPENSE, "store", 0xFF10B981, listOf("stock_purchase", "wages", "shop_rent", "packaging", "delivery")),
        CategorySeed("family_gifts", CategoryKind.EXPENSE, "gift", 0xFFD946EF, listOf("gifts", "charity")),
        CategorySeed("personal_care", CategoryKind.EXPENSE, "spa", 0xFF14B8A6),
        CategorySeed("entertainment", CategoryKind.EXPENSE, "movie", 0xFFA855F7),
        CategorySeed("fees", CategoryKind.EXPENSE, "receipt", 0xFF78716C),
        CategorySeed("other_expense", CategoryKind.EXPENSE, "more", 0xFF94A3B8),
    )

    val income = listOf(
        CategorySeed("sales", CategoryKind.INCOME, "store", 0xFF10B981),
        CategorySeed("commission", CategoryKind.INCOME, "percent", 0xFF06B6D4),
        CategorySeed("rent_income", CategoryKind.INCOME, "home", 0xFF8B5CF6),
        CategorySeed("salary", CategoryKind.INCOME, "work", 0xFF6366F1),
        CategorySeed("profit_interest", CategoryKind.INCOME, "trending", 0xFF22C55E),
        CategorySeed("gift_received", CategoryKind.INCOME, "gift", 0xFFD946EF),
        CategorySeed("other_income", CategoryKind.INCOME, "more", 0xFF94A3B8),
    )
}
