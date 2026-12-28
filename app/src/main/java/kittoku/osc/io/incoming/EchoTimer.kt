package kittoku.osc.io.incoming

import android.os.SystemClock

internal class EchoTimer(private val interval: Long, private val echoFunction: suspend () -> Unit) {
    private var lastTicked = 0L
    private var deadline = 0L

    private var isEchoWaited = false

    private val isOutOfTime: Boolean
        get() = SystemClock.elapsedRealtime() - lastTicked > interval

    private val isDead: Boolean
        get() = SystemClock.elapsedRealtime() > deadline

    internal suspend fun checkAlive(): Boolean {
        if (isOutOfTime) {
            if (isEchoWaited) {
                if (isDead) {
                    return false
                }
            } else {
                echoFunction.invoke()
                isEchoWaited = true
                deadline = SystemClock.elapsedRealtime() + interval
            }
        }

        return true
    }

    internal fun tick() {
        lastTicked = SystemClock.elapsedRealtime()
        isEchoWaited = false
    }
}
