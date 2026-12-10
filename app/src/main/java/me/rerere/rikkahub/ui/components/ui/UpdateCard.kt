package me.rerere.rikkahub.ui.components.ui

import me.rerere.rikkahub.ui.hooks.rememberAppResources

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import me.rerere.rikkahub.ui.components.ui.AppearanceModalBottomSheet as ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEach
import com.dokar.sonner.ToastType
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.Download01
import me.rerere.rikkahub.BuildConfig
import me.rerere.rikkahub.R
import me.rerere.rikkahub.service.formatUserFacingError
import me.rerere.rikkahub.ui.components.richtext.MarkdownBlock
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.ui.hooks.useThrottle
import me.rerere.rikkahub.utils.UpdateDownload
import me.rerere.rikkahub.utils.UiState
import me.rerere.rikkahub.utils.Version
import me.rerere.rikkahub.utils.onError
import me.rerere.rikkahub.utils.onSuccess
import me.rerere.rikkahub.utils.toLocalDateTime
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlinx.coroutines.launch

@OptIn(ExperimentalTime::class)
@Composable
fun UpdateCard(enabled: Boolean = true) {
    val checker = org.koin.compose.koinInject<me.rerere.rikkahub.utils.UpdateChecker>()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var state by remember { mutableStateOf<UiState<me.rerere.rikkahub.utils.UpdateInfo?>>(UiState.Idle) }
    val context = LocalContext.current
    val appResources by rememberAppResources()
    val toaster = LocalToaster.current

    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        TextButton(onClick = { scope.launch { checker.checkUpdate().collect { state = it } } },
            modifier = Modifier.heightIn(min = 48.dp), enabled = enabled && state !is UiState.Loading) {
            Text(when { !enabled -> "检查更新已暂停"; state is UiState.Loading -> "正在检查更新…"; else -> "检查更新" })
        }

        state.onError {
            Card {
                Column(
                    modifier = Modifier
                        .padding(8.dp)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.update_card_check_failed),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Text(
                        text = context.formatUserFacingError(it),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        state.onSuccess { info ->
            if (info == null || Version(info.version) <= Version(BuildConfig.VERSION_NAME)) {
                Text("当前已是最新版本", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@onSuccess
            }

            var showDetail by remember { mutableStateOf(false) }
            var dismissed by remember { mutableStateOf(false) }
            val current = remember { Version(BuildConfig.VERSION_NAME) }
            val latest = remember(info.version) { Version(info.version) }
            if (latest > current && !dismissed) {
                Card(onClick = { showDetail = true }) {
                    Column(
                        modifier = Modifier
                            .padding(8.dp)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.update_card_new_version_found,
                                    info.version,
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { dismissed = true }) {
                                Icon(
                                    imageVector = HugeIcons.Cancel01,
                                    contentDescription = stringResource(R.string.update_card_close),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        MarkdownBlock(
                            content = info.changelog,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.heightIn(max = 200.dp),
                        )
                    }
                }
            }

            if (showDetail) {
                val downloadHandler = useThrottle<UpdateDownload>(500) { item ->
                    checker.downloadUpdate(context, item)
                    showDetail = false
                    toaster.show(
                        appResources.getString(R.string.update_card_downloading),
                        type = ToastType.Info,
                    )
                }
                ModalBottomSheet(
                    onDismissRequest = { showDetail = false },
                    sheetState = rememberBottomSheetState(
                        initialValue = SheetValue.Hidden,
                        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
                    ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = info.version,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        runCatching {
                            Instant.parse(info.publishedAt).toJavaInstant().toLocalDateTime()
                        }.getOrNull()?.let { publishedAt ->
                            Text(
                                text = publishedAt,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        MarkdownBlock(
                            content = info.changelog,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(300.dp)
                                .verticalScroll(rememberScrollState()),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (info.downloads.isEmpty()) {
                            Text(
                                text = stringResource(R.string.update_card_no_compatible_download),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        info.downloads.fastForEach { downloadItem ->
                            OutlinedCard(onClick = { downloadHandler(downloadItem) }) {
                                ListItem(
                                    headlineContent = { Text(downloadItem.name) },
                                    supportingContent = { Text(downloadItem.size) },
                                    leadingContent = {
                                        Icon(
                                            imageVector = HugeIcons.Download01,
                                            contentDescription = null,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
