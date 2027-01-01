package com.lifora.feature.inbox

import android.content.Context
import android.util.Base64
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import com.lifora.core.model.smart.SecretDetect
import com.lifora.core.security.KeystoreCipher
import com.lifora.core.ui.VoiceEngine
import com.lifora.core.ui.VoicePhase
import com.lifora.core.ui.VoicePrefs
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps the assistant's window alive while it is not on the screen: there is one for the whole app, so the button inside
 * Lifora and the one over other apps open the same work, just as it was left.
 */
@Singleton
class AssistHost @Inject constructor(private val cipher: KeystoreCipher) {
    internal val store = ViewModelStore()
    private var session: AssistSession? = null

    /** Something is unfinished in the closed window; the floating buttons show a dot. */
    val waits = MutableStateFlow(false)

    internal fun session(context: Context, vm: CaptureFlowViewModel): AssistSession =
        session?.takeIf { it.vm === vm } ?: AssistSession(context.applicationContext, vm, cipher, waits).also { session = it }

    companion object {
        fun from(context: Context): AssistHost = EntryPointAccessors.fromApplication(context.applicationContext, Entry::class.java).assistHost()
    }

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Entry { fun assistHost(): AssistHost }
}

/** The one assistant, from any window of the app. */
@Composable
fun rememberAssist(): AssistSession {
    val context = LocalContext.current
    val activity = LocalActivity.current as ComponentActivity
    val host = remember { AssistHost.from(context) }
    val owner = remember(activity) {
        object : ViewModelStoreOwner, HasDefaultViewModelProviderFactory {
            override val viewModelStore = host.store
            override val defaultViewModelProviderFactory = activity.defaultViewModelProviderFactory
            override val defaultViewModelCreationExtras = activity.defaultViewModelCreationExtras
        }
    }
    val vm: CaptureFlowViewModel = hiltViewModel(owner, key = "assist")
    return remember(vm) { host.session(context, vm) }
}

/**
 * The work in the assistant's window. Closing the window ends nothing: the AI goes on, what was being said becomes text, and
 * cards, questions and typed words are there again when it opens. If the phone closes Lifora itself, the talk and the text
 * come back from the encrypted store. A password is only ever in memory, and for [LOGIN_WAITS_MS] at most.
 */
class AssistSession internal constructor(private val context: Context, val vm: CaptureFlowViewModel, private val cipher: KeystoreCipher, private val waits: MutableStateFlow<Boolean>) {
    enum class Page { TALK, ADD, CHOOSE, HISTORY }

    internal val ear = VoiceEngine(context)
    internal var page by mutableStateOf(Page.TALK)
    /** On [Page.CHOOSE]: what is being added, a new one or to one there is. */
    internal var choosing by mutableStateOf(QuickAdd.PROJECT)
    /** What was saved while the window is open; shown as the success card. */
    internal var fresh by mutableStateOf<Long?>(null)
    internal var locked = false
    /** The user wants to type: the text line takes the keyboard. */
    internal var typing by mutableStateOf(false)
    /** The words still coming are put with the text instead of being sent. */
    private var tucked = false
    /** The engine says "starting" before it was ever used. Seen by the screen: starting changes nothing else. */
    private var listened by mutableStateOf(false)
    private var lastBatch = 0L
    private var open = false
    private var closedAt = 0L
    private var wiping: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs = context.getSharedPreferences("assist", Context.MODE_PRIVATE)
    /** What the last run left has been brought back. */
    internal val ready: Job

    init {
        vm.staying = true
        vm.savesItself = { VoicePrefs.saveItself(context) }
        ear.onEnd = ::heard
        ready = scope.launch { runCatching { restore() } }
        scope.launch {
            vm.log.drop(1).collect { l ->
                val k = l.firstOrNull() ?: return@collect
                if (k.batch <= lastBatch) return@collect
                lastBatch = k.batch
                if (open) fresh = k.batch
                else toast(context.getString(R.string.aw_saved_away, l.filter { it.batch == k.batch }.joinToString(", ") { it.card.p.line() }))
            }
        }
        scope.launch {
            combine(vm.talk, vm.aiBusy, vm.aiError) { t, busy, _ -> t.asks.isNotEmpty() && !busy }.collect { asks ->
                if (!open) {
                    if (asks && !waits.value) toast(context.getString(R.string.aw_asks_away))
                    waits.value = unfinished
                }
            }
        }
    }

    /** Not over the phone's own lock screen: anyone could read it there. */
    private fun toast(text: String) = if (context.getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == true) Unit else Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    private val hearing: Boolean get() = ear.active || ear.phase == VoicePhase.WRITING

    /** Something here would be lost if it were thrown away. */
    val unfinished: Boolean get() = vm.unfinished || (hearing && listened) || ear.canRetry
    internal val listening: Boolean get() = listened && hearing

    // ---------------------------------------------------------------- the microphone

    /** Begins to listen; it ends by itself when the user stops speaking. */
    fun listen() {
        page = Page.TALK
        tucked = false
        listened = true
        ear.clear()
        ear.stopAfterMs = VoicePrefs.pause(context) * 100L
        ear.start()
    }

    /** What was said is complete. */
    internal fun done() = ear.stop()

    internal fun cancelListening() = ear.abandon()

    /** From speaking to typing: what was said so far is there to go on with. */
    internal fun typeInstead() { if (ear.live.isBlank() && !ear.cloud) ear.abandon() else { tucked = true; ear.pause() } }

    /** The AI stops, and what is said now is added to the words it had. */
    internal fun sayMore() {
        vm.takeBack()?.let { vm.setText(it) }
        listen()
    }

    internal fun correctWords() { vm.takeBack()?.let { vm.setText(it) } }

    private fun heard(p: VoicePhase) {
        val words = ear.text
        if (words.isBlank()) return
        ear.clear()
        // Broken off, or put aside: the user looks at it first.
        val whole = p == VoicePhase.STOPPED && !tucked && VoicePrefs.aiAuto(context)
        tucked = false
        vm.hear(words, whole, send = !locked)
        if (!open) { waits.value = unfinished; keep() }
    }

    /** Words said while the floating button was held down. */
    fun say(words: String) {
        // A talk that was finished is not gone on with.
        show()
        vm.hear(words, VoicePrefs.aiAuto(context), send = !locked)
    }

    // ---------------------------------------------------------------- opening and closing

    internal fun show() {
        if (open) return
        open = true
        waits.value = false
        wiping?.cancel()
        val away = System.currentTimeMillis() - closedAt
        if (away > PAGE_STAYS_MS) page = Page.TALK
        if (unfinished) return
        ear.clear()
        val t = vm.talk.value
        // Done, or an answer from a while ago: a new talk begins. A question just answered can still be asked further.
        if (t.started && (locked || t.lines.last().event != null || away > ANSWER_STAYS_MS)) vm.reset()
    }

    /** The window is gone from the screen, for whatever reason. */
    internal fun hide() {
        if (!open) return
        open = false
        closedAt = System.currentTimeMillis()
        fresh = null
        if (listening && ear.phase != VoicePhase.WRITING) { tucked = true; ear.pause() }
        waits.value = unfinished
        keep()
        wiping?.cancel()
        if (vm.hasLogin) wiping = scope.launch {
            delay(LOGIN_WAITS_MS)
            vm.dropLogins()
            waits.value = unfinished
        }
    }

    /** Opens a talk of the history here. What was typed stays. */
    internal fun openTalk(id: String) {
        val draft = vm.text.value
        page = Page.TALK
        vm.openTalk(id) { vm.setText(draft) }
    }

    internal fun startNew() { page = Page.TALK; fresh = null; vm.reset() }

    /** An empty card for [kind], here in the window. */
    internal fun add(kind: com.lifora.core.model.smart.SmartKind, projectId: String? = null, person: String? = null) { page = Page.TALK; vm.addBlank(kind, projectId, person) }

    /** "A new one, or one you have?" */
    internal fun choose(a: QuickAdd) { choosing = a; page = Page.CHOOSE }

    // ---------------------------------------------------------------- when the phone closes Lifora

    private fun keep() {
        val thread = vm.keepNow().orEmpty()
        val draft = vm.text.value.takeIf { it.isNotBlank() && SecretDetect.detect(it) == null }.orEmpty()
        if (!vm.unfinished || (thread.isEmpty() && draft.isEmpty())) { prefs.edit().clear().apply(); return }
        scope.launch(Dispatchers.IO) {
            val sealed = if (draft.isEmpty()) "" else runCatching { Base64.encodeToString(cipher.encrypt(draft.toByteArray()), Base64.NO_WRAP) }.getOrDefault("")
            prefs.edit().putLong("at", System.currentTimeMillis()).putString("talk", thread).putString("draft", sealed).apply()
        }
    }

    private suspend fun restore() {
        val at = withContext(Dispatchers.IO) { prefs.getLong("at", 0) }
        if (at == 0L || System.currentTimeMillis() - at > KEPT_MS) return
        val draft = withContext(Dispatchers.IO) {
            prefs.getString("draft", "").orEmpty().ifEmpty { null }?.let { runCatching { String(cipher.decrypt(Base64.decode(it, Base64.NO_WRAP))) }.getOrNull() }.orEmpty()
        }
        vm.bringBack(prefs.getString("talk", "").orEmpty().ifEmpty { null }, draft)
        if (!open) waits.value = unfinished
    }

    private companion object {
        const val PAGE_STAYS_MS = 2 * 60_000L
        const val ANSWER_STAYS_MS = 5 * 60_000L
        const val LOGIN_WAITS_MS = 10 * 60_000L
        const val KEPT_MS = 3 * 86_400_000L
    }
}
