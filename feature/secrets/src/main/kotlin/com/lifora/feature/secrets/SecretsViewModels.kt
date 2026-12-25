package com.lifora.feature.secrets

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifora.core.common.Ids
import com.lifora.core.data.secrets.SecretsRepository
import com.lifora.core.data.secrets.UnlockResult
import com.lifora.core.data.secrets.VaultAction
import com.lifora.core.data.secrets.VaultAutoLock
import com.lifora.core.data.secrets.VaultLogEntry
import com.lifora.core.data.secrets.VaultState
import com.lifora.core.model.secrets.FieldType
import com.lifora.core.model.secrets.ItemKind
import com.lifora.core.model.secrets.SecretField
import com.lifora.core.model.secrets.SecretItem
import com.lifora.core.model.secrets.SecretTemplate
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface GateEvent {
    data class ShowRecovery(val code: String) : GateEvent
    data class Wrong(val attemptsLeft: Int) : GateEvent
    data class LockedOut(val until: Long) : GateEvent
    data object RecoverFailed : GateEvent
    data object BiometricChanged : GateEvent
}

@HiltViewModel
class VaultViewModel @Inject constructor(private val repo: SecretsRepository) : ViewModel() {
    // Counts as a vault screen: leaving the vault (its last screen) locks it.
    init { repo.enterSection() }
    override fun onCleared() { repo.leaveSection() }

    val state: StateFlow<VaultState> = repo.state

    val items: StateFlow<List<SecretItem>> = repo.items.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val filterPrefs = repo.filterPrefs()
    /** Named sets of filter chips the user saved (names and chip names only, nothing secret). */
    val savedFilters = MutableStateFlow(loadFilters())
    private fun loadFilters(): Map<String, Set<String>> = filterPrefs.all.mapNotNull { (k, v) -> (v as? Set<*>)?.filterIsInstance<String>()?.toSet()?.let { k to it } }.toMap()
    fun saveFilter(name: String, chips: Set<String>) { filterPrefs.edit().putStringSet(name.trim().take(40), chips).apply(); savedFilters.value = loadFilters() }
    fun deleteFilter(name: String) { filterPrefs.edit().remove(name).apply(); savedFilters.value = loadFilters() }

    /** When each item was last used (opened, copied, revealed…), for "recently used". */
    val recent: StateFlow<Map<String, Long>> = repo.log.map { l -> l.filter { it.itemId != null }.groupBy { it.itemId!! }.mapValues { e -> e.value.maxOf { it.at } } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()
    private val _event = MutableStateFlow<GateEvent?>(null)
    val event: StateFlow<GateEvent?> = _event.asStateFlow()

    /** Recovery code waiting to be confirmed after setup. Kept here so rotation does not lose it. */
    private val _pendingRecovery = MutableStateFlow<String?>(null)
    val pendingRecovery: StateFlow<String?> = _pendingRecovery.asStateFlow()

    fun biometricEnabled() = repo.biometricEnabled()

    /** A captured login is waiting to be saved into the Vault (staged in memory by the capture flow). */
    fun hasStagedDrafts() = repo.hasDrafts()

    fun setUp(password: String) = work {
        _pendingRecovery.value = repo.setUp(password.toCharArray())
    }

    fun recoveryAcknowledged() {
        _pendingRecovery.value = null
    }

    fun unlock(password: String) = work {
        _event.value = when (val r = repo.unlock(password.toCharArray())) {
            UnlockResult.Success -> null
            is UnlockResult.Wrong -> GateEvent.Wrong(r.attemptsLeft)
            is UnlockResult.LockedOut -> GateEvent.LockedOut(r.untilMillis)
        }
    }

    fun unlockWithBiometric() = work {
        if (!repo.unlockWithBiometric()) _event.value = GateEvent.BiometricChanged
    }

    fun recover(code: String, newPassword: String) = work {
        if (!repo.recover(code, newPassword.toCharArray())) _event.value = GateEvent.RecoverFailed
    }

    fun reset() = work { repo.resetVault() }

    fun lock() = repo.lock()

    fun clearEvent() {
        _event.value = null
    }

    fun copy(label: String, text: String, itemId: String?) = repo.copyToClipboard(label, text, itemId)

    private fun work(block: suspend () -> Unit) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            try {
                block()
            } finally {
                _busy.value = false
            }
        }
    }
}

data class EditorState(
    val item: SecretItem = SecretItem(""),
    val loaded: Boolean = false,
    val titleError: Boolean = false,
    val done: Boolean = false,
    val templateSaved: Boolean = false,
    /** What reading a keystore found: "ok:<n>", "jks:<command>", "wrong", "none", "missing" or null. */
    val keystoreMsg: String? = null,
    /** Linked items made into sections of this one: they go to Trash when this item is saved. */
    val pulledIn: List<String> = emptyList(),
)

@HiltViewModel
class ItemEditorViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repo: SecretsRepository,
) : ViewModel() {
    // Counts as a vault screen: leaving the vault (its last screen) locks it.
    init { repo.enterSection() }
    override fun onCleared() { repo.leaveSection() }

    private val editId: String? = savedState.get<String>("id")?.takeIf { it.isNotEmpty() }
    private val template: String = savedState.get<String>("template").orEmpty()
    private val customTemplateId: String? = savedState.get<String>("customTemplateId")?.takeIf { it.isNotEmpty() }

    val allItems: StateFlow<List<SecretItem>> = repo.items.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val _state = MutableStateFlow(EditorState())
    val state: StateFlow<EditorState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val items = repo.items.first()
            val existing = editId?.let { id -> items.firstOrNull { it.id == id } }
            val item = when {
                existing != null -> existing
                customTemplateId != null -> {
                    val t = items.firstOrNull { it.id == customTemplateId }
                    SecretItem(
                        id = "",
                        template = t?.template ?: SecretTemplate.CUSTOM.name,
                        customTemplateId = customTemplateId,
                        fields = t?.fields.orEmpty().map { it.copy(id = Ids.newId(), value = "") },
                        tags = t?.tags.orEmpty(),
                    )
                }
                else -> {
                    val t = SecretTemplate.entries.firstOrNull { it.name == template } ?: SecretTemplate.CUSTOM
                    SecretItem(id = "", template = t.name, fields = t.fields.map { (key, type) -> SecretField(Ids.newId(), key, type = type) })
                }
            }
            _state.value = EditorState(item, loaded = true)
        }
    }

    fun update(block: (SecretItem) -> SecretItem) = _state.update { it.copy(item = block(it.item), titleError = false) }

    fun setField(id: String, value: String) = update { i -> i.copy(fields = i.fields.map { if (it.id == id) it.copy(value = value) else it }) }

    fun renameField(id: String, label: String) = update { i -> i.copy(fields = i.fields.map { if (it.id == id) it.copy(label = label) else it }) }

    fun addField(label: String, type: FieldType) = update { it.copy(fields = it.fields + SecretField(Ids.newId(), label = label, type = type)) }

    fun removeField(id: String) = update { i -> i.copy(fields = i.fields.filterNot { it.id == id }) }

    fun moveField(id: String, delta: Int) = update { i ->
        val list = i.fields.toMutableList()
        val from = list.indexOfFirst { it.id == id }
        val to = from + delta
        if (from < 0 || to !in list.indices) return@update i
        list.add(to, list.removeAt(from))
        i.copy(fields = list)
    }

    fun toggleLink(id: String) = update { i -> i.copy(links = if (id in i.links) i.links - id else i.links + id) }

    // ---------------------------------------------------------------- sections

    /** Adds a section made from [t] (an app's upload key, Firebase…), with its fields ready. */
    fun addSection(t: com.lifora.core.model.secrets.SectionTemplate, title: String) = update { i ->
        i.copy(sections = i.sections + com.lifora.core.model.secrets.SecretSection(Ids.newId(), title, t.name, t.fields.map { (k, ft) -> SecretField(Ids.newId(), labelKey = k, type = ft) }))
    }

    fun updateSection(sid: String, block: (com.lifora.core.model.secrets.SecretSection) -> com.lifora.core.model.secrets.SecretSection) =
        update { i -> i.copy(sections = i.sections.map { if (it.id == sid) block(it) else it }) }

    fun removeSection(sid: String) = update { i -> i.copy(sections = i.sections.filterNot { it.id == sid }) }

    fun moveSection(sid: String, delta: Int) = update { i ->
        val list = i.sections.toMutableList()
        val from = list.indexOfFirst { it.id == sid }
        val to = from + delta
        if (from < 0 || to !in list.indices) return@update i
        list.add(to, list.removeAt(from))
        i.copy(sections = list)
    }

    fun setSectionField(sid: String, fid: String, value: String) = updateSection(sid) { s -> s.copy(fields = s.fields.map { if (it.id == fid) it.copy(value = value) else it }) }
    fun renameSectionField(sid: String, fid: String, label: String) = updateSection(sid) { s -> s.copy(fields = s.fields.map { if (it.id == fid) it.copy(label = label) else it }) }
    fun removeSectionField(sid: String, fid: String) = updateSection(sid) { s -> s.copy(fields = s.fields.filterNot { it.id == fid }) }
    fun addSectionField(sid: String, label: String, type: FieldType) = updateSection(sid) { s -> s.copy(fields = s.fields + SecretField(Ids.newId(), label = label, type = type)) }
    fun moveSectionField(sid: String, fid: String, delta: Int) = updateSection(sid) { s ->
        val list = s.fields.toMutableList()
        val from = list.indexOfFirst { it.id == fid }
        val to = from + delta
        if (from < 0 || to !in list.indices) s else { list.add(to, list.removeAt(from)); s.copy(fields = list) }
    }

    /** Sets a field's value wherever it is (the item's own fields or a section). */
    private fun setAnyField(sid: String?, fid: String, value: String) = if (sid == null) setField(fid, value) else setSectionField(sid, fid, value)

    /** Keeps the chosen file encrypted in the vault and puts it in the FILE field. */
    fun attachFile(sid: String?, fid: String, uri: android.net.Uri, context: android.content.Context) = viewModelScope.launch {
        val bytes = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull() ?: return@launch
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull() ?: "file"
        setAnyField(sid, fid, repo.saveFile(bytes, name).encode())
        _state.update { it.copy(keystoreMsg = null) }
    }

    /**
     * Opens the keystore in [fid] with the keystore password next to it and fills in the alias, SHA-1, SHA-256 and the
     * certificate's end date.
     */
    fun readKeystore(sid: String?, fid: String) = viewModelScope.launch {
        val item = _state.value.item
        val fields = if (sid == null) item.fields else item.sections.firstOrNull { it.id == sid }?.fields.orEmpty()
        val ref = fields.firstOrNull { it.id == fid }?.let { com.lifora.core.model.secrets.FileRef.decode(it.value) }
        val bytes = ref?.let { repo.readFile(it) }
        if (ref == null || bytes == null) { _state.update { it.copy(keystoreMsg = "missing") }; return@launch }
        val pass = fields.firstOrNull { it.labelKey == "keystore_password" }?.value.orEmpty()
        val msg = when (val r = com.lifora.core.data.secrets.KeystoreReader.read(bytes, pass.toCharArray())) {
            is com.lifora.core.data.secrets.KeystoreReader.Result.Keys -> {
                val k = r.keys.firstOrNull()
                if (k != null) {
                    fun fill(key: String, v: String) = fields.firstOrNull { it.labelKey == key }?.let { setAnyField(sid, it.id, v) }
                    if (fields.firstOrNull { it.labelKey == "key_alias" }?.value.isNullOrBlank()) fill("key_alias", k.alias)
                    fill("sha1", k.sha1); fill("sha256", k.sha256); fill("not_after", k.notAfter.toString())
                }
                "ok:" + r.keys.size + ":" + r.keys.joinToString { it.alias }
            }
            com.lifora.core.data.secrets.KeystoreReader.Result.Jks -> "jks:" + com.lifora.core.data.secrets.SigningSnippets.jksToPkcs12(ref.name)
            com.lifora.core.data.secrets.KeystoreReader.Result.WrongPassword -> "wrong"
            com.lifora.core.data.secrets.KeystoreReader.Result.NotAKeystore -> "none"
        }
        _state.update { it.copy(keystoreMsg = msg) }
    }

    /** A copy of a section right below it (e.g. the staging setup made from production). */
    fun duplicateSection(sid: String) = update { i ->
        val at = i.sections.indexOfFirst { it.id == sid }
        if (at < 0) return@update i
        val s = i.sections[at]
        val copy = s.copy(id = Ids.newId(), title = s.title, fields = s.fields.map { it.copy(id = Ids.newId(), history = emptyList()) })
        i.copy(sections = i.sections.toMutableList().apply { add(at + 1, copy) })
    }

    /** Makes a linked item a section of this one (its own item goes to Trash on save; it can be brought back). */
    fun pullIn(linked: SecretItem) {
        val t = if (linked.templateEnum == com.lifora.core.model.secrets.SecretTemplate.SIGNING_KEY) com.lifora.core.model.secrets.SectionTemplate.UPLOAD_KEY else com.lifora.core.model.secrets.SectionTemplate.CUSTOM
        update { i ->
            i.copy(
                sections = i.sections + com.lifora.core.model.secrets.SecretSection(Ids.newId(), linked.title, t.name, linked.fields + linked.sections.flatMap { it.fields }),
                links = i.links - linked.id,
            )
        }
        _state.update { it.copy(pulledIn = it.pulledIn + linked.id) }
    }

    /** Makes a section its own item (linked from this one), e.g. when several projects share it. */
    fun splitSection(sid: String) = viewModelScope.launch {
        val s = _state.value.item.sections.firstOrNull { it.id == sid } ?: return@launch
        val t = if (s.templateEnum.isSigning) com.lifora.core.model.secrets.SecretTemplate.SIGNING_KEY else com.lifora.core.model.secrets.SecretTemplate.CUSTOM
        val newId = repo.save(SecretItem("", template = t.name, title = s.title.ifBlank { _state.value.item.title + " · " + s.templateEnum.name.lowercase() }, fields = s.fields))
        update { i -> i.copy(sections = i.sections.filterNot { it.id == sid }, links = i.links + newId) }
    }

    fun save() {
        val i = _state.value.item
        if (i.title.isBlank()) {
            _state.update { it.copy(titleError = true) }
            return
        }
        viewModelScope.launch {
            repo.save(i.copy(title = i.title.trim(), fields = i.fields.filter { it.value.isNotEmpty() || it.labelKey != null || it.label.isNotBlank() }))
            _state.value.pulledIn.forEach { repo.moveToTrash(it) }
            _state.update { it.copy(done = true) }
        }
    }

    /** Stores the current layout (fields without values) as a reusable template. */
    fun saveAsTemplate() {
        val i = _state.value.item
        if (i.title.isBlank()) {
            _state.update { it.copy(titleError = true) }
            return
        }
        viewModelScope.launch {
            repo.save(
                SecretItem(
                    id = "", kind = ItemKind.TEMPLATE, template = i.template, title = i.title.trim(),
                    fields = i.fields.map { it.copy(value = "") }, tags = i.tags,
                ),
            )
            _state.update { it.copy(templateSaved = true) }
        }
    }
}

@HiltViewModel
class ItemDetailViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repo: SecretsRepository,
) : ViewModel() {
    // Counts as a vault screen: leaving the vault (its last screen) locks it.
    init { repo.enterSection() }
    override fun onCleared() { repo.leaveSection() }

    val id: String = checkNotNull(savedState.get<String>("id"))
    val items: StateFlow<List<SecretItem>> = repo.items.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val history: StateFlow<List<VaultLogEntry>> = combine(repo.log, MutableStateFlow(id)) { l, i -> l.filter { it.itemId == i }.take(30) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val state: StateFlow<VaultState> = repo.state
    private val _gone = MutableStateFlow(false)
    val gone: StateFlow<Boolean> = _gone.asStateFlow()

    init {
        viewModelScope.launch { repo.log(VaultAction.VIEWED, id) }
    }

    fun revealed() = viewModelScope.launch { repo.log(VaultAction.REVEALED, id) }
    fun copy(label: String, text: String) = repo.copyToClipboard(label, text, id)

    /** A copy of this item ("… (copy)") with new ids and no history; returns the new id. */
    fun duplicate(item: SecretItem, suffix: String, done: (String) -> Unit) = viewModelScope.launch {
        val copy = item.copy(
            id = "", title = item.title + " " + suffix, createdAt = 0, updatedAt = 0,
            fields = item.fields.map { it.copy(id = Ids.newId(), history = emptyList()) },
            sections = item.sections.map { s -> s.copy(id = Ids.newId(), fields = s.fields.map { it.copy(id = Ids.newId(), history = emptyList()) }) },
        )
        done(repo.save(copy))
    }

    /** Saves a vault file out (Save as…). */
    fun exportFile(ref: com.lifora.core.model.secrets.FileRef, to: android.net.Uri, done: (Boolean) -> Unit) = viewModelScope.launch { done(repo.exportFile(ref, id, to)) }

    /** The file as base64 (for a GitHub Actions secret); null when it is not on this phone. */
    suspend fun fileBase64(ref: com.lifora.core.model.secrets.FileRef): String? = repo.readFile(ref)?.let { android.util.Base64.encodeToString(it, android.util.Base64.NO_WRAP) }
    fun toggleFavorite(item: SecretItem) = viewModelScope.launch { repo.save(item.copy(favorite = !item.favorite)) }
    fun moveToTrash() = viewModelScope.launch {
        repo.moveToTrash(id)
        _gone.value = true
    }
}

@HiltViewModel
class VaultSettingsViewModel @Inject constructor(private val repo: SecretsRepository) : ViewModel() {
    // Counts as a vault screen: leaving the vault (its last screen) locks it.
    init { repo.enterSection() }
    override fun onCleared() { repo.leaveSection() }

    val autoLock: StateFlow<VaultAutoLock> = repo.autoLock.stateIn(viewModelScope, SharingStarted.Eagerly, VaultAutoLock.MINUTE_1)
    val log: StateFlow<List<VaultLogEntry>> = repo.log.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val items: StateFlow<List<SecretItem>> = repo.items.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val state: StateFlow<VaultState> = repo.state
    private val _bio = MutableStateFlow(repo.biometricEnabled())
    val biometric: StateFlow<Boolean> = _bio.asStateFlow()
    private val _message = MutableStateFlow<Int?>(null)
    val message: StateFlow<Int?> = _message.asStateFlow()
    private val _newCode = MutableStateFlow<String?>(null)
    val newCode: StateFlow<String?> = _newCode.asStateFlow()

    val sharesNames: StateFlow<Boolean> = repo.sharesNames.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    fun setSharesNames(on: Boolean) = viewModelScope.launch { repo.setSharesNames(on) }
    fun setAutoLock(v: VaultAutoLock) = viewModelScope.launch { repo.setAutoLock(v) }
    fun enableBiometricAfterPrompt() = viewModelScope.launch { _bio.value = repo.enableBiometric() }
    fun disableBiometric() = viewModelScope.launch {
        repo.disableBiometric()
        _bio.value = false
    }
    fun changePassword(current: String, new: String) = viewModelScope.launch {
        _message.value = if (repo.changePassword(current.toCharArray(), new.toCharArray())) R.string.sec_pw_changed else R.string.sec_pw_change_failed
    }
    fun makeRecoveryCode() = viewModelScope.launch { _newCode.value = repo.newRecoveryCode() }
    fun codeShown() { _newCode.value = null }
    fun clearMessage() { _message.value = null }
    fun lock() = repo.lock()
    fun copy(label: String, text: String) = repo.copyToClipboard(label, text, null)

    /** Writes the encrypted vault to a file the user saves (Drive, USB…). Items stay encrypted inside. */
    fun exportTo(context: android.content.Context, uri: android.net.Uri) = viewModelScope.launch {
        val ok = runCatching {
            val text = repo.exportPackage()
            context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } ?: error("no stream")
        }.isSuccess
        _message.value = if (ok) R.string.sec_backup_done else R.string.sec_backup_failed
    }

    fun importFrom(context: android.content.Context, uri: android.net.Uri, password: String) = viewModelScope.launch {
        val text = runCatching { context.contentResolver.openInputStream(uri)?.use { String(it.readBytes()) } }.getOrNull()
        val result = text?.let { repo.importPackage(it, password.toCharArray()) }
        if (result != null) repo.log(com.lifora.core.data.secrets.VaultAction.IMPORTED, null)
        _imported.value = result
        if (result == null) _message.value = R.string.sec_import_failed
    }

    private val _imported = MutableStateFlow<com.lifora.core.data.secrets.ImportResult?>(null)
    val imported: StateFlow<com.lifora.core.data.secrets.ImportResult?> = _imported.asStateFlow()
    fun importShown() { _imported.value = null }

    private val _logins = MutableStateFlow<SecretsRepository.LoginImport?>(null)
    val logins: StateFlow<SecretsRepository.LoginImport?> = _logins.asStateFlow()
    private var lastImportUri: android.net.Uri? = null

    /** Reads a password export (CSV) and adds its logins to the vault. */
    fun importPasswords(context: android.content.Context, uri: android.net.Uri) = viewModelScope.launch {
        val text = runCatching { context.contentResolver.openInputStream(uri)?.use { String(it.readBytes()) } }.getOrNull()
        val entries = text?.let { com.lifora.core.model.secrets.PasswordImport.entries(it) }
        if (entries == null) {
            _message.value = R.string.sec_pw_import_bad
            return@launch
        }
        lastImportUri = uri
        _logins.value = runCatching { repo.importLogins(entries) }.getOrElse { _message.value = R.string.sec_pw_import_bad; null }
    }

    /** The export file holds every password in plain text: offer to delete it right after importing. */
    fun deleteImportFile(context: android.content.Context): Boolean {
        val uri = lastImportUri ?: return false
        lastImportUri = null
        return runCatching { android.provider.DocumentsContract.deleteDocument(context.contentResolver, uri) }.getOrDefault(false)
    }

    fun loginsShown() { _logins.value = null }
}
