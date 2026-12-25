package com.lifora.core.model.smart

import com.lifora.core.model.finance.Account
import com.lifora.core.model.finance.AccountType
import com.lifora.core.model.finance.BusinessUnit
import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.TxnType
import kotlinx.serialization.Serializable

/** Why an account or a business is on a card, so the user can see what was said and what was only filled in. */
enum class PlaceFrom {
    /** The user named it. */
    SAID,

    /** The user chose it on the card. */
    PICKED,

    /** The user agreed that this category always goes there. */
    RULE,

    /** Their earlier entries of the same sort went there. */
    HABIT,

    /** Worked out from the meaning of the words. */
    MEANT,

    /** Their own default. */
    DEFAULT,
}

/** An account and the business it is booked under. */
@Serializable
data class Place(val account: String? = null, val business: String? = null)

/** What the user set: the usual business, and for each business the account that pays and the one that receives. */
@Serializable
data class MoneyDefaults(
    val business: String? = null,
    val pays: Map<String, String> = emptyMap(),
    val receives: Map<String, String> = emptyMap(),
    /** Category id → where it always goes. */
    val always: Map<String, Place> = emptyMap(),
)

/** "You moved Groceries to bKash 3 times: always?" */
data class PlaceOffer(val categoryId: String, val place: Place)

/**
 * Decides where a money entry lands before the user sees it, so the card shows exactly what will be saved. What the user
 * said or picked always wins; then what they agreed to keep, what they usually do, and at last their defaults.
 */
class MoneyPlace(accounts: List<Account>, businesses: List<BusinessUnit>, val defaults: MoneyDefaults, past: List<Transaction>) {
    private val accounts = accounts.filter { !it.archived }
    private val businesses = businesses.filter { !it.archived }
    private val past = past.filter { it.type == TxnType.EXPENSE || it.type == TxnType.INCOME }.sortedByDescending { it.occurredAt }

    private fun account(id: String?) = id?.let { x -> accounts.firstOrNull { it.id == x } }
    private fun business(id: String?) = id?.let { x -> businesses.firstOrNull { it.id == x } }

    /** The business used when nothing points to one. */
    val mainBusiness: String? get() = (business(defaults.business) ?: businesses.firstOrNull { it.systemKey == "personal" } ?: businesses.firstOrNull())?.id

    /** The account money of [businessId] goes out of (or comes into, when [incoming]). */
    fun usual(businessId: String?, incoming: Boolean): Account? {
        account((if (incoming) defaults.receives else defaults.pays)[businessId.orEmpty()])?.let { return it }
        fun List<Account>.best() = firstOrNull { it.type == AccountType.CASH } ?: firstOrNull()
        return accounts.filter { businessId != null && it.defaultBusinessUnitId == businessId }.best()
            ?: accounts.filter { it.defaultBusinessUnitId == null }.best()
            ?: accounts.best()
    }

    /** Where the last entries of [categoryId] mostly went; null without a clear habit. */
    private fun habit(categoryId: String?, type: TxnType, businessId: String?): Place? {
        if (categoryId == null) return null
        val same = past.asSequence().filter { it.type == type && it.categoryId == categoryId && account(it.accountId) != null && (businessId == null || it.businessUnitId == businessId) }.take(12).toList()
        val (place, n) = same.groupingBy { Place(it.accountId, it.businessUnitId) }.eachCount().maxByOrNull { it.value } ?: return null
        return place.takeIf { n >= 3 && n * 3 >= same.size * 2 }
    }

    /**
     * [p] with its account and business filled in. [said] is the user's own text. An account they named but which cannot
     * be told apart ("the bank", with two banks), or a business that is not in the list, stays empty for them to choose, unless [mustHave].
     */
    fun fill(p: SmartProposal, said: String = "", mustHave: Boolean = false): SmartProposal {
        // Something the user wants opened for this entry: nothing else is put in its place.
        if (p.isMoney && p.kind != SmartKind.TRANSFER && (p.newAccount != null || p.newBusiness != null)) {
            val rest = fill(p.copy(newAccount = null, newBusiness = null), said, mustHave)
            return rest.copy(
                newAccount = p.newAccount, newBusiness = p.newBusiness,
                accountId = rest.accountId.takeIf { p.newAccount == null }, accountFrom = rest.accountFrom.takeIf { p.newAccount == null },
                businessUnitId = rest.businessUnitId.takeIf { p.newBusiness == null }, businessFrom = rest.businessFrom.takeIf { p.newBusiness == null },
                unsure = rest.unsure.filterNot { (it == "account" && p.newAccount != null) || (it == "business" && p.newBusiness != null) },
            )
        }
        if (p.kind == SmartKind.TRANSFER) {
            return p.copy(accountId = account(p.accountId)?.id ?: accounts.firstOrNull { it.type.name == p.accountType }?.id, toAccountId = account(p.toAccountId)?.id?.takeIf { it != p.accountId })
        }
        if (!p.isMoney) return p
        val incoming = p.kind == SmartKind.INCOME || p.kind == SmartKind.BORROW
        val type = if (p.kind == SmartKind.INCOME) TxnType.INCOME else TxnType.EXPENSE

        var acc = account(p.accountId)
        var accFrom = p.accountFrom.takeIf { acc != null }
        if (acc != null && accFrom == null) {
            accFrom = when {
                p.rule != null -> PlaceFrom.RULE
                !p.fromAi -> PlaceFrom.PICKED
                "account" in p.said || mentions(said, acc) -> PlaceFrom.SAID
                past.any { it.accountId == acc?.id && it.type == type && p.categoryId != null && it.categoryId == p.categoryId } -> PlaceFrom.HABIT
                // Neither said nor ever done: only a guess, and their own default is better than that.
                else -> null
            }
            if (accFrom == null) acc = null
        }
        if (acc == null && p.accountType != null) accounts.firstOrNull { it.type.name == p.accountType }?.let { acc = it; accFrom = PlaceFrom.SAID }

        var biz = business(p.businessUnitId)
        // The user may have chosen "no business" on purpose: that stays.
        var bizFrom = p.businessFrom?.takeIf { biz != null || it == PlaceFrom.PICKED }
        if (biz != null && bizFrom == null) {
            bizFrom = when {
                !p.fromAi -> PlaceFrom.PICKED
                "business" in p.said -> PlaceFrom.SAID
                else -> PlaceFrom.MEANT
            }
        }
        var bizId = biz?.id

        fun firm(f: PlaceFrom?) = f == PlaceFrom.SAID || f == PlaceFrom.PICKED
        val ask = acc == null && "account" in p.said && "account" in p.unsure && !mustHave

        // Their own rule for the category beats anything that was only worked out.
        p.categoryId?.let { defaults.always[it] }?.takeIf { p.accountFrom == null && !firm(accFrom) && !ask }?.let { r ->
            val a = account(r.account)
            if (a != null && (!firm(bizFrom) || r.business == bizId)) {
                acc = a; accFrom = PlaceFrom.RULE
                if (!firm(bizFrom)) { bizId = business(r.business)?.id; bizFrom = PlaceFrom.RULE.takeIf { bizId != null } }
            }
        }
        if (acc == null && !ask) {
            habit(p.categoryId, type, bizId)?.let { h ->
                acc = account(h.account); accFrom = PlaceFrom.HABIT
                if (bizFrom == null) { bizId = business(h.business)?.id; bizFrom = PlaceFrom.HABIT.takeIf { bizId != null } }
            }
        }
        // A business they named that is not in the list: they choose, it never quietly becomes another one.
        val askBusiness = bizFrom == null && "business" in p.said && "business" in p.unsure && !mustHave
        if (bizFrom == null && !askBusiness) { bizId = business(acc?.defaultBusinessUnitId)?.id ?: mainBusiness; bizFrom = PlaceFrom.DEFAULT }
        if (acc == null && !ask) { acc = usual(bizId ?: mainBusiness.takeIf { askBusiness }, incoming); accFrom = PlaceFrom.DEFAULT }
        return p.copy(
            accountId = acc?.id, accountFrom = accFrom.takeIf { acc != null }, businessUnitId = bizId, businessFrom = bizFrom,
            // The card says why each one is there, so nothing is left to warn about.
            unsure = p.unsure.filterNot { (it == "account" && !ask) || (it == "business" && !askBusiness) },
        )
    }

    /** After the kind or category changed: what was only filled in is worked out again. */
    fun again(p: SmartProposal): SmartProposal {
        fun keep(f: PlaceFrom?) = f == PlaceFrom.SAID || f == PlaceFrom.PICKED
        return fill(
            p.copy(
                accountId = p.accountId.takeIf { keep(p.accountFrom) }, accountFrom = p.accountFrom.takeIf { keep(it) },
                businessUnitId = p.businessUnitId.takeIf { keep(p.businessFrom) }, businessFrom = p.businessFrom.takeIf { keep(it) },
            ),
        )
    }

    fun pickAccount(p: SmartProposal, id: String): SmartProposal =
        again(p.copy(accountId = id, accountFrom = PlaceFrom.PICKED, newAccount = null, unsure = p.unsure - "account"))

    /** Null means "no business". */
    fun pickBusiness(p: SmartProposal, id: String?): SmartProposal = again(p.copy(businessUnitId = id, businessFrom = PlaceFrom.PICKED, newBusiness = null, unsure = p.unsure - "business"))

    /** The business the chosen account really belongs to, when that is another one. */
    fun otherOwner(p: SmartProposal): BusinessUnit? = account(p.accountId)?.defaultBusinessUnitId?.takeIf { it != p.businessUnitId }?.let { business(it) }

    companion object {
        private val WORDS = mapOf(
            AccountType.CASH to listOf("cash", "ক্যাশ", "নগদ টাকা"), AccountType.BKASH to listOf("bkash", "বিকাশ"), AccountType.NAGAD to listOf("nagad", "নগদ"),
            AccountType.ROCKET to listOf("rocket", "রকেট"), AccountType.BANK to listOf("bank", "ব্যাংক", "ব্যাঙ্ক"), AccountType.CARD to listOf("card", "কার্ড"),
        )

        /** The text names this account, by its own name or by its sort. Used to confirm the AI's choice, never to choose. */
        internal fun mentions(said: String, a: Account): Boolean {
            val t = said.lowercase()
            return t.isNotBlank() && (WORDS[a.type].orEmpty().any { it in t } || a.name.orEmpty().lowercase().split(Regex("\\s+")).any { it.length >= 3 && it in t })
        }
    }
}
