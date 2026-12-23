package com.windroid.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.preference.PreferenceManager
import com.windroid.core.DeviceInfo
import com.windroid.engine.EngineSession
import com.windroid.engine.RuntimeInstaller
import com.windroid.launcher.AppShortcutInstaller
import com.windroid.launcher.LibraryShortcuts
import com.windroid.programs.Library
import com.windroid.programs.LibraryPrefs
import com.windroid.programs.Program
import com.windroid.programs.ProgramManager
import com.windroid.programs.StorageCleaner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** UI state shared by all screens. All disk work runs on Dispatchers.IO. */
class AppState(app: Application) : AndroidViewModel(app) {
    val programs = ProgramManager(app)

    private val _list = MutableStateFlow<List<Program>>(emptyList())
    val list: StateFlow<List<Program>> = _list

    private val _runtime = MutableStateFlow(RuntimeInstaller.State.READY)
    val runtime: StateFlow<RuntimeInstaller.State> = _runtime

    private val _running = MutableStateFlow<EngineSession.Running?>(null)
    val running: StateFlow<EngineSession.Running?> = _running

    private val _appEntries = MutableStateFlow<Set<String>>(emptySet())
    /** Program ids that currently have a launcher APK installed. */
    val appEntries: StateFlow<Set<String>> = _appEntries

    private val _library = MutableStateFlow(LibraryPrefs.Snapshot())
    /** Favorites, notes, categories and how the home screen is shown. */
    val library: StateFlow<LibraryPrefs.Snapshot> = _library

    private val _missing = MutableStateFlow<Set<String>>(emptySet())
    /** Programs whose executable is no longer in their environment. */
    val missing: StateFlow<Set<String>> = _missing

    private val _storage = MutableStateFlow<Map<String, StorageCleaner.Usage>>(emptyMap())
    /** Disk usage per program id (computed in the background; shared environments counted once). */
    val storage: StateFlow<Map<String, StorageCleaner.Usage>> = _storage

    private val _deleting = MutableStateFlow<Program?>(null)
    /** A program the user deleted; it is removed for real when the "undo" time is over. */
    val deleting: StateFlow<Program?> = _deleting
    private var deleteJob: Job? = null

    val device: DeviceInfo = DeviceInfo.detect(app)

    private val _theme = MutableStateFlow(loadTheme(app))
    val theme: StateFlow<ThemeChoice> = _theme

    private var sizesComputed = false

    init { refresh() }

    fun refresh() {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val loaded = withContext(Dispatchers.IO) {
                val all = programs.repository.all()
                Loaded(
                    all, RuntimeInstaller.state(ctx), EngineSession.running(ctx), programs.library.load(),
                    all.filter { !File(it.unixPath).isFile }.map { it.id }.toSet(),
                    all.filter { AppShortcutInstaller.isInstalled(ctx, it.id) }.map { it.id }.toSet(),
                )
            }
            val hidden = _deleting.value?.id
            _list.value = loaded.programs.filter { it.id != hidden }
            _runtime.value = loaded.runtime
            _running.value = loaded.running
            _library.value = loaded.library
            _missing.value = loaded.missing
            _appEntries.value = loaded.appEntries
            launch(Dispatchers.IO) { runCatching { LibraryShortcuts.update(ctx, _list.value) } }
            if (!sizesComputed) { sizesComputed = true; computeStorage() }
        }
    }

    private data class Loaded(
        val programs: List<Program>, val runtime: RuntimeInstaller.State, val running: EngineSession.Running?,
        val library: LibraryPrefs.Snapshot, val missing: Set<String>, val appEntries: Set<String>,
    )

    // ------------------------------------------------------------------ library extras

    private fun changeLibrary(change: (LibraryPrefs) -> LibraryPrefs.Snapshot) {
        viewModelScope.launch { _library.value = withContext(Dispatchers.IO) { change(programs.library) } }
    }

    fun setSort(order: Library.SortOrder) = changeLibrary { l -> l.update { it.copy(sort = order) } }
    fun setView(mode: Library.ViewMode) = changeLibrary { l -> l.update { it.copy(view = mode) } }
    fun dismissHint(key: String) = changeLibrary { l -> l.update { it.copy(dismissedHints = it.dismissedHints + key) } }
    fun toggleFavorite(p: Program) = changeLibrary { l -> l.updateEntry(p.id) { it.copy(favorite = !it.favorite) } }
    fun setNote(p: Program, note: String) = changeLibrary { l -> l.updateEntry(p.id) { it.copy(note = note.trim().take(MAX_NOTE)) } }
    fun setCategory(p: Program, category: Library.Category?) = changeLibrary { l -> l.updateEntry(p.id) { it.copy(category = category) } }

    fun rename(p: Program, name: String) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) { programs.rename(p, name) }
            if (updated != null) withContext(Dispatchers.IO) { runCatching { LibraryShortcuts.onChanged(getApplication(), updated) } }
            refresh()
        }
    }

    fun duplicate(p: Program, done: (Program?) -> Unit = {}) {
        viewModelScope.launch {
            val copy = withContext(Dispatchers.IO) { runCatching { programs.duplicate(p) }.getOrNull() }
            refresh()
            done(copy)
        }
    }

    /** Replaces a program's settings (restore from backup). */
    fun applyLibrary(restored: List<Program>, snapshot: LibraryPrefs.Snapshot) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                restored.forEach { programs.repository.put(it) }
                programs.library.update { snapshot }
            }
            refresh()
        }
    }

    // ------------------------------------------------------------------ delete with undo

    /** Hides [p] now and deletes it after [UNDO_MS] unless [undoDelete] is called. */
    fun requestDelete(p: Program) {
        _deleting.value?.let { if (it.id != p.id) commitDelete(it) }
        _deleting.value = p
        _list.value = _list.value.filter { it.id != p.id }
        deleteJob?.cancel()
        deleteJob = background.launch {
            delay(UNDO_MS)
            commitDelete(p)
        }
    }

    fun undoDelete() {
        deleteJob?.cancel()
        deleteJob = null
        _deleting.value = null
        refresh()
    }

    /** Deletes the pending program now (the snackbar closed). */
    fun commitDelete() { _deleting.value?.let { commitDelete(it) } }

    private fun commitDelete(p: Program) {
        if (_deleting.value?.id == p.id) { _deleting.value = null; deleteJob?.cancel(); deleteJob = null }
        val ctx = getApplication<Application>()
        val hadEntry = p.id in _appEntries.value
        background.launch {
            runCatching { programs.remove(p) }
            runCatching { LibraryShortcuts.onRemoved(ctx, p) }
            runCatching { LibraryShortcuts.update(ctx) }
            if (hadEntry) withContext(Dispatchers.Main) { runCatching { AppShortcutInstaller.uninstall(ctx, p.id) } }
            withContext(Dispatchers.Main) { _storage.value = _storage.value - p.id; refresh() }
        }
    }

    // ------------------------------------------------------------------ storage

    /** Recomputes disk usage of every environment (background). */
    fun computeStorage(done: () -> Unit = {}) {
        viewModelScope.launch {
            _storage.value = withContext(Dispatchers.IO) { measure() }
            done()
        }
    }

    private fun measure(): Map<String, StorageCleaner.Usage> {
        val all = programs.repository.all()
        val result = HashMap<String, StorageCleaner.Usage>()
        all.groupBy { it.containerId }.forEach { (_, group) ->
            val root = runCatching { programs.container(group.first())?.rootDir }.getOrNull() ?: return@forEach
            val usage = runCatching { StorageCleaner.usage(root, group) }.getOrNull() ?: return@forEach
            group.forEach { result[it.id] = usage }
        }
        return result
    }

    /** Cache folders Windroid itself leaves behind (extracted archives, launcher APKs, analysis copies). */
    fun appCacheItems(): List<File> {
        val cache = getApplication<Application>().cacheDir
        return listOf("zip-import", "archive-scratch", "stub-apks").map { File(cache, it) }.filter { it.exists() } +
            (cache.listFiles()?.filter { it.isFile && it.name.startsWith("analyze") } ?: emptyList())
    }

    /**
     * Deletes temp files of the given programs' environments (all if null) and Windroid's own
     * cache; the running program's environment is skipped. Returns the bytes freed.
     */
    suspend fun clean(ids: Set<String>?, includeAppCache: Boolean): Long {
        val running = _running.value?.programId
        val runningContainer = _list.value.firstOrNull { it.id == running }?.containerId
        val freed = withContext(Dispatchers.IO) {
            val usage = measure()
            val items = usage.filterKeys { (ids == null || it in ids) }
                .filterKeys { id -> _list.value.firstOrNull { it.id == id }?.containerId != runningContainer || runningContainer == null }
                .values.distinct().flatMap { it.items }
            StorageCleaner.clean(items) + if (includeAppCache) StorageCleaner.clean(appCacheItems()) else 0
        }
        computeStorage()
        return freed
    }

    fun setTheme(choice: ThemeChoice) {
        PreferenceManager.getDefaultSharedPreferences(getApplication()).edit().putString(PREF_THEME, choice.name).apply()
        _theme.value = choice
    }

    companion object {
        const val PREF_THEME = "windroid_theme"
        const val UNDO_MS = 8_000L
        const val MAX_NOTE = 500
        /** Deletions finish even if the screen closes meanwhile. */
        private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun loadTheme(context: Context): ThemeChoice =
            runCatching { ThemeChoice.valueOf(PreferenceManager.getDefaultSharedPreferences(context).getString(PREF_THEME, null) ?: "LIGHT") }
                .getOrDefault(ThemeChoice.LIGHT)
    }
}
