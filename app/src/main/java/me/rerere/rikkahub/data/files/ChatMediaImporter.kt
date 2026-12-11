package me.rerere.rikkahub.data.files

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.rerere.ai.provider.MediaInputSupport
import me.rerere.ai.provider.providers.openai.validateResponsesMediaAttachments
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.utils.isMidiFileType
import java.io.File
import me.rerere.ai.provider.RESPONSES_MEDIA_MAX_INLINE_BYTES

/** Import raw media off the UI thread; rollback a failed batch without changing the draft. */
internal suspend fun importChatMedia(
    context: Context,
    files: FilesManager,
    uris: List<Uri>,
    audio: Boolean,
    support: MediaInputSupport,
    existing: List<UIMessagePart>,
    preprocessAudio: Boolean = false,
): List<UIMessagePart> {
    // Keep ownership outside withContext so cancellation while delivering the IO result also rolls back.
    val importedIds = mutableListOf<Long>()
    try {
        return withContext(Dispatchers.IO) {
            require(if (audio) support.audio else support.video) { "当前模型或协议未启用此类音视频附件。" }
            val existingSize = existing.sumOf { part ->
                val url = when (part) {
                    is UIMessagePart.Audio -> part.url
                    is UIMessagePart.Video -> part.url
                    else -> return@sumOf 0L
                }
                FileUtils.getFileSize(context, url.toUri()) ?: 0L
            }
            var remaining = support.maxInlineBytes?.minus(existingSize)
            val parts = uris.map { source ->
                val name = files.getFileNameFromUri(source) ?: "file"
                val mime = files.getFileMimeType(source) ?: "application/octet-stream"
                val midi = audio && isMidiFileType(name, mime)
                val preprocess = audio && support.sub2ApiAudio && preprocessAudio && !midi
                if (preprocess) require(remaining == null || remaining >= 46) { "本次音频附件预算已用完，请减少附件。" }
                if (!midi && !preprocess) remaining?.let { budget ->
                    require(budget > 0 && (FileUtils.getFileSize(context, source) ?: 0L) <= budget) {
                        "本次音视频原文件合计超过 14 MiB，请缩短文件或减少附件。"
                    }
                }
                val saved = files.saveManagedFromUri(
                    folder = FileFolders.UPLOAD, uri = source, displayName = name, mimeType = mime,
                    maxBytes = if (midi) null else if (preprocess) 64L * 1024 * 1024 else remaining,
                )
                importedIds += saved.id
                var file = files.getFile(saved)
                var finalName = name
                var finalMime = mime
                if (preprocess) {
                    val temporary = File.createTempFile("gemini-audio-", ".wav", context.cacheDir)
                    try {
                        preprocessGeminiAudio(file, temporary, remaining ?: RESPONSES_MEDIA_MAX_INLINE_BYTES)
                        finalName = name.substringBeforeLast('.', name) + ".wav"
                        finalMime = "audio/wav"
                        val converted = files.saveManagedFromUri(FileFolders.UPLOAD, temporary.toUri(), finalName, finalMime, remaining)
                        importedIds += converted.id
                        files.delete(saved.id)
                        file = files.getFile(converted)
                    } finally { temporary.delete() }
                }
                val url = file.toUri().toString()
                if (midi) {
                    UIMessagePart.Document(url, name, mime)
                } else {
                    remaining = remaining?.minus(file.length())
                    val metadata = buildJsonObject {
                        put("file_name", finalName)
                        if (finalMime != "application/octet-stream") put("mime_type", finalMime)
                        if (preprocess) { put("audio_preprocessed", true); put("original_file_name", name) }
                    }
                    if (audio) UIMessagePart.Audio(url, metadata) else UIMessagePart.Video(url, metadata)
                }
            }
            if (support.responsesExtensions || support.sub2ApiAudio) validateResponsesMediaAttachments(existing + parts, support)
            parts
        }
    } catch (error: Throwable) {
        withContext(NonCancellable + Dispatchers.IO) {
            importedIds.forEach { id ->
                runCatching { files.delete(id) }.onFailure { error.addSuppressed(it) }
            }
        }
        throw error
    }
}
