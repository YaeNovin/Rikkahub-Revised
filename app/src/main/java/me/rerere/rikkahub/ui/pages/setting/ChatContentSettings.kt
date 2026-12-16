package me.rerere.rikkahub.ui.pages.setting

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.datastore.QuoteHighlightStyle
import me.rerere.rikkahub.ui.components.ui.CardGroup

@Composable
internal fun QuoteHighlightSettings(display: DisplaySetting, onChange: (DisplaySetting.() -> DisplaySetting) -> Unit) {
    CardGroup {
        item(headlineContent = { Text("引号文字高亮") },
            supportingContent = { Text("总开关：用于用户和模型正文中的双引号内容，代码不受影响") },
            trailingContent = { Switch(checked=display.highlightQuotedText,
                onCheckedChange={ onChange { copy(highlightQuotedText = !highlightQuotedText) } }) })
        item(headlineContent = { Text("高亮颜色样式") }, supportingContent = {
            Column {
                Text("纯色使用统一强调色；渐变在跟随图片背景配色时随文字位置变化，其他情况使用纯色")
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    for (style in QuoteHighlightStyle.entries) FilterChip(
                        selected=display.quoteHighlightStyle == style,
                        enabled=display.highlightQuotedText,
                        onClick={ onChange { copy(quoteHighlightStyle = style) } },
                        label={ Text(if(style == QuoteHighlightStyle.SOLID) "纯色" else "渐变色") },
                    )
                }
            }
        })
    }
}

@Composable
internal fun GeminiAudioPreprocessingSettings(enabled: Boolean, onChange: (Boolean) -> Unit) {
    CardGroup {
        item(headlineContent={ Text("Gemini 音频预处理") },
            supportingContent={ Text("仅用于 Sub2API 的 Gemini 音频上传。关闭时保留原文件；开启后，新添加的音频转为 16 kHz 单声道 WAV，不转写文字。已添加的附件需重新选择。") },
            trailingContent={ Switch(checked=enabled,onCheckedChange=onChange) })
    }
}
