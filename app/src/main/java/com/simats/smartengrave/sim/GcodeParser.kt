package com.simats.smartengrave.sim

import java.util.Locale

object GcodeParser {

    data class Move(
        val xMm: Float,
        val yMm: Float,
        val s: Int,        // power 0..1000
        val isG1: Boolean,
        val raw: String
    ) {
        val burn: Boolean get() = isG1 && s > 0
    }

    private val xP = Regex("(?i)X([-+]?[0-9]*\\.?[0-9]+)")
    private val yP = Regex("(?i)Y([-+]?[0-9]*\\.?[0-9]+)")
    private val sP = Regex("(?i)S([0-9]+)")

    fun parse(text: String): List<Move> {
        var lastX = 0f
        var lastY = 0f
        var lastS = 0

        val out = ArrayList<Move>()

        text.lineSequence().forEach { line ->
            val l = line.trim()
            if (l.isEmpty()) return@forEach
            if (l.startsWith(";") || l.startsWith("(")) return@forEach

            val up = l.uppercase(Locale.US)
            val isG0 = up.contains("G0") || up.contains("G00")
            val isG1 = up.contains("G1") || up.contains("G01")
            if (!isG0 && !isG1) return@forEach

            val fx = xP.find(l)?.groupValues?.get(1)?.toFloatOrNull()
            val fy = yP.find(l)?.groupValues?.get(1)?.toFloatOrNull()
            val fs = sP.find(l)?.groupValues?.get(1)?.toIntOrNull()

            val x = fx ?: lastX
            val y = fy ?: lastY
            val s = fs ?: lastS

            out.add(Move(x, y, s.coerceIn(0, 1000), isG1, l))

            if (fx != null) lastX = x
            if (fy != null) lastY = y
            if (fs != null) lastS = s
        }

        return out
    }
}