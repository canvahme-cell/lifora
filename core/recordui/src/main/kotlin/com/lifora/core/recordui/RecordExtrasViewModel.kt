package com.lifora.core.recordui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.lock.AppLockManager
import com.lifora.core.data.records.AttachmentRepository
import com.lifora.core.data.records.Described
import com.lifora.core.data.records.LinkRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.data.records.SearchRepository
import com.lifora.core.model.records.Attachment
import com.lifora.core.model.records.EntityTypes
import com.lifora.core.model.records.LinkRef
import com.lifora.core.model.records.RecordVersion
import com.lifora.core.model.records.SearchHit
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Attachments, links/backlinks and version history for one item. Bind it with [bind] before use. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class RecordExtrasViewModel @Inject constructor(
    private val attachments: AttachmentRepository,
    private val links: LinkRepository,
    private val records: RecordRepository,
    private val search: SearchRepository,
    private val lock: AppLockManager,
    private val scan: com.lifora.core.scan.ScanEngine,
) : ViewModel() {
    private val ref = MutableStateFlow<LinkRef?>(null)

    val files: StateFlow<List<Attachment>> = ref.filterNotNull().flatMapLatest { attachments.observe(it.type, it.id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val linked: StateFlow<List<Described>> = ref.filterNotNull().flatMapLatest { r ->
        links.observeLinked(r).map { l -> l.mapNotNull { search.describe(it.type, it.id) } }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val versions: StateFlow<List<RecordVersion>> = ref.flatMapLatest { r ->
        if (r != null && r.type == EntityTypes.RECORD) records.observeVersions(r.id) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _results = MutableStateFlow<List<SearchHit>>(emptyList())
    val results: StateFlow<List<SearchHit>> = _results

    private val _message = MutableStateFlow<Int?>(null)
    val message: StateFlow<Int?> = _message

    fun bind(type: String, id: String) {
        if (id.isNotEmpty() && ref.value?.id != id) ref.value = LinkRef(type, id)
    }

    fun search(q: String) = viewModelScope.launch { _results.value = if (q.isBlank()) emptyList() else search.search(q, 60) }

    fun link(type: String, id: String) = ref.value?.let { r -> viewModelScope.launch { links.link(r, LinkRef(type, id)) } }

    fun unlink(type: String, id: String) = ref.value?.let { r -> viewModelScope.launch { links.unlink(r, LinkRef(type, id)) } }

    fun import(uri: Uri, encrypt: Boolean) = ref.value?.let { r ->
        viewModelScope.launch {
            val id = attachments.import(uri, r.type, r.id, encrypt)
            if (id == null) {
                _message.value = R.string.extras_too_big
                return@launch
            }
            com.lifora.core.common.Feedback.show(com.lifora.core.common.FeedbackKind.ADDED, com.lifora.core.ui.R.string.fb_file_added, detail = attachments.mime(id).orEmpty())
            // Photos become searchable by the text in them (read on the phone; never for encrypted vault files).
            if (!encrypt && attachments.mime(id)?.startsWith("image/") == true) {
                runCatching { attachments.bytes(id)?.let { scan.readText(it) }?.let { attachments.saveOcr(id, it) } }
            }
        }
    }

    /** Expiry date read from a scanned document (passport, NID, licence), for the editor to offer. */
    val foundExpiry = kotlinx.coroutines.flow.MutableStateFlow<java.time.LocalDate?>(null)

    /** A scanned document: the PDF is kept; the first page is read for an expiry date (on the phone). */
    fun importScan(pdf: Uri, firstPage: Uri?, encrypt: Boolean) {
        import(pdf, encrypt)
        val page = firstPage ?: return
        viewModelScope.launch {
            runCatching {
                val bytes = attachments.readUri(page) ?: return@launch
                com.lifora.core.model.records.Shopping.expiryDate(scan.readText(scan.shrink(bytes)))?.let { foundExpiry.value = it }
            }
        }
    }

    fun deleteFile(id: String) = viewModelScope.launch {
        attachments.delete(id)
        com.lifora.core.common.Feedback.show(com.lifora.core.common.FeedbackKind.DELETED, R.string.fb_file_deleted)
    }

    fun cameraUri(): Uri = attachments.newCameraUri()

    /** The camera and file pickers leave the app; this keeps the app lock from asking for the PIN on return. */
    fun beforeExternalApp() = lock.suppressLockFor()

    suspend fun bytes(id: String): ByteArray? = attachments.bytes(id)

    suspend fun shareable(id: String): Pair<Uri, String>? = attachments.shareableUri(id)

    fun restore(v: RecordVersion) = viewModelScope.launch { records.restoreVersion(v) }

    fun clearMessage() { _message.value = null }

    @Suppress("unused")
    private val keep = emptyFlow<Unit>()
}
