package me.rerere.rikkahub.ui.pages.setting

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import me.rerere.rikkahub.ui.components.ui.LargeFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.ai.MAX_GENERATION_RETRY_COUNT
import me.rerere.rikkahub.data.ai.MAX_GENERATION_RETRY_DURATION_SECONDS
import me.rerere.rikkahub.data.ai.MAX_GENERATION_RETRY_INTERVAL_SECONDS
import me.rerere.rikkahub.data.ai.MIN_GENERATION_RETRY_COUNT
import me.rerere.rikkahub.data.ai.MIN_GENERATION_RETRY_DURATION_SECONDS
import me.rerere.rikkahub.data.ai.MIN_GENERATION_RETRY_INTERVAL_SECONDS
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.hooks.rememberSharedPreferenceBoolean
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.rikkahub.utils.plus
import org.koin.androidx.compose.koinViewModel
import kotlin.math.roundToInt

@Composable
fun SettingPreferencesGeneralPage(vm: SettingVM = koinViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    var displaySetting by remember(settings) { mutableStateOf(settings.displaySetting) }

    fun updateDisplaySetting(setting: DisplaySetting) {
        displaySetting = setting
        vm.updateDisplaySetting { setting }
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text(stringResource(R.string.setting_page_preferences_general))
                },
                navigationIcon = {
                    BackButton()
                },
                scrollBehavior = scrollBehavior,
                colors = CustomColors.topBarColors
            )
        },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = CustomColors.scaffoldContainerColor
    ) { contentPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding + PaddingValues(8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "github-settings") {
                me.rerere.rikkahub.ui.components.ui.AppearanceCard {
                    GitHubSettings(displaySetting, onUpdate = ::updateDisplaySetting)
                }
            }
            item(key = "music-renderers") {
                CardGroup(modifier = Modifier.padding(horizontal = 8.dp)) {
                    item(headlineContent = { Text("MEI 古谱 / Verovio") },
                        supportingContent = { Text("离线古谱排版、分页和整谱 PDF；关闭后保留源码，模型会获知此设置") },
                        trailingContent = { Switch(checked = displaySetting.meiRenderingEnabled, onCheckedChange = { enabled ->
                            displaySetting = displaySetting.copy(meiRenderingEnabled = enabled)
                            vm.updateDisplaySetting { it.copy(meiRenderingEnabled = enabled) }
                        }) })
                }
            }
            item(key = "entertainment-renderers") {
                CardGroup(modifier=Modifier.padding(horizontal=8.dp)) {
                    item(headlineContent={Text("占星 / 星座 / 八字渲染")},
                        supportingContent={Text("离线显示；关闭后保留 JSON 源码并告知模型，助手的计算工具可分别开关")},
                        trailingContent={Switch(checked=displaySetting.entertainmentRenderingEnabled,onCheckedChange={ enabled ->
                            displaySetting=displaySetting.copy(entertainmentRenderingEnabled=enabled)
                            vm.updateDisplaySetting { it.copy(entertainmentRenderingEnabled=enabled) }
                        })})
                }
            }
            item(key = "linguistic-renderers") {
                val linguistic = displaySetting.linguisticRendering
                CardGroup(modifier = Modifier.padding(horizontal = 8.dp)) {
                    listOf("ipa" to "IPA 音标", "ruby_annotation" to "注音 / Ruby", "gloss" to "逐词 / 词素释义",
                        "syntax_tree" to "句法树", "dependency" to "依存弧线", "annotated_text" to "文学竖排 / 校勘注").forEach { (id, title) ->
                        item(
                            headlineContent = { Text(title) },
                            supportingContent = { Text("语言学渲染；关闭后显示源码，模型也会获知此设置") },
                            trailingContent = {
                                Switch(checked = linguistic.enabled(id), onCheckedChange = { enabled ->
                                    val updated = when (id) {
                                        "ipa" -> linguistic.copy(ipa = enabled)
                                        "ruby_annotation" -> linguistic.copy(ruby = enabled)
                                        "gloss" -> linguistic.copy(gloss = enabled)
                                        "syntax_tree" -> linguistic.copy(syntaxTree = enabled)
                                        "dependency" -> linguistic.copy(dependency = enabled)
                                        else -> linguistic.copy(literary = enabled)
                                    }
                                    displaySetting = displaySetting.copy(linguisticRendering = updated)
                                    vm.updateDisplaySetting { current -> current.copy(linguisticRendering = updated) }
                                })
                            },
                        )
                    }
                }
            }
            item {
                var createNewConversationOnStart by rememberSharedPreferenceBoolean(
                    "create_new_conversation_on_start",
                    true
                )
                CardGroup(
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) {
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_create_new_conversation_on_start_title)) },
                        supportingContent = { Text(stringResource(R.string.setting_display_page_create_new_conversation_on_start_desc)) },
                        trailingContent = {
                            Switch(
                                checked = createNewConversationOnStart,
                                onCheckedChange = { createNewConversationOnStart = it }
                            )
                        },
                    )
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_send_on_enter_title)) },
                        supportingContent = { Text(stringResource(R.string.setting_display_page_send_on_enter_desc)) },
                        trailingContent = {
                            Switch(
                                checked = displaySetting.sendOnEnter,
                                onCheckedChange = {
                                    updateDisplaySetting(displaySetting.copy(sendOnEnter = it))
                                }
                            )
                        },
                    )
                    item(
                        headlineContent = { Text("HEX 色彩预览") },
                        supportingContent = { Text("在用户和模型消息的 #RRGGBB 旁显示与字号一致的色块") },
                        trailingContent = {
                            Switch(checked = displaySetting.showHexColorSwatches, onCheckedChange = { enabled ->
                                displaySetting = displaySetting.copy(showHexColorSwatches = enabled)
                                vm.updateDisplaySetting { it.copy(showHexColorSwatches = enabled) }
                            })
                        },
                    )
                    item(
                        headlineContent = { Text("双引号内容高亮") },
                        supportingContent = { Text("跟随文字取色，以鲜明的高对比度颜色强调双引号中的内容") },
                        trailingContent = {
                            Switch(checked = displaySetting.highlightQuotedText, onCheckedChange = { enabled ->
                                displaySetting = displaySetting.copy(highlightQuotedText = enabled)
                                vm.updateDisplaySetting { it.copy(highlightQuotedText = enabled) }
                            })
                        },
                    )
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_show_message_jumper_title)) },
                        supportingContent = { Text(stringResource(R.string.setting_display_page_show_message_jumper_desc)) },
                        trailingContent = {
                            Switch(
                                checked = displaySetting.showMessageJumper,
                                onCheckedChange = {
                                    updateDisplaySetting(displaySetting.copy(showMessageJumper = it))
                                }
                            )
                        },
                    )
                    if (displaySetting.showMessageJumper) {
                        item(
                            headlineContent = { Text(stringResource(R.string.setting_display_page_message_jumper_position_title)) },
                            supportingContent = { Text(stringResource(R.string.setting_display_page_message_jumper_position_desc)) },
                            trailingContent = {
                                Switch(
                                    checked = displaySetting.messageJumperOnLeft,
                                    onCheckedChange = {
                                        updateDisplaySetting(displaySetting.copy(messageJumperOnLeft = it))
                                    }
                                )
                            },
                        )
                    }
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_enable_auto_scroll_title)) },
                        supportingContent = { Text(stringResource(R.string.setting_display_page_enable_auto_scroll_desc)) },
                        trailingContent = {
                            Switch(
                                checked = displaySetting.enableAutoScroll,
                                onCheckedChange = {
                                    updateDisplaySetting(displaySetting.copy(enableAutoScroll = it))
                                }
                            )
                        },
                    )
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_use_app_icon_style_loading_indicator_title)) },
                        supportingContent = {
                            Text(stringResource(R.string.setting_display_page_use_app_icon_style_loading_indicator_desc))
                        },
                        trailingContent = {
                            Switch(
                                checked = displaySetting.useAppIconStyleLoadingIndicator,
                                onCheckedChange = {
                                    updateDisplaySetting(displaySetting.copy(useAppIconStyleLoadingIndicator = it))
                                }
                            )
                        },
                    )
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_inspiration_cards_title)) },
                        supportingContent = {
                            Column {
                                Text(stringResource(R.string.setting_display_page_inspiration_cards_desc))
                                me.rerere.rikkahub.ui.pages.chat.InspirationSettingsEntry()
                            }
                        },
                        trailingContent = {
                            Switch(
                                checked = displaySetting.showInspirationCards,
                                onCheckedChange = {
                                    val enabled = it
                                    displaySetting = displaySetting.copy(showInspirationCards = enabled)
                                    vm.updateDisplaySetting { current -> current.copy(showInspirationCards = enabled) }
                                }
                            )
                        },
                    )
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_enable_message_generation_haptic_effect_title)) },
                        supportingContent = { Text(stringResource(R.string.setting_display_page_enable_message_generation_haptic_effect_desc)) },
                        trailingContent = {
                            Switch(
                                checked = displaySetting.enableMessageGenerationHapticEffect,
                                onCheckedChange = {
                                    updateDisplaySetting(displaySetting.copy(enableMessageGenerationHapticEffect = it))
                                }
                            )
                        },
                    )
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_skip_crop_image_title)) },
                        supportingContent = { Text(stringResource(R.string.setting_display_page_skip_crop_image_desc)) },
                        trailingContent = {
                            Switch(
                                checked = displaySetting.skipCropImage,
                                onCheckedChange = {
                                    updateDisplaySetting(displaySetting.copy(skipCropImage = it))
                                }
                            )
                        },
                    )
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_paste_long_text_as_file_title)) },
                        supportingContent = { Text(stringResource(R.string.setting_display_page_paste_long_text_as_file_desc)) },
                        trailingContent = {
                            Switch(
                                checked = displaySetting.pasteLongTextAsFile,
                                onCheckedChange = {
                                    updateDisplaySetting(displaySetting.copy(pasteLongTextAsFile = it))
                                }
                            )
                        },
                    )
                    if (displaySetting.pasteLongTextAsFile) {
                        item(
                            headlineContent = { Text(stringResource(R.string.setting_display_page_paste_long_text_threshold_title)) },
                            supportingContent = {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Slider(
                                        value = displaySetting.pasteLongTextThreshold.toFloat(),
                                        onValueChange = {
                                            displaySetting = displaySetting.copy(pasteLongTextThreshold = it.toInt())
                                        },
                                        onValueChangeFinished = {
                                            val committed = displaySetting.pasteLongTextThreshold
                                            vm.updateDisplaySetting { current ->
                                                current.copy(pasteLongTextThreshold = committed)
                                            }
                                        },
                                        valueRange = 100f..10000f,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(text = "${displaySetting.pasteLongTextThreshold}")
                                }
                            },
                        )
                    }
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_volume_key_scroll_title)) },
                        supportingContent = { Text(stringResource(R.string.setting_display_page_volume_key_scroll_desc)) },
                        trailingContent = {
                            Switch(
                                checked = displaySetting.enableVolumeKeyScroll,
                                onCheckedChange = {
                                    updateDisplaySetting(displaySetting.copy(enableVolumeKeyScroll = it))
                                }
                            )
                        },
                    )
                    if (displaySetting.enableVolumeKeyScroll) {
                        item(
                            headlineContent = { Text(stringResource(R.string.setting_display_page_volume_key_scroll_ratio)) },
                            supportingContent = {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Slider(
                                        value = displaySetting.volumeKeyScrollRatio,
                                        onValueChange = {
                                            displaySetting = displaySetting.copy(volumeKeyScrollRatio = it)
                                        },
                                        onValueChangeFinished = {
                                            val committed = displaySetting.volumeKeyScrollRatio
                                            vm.updateDisplaySetting { current ->
                                                current.copy(volumeKeyScrollRatio = committed)
                                            }
                                        },
                                        valueRange = 0.25f..1.0f,
                                        steps = 2,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(text = "${(displaySetting.volumeKeyScrollRatio * 100).toInt()}%")
                                }
                            }
                        )
                    }
                }
            }

            item {
                CardGroup(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    title = { Text(stringResource(R.string.setting_general_page_generation_retry_title)) },
                ) {
                    item(
                        headlineContent = {
                            Text(stringResource(R.string.setting_general_page_generation_retry_enabled_title))
                        },
                        supportingContent = {
                            Text(stringResource(R.string.setting_general_page_generation_retry_desc))
                        },
                        trailingContent = {
                            Switch(
                                checked = settings.enableGenerationRetry,
                                onCheckedChange = {
                                    vm.updateSettings(settings.copy(enableGenerationRetry = it))
                                }
                            )
                        },
                    )
                    item(
                        headlineContent = {
                            Text(stringResource(R.string.setting_general_page_generation_retry_count_title))
                        },
                        supportingContent = {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(stringResource(R.string.setting_general_page_generation_retry_count_desc))
                                RetryIntegerSlider(
                                    value = settings.generationRetryMaxRetries,
                                    valueRange = MIN_GENERATION_RETRY_COUNT..MAX_GENERATION_RETRY_COUNT,
                                    valueLabel = stringResource(
                                        R.string.setting_general_page_generation_retry_count_value,
                                        settings.generationRetryMaxRetries,
                                    ),
                                    enabled = settings.enableGenerationRetry,
                                    onValueChange = {
                                        vm.updateSettings(settings.copy(generationRetryMaxRetries = it))
                                    },
                                )
                            }
                        },
                    )
                    item(
                        headlineContent = {
                            Text(stringResource(R.string.setting_general_page_generation_retry_interval_title))
                        },
                        supportingContent = {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(stringResource(R.string.setting_general_page_generation_retry_interval_desc))
                                RetryIntegerSlider(
                                    value = settings.generationRetryInitialIntervalSeconds,
                                    valueRange = MIN_GENERATION_RETRY_INTERVAL_SECONDS..
                                        MAX_GENERATION_RETRY_INTERVAL_SECONDS,
                                    valueLabel = stringResource(
                                        R.string.setting_general_page_generation_retry_seconds_value,
                                        settings.generationRetryInitialIntervalSeconds,
                                    ),
                                    enabled = settings.enableGenerationRetry,
                                    onValueChange = {
                                        vm.updateSettings(
                                            settings.copy(generationRetryInitialIntervalSeconds = it)
                                        )
                                    },
                                )
                            }
                        },
                    )
                    item(
                        headlineContent = {
                            Text(stringResource(R.string.setting_general_page_generation_retry_duration_title))
                        },
                        supportingContent = {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(stringResource(R.string.setting_general_page_generation_retry_duration_desc))
                                RetryIntegerSlider(
                                    value = settings.generationRetryMaxDurationSeconds,
                                    valueRange = MIN_GENERATION_RETRY_DURATION_SECONDS..
                                        MAX_GENERATION_RETRY_DURATION_SECONDS,
                                    valueLabel = stringResource(
                                        R.string.setting_general_page_generation_retry_seconds_value,
                                        settings.generationRetryMaxDurationSeconds,
                                    ),
                                    enabled = settings.enableGenerationRetry,
                                    step = 10,
                                    onValueChange = {
                                        vm.updateSettings(
                                            settings.copy(generationRetryMaxDurationSeconds = it)
                                        )
                                    },
                                )
                            }
                        },
                    )
                }
            }

            item {
                CardGroup(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    title = { Text(stringResource(R.string.setting_page_tts_settings)) },
                ) {
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_tts_only_read_quoted_title)) },
                        supportingContent = { Text(stringResource(R.string.setting_display_page_tts_only_read_quoted_desc)) },
                        trailingContent = {
                            Switch(
                                checked = displaySetting.ttsOnlyReadQuoted,
                                onCheckedChange = {
                                    updateDisplaySetting(displaySetting.copy(ttsOnlyReadQuoted = it))
                                }
                            )
                        },
                    )
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_tts_read_outside_brackets_title)) },
                        supportingContent = { Text(stringResource(R.string.setting_display_page_tts_read_outside_brackets_desc)) },
                        trailingContent = {
                            Switch(
                                checked = displaySetting.ttsOnlyReadOutsideBrackets,
                                onCheckedChange = {
                                    updateDisplaySetting(displaySetting.copy(ttsOnlyReadOutsideBrackets = it))
                                }
                            )
                        },
                    )
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_auto_play_tts_title)) },
                        supportingContent = { Text(stringResource(R.string.setting_display_page_auto_play_tts_desc)) },
                        trailingContent = {
                            Switch(
                                checked = displaySetting.autoPlayTTSAfterGeneration,
                                onCheckedChange = {
                                    updateDisplaySetting(displaySetting.copy(autoPlayTTSAfterGeneration = it))
                                }
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun RetryIntegerSlider(
    value: Int,
    valueRange: IntRange,
    valueLabel: String,
    enabled: Boolean,
    step: Int = 1,
    onValueChange: (Int) -> Unit,
) {
    val segmentCount = (valueRange.last - valueRange.first) / step
    val normalizedValue = value.coerceIn(valueRange)
    val externalPosition = ((normalizedValue - valueRange.first) / step).toFloat()
    var sliderPosition by remember(valueRange, step) { mutableFloatStateOf(externalPosition) }
    var dragging by remember { mutableStateOf(false) }
    var pendingCommit by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(value) {
        if (!dragging || pendingCommit != null) {
            sliderPosition = externalPosition
            dragging = false
            pendingCommit = null
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Slider(
            value = sliderPosition,
            onValueChange = { position ->
                dragging = true
                pendingCommit = null
                sliderPosition = position
            },
            onValueChangeFinished = {
                val committed = valueRange.first + sliderPosition.roundToInt() * step
                if (committed == normalizedValue) {
                    dragging = false
                } else {
                    pendingCommit = committed
                    onValueChange(committed)
                }
            },
            valueRange = 0f..segmentCount.toFloat(),
            steps = (segmentCount - 1).coerceAtLeast(0),
            enabled = enabled,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = valueLabel,
            modifier = Modifier.widthIn(min = 72.dp),
            textAlign = TextAlign.End,
        )
    }
}
