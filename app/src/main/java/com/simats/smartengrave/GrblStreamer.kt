package com.simats.smartengrave.hardware

import android.util.Log
import java.io.InputStream
import java.io.OutputStream
import kotlin.concurrent.thread

class GrblStreamer(
    private val output: OutputStream,
    private val input: InputStream
) {

    var isRunning = false
    var isPaused = false

    fun startStreaming(
        commands: List<String>,
        onLineSent: (Int) -> Unit,
        onFinished: () -> Unit,
        onError: (String) -> Unit
    ) {

        if (isRunning) return

        isRunning = true
        isPaused = false

        thread {

            try {

                val reader = input.bufferedReader()

                var lineIndex = 0

                while (lineIndex < commands.size && isRunning) {

                    if (isPaused) {
                        Thread.sleep(50)
                        continue
                    }

                    val line = commands[lineIndex].trim()

                    if (line.isEmpty()) {
                        lineIndex++
                        continue
                    }

                    // SEND GCODE
                    output.write((line + "\n").toByteArray())
                    output.flush()

                    // WAIT FOR OK
                    val response = reader.readLine()

                    if (response == null) {
                        onError("Connection lost")
                        return@thread
                    }

                    if (response.contains("ok", true)) {

                        onLineSent(lineIndex)

                        lineIndex++

                    } else if (response.contains("error", true)) {

                        onError(response)
                        return@thread

                    }
                }

                isRunning = false

                onFinished()

            } catch (e: Exception) {

                isRunning = false

                Log.e("GRBL", "Stream Error", e)

                onError(e.message ?: "Unknown error")

            }

        }

    }

    fun pause() {
        isPaused = true
    }

    fun resume() {
        isPaused = false
    }

    fun stop() {
        isRunning = false
        isPaused = false
    }
}