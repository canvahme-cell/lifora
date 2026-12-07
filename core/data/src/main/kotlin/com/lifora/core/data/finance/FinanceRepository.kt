package com.lifora.core.data.finance

import com.lifora.core.common.Ids
import com.lifora.core.data.settings.SettingsRepository
import com.lifora.core.data.trash.TrashSource
import com.lifora.core.database.dao.FinanceDao
import com.lifora.core.database.entity.AccountEntity
import com.lifora.core.database.entity.BusinessUnitEntity
import com.lifora.core.database.entity.CategoryEntity
import com.lifora.core.database.entity.FxRateEntity
import com.lifora.core.database.entity.PersonEntity
import com.lifora.core.database.entity.SpaceEntity.Companion.PERSONAL_SPACE_ID
import com.lifora.core.model.TrashedItem
import com.lifora.core.model.finance.Account
import com.lifora.core.model.finance.BusinessUnit
import com.lifora.core.model.finance.Category
import com.lifora.core.model.finance.FinanceMath
import com.lifora.core.model.finance.FxRate
import com.lifora.core.model.finance.Person
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import javax.inject.Inject
import javax.inject.Provider
import com.lifora.core.data.records.SearchRepository
import com.lifora.core.model.records.EntityTypes
import javax.inject.Singleton

data class AccountWithBalance(val account: Account, val balanceMinor: Long, val balanceBaseMinor: Long?)

/** Everything needed to show and pick finance records, loaded together. */
data class FinanceCatalog(
    val businessUnits: List<BusinessUnit> = emptyList(),
    val accounts: List<AccountWithBalance> = emptyList(),
    val categories: List<Category> = emptyList(),
    val people: List<Person> = emptyList(),
    val rates: Map<String, FxRate> = emptyMap(),
    val baseCurrency: String = "BDT",
) {
    val businessById: Map<String, BusinessUnit> by lazy { businessUnits.associateBy { it.id } }
    val accountById: Map<String, Account> by lazy { accounts.associate { it.account.id to it.account } }
    val categoryById: Map<String, Category> by lazy { categories.associateBy { it.id } }
    val personById: Map<String, Person> by lazy { people.associateBy { it.id } }

    /** Total of all active account balances in base currency (accounts without a rate are skipped). */
    val totalCashBase: Long get() = accounts.filter { !it.account.archived }.sumOf { it.balanceBaseMinor ?: 0 }

    val accountsMissingRate: List<Account> get() = accounts.filter { it.balanceBaseMinor == null }.map { it.account }

    fun toBase(amountMinor: Long, currency: String): Long? = FinanceMath.toBase(amountMinor, currency, baseCurrency, rates)

    /**
     * A category written as an id or as "sys:<key>" (a built-in category's key, e.g. "sys:medicine") → its real id
     * here, or null. Built-in categories are found by key, so they work whatever their id is on this phone.
     */
    fun resolveCategory(idOrKey: String?): String? {
        if (idOrKey.isNullOrBlank()) return null
        if (idOrKey.startsWith("sys:")) {
            val key = idOrKey.removePrefix("sys:")
            return categories.firstOrNull { it.systemKey == key && !it.archived }?.id ?: categoryById["cat_$key"]?.id
        }
        return categoryById[idOrKey]?.id ?: categories.firstOrNull { it.systemKey == idOrKey.removePrefix("cat_") }?.id
    }

    fun topCategoryOf(id: String): String? {
        var c = categoryById[id] ?: return null
        while (c.parentId != null) c = categoryById[c.parentId] ?: break
        return c.id
    }
}

@Singleton
class FinanceRepository @Inject constructor(
    private val dao: FinanceDao,
    private val settings: SettingsRepository,
    private val clock: Clock,
    private val search: Provider<SearchRepository>,
) : TrashSource {
    private val seedLock = Mutex()

    val catalog: Flow<FinanceCatalog> = combine(
        dao.observeBusinessUnits(),
        combine(dao.observeAccounts(), dao.observeBalances()) { a, b -> a to b },
        dao.observeCategories(),
        dao.observePeople(),
        combine(dao.observeFx(), settings.settings) { fx, s -> fx to s.baseCurrency },
    ) { bus, (accounts, balances), cats, people, (fx, base) ->
        val rates = fx.associate { it.currency to it.toModel() }
        val bal = balances.associate { it.accountId to it.balance }
        FinanceCatalog(
            businessUnits = bus.map { it.toModel() },
            accounts = accounts.map {
                val m = it.toModel()
                val b = bal[it.id] ?: m.openingBalanceMinor
                AccountWithBalance(m, b, FinanceMath.toBase(b, m.currency, base, rates))
            },
            categories = cats.map { it.toModel() },
            people = people.map { it.toModel() },
            rates = rates,
            baseCurrency = base,
        )
    }.onStart { ensureSeeded() }

    val people: Flow<List<Person>> = dao.observePeople().map { l -> l.map { it.toModel() } }

    /** Creates the Personal business, a Cash account and the default categories on first use. */
    suspend fun ensureSeeded() = seedLock.withLock {
        if (dao.businessUnitCount() > 0) return@withLock
        val now = clock.millis()
        dao.upsertBusinessUnit(BusinessUnitEntity(Seeds.BU_PERSONAL, PERSONAL_SPACE_ID, null, "personal", 0xFF6366F1, "person", createdAt = now, updatedAt = now))
        dao.upsertAccount(
            AccountEntity(Seeds.ACC_CASH, PERSONAL_SPACE_ID, null, "cash", "CASH", settings.currentBaseCurrency(), 0, Seeds.BU_PERSONAL, createdAt = now, updatedAt = now),
        )
        val list = ArrayList<CategoryEntity>()
        var sort = 0
        (Seeds.expense + Seeds.income).forEach { seed ->
            val parentId = "cat_${seed.key}"
            list += CategoryEntity(parentId, PERSONAL_SPACE_ID, null, seed.key, seed.kind.name, null, seed.icon, seed.color, sort = sort++, createdAt = now, updatedAt = now)
            seed.children.forEach { child ->
                list += CategoryEntity("cat_$child", PERSONAL_SPACE_ID, null, child, seed.kind.name, parentId, seed.icon, seed.color, sort = sort++, createdAt = now, updatedAt = now)
            }
        }
        dao.insertCategories(list)
    }

    // ---- business units
    suspend fun saveBusinessUnit(id: String?, name: String, color: Long, icon: String, archived: Boolean, keepSystemKey: String? = null): String {
        val now = clock.millis()
        val newId = id ?: Ids.newId(now)
        dao.upsertBusinessUnit(BusinessUnitEntity(newId, PERSONAL_SPACE_ID, name.trim(), keepSystemKey, color, icon, archived, createdAt = now, updatedAt = now))
        return newId
    }

    // ---- accounts
    suspend fun saveAccount(account: Account): String {
        val now = clock.millis()
        val id = account.id.ifEmpty { Ids.newId(now) }
        dao.upsertAccount(
            AccountEntity(
                id, PERSONAL_SPACE_ID, account.name?.trim(), account.systemKey, account.type.name, account.currency,
                account.openingBalanceMinor, account.defaultBusinessUnitId, account.archived, account.sort, account.note,
                createdAt = now, updatedAt = now,
            ),
        )
        return id
    }

    suspend fun accountHasTransactions(id: String): Boolean = dao.txnCountForAccount(id) > 0

    // ---- categories
    suspend fun saveCategory(category: Category): String {
        val now = clock.millis()
        val id = category.id.ifEmpty { Ids.newId(now) }
        dao.upsertCategory(
            CategoryEntity(
                id, PERSONAL_SPACE_ID, category.name?.trim(), category.systemKey, category.kind.name, category.parentId,
                category.icon, category.color, category.archived, category.sort, createdAt = now, updatedAt = now,
            ),
        )
        return id
    }

    // ---- people
    suspend fun savePerson(person: Person): String {
        val now = clock.millis()
        val id = person.id.ifEmpty { Ids.newId(now) }
        dao.upsertPerson(
            PersonEntity(
                id, PERSONAL_SPACE_ID, person.name.trim(), person.phone.trim(), person.relationship.trim(), person.note.trim(),
                address = person.address.trim(), altPhone = person.altPhone.trim(), roles = person.roles.encode(),
                createdAt = dao.getPerson(id)?.createdAt ?: now, updatedAt = now,
            ),
        )
        runCatching { search.get().refresh(EntityTypes.PERSON, id) }
        return id
    }

    suspend fun moveToTrash(personId: String) = dao.setPersonDeleted(personId, clock.millis(), clock.millis())

    // ---- exchange rates
    suspend fun saveRate(currency: String, ratePerUnitMicros: Long) =
        dao.upsertFx(FxRateEntity(PERSONAL_SPACE_ID, currency, ratePerUnitMicros, clock.millis()))

    suspend fun deleteRate(currency: String) = dao.deleteFx(currency)

    // ---- Trash (people)
    override val entityType: String = "person"
    override fun observeTrashed(): Flow<List<TrashedItem>> =
        dao.observeTrashedPeople().map { l -> l.map { TrashedItem(entityType, it.id, it.name, it.deletedAt ?: it.updatedAt) } }
    override suspend fun restore(id: String) = dao.setPersonDeleted(id, null, clock.millis())
    override suspend fun deleteForever(id: String) = dao.deletePersonForever(id)
    override suspend fun purgeTrashedBefore(cutoff: Long): Int = dao.purgePeople(cutoff)
}
