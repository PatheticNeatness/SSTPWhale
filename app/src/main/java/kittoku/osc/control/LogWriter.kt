package kittoku.osc.control

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.BufferedOutputStream
import java.io.IOException
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale


internal class LogWriter(logOutput: OutputStream?) {
    private val mutex = Mutex()
    private val streamLock = Any()
    private var outputStream: BufferedOutputStream? = logOutput?.let { BufferedOutputStream(it) }
    private var isClosed = false

    private val currentTime: String
        get() = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault()).format(Date())

    internal fun write(message: String) {
        val timestamp = currentTime
        SessionLogStore.append(timestamp, message)
        synchronized(streamLock) {
            if (isClosed) return
            outputStream?.let { stream ->
                try {
                    stream.write("[$timestamp] $message\n".toByteArray(Charsets.UTF_8))
                    stream.flush()
                } catch (_: IOException) {
                    // Storage may become unavailable; keep in-app logging active
                }
            }
        }
    }

    internal suspend fun report(message: String) {
        mutex.withLock { write(message) }
    }

    internal fun close() {
        synchronized(streamLock) {
            if (isClosed) return
            isClosed = true
            try {
                outputStream?.flush()
            } catch (_: IOException) { }
            try {
                outputStream?.close()
            } catch (_: IOException) { }
            outputStream = null
        }
    }
}
