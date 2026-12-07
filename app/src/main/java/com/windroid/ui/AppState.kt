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
import com.windroid.programs.Program
import com.windroid.programs.ProgramManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

    val device: DeviceInfo = DeviceInfo.detect(app)

    private val _theme = MutableStateFlow(loadTheme(app))
    val theme: StateFlow<ThemeChoice> = _theme

    init { refresh() }

    fun refresh() {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val (programs, state, running) = withContext(Dispatchers.IO) {
                Triple(programs.repository.all(), RuntimeInstaller.state(ctx), EngineSession.running(ctx))
            }
            _list.value = programs
            _runtime.value = state
            _running.value = running
            _appEntries.value = programs.filter { AppShortcutInstaller.isInstalled(ctx, it.id) }.map { it.id }.toSet()
        }
    }

    fun setTheme(choice: ThemeChoice) {
        PreferenceManager.getDefaultSharedPreferences(getApplication()).edit().putString(PREF_THEME, choice.name).apply()
        _theme.value = choice
    }

    companion object {
        const val PREF_THEME = "windroid_theme"
        fun loadTheme(context: Context): ThemeChoice =
            runCatching { ThemeChoice.valueOf(PreferenceManager.getDefaultSharedPreferences(context).getString(PREF_THEME, null) ?: "LIGHT") }
                .getOrDefault(ThemeChoice.LIGHT)
    }
}
