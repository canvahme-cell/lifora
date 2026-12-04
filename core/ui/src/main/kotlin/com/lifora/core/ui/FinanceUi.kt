package com.lifora.core.ui

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Agriculture
import androidx.compose.material.icons.outlined.Bed
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material.icons.outlined.ChildCare
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Factory
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.LocalCafe
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocalHospital
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Percent
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.Phishing
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Redeem
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material.icons.outlined.SportsSoccer
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.VolunteerActivism
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.outlined.Work
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.lifora.core.model.finance.Account
import com.lifora.core.model.finance.AccountType
import com.lifora.core.model.finance.BusinessUnit
import com.lifora.core.model.finance.Category
import com.lifora.core.model.finance.TxnType

/** Icons the user can pick for categories and business units. */
object FinanceIcons {
    val all: Map<String, ImageVector> = linkedMapOf(
        "restaurant" to Icons.Outlined.Restaurant,
        "cart" to Icons.Outlined.ShoppingCart,
        "home" to Icons.Outlined.Home,
        "car" to Icons.Outlined.DirectionsCar,
        "bolt" to Icons.Outlined.Bolt,
        "health" to Icons.Outlined.LocalHospital,
        "school" to Icons.Outlined.School,
        "bag" to Icons.Outlined.ShoppingBag,
        "clothes" to Icons.Outlined.Checkroom,
        "build" to Icons.Outlined.Build,
        "store" to Icons.Outlined.Storefront,
        "gift" to Icons.Outlined.Redeem,
        "charity" to Icons.Outlined.VolunteerActivism,
        "spa" to Icons.Outlined.Spa,
        "movie" to Icons.Outlined.Movie,
        "receipt" to Icons.AutoMirrored.Outlined.ReceiptLong,
        "percent" to Icons.Outlined.Percent,
        "work" to Icons.Outlined.Work,
        "trending" to Icons.AutoMirrored.Outlined.TrendingUp,
        "person" to Icons.Outlined.Person,
        "fish" to Icons.Outlined.Phishing,
        "bed" to Icons.Outlined.Bed,
        "shipping" to Icons.Outlined.LocalShipping,
        "farm" to Icons.Outlined.Agriculture,
        "factory" to Icons.Outlined.Factory,
        "computer" to Icons.Outlined.Computer,
        "phone" to Icons.Outlined.PhoneAndroid,
        "cafe" to Icons.Outlined.LocalCafe,
        "water" to Icons.Outlined.WaterDrop,
        "flight" to Icons.Outlined.Flight,
        "child" to Icons.Outlined.ChildCare,
        "pets" to Icons.Outlined.Pets,
        "sports" to Icons.Outlined.SportsSoccer,
        "savings" to Icons.Outlined.Savings,
        "more" to Icons.Outlined.MoreHoriz,
    )

    fun of(key: String?): ImageVector = all[key] ?: Icons.Outlined.Category

    fun of(type: AccountType): ImageVector = when (type) {
        AccountType.CASH -> Icons.Outlined.Payments
        AccountType.BKASH, AccountType.NAGAD, AccountType.ROCKET -> Icons.Outlined.PhoneAndroid
        AccountType.BANK -> Icons.Outlined.AccountBalance
        AccountType.CARD -> Icons.Outlined.CreditCard
        AccountType.OTHER -> Icons.Outlined.AccountBalanceWallet
    }

    /** Colours offered when creating a business unit or category. */
    val colors: List<Long> = listOf(
        0xFF6366F1, 0xFF8B5CF6, 0xFFEC4899, 0xFFF43F5E, 0xFFF97316, 0xFFF59E0B, 0xFFEAB308,
        0xFF22C55E, 0xFF10B981, 0xFF14B8A6, 0xFF06B6D4, 0xFF0EA5E9, 0xFF3B82F6, 0xFF64748B,
    )

    fun gradient(color: Long): List<Color> {
        val c = Color(color)
        return listOf(c, c.copy(red = (c.red + 0.12f).coerceAtMost(1f), blue = (c.blue + 0.18f).coerceAtMost(1f)))
    }

    fun accountColor(type: AccountType): Long = when (type) {
        AccountType.BKASH -> 0xFFE2136E
        AccountType.NAGAD -> 0xFFF6921E
        AccountType.ROCKET -> 0xFF8C3494
        AccountType.BANK -> 0xFF0EA5E9
        AccountType.CARD -> 0xFF6366F1
        AccountType.CASH -> 0xFF10B981
        AccountType.OTHER -> 0xFF64748B
    }
}

private val systemNames: Map<String, Int> = mapOf(
    "personal" to R.string.sys_personal, "cash" to R.string.sys_cash,
    "food" to R.string.sys_food, "groceries" to R.string.sys_groceries, "restaurant" to R.string.sys_restaurant, "snacks" to R.string.sys_snacks,
    "household" to R.string.sys_household, "rent" to R.string.sys_rent, "household_items" to R.string.sys_household_items, "domestic_help" to R.string.sys_domestic_help,
    "transport" to R.string.sys_transport, "rickshaw" to R.string.sys_rickshaw, "cng" to R.string.sys_cng, "bus" to R.string.sys_bus,
    "ride_share" to R.string.sys_ride_share, "fuel" to R.string.sys_fuel,
    "utilities" to R.string.sys_utilities, "electricity" to R.string.sys_electricity, "gas" to R.string.sys_gas, "water" to R.string.sys_water,
    "internet" to R.string.sys_internet, "mobile_recharge" to R.string.sys_mobile_recharge,
    "health" to R.string.sys_health, "medicine" to R.string.sys_medicine, "doctor" to R.string.sys_doctor, "medical_tests" to R.string.sys_medical_tests,
    "education" to R.string.sys_education, "tuition" to R.string.sys_tuition, "books" to R.string.sys_books,
    "shopping" to R.string.sys_shopping, "clothing" to R.string.sys_clothing, "electronics" to R.string.sys_electronics,
    "maintenance" to R.string.sys_maintenance,
    "business_exp" to R.string.sys_business_exp, "stock_purchase" to R.string.sys_stock_purchase, "wages" to R.string.sys_wages,
    "shop_rent" to R.string.sys_shop_rent, "packaging" to R.string.sys_packaging, "delivery" to R.string.sys_delivery,
    "family_gifts" to R.string.sys_family_gifts, "gifts" to R.string.sys_gifts, "charity" to R.string.sys_charity,
    "personal_care" to R.string.sys_personal_care, "entertainment" to R.string.sys_entertainment, "fees" to R.string.sys_fees,
    "other_expense" to R.string.sys_other_expense,
    "sales" to R.string.sys_sales, "commission" to R.string.sys_commission, "rent_income" to R.string.sys_rent_income,
    "salary" to R.string.sys_salary, "profit_interest" to R.string.sys_profit_interest, "gift_received" to R.string.sys_gift_received,
    "other_income" to R.string.sys_other_income,
)

@Composable
private fun nameOr(name: String?, key: String?): String =
    name?.takeIf { it.isNotBlank() } ?: key?.let { systemNames[it] }?.let { stringResource(it) } ?: key.orEmpty()

@Composable fun BusinessUnit.label(): String = nameOr(name, systemKey)

@Composable fun Account.label(): String = nameOr(name, systemKey)

@Composable fun Category.label(): String = nameOr(name, systemKey)

@StringRes
fun AccountType.labelRes(): Int = when (this) {
    AccountType.CASH -> R.string.acc_type_cash
    AccountType.BKASH -> R.string.acc_type_bkash
    AccountType.NAGAD -> R.string.acc_type_nagad
    AccountType.ROCKET -> R.string.acc_type_rocket
    AccountType.BANK -> R.string.acc_type_bank
    AccountType.CARD -> R.string.acc_type_card
    AccountType.OTHER -> R.string.acc_type_other
}

@StringRes
fun TxnType.labelRes(): Int = when (this) {
    TxnType.INCOME -> R.string.txn_income
    TxnType.EXPENSE -> R.string.txn_expense
    TxnType.TRANSFER -> R.string.txn_transfer
    TxnType.BUSINESS_TRANSFER -> R.string.txn_business_transfer
    TxnType.LOAN_GIVEN -> R.string.txn_loan_given
    TxnType.LOAN_TAKEN -> R.string.txn_loan_taken
    TxnType.REPAYMENT_RECEIVED -> R.string.txn_repayment_received
    TxnType.REPAYMENT_PAID -> R.string.txn_repayment_paid
    TxnType.ADJUST_IN -> R.string.txn_adjust_in
    TxnType.ADJUST_OUT -> R.string.txn_adjust_out
}
