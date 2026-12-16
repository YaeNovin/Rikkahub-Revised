package me.rerere.rikkahub.data.datastore

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import me.rerere.rikkahub.ui.pages.setting.SettingsEditQueue

class SettingsEditsTest {
    @Test fun `rapid switch toggles publish immediately and persist in event order`() = runBlocking {
        val persisted = MutableStateFlow(Settings(displaySetting = DisplaySetting(showUserAvatar = false)))
        val queue = SettingsEditQueue(this, persisted, persist = { transform ->
            delay(8)
            persisted.value = transform(persisted.value)
        }, onFailure = { throw it })

        try {
            repeat(3) {
                queue.submit { current -> current.copy(displaySetting = current.displaySetting.copy(
                    showUserAvatar = !current.displaySetting.showUserAvatar,
                )) }
            }
            queue.submit { current -> current.copy(displaySetting = current.displaySetting.copy(showModelIcon = true)) }

            assertEquals(true, queue.state.value.displaySetting.showUserAvatar)
            assertEquals(true, queue.state.value.displaySetting.showModelIcon)
            withTimeout(2_000) {
                persisted.first { it.displaySetting.showUserAvatar && it.displaySetting.showModelIcon }
            }
            assertEquals(true, persisted.value.displaySetting.showUserAvatar)
            assertEquals(true, persisted.value.displaySetting.showModelIcon)
        } finally {
            queue.close()
        }
    }

    @Test fun `rapid edits to different fields preserve each latest intent`() = runBlocking {
        val persisted = MutableStateFlow(Settings(
            displaySetting = DisplaySetting(showUserAvatar = false, showModelIcon = false),
        ))
        val queue = SettingsEditQueue(this, persisted, persist = { transform ->
            delay(8)
            persisted.value = transform(persisted.value)
        }, onFailure = { throw it })

        try {
            queue.submit { current -> current.copy(displaySetting = current.displaySetting.copy(showUserAvatar = true)) }
            queue.submit { current -> current.copy(displaySetting = current.displaySetting.copy(showUserAvatar = false)) }
            queue.submit { current -> current.copy(displaySetting = current.displaySetting.copy(showModelIcon = true)) }

            withTimeout(2_000) {
                persisted.first { !it.displaySetting.showUserAvatar && it.displaySetting.showModelIcon }
            }
            assertEquals(false, persisted.value.displaySetting.showUserAvatar)
            assertEquals(true, persisted.value.displaySetting.showModelIcon)
        } finally {
            queue.close()
        }
    }
}
