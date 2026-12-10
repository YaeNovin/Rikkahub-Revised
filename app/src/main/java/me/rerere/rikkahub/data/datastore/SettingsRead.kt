package me.rerere.rikkahub.data.datastore

import androidx.datastore.core.CorruptionException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.retryWhen
import java.io.IOException

/** Never turn a failed read into a successfully loaded empty configuration. */
internal fun <T> Flow<T>.retrySettingsRead(): Flow<T> = retryWhen { error, attempt ->
    val retry = error is IOException && error !is CorruptionException && attempt < 3
    if (retry) delay(100L shl attempt.toInt())
    retry
}
