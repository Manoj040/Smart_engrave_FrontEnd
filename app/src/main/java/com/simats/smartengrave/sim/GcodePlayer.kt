package com.simats.smartengrave.sim

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlin.math.min

class GcodePlayer<T>(
    private val mainHandler: Handler = Handler(Looper.getMainLooper()),
    private val frameMs: Long = 16L
) {

    interface Listener<T> {
        fun onStart(total: Int)
        fun onStep(stepIndex: Int, total: Int, cmd: T)
        fun onProgress(stepIndex: Int, total: Int, percent: Int)
        fun onComplete(total: Int)
        fun onStopped()
        fun onError(message: String)
    }

    private var listener: Listener<T>? = null
    fun setListener(l: Listener<T>) { listener = l }

    private var cmds: List<T> = emptyList()
    private var isRunning = false
    private var isPaused = false
    private var index = 0

    // Speed control: how many commands per second (simulation only)
    private var cmdsPerSecond = 4000

    // Accumulator timing
    private var lastFrameTime = 0L
    private var carry = 0f

    fun load(commands: List<T>) {
        stopInternal(notify = false)
        cmds = commands
        index = 0
    }

    fun setSpeed(commandsPerSecond: Int) {
        cmdsPerSecond = commandsPerSecond.coerceIn(60, 20000)
    }

    fun start(fromBeginning: Boolean = true) {
        if (cmds.isEmpty()) {
            listener?.onError("No commands loaded")
            return
        }
        if (fromBeginning) index = 0
        isRunning = true
        isPaused = false
        carry = 0f
        lastFrameTime = SystemClock.uptimeMillis()
        listener?.onStart(cmds.size)
        tick()
    }

    fun pause() {
        if (!isRunning) return
        isPaused = true
    }

    fun resume() {
        if (!isRunning) return
        if (!isPaused) return
        isPaused = false
        lastFrameTime = SystemClock.uptimeMillis()
        tick()
    }

    fun togglePause() {
        if (!isRunning) return
        if (isPaused) resume() else pause()
    }

    fun stop() {
        stopInternal(notify = true)
    }

    fun isPlaying(): Boolean = isRunning && !isPaused
    fun isPaused(): Boolean = isRunning && isPaused
    fun currentIndex(): Int = index
    fun total(): Int = cmds.size

    private fun stopInternal(notify: Boolean) {
        isRunning = false
        isPaused = false
        mainHandler.removeCallbacksAndMessages(null)
        if (notify) listener?.onStopped()
    }

    private fun tick() {
        if (!isRunning || isPaused) return

        val now = SystemClock.uptimeMillis()
        val dt = (now - lastFrameTime).coerceAtLeast(1)
        lastFrameTime = now

        // How many commands should run this frame?
        val cmdsThisFrameFloat = (cmdsPerSecond * dt) / 1000f + carry
        val cmdsThisFrame = cmdsThisFrameFloat.toInt()
        carry = cmdsThisFrameFloat - cmdsThisFrame

        val total = cmds.size
        val end = min(total, index + maxOf(1, cmdsThisFrame))

        try {
            while (index < end) {
                val c = cmds[index]
                listener?.onStep(index, total, c)
                index++
            }

            val percent = if (total == 0) 0 else (index * 100 / total)
            listener?.onProgress(index, total, percent)

            if (index >= total) {
                isRunning = false
                isPaused = false
                listener?.onComplete(total)
                return
            }

            mainHandler.postDelayed({ tick() }, frameMs)
        } catch (e: Exception) {
            stopInternal(notify = false)
            listener?.onError(e.message ?: "Unknown error")
        }
    }
}