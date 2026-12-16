package me.rerere.rikkahub.ui.pages.setting

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.StateFlow
import me.rerere.rikkahub.data.datastore.AdvancedAppearanceSetting
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.ai.mcp.McpManager
import me.rerere.rikkahub.ui.theme.selectTheme
import me.rerere.rikkahub.ui.theme.selectDynamicColors
import me.rerere.rikkahub.ui.theme.selectBackgroundAccent
import me.rerere.rikkahub.data.model.withMicaAcrylicAppearance
import me.rerere.rikkahub.data.model.withChatComposerMaterial

class SettingVM(
    private val settingsStore: SettingsStore,
    private val mcpManager: McpManager
) :
    ViewModel() {
    val appearanceSaveError = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    private val edits = SettingsEditQueue(viewModelScope, settingsStore.settingsFlow,
        persist = { settingsStore.update(it) },
        onFailure = { appearanceSaveError.value = "设置保存失败，请检查剩余存储空间后重试。" })
    val settings: StateFlow<Settings> = edits.state

    fun updateSettings(transform: (Settings) -> Settings) {
        appearanceSaveError.value = null
        edits.submit(transform)
    }

    fun selectTheme(id: String) = updateThemeSelection { it.selectTheme(id) }

    fun selectDynamicColors(enabled: Boolean) = updateThemeSelection { it.selectDynamicColors(enabled) }

    fun selectBackgroundAccent(enabled: Boolean) = updateThemeSelection { it.selectBackgroundAccent(enabled) }

    private fun updateThemeSelection(transform: (Settings) -> Settings) {
        updateSettings(transform)
    }

    fun updateAdvancedAppearance(
        transform: (AdvancedAppearanceSetting) -> AdvancedAppearanceSetting,
    ) {
        updateSettings { it.copy(advancedAppearanceSetting = transform(it.advancedAppearanceSetting)) }
    }

    fun updateDisplaySetting(
        transform: (DisplaySetting) -> DisplaySetting,
    ) {
        updateSettings { it.copy(displaySetting = transform(it.displaySetting)) }
    }

    internal fun updateComposerMaterial(material: me.rerere.rikkahub.data.model.ChatComposerMaterial) {
        updateSettings { it.withChatComposerMaterial(material) }
    }

    internal fun useMicaAcrylicAppearance() {
        updateSettings { it.withMicaAcrylicAppearance() }
    }
}
