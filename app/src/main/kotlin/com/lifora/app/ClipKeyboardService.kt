package com.lifora.app

import android.inputmethodservice.InputMethodService
import android.os.Build
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.automirrored.outlined.KeyboardReturn
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.SpaceBar
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.lifora.core.data.capture.ClipHistoryRepository
import com.lifora.core.data.capture.ClipKeyboardRules
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.theme.LiforaTheme
import com.lifora.core.model.clip.Clip

/**
 * The Lifora clipboard keyboard: in any app, switch to it from the keyboard button, tap a saved clip and it is typed
 * into the field; then it goes back to your own keyboard. It only puts saved clips in. It never reads the phone's
 * clipboard and has no letter keys, so it sees nothing you type; it only has ⌫, space and ↵ to tidy up.
 */
class ClipKeyboardService : InputMethodService(), LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

    override fun onCreate() {
        super.onCreate()
        saved.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    override fun onCreateInputView(): View {
        // Compose needs these owners on the keyboard's window.
        window?.window?.decorView?.let { d ->
            d.setViewTreeLifecycleOwner(this); d.setViewTreeViewModelStoreOwner(this); d.setViewTreeSavedStateRegistryOwner(this)
        }
        val repo = ClipHistoryRepository.from(this)
        return ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@ClipKeyboardService)
            setViewTreeViewModelStoreOwner(this@ClipKeyboardService)
            setViewTreeSavedStateRegistryOwner(this@ClipKeyboardService)
            setContent {
                LiforaTheme(darkTheme = isSystemInDarkTheme()) {
                    val clips by repo.clips.collectAsState(initial = emptyList())
                    val settings by repo.settings.collectAsState()
                    var chip by remember { mutableStateOf("ALL") }
                    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                        Column(Modifier.fillMaxWidth().height(300.dp).navigationBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp)) {
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("📋", style = MaterialTheme.typography.titleMedium)
                                listOf("ALL" to R.string.kb_all, "PINNED" to R.string.kb_pinned, "LINK" to R.string.kb_links, "NUMBER" to R.string.kb_numbers, "TEXT" to R.string.kb_text).forEach { (c, l) ->
                                    FilterChip(chip == c, { chip = c }, label = { Text(stringResource(l)) })
                                }
                            }
                            val shown = ClipKeyboardRules.filter(clips, chip)
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                if (shown.isEmpty()) Text(stringResource(R.string.kb_empty), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
                                LazyVerticalGrid(GridCells.Adaptive(150.dp), contentPadding = PaddingValues(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(shown, key = { it.id }) { c -> ClipKey(c) { paste(c, repo, settings.keyboardReturns) } }
                                }
                            }
                            // Back to your keyboard, ⌫, space, ↵.
                            Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(14.dp)), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
                                ActionIcon(Icons.Outlined.Keyboard, stringResource(R.string.kb_switch), ::backToKeyboard)
                                ActionIcon(Icons.Outlined.SpaceBar, stringResource(R.string.kb_space), { currentInputConnection?.commitText(" ", 1) })
                                ActionIcon(Icons.AutoMirrored.Outlined.Backspace, stringResource(R.string.kb_backspace), { sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL) })
                                ActionIcon(Icons.AutoMirrored.Outlined.KeyboardReturn, stringResource(R.string.kb_enter), ::enter)
                            }
                        }
                    }
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun ClipKey(c: Clip, onClick: () -> Unit) {
        GlassCard(Modifier.fillMaxWidth(), onClick = onClick, contentPadding = PaddingValues(10.dp)) {
            if (c.label.isNotBlank()) Text(c.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1)
            Text((if (c.pinned) "📌 " else "") + c.text.replace('\n', ' '), style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }

    /** Types the clip into the field, counts it as used, and (as set) goes back to your keyboard. */
    private fun paste(c: Clip, repo: ClipHistoryRepository, goBack: Boolean) {
        currentInputConnection?.commitText(c.text, 1) ?: return
        repo.addLater(c.text, "keyboard")
        if (goBack) backToKeyboard()
    }

    private fun enter() {
        val ic = currentInputConnection ?: return
        val action = ClipKeyboardRules.enterAction(currentInputEditorInfo?.imeOptions ?: 0)
        if (action != null) ic.performEditorAction(action) else ic.commitText("\n", 1)
    }

    /** Back to the keyboard used before; on old Android, the keyboard picker. */
    private fun backToKeyboard() {
        val switched = Build.VERSION.SDK_INT >= 28 && runCatching { switchToPreviousInputMethod() }.getOrDefault(false)
        if (!switched) getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
    }

    override fun onStartInputView(info: android.view.inputmethod.EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        move(Lifecycle.Event.ON_RESUME)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        move(Lifecycle.Event.ON_PAUSE)
    }

    override fun onDestroy() {
        // Android's own onDestroy finishes the input view first (which calls onFinishInputView): only then is the
        // keyboard destroyed. A destroyed lifecycle never moves again.
        super.onDestroy()
        move(Lifecycle.Event.ON_DESTROY)
        store.clear()
    }

    /** Moves the keyboard's lifecycle, never out of DESTROYED (Android may call the view callbacks late). */
    private fun move(event: Lifecycle.Event) {
        if (lifecycleRegistry.currentState == Lifecycle.State.DESTROYED) return
        if (event == Lifecycle.Event.ON_RESUME && lifecycleRegistry.currentState == Lifecycle.State.INITIALIZED) return
        lifecycleRegistry.handleLifecycleEvent(event)
    }
}
