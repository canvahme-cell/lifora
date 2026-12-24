package com.lifora.core.model

import com.lifora.core.model.finance.Account
import com.lifora.core.model.finance.AccountType
import com.lifora.core.model.finance.BusinessUnit
import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.TxnType
import com.lifora.core.model.smart.BrainState
import com.lifora.core.model.smart.MoneyDefaults
import com.lifora.core.model.smart.MoneyPlace
import com.lifora.core.model.smart.Place
import com.lifora.core.model.smart.PlaceFrom
import com.lifora.core.model.smart.Reason
import com.lifora.core.model.smart.ReasonCode
import com.lifora.core.model.smart.SmartBrain
import com.lifora.core.model.smart.SmartKind
import com.lifora.core.model.smart.SmartProposal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoneyPlaceTest {
    private fun acc(id: String, type: AccountType, business: String? = null) = Account(id, id, null, type, "BDT", 0, business)
    private val accounts = listOf(acc("cash", AccountType.CASH), acc("bkash", AccountType.BKASH), acc("shopBank", AccountType.BANK, "shop"), acc("farmBank", AccountType.BANK, "farm"))
    private val businesses = listOf(BusinessUnit("shop", "Shop", null, 0, ""), BusinessUnit("home", null, "personal", 0, ""), BusinessUnit("farm", "Farm", null, 0, ""))
    private fun past(n: Int, account: String, business: String, category: String = "food") =
        List(n) { Transaction(id = "$account$it", type = TxnType.EXPENSE, amountMinor = 100, currency = "BDT", occurredAt = it.toLong(), accountId = account, businessUnitId = business, categoryId = category) }

    private fun place(d: MoneyDefaults = MoneyDefaults(), past: List<Transaction> = emptyList()) = MoneyPlace(accounts, businesses, d, past)
    private fun p(kind: SmartKind = SmartKind.EXPENSE, account: String? = null, business: String? = null, said: List<String> = emptyList(), unsure: List<String> = emptyList(), category: String? = "food") =
        SmartProposal(kind, 0.95, "x", "", amountMinor = 100, categoryId = category, accountId = account, businessUnitId = business, said = said, unsure = unsure, reasons = listOf(Reason(ReasonCode.AI)))

    private fun SmartProposal.where() = listOf(accountId, accountFrom, businessUnitId, businessFrom)

    @Test
    fun nothingSaidGoesToTheDefaults() {
        assertEquals(listOf("cash", PlaceFrom.DEFAULT, "home", PlaceFrom.DEFAULT), place().fill(p()).where())
        val d = MoneyDefaults("shop", pays = mapOf("shop" to "bkash"), receives = mapOf("shop" to "shopBank"))
        assertEquals("bkash" to "shop", place(d).fill(p()).let { it.accountId to it.businessUnitId })
        assertEquals("shopBank", place(d).fill(p(SmartKind.INCOME)).accountId)
        assertEquals("another business keeps its own account", "farmBank", place(d).fill(p(business = "farm", said = listOf("business"))).accountId)
    }

    @Test
    fun whatTheySaidAlwaysWins() {
        val m = place(MoneyDefaults("shop", always = mapOf("food" to Place("bkash", "home"))), past(9, "cash", "home"))
        assertEquals(listOf("farmBank", PlaceFrom.SAID, "shop", PlaceFrom.SAID), m.fill(p(account = "farmBank", business = "shop", said = listOf("account", "business"))).where())
        assertEquals("farm", m.otherOwner(m.fill(p(account = "farmBank", business = "shop", said = listOf("account", "business"))))?.id)
        assertEquals("their rule comes next", listOf("bkash", PlaceFrom.RULE, "home", PlaceFrom.RULE), m.fill(p()).where())
    }

    @Test
    fun aClearHabitComesBeforeTheDefaults() {
        assertEquals(listOf("bkash", PlaceFrom.HABIT, "shop", PlaceFrom.HABIT), place(past = past(4, "bkash", "shop")).fill(p()).where())
        assertEquals("twice is no habit", PlaceFrom.DEFAULT, place(past = past(2, "bkash", "shop")).fill(p()).accountFrom)
        assertEquals("half and half is no habit", PlaceFrom.DEFAULT, place(past = past(4, "bkash", "shop") + past(4, "cash", "home")).fill(p()).accountFrom)
        assertEquals("a guess with nothing behind it is not kept", "cash", place().fill(p(account = "bkash")).accountId)
    }

    @Test
    fun whatIsNamedButUnclearIsAsked() {
        val bank = place().fill(p(said = listOf("account"), unsure = listOf("account")))
        assertNull(bank.accountId)
        assertEquals("account", bank.missing)
        val picked = place().pickAccount(bank, "farmBank")
        assertEquals(listOf("farmBank", PlaceFrom.PICKED, "farm", PlaceFrom.DEFAULT), picked.where())
        assertNull(picked.missing)

        val business = place().fill(p(said = listOf("business"), unsure = listOf("business")))
        assertEquals(null to "business", business.businessUnitId to business.missing)
        assertNull(place().pickBusiness(business, "shop").missing)
        assertNull("no business can be chosen on purpose", place().pickBusiness(business, null).let { it.missing ?: it.businessUnitId })
        assertNull(place().fill(place().pickBusiness(business, null), mustHave = true).businessUnitId)
    }

    @Test
    fun fillingTwiceChangesNothing() {
        val m = place(MoneyDefaults("shop"), past(5, "bkash", "farm"))
        listOf(p(), p(account = "cash", said = listOf("account")), p(category = null), p(SmartKind.LEND)).forEach { val once = m.fill(it); assertEquals(once, m.fill(once, mustHave = true)) }
    }

    @Test
    fun aTransferNeedsTwoDifferentAccounts() {
        val t = p(SmartKind.TRANSFER, account = "cash").copy(toAccountId = "bkash")
        assertNull(place().fill(t).missing)
        assertEquals("toAccount", place().fill(t.copy(toAccountId = "cash")).missing)
        assertEquals("account", place().fill(t.copy(accountId = null)).missing)
    }

    @Test
    fun theSameMoveThreeTimesIsOffered() {
        val b = SmartBrain(BrainState())
        val moved = place().pickAccount(place().fill(p()), "bkash")
        repeat(2) { b.learnCheck(p(), moved) }
        assertNull(b.placeOffer())
        b.learnCheck(p(), moved)
        val o = b.placeOffer()!!
        assertEquals("food" to "bkash", o.categoryId to o.place.account)
        b.answerOffer(o, yes = true)
        assertEquals(PlaceFrom.RULE, place(b.state.money).fill(p()).accountFrom)
        assertNull(b.placeOffer())
        repeat(3) { b.learnCheck(p(), place().fill(p())) }
        assertNull("what was only filled in teaches nothing", b.placeOffer())
    }

    @Test
    fun correctionsAreKeptButNeverALogin() {
        val b = SmartBrain(BrainState())
        b.learnCheck(p(SmartKind.TASK), p(SmartKind.SHOPPING))
        b.learnCheck(p(), p())
        b.learnCheck(p(SmartKind.SECRET), p(SmartKind.NOTE))
        b.learnCheck(p(SmartKind.NOTE), p(SmartKind.SECRET))
        assertEquals(listOf(SmartKind.TASK to SmartKind.SHOPPING), b.state.corrections.map { it.kind to it.newKind })
        assertTrue(b.state.moved.isEmpty())
    }
}
