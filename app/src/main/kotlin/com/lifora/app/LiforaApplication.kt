package com.lifora.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Configuration
import com.lifora.core.common.ApplicationScope
import com.lifora.core.data.finance.DueReminderWorker
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.lock.AppLockManager
import com.lifora.core.data.lock.LockState
import com.lifora.core.data.secrets.SecretsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import com.lifora.core.data.trash.TrashPurgeWorker
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class LiforaApplication : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory

    @Inject lateinit var lockManager: AppLockManager

    @Inject lateinit var financeRepository: FinanceRepository

    @Inject lateinit var secretsRepository: SecretsRepository

    @Inject lateinit var attachments: com.lifora.core.data.records.AttachmentRepository

    @Inject lateinit var search: com.lifora.core.data.records.SearchRepository

    @Inject lateinit var records: com.lifora.core.data.records.RecordRepository

    @Inject lateinit var reminders: com.lifora.core.data.reminders.ReminderScheduler

    @Inject lateinit var smartInbox: com.lifora.core.data.smart.SmartInboxRepository

    @Inject lateinit var assistant: com.lifora.core.ai.AssistantRepository

    @Inject lateinit var talks: com.lifora.core.ai.TalkStore

    @Inject
    @ApplicationScope
    lateinit var appScope: CoroutineScope

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    /** Lets every microphone in Lifora use the user's AI (Settings → Voice → Cloud transcription). */
    private fun connectCloudSpeech() {
        com.lifora.core.ui.CloudSpeech.writer = { audio, mime, language ->
            try {
                assistant.transcribe(audio, mime, language, runCatching { (smartInbox.knownNames() + secretsRepository.outline()?.names.orEmpty()).distinct().take(150) }.getOrDefault(emptyList()))
            } catch (e: com.lifora.core.ai.AiException) {
                throw com.lifora.core.ui.CloudSpeech.Failure(
                    when (e.kind) {
                        com.lifora.core.ai.AiException.Kind.NETWORK -> com.lifora.core.ui.CloudSpeech.Problem.NETWORK
                        com.lifora.core.ai.AiException.Kind.RATE_LIMIT -> com.lifora.core.ui.CloudSpeech.Problem.BUSY
                        com.lifora.core.ai.AiException.Kind.SERVER -> com.lifora.core.ui.CloudSpeech.Problem.OTHER
                        else -> com.lifora.core.ui.CloudSpeech.Problem.KEY
                    },
                    e,
                )
            }
        }
        appScope.launch {
            runCatching { assistant.prepare() }
            assistant.hears.collect { com.lifora.core.ui.CloudSpeech.ready.value = it }
        }
    }

    override fun onCreate() {
        // A Drive backup chosen for restore replaces the app data now, before anything opens the database.
        runCatching { com.lifora.core.sync.google.FullBackup.applyIfReady(this) }
        CrashReporter.install(this)
        super.onCreate()
        com.lifora.core.ui.VoicePrefs.bubbleSwitch = { c, on -> com.lifora.app.voice.VoiceBubble.apply(c, on) }
        connectCloudSpeech()
        // With an AI account set up, the AI decides what a captured text is; the phone's word rules stop guessing.
        appScope.launch { assistant.settings.collect { smartInbox.aiDecides.value = it.ready } }
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    com.lifora.core.sync.SyncRepository.syncNow(this@LiforaApplication)
                    com.lifora.core.ui.AppAway.back()
                    lockManager.onAppForegrounded()
                    secretsRepository.onAppForegrounded()
                    // Ensure the bubble service runs (Android allows starting it only from the front), but keep its icon
                    // hidden while Lifora is open — the in-app microphone is shown there, so only one is ever visible.
                    if (com.lifora.core.ui.VoicePrefs.bubble(this@LiforaApplication)) {
                        com.lifora.app.voice.VoiceBubble.apply(this@LiforaApplication, true)
                        com.lifora.app.voice.VoiceBubble.setHidden(this@LiforaApplication, true)
                    }
                }

                override fun onStop(owner: LifecycleOwner) {
                    com.lifora.core.sync.SyncRepository.syncNow(this@LiforaApplication)
                    com.lifora.core.ui.AppAway.left()
                    lockManager.onAppBackgrounded()
                    secretsRepository.onAppBackgrounded()
                    // Lifora went to the background: bring the over-other-apps bubble back.
                    com.lifora.app.voice.VoiceBubble.setHidden(this@LiforaApplication, false)
                }
            },
        )
        TrashPurgeWorker.schedule(this)
        DueReminderWorker.schedule(this)
        com.lifora.core.data.records.MissedDoseWorker.schedule(this)
        com.lifora.core.data.records.WatchLaterWorker.schedule(this)
        com.lifora.core.data.reminders.BriefingWorker.schedule(this)
        com.lifora.core.data.reminders.PhoneModeWorker.schedule(this)
        com.lifora.core.data.capture.ClipPurgeWorker.schedule(this)
        com.lifora.core.data.secrets.VaultExpiryWorker.schedule(this)
        com.lifora.core.data.smart.InboxTriageWorker.schedule(this)
        com.lifora.core.data.notify.NotificationCenter.ensureChannels(this)
        appScope.launch { financeRepository.ensureSeeded() }
        // Files Inbox items matching the user's "add without asking" rules.
        smartInbox.start(appScope)
        ShareShortcut.publish(this)
        // Decrypted copies opened earlier are removed; the search index is built on first run after updating.
        appScope.launch {
            runCatching { attachments.clearOpenCache() }
            // Talks older than the user keeps them.
            runCatching { talks.prune() }
            runCatching { search.rebuildIfEmpty() }
            runCatching { reminders.reschedule() }
            // Old and expired clips go; the clipboard notification comes back if it is turned on.
            runCatching { com.lifora.core.data.capture.ClipHistoryRepository.from(this@LiforaApplication).purge() }
            com.lifora.core.data.capture.ClipHistoryRepository.from(this@LiforaApplication).refreshNote()
        }
        records.onTimedChange = { appScope.launch { runCatching { reminders.reschedule() } } }
        // Locking the app also locks the Secrets Vault.
        appScope.launch { lockManager.state.collect { if (it == LockState.LOCKED) secretsRepository.lock() } }
    }
}
