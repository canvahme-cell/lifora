package com.lifora.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.finance.DueState
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.LedgerRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.data.inbox.InboxRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import kotlinx.coroutines.flow.map
import com.lifora.core.data.settings.SettingsRepository
import com.lifora.core.model.DashboardCard
import com.lifora.core.model.InboxItem
import com.lifora.core.model.finance.DueDirection
import com.lifora.core.model.finance.FinanceMath
import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.TxnType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

data class HomeUiState(
    val cards: List<DashboardCard> = DashboardCard.entries,
    val hidden: Set<DashboardCard> = emptySet(),
    val inboxCount: Int = 0,
    val recentInbox: List<InboxItem> = emptyList(),
    val catalog: FinanceCatalog = FinanceCatalog(),
    val receivable: Long = 0,
    val payable: Long = 0,
    val upcomingDues: List<DueState> = emptyList(),
    val overdueCount: Int = 0,
    val recentTxns: List<Transaction> = emptyList(),
    val monthIncome: Long = 0,
    val monthExpense: Long = 0,
    val todayExpense: Long = 0,
) {
    val cash: Long get() = catalog.totalCashBase
    val netWorth: Long get() = FinanceMath.netWorth(cash, receivable, payable)
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    inboxRepository: InboxRepository,
    finance: FinanceRepository,
    ledger: LedgerRepository,
    txns: TransactionRepository,
    private val records: RecordRepository,
    private val insightsRepo: com.lifora.core.data.finance.InsightsRepository,
) : ViewModel() {

    /** Money insights worked out on the phone (bills paid monthly, unusual spending, budget pace, last month). */
    val insights: StateFlow<List<com.lifora.core.model.finance.Insight>> = insightsRepo.insights
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun dismissInsight(key: String) = insightsRepo.dismiss(key)

    /** Open tasks due today or overdue, nearest first. */
    val todayTasks: StateFlow<List<Record>> = records.observeKind(RecordKind.TASK).map { list ->
        val end = java.time.LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        list.filter { it.doneAt == null && it.status != "DONE" && (it.dueAt ?: Long.MAX_VALUE) < end }.sortedBy { it.dueAt }.take(5)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun toggleTask(id: String) = viewModelScope.launch {
        records.setTaskDone(id, true)
        com.lifora.core.common.Feedback.show(com.lifora.core.common.FeedbackKind.DONE, com.lifora.core.ui.R.string.fb_done, records.get(id)?.title.orEmpty(), actionRes = com.lifora.core.ui.R.string.fb_undo, action = com.lifora.core.common.Feedback.later { records.setTaskDone(id, false) })
    }


    private val zone = ZoneId.systemDefault()
    private val monthStart = YearMonth.now().atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    private val todayStart = java.time.LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()

    val state: StateFlow<HomeUiState> = combine(
        settingsRepository.settings,
        combine(inboxRepository.count, inboxRepository.items) { c, i -> c to i.take(3) },
        finance.catalog,
        ledger.dues,
        combine(txns.observeRecent(5), txns.observeRange(monthStart, Long.MAX_VALUE)) { r, m -> r to m },
    ) { settings, (count, inbox), cat, dues, (recent, month) ->
        val now = System.currentTimeMillis()
        val open = dues.filter { !it.settled }
        fun base(t: Transaction) = cat.toBase(t.amountMinor, t.currency) ?: 0
        HomeUiState(
            cards = settings.dashboardOrder,
            hidden = settings.hiddenCards,
            inboxCount = count,
            recentInbox = inbox,
            catalog = cat,
            receivable = open.filter { it.due.direction == DueDirection.RECEIVABLE }.sumOf { cat.toBase(it.remainingMinor, it.due.currency) ?: 0 },
            payable = open.filter { it.due.direction == DueDirection.PAYABLE }.sumOf { cat.toBase(it.remainingMinor, it.due.currency) ?: 0 },
            upcomingDues = open.filter { it.due.dueAt != null }.sortedBy { it.due.dueAt }.take(3),
            overdueCount = open.count { it.overdue(now) },
            recentTxns = recent,
            monthIncome = month.filter { it.type == TxnType.INCOME }.sumOf(::base),
            monthExpense = month.filter { it.type == TxnType.EXPENSE }.sumOf(::base),
            todayExpense = month.filter { it.type == TxnType.EXPENSE && it.occurredAt >= todayStart }.sumOf(::base),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun toggleHidden(card: DashboardCard) = viewModelScope.launch {
        val h = state.value.hidden
        settingsRepository.setHiddenCards(if (card in h) h - card else h + card)
    }

    fun move(card: DashboardCard, delta: Int) {
        val order = state.value.cards.toMutableList()
        val from = order.indexOf(card)
        val to = from + delta
        if (from < 0 || to !in order.indices) return
        order.removeAt(from)
        order.add(to, card)
        viewModelScope.launch { settingsRepository.setDashboardOrder(order) }
    }
}
