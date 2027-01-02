package com.example.navigation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import com.example.screens.FlippToolCatalog
import com.example.screens.RootTab
import com.example.ui.theme.FlippMotion
import com.example.ui.theme.InkColor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.roundToInt

/**
 * Type-safe destinations across Flipp's single-activity shell, 17 offline tools,
 * and secondary utility pages.
 */
sealed interface FlippDestination {
    val routeId: String

    data class Tab(val tab: RootTab) : FlippDestination {
        override val routeId: String get() = "tab:${tab.route}"
    }

    data class Tool(
        val screenKey: String,
        val initialUriString: String? = null,
        val initialUriStrings: List<String> = emptyList()
    ) : FlippDestination {
        val allInitialUriStrings: List<String>
            get() = when {
                initialUriStrings.isNotEmpty() -> initialUriStrings
                !initialUriString.isNullOrBlank() -> listOf(initialUriString)
                else -> emptyList()
            }

        override val routeId: String
            get() {
                val uris = allInitialUriStrings
                return if (uris.isEmpty()) "tool:$screenKey" else "tool:$screenKey:${uris.joinToString("|")}"
            }
    }

    data object OpenSourceLicenses : FlippDestination {
        override val routeId: String get() = KEY_OPEN_SOURCE_LICENSES
    }

    companion object {
        const val KEY_OPEN_SOURCE_LICENSES = "open_source_licenses"
        const val KEY_PRIVACY_TAB_SHORTCUT = "privacy"

        private val knownToolKeys: Set<String> by lazy {
            FlippToolCatalog.allTools.mapTo(HashSet(FlippToolCatalog.allTools.size)) { it.screenKey }
        }

        fun fromToolKey(
            screenKey: String,
            initialUriString: String? = null,
            initialUriStrings: List<String> = emptyList()
        ): FlippDestination? {
            val cleanedList = initialUriStrings.filter { it.isNotBlank() }
            val resolvedSingle = initialUriString?.takeIf { it.isNotBlank() } ?: cleanedList.firstOrNull()
            return when (screenKey) {
                KEY_OPEN_SOURCE_LICENSES -> OpenSourceLicenses
                in knownToolKeys -> Tool(
                    screenKey = screenKey,
                    initialUriString = resolvedSingle,
                    initialUriStrings = if (cleanedList.isNotEmpty()) cleanedList else listOfNotNull(resolvedSingle)
                )
                else -> null
            }
        }

        fun routeKeyOf(destination: FlippDestination): String? = when (destination) {
            is Tab -> null
            is Tool -> destination.screenKey
            OpenSourceLicenses -> KEY_OPEN_SOURCE_LICENSES
        }
    }
}

enum class NavigationDirection {
    FORWARD,
    BACK,
    TAB_SWITCH
}

@Stable
data class FlippNavigationUiState(
    val selectedTab: RootTab = RootTab.HOME,
    val detailStack: List<FlippDestination> = emptyList(),
    val isQuickMenuVisible: Boolean = false,
    val lastDirection: NavigationDirection = NavigationDirection.TAB_SWITCH
) {
    val currentDetail: FlippDestination? get() = detailStack.lastOrNull()
    val currentToolKey: String? get() = currentDetail?.let(FlippDestination::routeKeyOf)
    val canNavigateBack: Boolean
        get() = isQuickMenuVisible || detailStack.isNotEmpty() || selectedTab != RootTab.HOME
}

/**
 * Navigation & back-stack owner backed by [SavedStateHandle] so tabs, tool back-stack,
 * and quick menu visibility survive configuration changes and OS process death cleanly
 * without storing heavy document bitmaps or scratch files inside the Bundle.
 */
class FlippNavigationViewModel(
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    private class DestinationViewModelStoreOwner : ViewModelStoreOwner {
        private val store = ViewModelStore()
        override val viewModelStore: ViewModelStore get() = store
        fun clear() {
            store.clear()
        }
    }

    private val destinationStoresLock = Any()
    private val destinationStores = mutableMapOf<String, DestinationViewModelStoreOwner>()

    private val _uiState = MutableStateFlow(restoreInitialState())
    val uiState: StateFlow<FlippNavigationUiState> = _uiState.asStateFlow()

    fun getOrCreateDestinationStoreOwner(screenKey: String): ViewModelStoreOwner =
        synchronized(destinationStoresLock) {
            destinationStores.getOrPut(screenKey) { DestinationViewModelStoreOwner() }
        }

    fun peekDestinationViewModelStoreOwnerForTest(screenKey: String): ViewModelStoreOwner? =
        synchronized(destinationStoresLock) {
            destinationStores[screenKey]
        }

    private fun clearDestinationStore(screenKey: String) {
        val removed = synchronized(destinationStoresLock) {
            destinationStores.remove(screenKey)
        }
        removed?.clear()
    }

    private fun restoreInitialState(): FlippNavigationUiState {
        val tabName = savedStateHandle.get<String>(STATE_SELECTED_TAB)
        val restoredTab = RootTab.entries.firstOrNull { it.name == tabName } ?: RootTab.HOME
        val restoredKeys = savedStateHandle.get<ArrayList<String>>(STATE_DETAIL_STACK).orEmpty()
        val restoredUris = savedStateHandle.get<ArrayList<String>>(STATE_DETAIL_URIS).orEmpty()
        val restoredUriLists = savedStateHandle.get<ArrayList<String>>(STATE_DETAIL_URI_LISTS).orEmpty()
        val restoredStack = restoredKeys.mapIndexedNotNull { index, key ->
            val rawUri = restoredUris.getOrNull(index)?.takeIf { it.isNotBlank() }
            val rawList = decodeUriList(restoredUriLists.getOrNull(index))
            FlippDestination.fromToolKey(key, rawUri, rawList)
        }.distinctBy { FlippDestination.routeKeyOf(it) }
        val restoredMenu = savedStateHandle.get<Boolean>(STATE_QUICK_MENU) ?: false
        return FlippNavigationUiState(
            selectedTab = restoredTab,
            detailStack = restoredStack,
            isQuickMenuVisible = restoredMenu && restoredStack.isEmpty(),
            lastDirection = NavigationDirection.TAB_SWITCH
        )
    }

    private fun persistState(state: FlippNavigationUiState) {
        savedStateHandle[STATE_SELECTED_TAB] = state.selectedTab.name
        val stackKeys = ArrayList<String>(state.detailStack.size)
        val stackUris = ArrayList<String>(state.detailStack.size)
        val stackUriLists = ArrayList<String>(state.detailStack.size)
        state.detailStack.forEach { dest ->
            val key = FlippDestination.routeKeyOf(dest)
            if (key != null) {
                val toolDest = dest as? FlippDestination.Tool
                stackKeys.add(key)
                stackUris.add(toolDest?.initialUriString.orEmpty())
                stackUriLists.add(encodeUriList(toolDest?.allInitialUriStrings.orEmpty()))
            }
        }
        savedStateHandle[STATE_DETAIL_STACK] = stackKeys
        savedStateHandle[STATE_DETAIL_URIS] = stackUris
        savedStateHandle[STATE_DETAIL_URI_LISTS] = stackUriLists
        savedStateHandle[STATE_QUICK_MENU] = state.isQuickMenuVisible
    }

    private fun encodeUriList(uris: List<String>): String {
        if (uris.isEmpty()) return ""
        val arr = org.json.JSONArray()
        uris.forEach { arr.put(it) }
        return arr.toString()
    }

    private fun decodeUriList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = org.json.JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val value = arr.optString(i)
                    if (value.isNotBlank()) add(value)
                }
            }
        }.getOrDefault(emptyList())
    }

    fun selectTab(tab: RootTab, onClearClosedTools: (List<String>) -> Unit = {}) {
        val clearedKeys = mutableListOf<String>()
        _uiState.update { current ->
            if (current.detailStack.isNotEmpty()) {
                current.detailStack.mapNotNullTo(clearedKeys, FlippDestination::routeKeyOf)
            }
            if (current.selectedTab == tab && current.detailStack.isEmpty() && !current.isQuickMenuVisible) {
                return@update current
            }
            current.copy(
                selectedTab = tab,
                detailStack = emptyList(),
                isQuickMenuVisible = false,
                lastDirection = NavigationDirection.TAB_SWITCH
            ).also(::persistState)
        }
        if (clearedKeys.isNotEmpty()) {
            clearedKeys.forEach(::clearDestinationStore)
            onClearClosedTools(clearedKeys)
        }
    }

    fun openTool(
        screenKey: String,
        initialUriString: String? = null,
        onClearClosedTools: (List<String>) -> Unit = {}
    ) {
        openToolWithUris(
            screenKey = screenKey,
            initialUriStrings = listOfNotNull(initialUriString?.takeIf { it.isNotBlank() }),
            onClearClosedTools = onClearClosedTools
        )
    }

    fun openToolWithUris(
        screenKey: String,
        initialUriStrings: List<String>,
        onClearClosedTools: (List<String>) -> Unit = {}
    ) {
        if (screenKey == FlippDestination.KEY_PRIVACY_TAB_SHORTCUT) {
            selectTab(RootTab.SETTINGS, onClearClosedTools)
            return
        }
        val cleaned = initialUriStrings.filter { it.isNotBlank() }
        val target = FlippDestination.fromToolKey(
            screenKey = screenKey,
            initialUriString = cleaned.firstOrNull(),
            initialUriStrings = cleaned
        ) ?: return
        var replacingSameToolWithDifferentUri = false
        _uiState.update { current ->
            if (current.currentDetail == target && !current.isQuickMenuVisible) {
                return@update current
            }
            if (current.detailStack.any { FlippDestination.routeKeyOf(it) == screenKey && it != target }) {
                replacingSameToolWithDifferentUri = true
            }
            // Deduplicate if already present in stack so rapid double taps never create duplicate entries
            val nextStack = current.detailStack.filterNot { FlippDestination.routeKeyOf(it) == screenKey } + target
            current.copy(
                detailStack = nextStack,
                isQuickMenuVisible = false,
                lastDirection = NavigationDirection.FORWARD
            ).also(::persistState)
        }
        if (replacingSameToolWithDifferentUri) {
            clearDestinationStore(screenKey)
            onClearClosedTools(listOf(screenKey))
        }
    }

    fun openQuickMenu() {
        _uiState.update { current ->
            if (current.isQuickMenuVisible || current.detailStack.isNotEmpty()) {
                current
            } else {
                current.copy(isQuickMenuVisible = true).also(::persistState)
            }
        }
    }

    fun dismissQuickMenu() {
        _uiState.update { current ->
            if (!current.isQuickMenuVisible) {
                current
            } else {
                current.copy(isQuickMenuVisible = false).also(::persistState)
            }
        }
    }

    /**
     * Pops the active overlay/tool or returns from a non-Home tab back to [RootTab.HOME].
     * Invokes [onToolClosed] with the closed tool key when popping a [FlippDestination].
     */
    fun navigateBack(onToolClosed: (String) -> Unit = {}): Boolean {
        var closedKey: String? = null
        var handled = false
        _uiState.update { current ->
            when {
                current.isQuickMenuVisible -> {
                    handled = true
                    current.copy(isQuickMenuVisible = false).also(::persistState)
                }
                current.detailStack.isNotEmpty() -> {
                    handled = true
                    val popped = current.detailStack.last()
                    closedKey = FlippDestination.routeKeyOf(popped)
                    current.copy(
                        detailStack = current.detailStack.dropLast(1),
                        lastDirection = NavigationDirection.BACK
                    ).also(::persistState)
                }
                current.selectedTab != RootTab.HOME -> {
                    handled = true
                    current.copy(
                        selectedTab = RootTab.HOME,
                        lastDirection = NavigationDirection.TAB_SWITCH
                    ).also(::persistState)
                }
                else -> current
            }
        }
        closedKey?.let { key ->
            clearDestinationStore(key)
            onToolClosed(key)
        }
        return handled
    }

    override fun onCleared() {
        val owners = synchronized(destinationStoresLock) {
            destinationStores.values.toList().also { destinationStores.clear() }
        }
        owners.forEach { it.clear() }
        super.onCleared()
    }

    private companion object {
        const val STATE_SELECTED_TAB = "flipp_nav_selected_tab"
        const val STATE_DETAIL_STACK = "flipp_nav_detail_stack"
        const val STATE_DETAIL_URIS = "flipp_nav_detail_uris"
        const val STATE_DETAIL_URI_LISTS = "flipp_nav_detail_uri_lists"
        const val STATE_QUICK_MENU = "flipp_nav_quick_menu"
    }
}

/**
 * Provides whether the current screen is hosted inside MainApp's centralized navigator
 * so [com.example.ui.components.StitchToolScaffold] does not fight with MainApp's
 * Predictive Back handler while still supporting standalone screen launches in tests.
 */
val LocalHostedInFlippNav = staticCompositionLocalOf { false }

/**
 * Builds Candy Brutalism directional transitions that automatically collapse to
 * instantaneous swaps when Android's reduced-motion setting is active.
 */
fun flippDestinationTransform(
    direction: NavigationDirection,
    reducedMotion: Boolean,
    instantSnap: Boolean = false
): ContentTransform {
    if (instantSnap) {
        return EnterTransition.None togetherWith ExitTransition.None
    }
    if (reducedMotion) {
        return fadeIn(animationSpec = tween(durationMillis = 0)) togetherWith
            fadeOut(animationSpec = tween(durationMillis = 0))
    }
    return when (direction) {
        NavigationDirection.FORWARD -> {
            val enterSpec = tween<androidx.compose.ui.unit.IntOffset>(
                durationMillis = 220,
                easing = FlippMotion.PressSnapEasing
            )
            val exitSpec = tween<androidx.compose.ui.unit.IntOffset>(
                durationMillis = 180,
                easing = FlippMotion.SheetExitEasing
            )
            (slideInHorizontally(animationSpec = enterSpec) { fullWidth -> (fullWidth * 0.22f).roundToInt() } +
                fadeIn(animationSpec = tween(durationMillis = 180))) togetherWith
                (slideOutHorizontally(animationSpec = exitSpec) { fullWidth -> -(fullWidth * 0.08f).roundToInt() } +
                    fadeOut(animationSpec = tween(durationMillis = 140)))
        }
        NavigationDirection.BACK -> {
            val enterSpec = tween<androidx.compose.ui.unit.IntOffset>(
                durationMillis = 200,
                easing = FlippMotion.PressSnapEasing
            )
            val exitSpec = tween<androidx.compose.ui.unit.IntOffset>(
                durationMillis = 180,
                easing = FlippMotion.SheetExitEasing
            )
            (slideInHorizontally(animationSpec = enterSpec) { fullWidth -> -(fullWidth * 0.10f).roundToInt() } +
                fadeIn(animationSpec = tween(durationMillis = 160))) togetherWith
                (slideOutHorizontally(animationSpec = exitSpec) { fullWidth -> (fullWidth * 0.25f).roundToInt() } +
                    fadeOut(animationSpec = tween(durationMillis = 150)))
        }
        NavigationDirection.TAB_SWITCH -> {
            fadeIn(animationSpec = tween(durationMillis = 140)) togetherWith
                fadeOut(animationSpec = tween(durationMillis = 100))
        }
    }
}

/**
 * Applies a live Android Predictive Back preview transform (smooth scale-down,
 * edge-aware horizontal peek shift, and corner rounding) on top of the active screen surface.
 */
fun Modifier.predictiveBackPreviewTransform(
    progress: Float,
    swipeEdgeLeft: Boolean,
    reducedMotion: Boolean
): Modifier {
    val clamped = progress.coerceIn(0f, 1f)
    if (clamped <= 0.001f) return this
    if (reducedMotion) {
        return this.graphicsLayer {
            alpha = 1f - 0.15f * clamped
        }
    }
    val directionSign = if (swipeEdgeLeft) 1f else -1f
    val cornerDp = (24f * clamped).dp
    return this
        .graphicsLayer {
            val scale = 1f - 0.085f * clamped
            scaleX = scale
            scaleY = scale
            translationX = directionSign * size.width * 0.06f * clamped
            translationY = size.height * 0.015f * clamped
            alpha = 1f - 0.08f * clamped
        }
        .clip(RoundedCornerShape(cornerDp))
}

/**
 * Scrim layer shown directly behind a predictive-back preview surface so the revealing
 * underlying shell remains visually crisp and tactile.
 */
@Composable
fun PredictiveBackBackdropScrim(
    progress: Float,
    modifier: Modifier = Modifier
) {
    val clamped = progress.coerceIn(0f, 1f)
    if (clamped <= 0.001f) return
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(InkColor.copy(alpha = 0.22f * (1f - clamped)))
    )
}
