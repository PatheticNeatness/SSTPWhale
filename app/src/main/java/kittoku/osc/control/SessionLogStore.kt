package kittoku.osc.control

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

internal data class SessionLogEntry(
    val id: Long,
    val fullTimestamp: String,
    val shortTimestamp: String,
    val message: String,
    val isError: Boolean,
)

internal object SessionLogStore {
    private const val MAX_ENTRIES = 2_000
    private val idGenerator = AtomicLong(0L)

    private val _entries = MutableStateFlow<List<SessionLogEntry>>(emptyList())
    val entries: StateFlow<List<SessionLogEntry>> = _entries.asStateFlow()

    fun append(fullTimestamp: String, message: String) {
        val shortTime = fullTimestamp.substringAfter(' ', fullTimestamp)
        val lower = message.lowercase()
        val isError = lower.contains("err_") ||
            lower.contains("error") ||
            lower.contains("failed") ||
            lower.contains("exception") ||
            lower.contains("timed out")

        val entry = SessionLogEntry(
            id = idGenerator.incrementAndGet(),
            fullTimestamp = fullTimestamp,
            shortTimestamp = shortTime,
            message = message,
            isError = isError,
        )

        _entries.update { current ->
            val updated = current + entry
            if (updated.size > MAX_ENTRIES) {
                updated.drop(updated.size - MAX_ENTRIES)
            } else {
                updated
            }
        }
    }

    fun clear() {
        _entries.value = emptyList()
    }

    fun formatAll(items: List<SessionLogEntry> = _entries.value): String {
        return items.joinToString(separator = "\n") { "[${it.fullTimestamp}] ${it.message}" }
    }
}
