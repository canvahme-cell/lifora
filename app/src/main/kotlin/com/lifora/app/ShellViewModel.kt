package com.lifora.app

import androidx.lifecycle.ViewModel
import com.lifora.core.data.records.RecordRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** Small lookups the app shell needs to open linked items. */
@HiltViewModel
class ShellViewModel @Inject constructor(
    private val records: RecordRepository,
    private val inbox: com.lifora.core.data.inbox.InboxRepository,
    private val links: com.lifora.core.ai.LinkRepository,
) : ViewModel() {
    /** Saves shared text: just a link goes to Links (returns true), anything else to the Inbox. */
    suspend fun captureShared(text: String): Boolean {
        com.lifora.core.model.records.LinkTools.onlyLink(text)?.let { (url, hint) -> links.save(url, hint); return true }
        inbox.capture(text)
        return false
    }

    /** A price entry opens its product's page. */
    suspend fun parentOf(id: String): String? = records.get(id)?.parentId?.takeIf { it.isNotEmpty() }

    /** Which Tools tool a KIT record belongs to (a bazar trip is SHOP_SPEND). */
    suspend fun kitTool(id: String): String? = records.get(id)?.status
}
