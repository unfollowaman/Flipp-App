package com.example

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.screens.SessionInspectedFile
import com.example.ui.components.ToolProgressController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext

/**
 * Activity-scoped volatile + SavedStateHandle session owner for Flipp tool screens and session files.
 *
 * Architectural boundaries:
 * - Volatile heavy/large objects (Bitmaps, stroke geometry, extracted document buffers, ScratchArtifacts,
 *   and active [viewModelScope] [Job]s) live strictly in [ViewModel] memory so configuration changes
 *   never cancel an in-flight PDF operation and never exceed Binder transaction limits.
 * - Lightweight identifiers (recent session SAF file URIs/metadata and active tool stage metadata) are
 *   mirrored into [SavedStateHandle] so OS process death restores gracefully without fake infinite spinners.
 */
val LocalRecordSessionFile = staticCompositionLocalOf<(Uri, Int?) -> Unit> { { _, _ -> } }
class ToolSessionViewModel @JvmOverloads constructor(
    private val savedStateHandle: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val lock = Any()
    private val artifactStates = mutableMapOf<String, ScratchArtifactState>()
    private val textStates = mutableMapOf<String, MutableState<String>>()
    private val bitmapStates = mutableMapOf<String, MutableState<Bitmap?>>()
    private val strokeStates = mutableMapOf<String, MutableState<List<List<Offset>>>>()
    private val genericStates = mutableMapOf<String, MutableState<Any?>>()
    private val workflowHosts = mutableMapOf<String, ToolWorkflowHost>()
    private val cleanupHandlers = mutableMapOf<String, () -> Unit>()

    private val _sessionFiles = MutableStateFlow(restoreSessionFiles())
    val sessionFiles: StateFlow<List<SessionInspectedFile>> = _sessionFiles.asStateFlow()

    private fun restoreSessionFiles(): List<SessionInspectedFile> {
        val uris = savedStateHandle.get<ArrayList<String>>(KEY_FILES_URIS).orEmpty()
        val names = savedStateHandle.get<ArrayList<String>>(KEY_FILES_NAMES).orEmpty()
        val sizes = savedStateHandle.get<LongArray>(KEY_FILES_SIZES) ?: LongArray(0)
        val mimes = savedStateHandle.get<ArrayList<String>>(KEY_FILES_MIMES).orEmpty()
        val pages = savedStateHandle.get<IntArray>(KEY_FILES_PAGES) ?: IntArray(0)
        val added = savedStateHandle.get<LongArray>(KEY_FILES_ADDED) ?: LongArray(0)

        return uris.mapIndexedNotNull { index, rawUri ->
            val parsedUri = runCatching { rawUri.toUri() }.getOrNull() ?: return@mapIndexedNotNull null
            SessionInspectedFile(
                uri = parsedUri,
                name = names.getOrElse(index) { "document" },
                sizeBytes = sizes.getOrElse(index) { 0L },
                mimeType = mimes.getOrElse(index) { "application/octet-stream" },
                pageCount = pages.getOrElse(index) { -1 }.takeIf { it >= 0 },
                thumbnail = null,
                addedAtMillis = added.getOrElse(index) { System.currentTimeMillis() }
            )
        }
    }

    private fun persistSessionFiles(list: List<SessionInspectedFile>) {
        val capped = list.take(MAX_PERSISTED_SESSION_FILES)
        savedStateHandle[KEY_FILES_URIS] = ArrayList(capped.map { it.uri.toString() })
        savedStateHandle[KEY_FILES_NAMES] = ArrayList(capped.map { it.name })
        savedStateHandle[KEY_FILES_SIZES] = LongArray(capped.size) { capped[it].sizeBytes }
        savedStateHandle[KEY_FILES_MIMES] = ArrayList(capped.map { it.mimeType })
        savedStateHandle[KEY_FILES_PAGES] = IntArray(capped.size) { capped[it].pageCount ?: -1 }
        savedStateHandle[KEY_FILES_ADDED] = LongArray(capped.size) { capped[it].addedAtMillis }
    }

    fun addSessionFile(inspected: SessionInspectedFile) {
        val normalized = inspected.copy(thumbnail = null)
        synchronized(lock) {
            val next = buildList {
                add(normalized)
                _sessionFiles.value.forEach { existing ->
                    if (existing.uri != normalized.uri) add(existing)
                }
            }
            _sessionFiles.value = next
            persistSessionFiles(next)
        }
    }

    fun removeSessionFile(uri: Uri) {
        synchronized(lock) {
            val next = _sessionFiles.value.filterNot { it.uri == uri }
            _sessionFiles.value = next
            persistSessionFiles(next)
        }
    }

    fun clearSessionFiles() {
        synchronized(lock) {
            _sessionFiles.value = emptyList()
            persistSessionFiles(emptyList())
        }
    }

    fun recordSessionUri(
        context: Context,
        uri: Uri,
        precomputedPageCount: Int? = null
    ) {
        val appContext = context.applicationContext
        viewModelScope.launch(Dispatchers.IO) {
            FileUtils.tryTakePersistableReadPermission(appContext, uri)
            val entry = FileUtils.inspectSessionFile(
                context = appContext,
                uri = uri,
                precomputedPageCount = precomputedPageCount
            )
            addSessionFile(entry)
        }
    }

    fun pruneInaccessibleSessionFiles(context: Context) {
        val appContext = context.applicationContext
        val snapshot = synchronized(lock) { _sessionFiles.value }
        if (snapshot.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val accessible = snapshot.filter { entry ->
                FileUtils.isUriStillAccessible(appContext, entry.uri)
            }
            if (accessible.size != snapshot.size) {
                val accessibleUris = accessible.mapTo(HashSet()) { it.uri }
                synchronized(lock) {
                    val filtered = _sessionFiles.value.filter { it.uri in accessibleUris }
                    _sessionFiles.value = filtered
                    persistSessionFiles(filtered)
                }
            }
        }
    }

    fun updateSessionFileThumbnail(uri: Uri, thumbnail: Bitmap) {
        if (!thumbnail.isRecycled) {
            PdfBitmapCache.putThumbnailBitmap(
                uri = uri,
                pageIndex = 0,
                maxThumbEdge = PdfBitmapCache.COMPACT_HUB_THUMB_EDGE,
                bitmap = thumbnail
            )
        }
    }

    fun registerToolCleanup(toolKey: String, cleanup: () -> Unit) {
        synchronized(lock) {
            cleanupHandlers[toolKey] = cleanup
        }
    }

    fun workflowHost(toolKey: String, initialStage: Int = 1): ToolWorkflowHost = synchronized(lock) {
        workflowHosts.getOrPut(toolKey) {
            ToolWorkflowHost(
                toolKey = toolKey,
                scope = viewModelScope,
                savedStateHandle = savedStateHandle,
                initialStage = initialStage
            )
        }
    }

    fun artifactState(toolKey: String): ScratchArtifactState = synchronized(lock) {
        artifactStates.getOrPut(toolKey) { ScratchArtifactState(null) }
    }

    fun textState(key: String, initialValue: String = ""): MutableState<String> = synchronized(lock) {
        textStates.getOrPut(key) { mutableStateOf(initialValue) }
    }

    fun bitmapState(key: String): MutableState<Bitmap?> = synchronized(lock) {
        bitmapStates.getOrPut(key) { mutableStateOf(null) }
    }

    fun strokesState(key: String): MutableState<List<List<Offset>>> = synchronized(lock) {
        strokeStates.getOrPut(key) { mutableStateOf(emptyList()) }
    }

    @Suppress("UNCHECKED_CAST")
    fun <T> sessionValueState(key: String, initialValue: T): MutableState<T> = synchronized(lock) {
        genericStates.getOrPut(key) { mutableStateOf(initialValue) } as MutableState<T>
    }

    fun clearTool(toolKey: String) {
        val cleanup: (() -> Unit)?
        synchronized(lock) {
            cleanup = cleanupHandlers.remove(toolKey)
            workflowHosts.remove(toolKey)?.reset(clearSavedState = true)
            artifactStates.remove(toolKey)?.dispose()

            val prefix = "$toolKey:"
            val matchingTextKeys = textStates.keys.filter { it.startsWith(prefix) }
            matchingTextKeys.forEach { key ->
                textStates.remove(key)?.value = ""
            }

            val matchingBitmapKeys = bitmapStates.keys.filter { it.startsWith(prefix) }
            matchingBitmapKeys.forEach { key ->
                bitmapStates.remove(key)?.let { holder ->
                    holder.value = null
                }
            }

            val matchingStrokeKeys = strokeStates.keys.filter { it.startsWith(prefix) }
            matchingStrokeKeys.forEach { key ->
                strokeStates.remove(key)?.value = emptyList()
            }

            val matchingGenericKeys = genericStates.keys.filter { it.startsWith(prefix) }
            matchingGenericKeys.forEach { key ->
                genericStates.remove(key)
            }
        }
        cleanup?.invoke()
    }

    fun hasActiveProcessingWork(): Boolean = synchronized(lock) {
        workflowHosts.values.any { host ->
            host.stage == 3 && host.hasActiveJob
        }
    }

    override fun onCleared() {
        val cleanups: List<() -> Unit>
        synchronized(lock) {
            cleanups = cleanupHandlers.values.toList()
            cleanupHandlers.clear()

            workflowHosts.values.forEach { it.cancelWorkOnly() }
            workflowHosts.clear()

            artifactStates.values.forEach { it.dispose() }
            artifactStates.clear()

            textStates.values.forEach { it.value = "" }
            textStates.clear()

            bitmapStates.values.forEach { holder ->
                holder.value = null
            }
            bitmapStates.clear()

            strokeStates.values.forEach { it.value = emptyList() }
            strokeStates.clear()
            genericStates.clear()
        }
        cleanups.forEach { it.invoke() }
        super.onCleared()
    }

    private companion object {
        const val MAX_PERSISTED_SESSION_FILES = 30
        const val KEY_FILES_URIS = "flipp_session_files_uris"
        const val KEY_FILES_NAMES = "flipp_session_files_names"
        const val KEY_FILES_SIZES = "flipp_session_files_sizes"
        const val KEY_FILES_MIMES = "flipp_session_files_mimes"
        const val KEY_FILES_PAGES = "flipp_session_files_pages"
        const val KEY_FILES_ADDED = "flipp_session_files_added"
    }
}

/**
 * Per-tool execution and workflow coordinator hosted on [ToolSessionViewModel.viewModelScope].
 * Background document work launched through [launchWork] survives Activity rotation and config changes.
 * If OS process death kills the VM mid-processing (`stage == 3` restored with no live [Job]),
 * [reconcileAfterRestore] resets honestly to Idle/Ready instead of stranding the user on a dead spinner.
 */
@Stable
class ToolWorkflowHost(
    val toolKey: String,
    val scope: CoroutineScope,
    private val savedStateHandle: SavedStateHandle,
    initialStage: Int = 1
) {
    private val stageKey = "flipp_tool_${toolKey}_stage"
    private val errorKey = "flipp_tool_${toolKey}_error"
    private val noticeKey = "flipp_tool_${toolKey}_notice"

    private val restoredRawStage = savedStateHandle.get<Int>(stageKey) ?: initialStage
    val restoredInterruptedProcessing: Boolean = restoredRawStage == 3
    private var hasReconciledRestore: Boolean = false

    private val rawStageState = mutableIntStateOf(
        if (restoredInterruptedProcessing) 1 else restoredRawStage
    )
    val stageState: MutableIntState = object : MutableIntState {
        override var intValue: Int
            get() = rawStageState.intValue
            set(value) {
                rawStageState.intValue = value
                savedStateHandle[stageKey] = value
            }

        override fun component1(): Int = intValue
        override fun component2(): (Int) -> Unit = { intValue = it }
    }
    var stage: Int
        get() = stageState.intValue
        set(value) {
            stageState.intValue = value
        }

    private val rawErrorState = mutableStateOf(
        savedStateHandle.get<String>(errorKey).orEmpty()
    )
    val errorMessageState: MutableState<String> = object : MutableState<String> {
        override var value: String
            get() = rawErrorState.value
            set(v) {
                rawErrorState.value = v
                savedStateHandle[errorKey] = v
            }

        override fun component1(): String = value
        override fun component2(): (String) -> Unit = { value = it }
    }
    var errorMessage: String
        get() = errorMessageState.value
        set(value) {
            errorMessageState.value = value
        }

    private val rawNoticeState = mutableStateOf(
        savedStateHandle.get<String?>(noticeKey)
    )
    val savedNoticeState: MutableState<String?> = object : MutableState<String?> {
        override var value: String?
            get() = rawNoticeState.value
            set(v) {
                rawNoticeState.value = v
                savedStateHandle[noticeKey] = v
            }

        override fun component1(): String? = value
        override fun component2(): (String?) -> Unit = { value = it }
    }
    var savedNotice: String?
        get() = savedNoticeState.value
        set(value) {
            savedNoticeState.value = value
        }

    val progressController: ToolProgressController = ToolProgressController()

    private val lock = Any()
    private var runToken: Int = 0
    private var activeJob: Job? = null
    private var activeCancelHook: (() -> Unit)? = null

    val currentRunToken: Int
        get() = synchronized(lock) { runToken }

    val hasActiveJob: Boolean
        get() = synchronized(lock) { activeJob?.isActive == true }

    fun reconcileAfterRestore(hasSelectedInput: Boolean, onInterruptedMessage: String? = null) {
        val shouldReconcile = (stage == 3 || (restoredInterruptedProcessing && !hasReconciledRestore)) && !hasActiveJob
        if (shouldReconcile) {
            hasReconciledRestore = true
            progressController.reset()
            stage = if (hasSelectedInput) 2 else 1
            if (!onInterruptedMessage.isNullOrBlank()) {
                savedNotice = onInterruptedMessage
            }
        } else if (!hasReconciledRestore) {
            hasReconciledRestore = true
        }
    }

    fun isCurrentRun(token: Int): Boolean = synchronized(lock) { token == runToken }

    fun cancelWorkOnly(): Int {
        val cancelHook: (() -> Unit)?
        val nextToken: Int
        synchronized(lock) {
            runToken += 1
            nextToken = runToken
            cancelHook = activeCancelHook
            activeCancelHook = null
            activeJob?.cancel()
            activeJob = null
        }
        runCatching { cancelHook?.invoke() }
        return nextToken
    }

    fun cancelProcessing(hasSelectedInput: Boolean) {
        cancelWorkOnly()
        progressController.reset()
        errorMessage = ""
        stage = if (hasSelectedInput) 2 else 1
    }

    suspend fun <T> runInterruptibleIo(block: () -> T): T = runInterruptible(Dispatchers.IO, block)

    fun launchWork(
        context: CoroutineContext = Dispatchers.IO,
        onCancel: (() -> Unit)? = null,
        block: suspend CoroutineScope.(runToken: Int) -> Unit
    ): Int {
        val previousHook: (() -> Unit)?
        val token: Int
        synchronized(lock) {
            token = ++runToken
            previousHook = activeCancelHook
            activeCancelHook = onCancel
            activeJob?.cancel()
            activeJob = scope.launch(context) {
                block(token)
            }
        }
        runCatching { previousHook?.invoke() }
        return token
    }

    fun reset(targetStage: Int = 1, clearSavedState: Boolean = false) {
        cancelWorkOnly()
        progressController.reset()
        errorMessage = ""
        savedNotice = null
        stage = targetStage
        if (clearSavedState) {
            savedStateHandle.remove<Int>(stageKey)
            savedStateHandle.remove<String>(errorKey)
            savedStateHandle.remove<String?>(noticeKey)
        }
    }
}

@Composable
fun rememberToolWorkflowHost(
    toolKey: String,
    initialStage: Int = 1
): ToolWorkflowHost {
    val owner = LocalViewModelStoreOwner.current
    if (owner != null) {
        val vm: ToolSessionViewModel = viewModel(viewModelStoreOwner = owner)
        return remember(vm, toolKey) { vm.workflowHost(toolKey, initialStage) }
    }
    val fallbackScope = androidx.compose.runtime.rememberCoroutineScope()
    return remember(toolKey) {
        ToolWorkflowHost(
            toolKey = toolKey,
            scope = fallbackScope,
            savedStateHandle = SavedStateHandle(),
            initialStage = initialStage
        )
    }
}

@Composable
fun rememberToolScratchArtifactState(toolKey: String): ScratchArtifactState {
    val owner = LocalViewModelStoreOwner.current
    if (owner != null) {
        val vm: ToolSessionViewModel = viewModel(viewModelStoreOwner = owner)
        return vm.artifactState(toolKey)
    }
    return rememberScratchArtifactState()
}

@Composable
fun rememberToolTextState(toolKey: String, fieldKey: String, initialValue: String = ""): MutableState<String> {
    val owner = LocalViewModelStoreOwner.current
    if (owner != null) {
        val vm: ToolSessionViewModel = viewModel(viewModelStoreOwner = owner)
        return vm.textState("$toolKey:$fieldKey", initialValue)
    }
    return remember { mutableStateOf(initialValue) }
}

@Composable
fun rememberToolBitmapState(toolKey: String, fieldKey: String): MutableState<Bitmap?> {
    val owner = LocalViewModelStoreOwner.current
    if (owner != null) {
        val vm: ToolSessionViewModel = viewModel(viewModelStoreOwner = owner)
        return vm.bitmapState("$toolKey:$fieldKey")
    }
    return remember { mutableStateOf(null) }
}

@Composable
fun rememberToolStrokesState(toolKey: String, fieldKey: String): MutableState<List<List<Offset>>> {
    val owner = LocalViewModelStoreOwner.current
    if (owner != null) {
        val vm: ToolSessionViewModel = viewModel(viewModelStoreOwner = owner)
        return vm.strokesState("$toolKey:$fieldKey")
    }
    return remember { mutableStateOf(emptyList()) }
}

@Composable
fun <T> rememberToolSessionValueState(
    toolKey: String,
    fieldKey: String,
    initialValue: T
): MutableState<T> {
    val owner = LocalViewModelStoreOwner.current
    if (owner != null) {
        val vm: ToolSessionViewModel = viewModel(viewModelStoreOwner = owner)
        return vm.sessionValueState("$toolKey:$fieldKey", initialValue)
    }
    return remember { mutableStateOf(initialValue) }
}

@Composable
fun RegisterToolCleanup(toolKey: String, cleanup: () -> Unit) {
    val owner = LocalViewModelStoreOwner.current ?: return
    val vm: ToolSessionViewModel = viewModel(viewModelStoreOwner = owner)
    val currentCleanup by rememberUpdatedState(cleanup)
    LaunchedEffect(vm, toolKey) {
        vm.registerToolCleanup(toolKey) { currentCleanup() }
    }
}
