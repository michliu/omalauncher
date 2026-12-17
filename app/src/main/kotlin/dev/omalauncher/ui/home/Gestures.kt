package dev.omalauncher.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import androidx.annotation.StringRes
import android.util.Log
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import dev.omalauncher.storage.LauncherData
import dev.omalauncher.system.ScreenLock
import dev.omalauncher.system.declares
import dev.omalauncher.ui.RestrictedSettings
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.linux.LinuxState
import dev.omalauncher.theme.Style
import dev.omalauncher.theme.StyleStore
import dev.omalauncher.widgets.WidgetEngine
import dev.omalauncher.widgets.WidgetSpec
import dev.omalauncher.widgets.editWidgetCommand
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import dev.omalauncher.ui.BelowAnchorEnd
import dev.omalauncher.ui.BracketAction
import dev.omalauncher.ui.ChoicePopup
import dev.omalauncher.ui.Glyph
import dev.omalauncher.theme.LauncherStyle
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.OverlayPanel
import dev.omalauncher.theme.Palette
import dev.omalauncher.ui.ReadingWidth
import dev.omalauncher.ui.Symbol
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.card
import dev.omalauncher.ui.settings.SettingsPage
import kotlin.math.absoluteValue
import kotlin.math.sign

/** What a gesture can do instead of opening a panel. */
enum class GestureAction(
    /** Saved in style.toml: never rename. */
    val id: String,
    @StringRes val label: Int,
) {
    Notifications("notifications", R.string.gestures_action_notifications),
    Settings("settings", R.string.gestures_action_settings),
    Style("style", R.string.gestures_action_style),
    Store("store", R.string.gestures_action_store),
    Agents("agents", R.string.gestures_action_agents),
    Terminal("terminal", R.string.gestures_action_terminal),
    Lock("lock", R.string.gestures_action_lock),
    ;

    companion object {
        fun of(choice: String?) = entries.firstOrNull { it.id == choice }
    }
}

/**
 * What swiping up, swiping down and double-tapping empty space on home do, kept in style.toml so agents can set them
 * too: the file name of a panel (`panel "…" { }`; swiping up opens drawer.owl, the app drawer, by default), a
 * [GestureAction]'s id (swiping down pulls down the notification shade by default), or "none".
 */
class Gestures(
    internal val context: Context,
    private val style: StyleStore,
) {

    /** drawer.owl by default: the app drawer, like stock launchers, written in owl. Saved as it's set. */
    var swipeUp: String
        get() = LauncherStyle.style[Style.SWIPE_UP]
        set(choice) = style.update { it.with(Style.SWIPE_UP, choice) }

    /** The notification shade by default, like stock launchers. Saved as it's set. */
    var swipeDown: String
        get() = LauncherStyle.style[Style.SWIPE_DOWN]
        set(choice) = style.update { it.with(Style.SWIPE_DOWN, choice) }

    /** Nothing by default: a double tap is easy to make by accident. Saved as it's set. */
    var doubleTap: String
        get() = LauncherStyle.style[Style.DOUBLE_TAP]
        set(choice) = style.update { it.with(Style.DOUBLE_TAP, choice) }

    val canLock: Boolean get() = ScreenLock.declared(context)

    fun forget(panel: String) {
        if (swipeUp == panel) swipeUp = Style.SWIPE_UP.default
        if (swipeDown == panel) swipeDown = Style.SWIPE_DOWN.default
        if (doubleTap == panel) doubleTap = Style.DOUBLE_TAP.default
    }

    init {
        // Launchers before style.toml kept the gestures in preferences, by an id that's now an action's, or "drawer"
        // or "none"; moved over once, and left there for a downgrade.
        val prefs = LauncherData.prefs(context)
        if (!prefs.getBoolean(MOVED, false)) {
            fun old(key: String) = prefs.getString(key, null)?.let { if (it == OLD_DRAWER) WidgetEngine.DRAWER else it }
            old(OLD_SWIPE_UP)?.takeIf { it == NONE || GestureAction.of(it) != null }?.let { swipeUp = it }
            old(OLD_SWIPE_DOWN)?.let { swipeDown = it }
            old(OLD_DOUBLE_TAP)?.let { doubleTap = it }
            prefs.edit().putBoolean(MOVED, true).apply()
        }
    }

    /**
     * Runs [choice] from a gesture: an action, the drawer, or another panel, which comes down from the top. Screens
     * that need Linux offer to install it instead.
     */
    fun perform(
        choice: String,
        state: LauncherState,
        runtime: Runtime,
    ) {
        when (GestureAction.of(choice)) {
            GestureAction.Notifications -> expandNotifications()
            GestureAction.Settings -> state.show(SettingsPage.Settings)
            GestureAction.Style -> state.show(SettingsPage.Style)
            GestureAction.Store -> state.show(SettingsPage.Store)
            GestureAction.Agents -> state.show(if (runtime.bootstrap.state.value == LinuxState.Installed) SettingsPage.Agents else SettingsPage.Linux)
            GestureAction.Terminal -> runtime.terminal(null, "Terminal")
            GestureAction.Lock -> if (!ScreenLock.lock()) context.startActivity(ScreenLock.settings())
            null ->
                when (choice) {
                    NONE -> {}
                    WidgetEngine.DRAWER, runtime.widgets.drawerPanel() -> state.open()
                    else -> runtime.panelOf(choice)?.let { state.openPull(it) }
                }
        }
    }

    /**
     * Pulls down the notification shade, as stock launchers do on a swipe down. StatusBarManager's
     * expandNotificationsPanel isn't public, but launchers have reflected on it for years; needs EXPAND_STATUS_BAR.
     */
    @SuppressLint("WrongConstant", "PrivateApi")
    private fun expandNotifications() {
        if (!context.declares(Manifest.permission.EXPAND_STATUS_BAR)) return
        runCatching {
            val statusBar = context.getSystemService("statusbar") ?: error("no statusbar service")
            statusBar.javaClass.getMethod("expandNotificationsPanel").invoke(statusBar)
        }.onFailure { Log.w(TAG, "notifications panel", it) }
    }

    companion object {
        const val NONE = "none"
        private const val TAG = "gestures"
        const val LOCK = "lock"
        private const val OLD_SWIPE_UP = "gesture_swipe_up"
        private const val OLD_SWIPE_DOWN = "gesture_swipe_down"
        private const val OLD_DOUBLE_TAP = "gesture_double_tap"
        private const val OLD_DRAWER = "drawer"
        private const val MOVED = "gestures_in_style"
    }
}

internal fun Runtime.panelOf(choice: String) = choice.takeIf { it != Gestures.NONE }?.takeIf { widgets.panelInstance(it) != null }

/** What [choice] is called in settings: nothing, an action's label, or the panel's name (its file's, while it has none). */
internal fun Runtime.gestureLabel(choice: String) =
    when {
        choice == Gestures.NONE -> gestures.context.getString(R.string.gestures_nothing)
        choice == Gestures.LOCK && gestures.canLock -> gestures.context.getString(R.string.gestures_lock)
        else ->
            GestureAction.of(choice)?.let { gestures.context.getString(it.label) }
                ?: widgets.panels().firstOrNull { it.file.name == choice }?.let(::panelName) ?: choice.removeSuffix(".owl")
    }

internal fun Runtime.panelName(spec: WidgetSpec) =
    if (spec.file.name == WidgetEngine.DRAWER && spec.name == widgets.specs.firstOrNull { it.file.name == WidgetEngine.STOCK_DRAWER }?.name) {
        gestures.context.getString(R.string.gestures_app_drawer)
    } else {
        spec.name
    }

internal fun Runtime.doubleTapAction(
    state: LauncherState,
    onLockOff: () -> Unit,
): (() -> Unit)? {
    val choice = gestures.doubleTap
    return when {
        choice == Gestures.NONE -> null
        choice == Gestures.LOCK -> if (gestures.canLock) ({ if (!ScreenLock.lock()) onLockOff() }) else null
        else -> ({ panelOf(choice)?.let(state::openPull) })
    }
}

internal fun Runtime.gestureProblems(): List<Pair<String, List<String>>> {
    val context = gestures.context
    val drawer =
        widgets.drawerPanel()?.let { if (it == WidgetEngine.STOCK_DRAWER) context.getString(R.string.gestures_stock_drawer) else gestureLabel(it) }
            ?: context.getString(R.string.gestures_nothing)
    val drawerShows = context.getString(R.string.gestures_drawer_shows, drawer)
    val meanwhile =
        linkedMapOf(gestures.swipeUp to drawerShows, WidgetEngine.DRAWER to drawerShows) +
            (gestures.swipeDown to context.getString(R.string.gestures_swipe_down_nothing)) +
            (gestures.doubleTap to context.getString(R.string.gestures_double_tap_nothing))
    val panels =
        meanwhile.mapNotNull { (choice, what) ->
            val spec = widgets.panels().firstOrNull { it.file.name == choice && it.error != null } ?: return@mapNotNull null
            spec.file.name to listOf(context.getString(R.string.gestures_until_fixed, what, spec.error!!.lineSequence().first()))
        }
    val keys = widgets.specs.firstOrNull { it.file.name == WidgetEngine.KEYBAR && it.error != null }?.let { it.file.name to listOf(context.getString(R.string.gestures_keybar_until_fixed, it.error!!.lineSequence().first())) }
    val strip =
        widgets.specs.firstOrNull { it.file.name == WidgetEngine.STRIP && it.error != null && LauncherStyle.recentApps }
            ?.let { it.file.name to listOf(context.getString(R.string.gestures_strip_until_fixed, it.error!!.lineSequence().first())) }
    return panels + listOfNotNull(keys, strip)
}

@Composable
internal fun Modifier.drawerSwipe(
    state: LauncherState,
    enabled: Boolean = true,
): Modifier {
    val screenHeight = with(LocalDensity.current) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    return draggable(
        orientation = Orientation.Vertical,
        enabled = enabled,
        state = rememberDraggableState { dy -> state.dragBy(-dy / screenHeight) },
        onDragStopped = { velocity -> state.settle(velocity) },
    )
}

/** What a drag on home turned out to be, decided by where the drawer is and which way it first moves. */
private enum class HomeDrag { Undecided, Drawer, Pull, Action, Ignored }

private class DragTrack {
    var kind = HomeDrag.Undecided

    /** The [GestureAction] an [HomeDrag.Action] drag runs, and how far it went, positive = downwards. */
    var action = ""
    var dragged = 0f
}

/**
 * Swiping on home (the pages, the recent apps strip, the bar) does what's picked in gesture settings: up for the
 * drawer or a panel in its place, down for a panel from the top; either follows the finger. An action runs once the
 * swipe is long or fast enough. With the drawer open, the swipe drags it whatever the setting, so it can still be
 * pulled closed.
 */
@Composable
internal fun Modifier.homeSwipe(
    runtime: Runtime,
    state: LauncherState,
    enabled: Boolean = true,
): Modifier {
    val gestures = runtime.gestures
    val drawerShown by remember(state) { derivedStateOf { state.drawer.value > 0f } }
    // Box is inline in Compose: reading whether the drawer shows here would recompose all of home each time it opens or closes.
    val drags = gestures.swipeUp != Gestures.NONE || gestures.swipeDown != Gestures.NONE || drawerShown
    val screenHeight = with(LocalDensity.current) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    val threshold = with(LocalDensity.current) { SwipeAction.toPx() }
    val drag = remember { DragTrack() }
    // Compose drops a drag under way when its handler is replaced.
    return draggable(
        orientation = Orientation.Vertical,
        enabled = enabled && drags,
        state =
            rememberDraggableState { dy ->
                if (drag.kind == HomeDrag.Undecided && dy != 0f) {
                    val choice = if (dy < 0f) gestures.swipeUp else gestures.swipeDown
                    drag.action = choice
                    drag.kind =
                        when {
                            state.drawer.value > 0f -> HomeDrag.Drawer
                            GestureAction.of(choice) != null -> HomeDrag.Action
                            dy < 0f && gestures.swipeUp != Gestures.NONE -> HomeDrag.Drawer
                            dy > 0f -> runtime.panelOf(gestures.swipeDown)?.let { name -> state.pulled = name; HomeDrag.Pull } ?: HomeDrag.Ignored
                            else -> HomeDrag.Ignored
                        }
                }
                when (drag.kind) {
                    HomeDrag.Drawer -> state.dragBy(-dy / screenHeight)
                    HomeDrag.Pull -> state.pullBy(dy / screenHeight)
                    HomeDrag.Action -> drag.dragged += dy
                    else -> {}
                }
            },
        onDragStarted = {
            drag.kind = HomeDrag.Undecided
            drag.dragged = 0f
            state.startPull()
        },
        onDragStopped = { velocity ->
            when (drag.kind) {
                HomeDrag.Drawer -> state.settle(velocity)
                HomeDrag.Pull -> state.settlePull(velocity)
                // Far enough, or flung the way it started without coming back.
                HomeDrag.Action ->
                    if (drag.dragged.absoluteValue > threshold || (velocity.absoluteValue > FlingVelocity && velocity.sign == drag.dragged.sign)) {
                        gestures.perform(drag.action, state, runtime)
                    }
                else -> {}
            }
            drag.kind = HomeDrag.Undecided
        },
    )
}

/** How far a swipe goes before it runs an action. */
private val SwipeAction = 96.dp

/** px/s: a flick this fast counts however short it was, as [LauncherState.settle] counts one for the drawer. */
private const val FlingVelocity = 800f

/**
 * Dragging the open swipe-down panel moves it under the finger; it settles open or closed like the drawer. A list in
 * it scrolls first: pushing up past its end moves the panel on, as pulling down past the drawer's top closes it.
 */
@Composable
internal fun Modifier.pullSwipe(state: LauncherState): Modifier {
    val screenHeight = with(LocalDensity.current) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    val pushToClose =
        remember(state, screenHeight) {
            object : NestedScrollConnection {
                override fun onPreScroll(
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (source != NestedScrollSource.UserInput || available.y <= 0f || state.pull.value >= 1f) return Offset.Zero
                    state.pullBy(available.y / screenHeight)
                    return Offset(0f, available.y)
                }

                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (source != NestedScrollSource.UserInput || available.y >= 0f) return Offset.Zero
                    if (state.pull.value >= 1f) state.startPull()
                    state.pullBy(available.y / screenHeight)
                    return Offset(0f, available.y)
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (state.pull.value >= 1f) return Velocity.Zero
                    state.settlePull(available.y)
                    return available
                }
            }
        }
    return nestedScroll(pushToClose).draggable(
        orientation = Orientation.Vertical,
        state = rememberDraggableState { dy -> state.pullBy(dy / screenHeight) },
        onDragStarted = { state.startPull() },
        onDragStopped = { velocity -> state.settlePull(velocity) },
    )
}

/**
 * Gesture settings: what swiping up, swiping down and double-tapping empty space on home do, each picked from a
 * dropdown of panels (owl files to edit with the agent), actions and nothing.
 */
@Composable
fun GesturesScreen(
    runtime: Runtime,
    onDismiss: () -> Unit,
    onAgent: (title: String, command: (bin: String) -> String) -> Unit,
    onStore: () -> Unit,
    onShare: (WidgetSpec) -> Unit,
) {
    val gestures = runtime.gestures
    val panels = runtime.widgets.panels().map { it.file.name to runtime.panelName(it).let { name -> if (it.program == null) stringResource(R.string.gestures_has_errors, name) else name } }
    val actions = GestureAction.entries.map { it.id to stringResource(it.label) }
    val nothing = listOf(Gestures.NONE to stringResource(R.string.gestures_nothing))
    OverlayPanel(stringResource(R.string.gestures_title), onDismiss, contentWidth = ReadingWidth) {
        GestureRow(stringResource(R.string.gestures_swipe_up), panels + actions + nothing, gestures.swipeUp) { gestures.swipeUp = it }
        EditPanel(runtime, gestures.swipeUp, onAgent, onShare)
        Spacer(Modifier.height(8.dp))
        GestureRow(stringResource(R.string.gestures_swipe_down), actions + panels + nothing, gestures.swipeDown) { gestures.swipeDown = it }
        EditPanel(runtime, gestures.swipeDown, onAgent, onShare)
        Spacer(Modifier.height(8.dp))
        GestureRow(stringResource(R.string.gestures_double_tap), nothing + actions + panels, gestures.doubleTap) { gestures.doubleTap = it }
        if (gestures.doubleTap == Gestures.LOCK && gestures.canLock) ScreenLockRow(gestures.context)
        EditPanel(runtime, gestures.doubleTap, onAgent, onShare)
        Spacer(Modifier.height(8.dp))
        BracketAction(stringResource(R.string.gestures_store), Palette.accent, Modifier.padding(start = 6.dp), onStore)
        BasicText(
            stringResource(R.string.gestures_hint),
            Modifier.padding(top = 12.dp, start = 14.dp, end = 14.dp),
            style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small),
        )
    }
}

@Composable
private fun ScreenLockRow(context: Context) {
    val on = ScreenLock.on
    val restricted = !on && RestrictedSettings.blocksAccessibility(Build.VERSION.SDK_INT, RestrictedSettings.source(context))
    Column(Modifier.padding(start = 6.dp, top = 2.dp).fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { runCatching { context.startActivity(ScreenLock.settings()) } }
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                "[ ${stringResource(if (on) R.string.gestures_lock_settings else R.string.gestures_lock_allow)} ]",
                Modifier.padding(end = 8.dp),
                style = Mono.copy(color = if (on) Palette.muted else Palette.accent),
            )
            BasicText(
                stringResource(if (on) R.string.gestures_lock_on else R.string.gestures_lock_off),
                style = Mono.copy(color = if (on) Palette.green else Palette.muted, fontSize = TextSize.Small),
            )
        }
        if (!on) {
            val notes = listOf(R.string.gestures_lock_why) + if (restricted) listOf(R.string.gestures_lock_restricted) else emptyList()
            for (note in notes) {
                BasicText(
                    stringResource(note),
                    Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small),
                )
            }
        }
    }
}

@Composable
private fun EditPanel(
    runtime: Runtime,
    choice: String,
    onAgent: (title: String, command: (bin: String) -> String) -> Unit,
    onShare: (WidgetSpec) -> Unit,
) {
    val spec = runtime.widgets.panels().firstOrNull { it.file.name == choice } ?: return
    Row(
        Modifier.padding(start = 6.dp, top = 2.dp).fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PanelAction(stringResource(R.string.gestures_edit)) { onAgent("Edit ${spec.name}") { editWidgetCommand(it, spec) } }
        PanelAction(stringResource(R.string.gestures_share)) { onShare(spec) }
        BasicText(spec.file.name, Modifier.padding(start = 8.dp), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
    }
}

@Composable
private fun PanelAction(
    label: String,
    onClick: () -> Unit,
) {
    BasicText(
        "[ $label ]",
        Modifier.clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp),
        style = Mono.copy(color = Palette.accent),
    )
}

@Composable
private fun GestureRow(
    label: String,
    choices: List<Pair<String, String>>,
    current: String,
    onPick: (String) -> Unit,
) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    val picked = choices.firstOrNull { it.first == current } ?: (current to stringResource(R.string.gestures_missing, current))
    Row(
        Modifier.card(onClick = { open = !open }),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(label, Modifier.weight(1f), style = Mono.copy(fontSize = TextSize.Item))
        Box {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(picked.second, style = Mono.copy(color = Palette.accent, fontSize = TextSize.Item))
                Symbol(if (open) Glyph.ChevronUp else Glyph.ChevronDown, Palette.muted, Modifier.padding(start = 4.dp))
            }
            if (open) {
                ChoicePopup(
                    choices,
                    picked,
                    BelowAnchorEnd,
                    onDismiss = { open = false },
                    onPick = { (choice, _) ->
                        onPick(choice)
                        // Locking needs the accessibility service: take the user to turn it on while they're at it.
                        if (choice == GestureAction.Lock.id && !ScreenLock.on) context.startActivity(ScreenLock.settings())
                    },
                    label = { it.second },
                )
            }
        }
    }
}

