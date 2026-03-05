package com.simats.smartengrave

import android.graphics.Bitmap
import kotlin.math.roundToInt

/**
 * Very simple raster engraving G-code generator for GRBL style controllers.
 *
 * - Uses user WIDTH/HEIGHT (mm) exactly.
 * - QUALITY (0..100) controls:
 *   - raster step size (resolution)
 *   - max laser power scaling
 *
 * Output uses:
 *   G90 (absolute), G21 (mm), M3/M5, S (laser power), G0/G1
 *
 * NOTE:
 * - This is a "good enough" generator for your app.
 * - You can later optimize with buffering, acceleration, overscan, etc.
 */
object GcodeGenerator {

    data class Params(
        val widthMm: Float,
        val heightMm: Float,
        val quality: Int,          // 0..100
        val feedRate: Int,         // e.g. 2000
        val maxPowerS: Int,        // e.g. 1000 for GRBL (check your firmware)
        val direction: String      // "Horizontal" or "Vertical"
    )

    fun generateFromBitmap(src: Bitmap, p: Params): String {
        val q = p.quality.coerceIn(0, 100)

        // Map QUALITY to resolution:
        // low quality -> bigger step (faster, less detail)
        // high quality -> smaller step (slower, more detail)
        val stepMm = qualityToStepMm(q)

        // Scale bitmap to target "pixel grid" based on stepMm and work size
        val cols = ((p.widthMm / stepMm).coerceAtLeast(1f)).roundToInt()
        val rows = ((p.heightMm / stepMm).coerceAtLeast(1f)).roundToInt()

        val bmp = Bitmap.createScaledBitmap(src, cols, rows, true)

        // G-code header
        val sb = StringBuilder()
        sb.appendLine("; SmartEngrave Raster G-code")
        sb.appendLine("G90") // absolute
        sb.appendLine("G21") // mm
        sb.appendLine("G0 X0 Y0")
        sb.appendLine("M5") // laser off
        sb.appendLine("M3") // laser on (spindle enable for GRBL laser mode)
        sb.appendLine("; stepMm=$stepMm cols=$cols rows=$rows quality=$q")
        sb.appendLine()

        // Raster scan
        if (p.direction.equals("Vertical", ignoreCase = true)) {
            rasterVertical(sb, bmp, p, stepMm)
        } else {
            rasterHorizontal(sb, bmp, p, stepMm)
        }

        // Footer
        sb.appendLine()
        sb.appendLine("M5")
        sb.appendLine("G0 X0 Y0")
        return sb.toString()
    }

    private fun rasterHorizontal(sb: StringBuilder, bmp: Bitmap, p: Params, stepMm: Float) {
        val w = bmp.width
        val h = bmp.height

        // We engrave bottom->top in mm space:
        // yMm = row * stepMm
        for (row in 0 until h) {
            val yMm = row * stepMm

            // snake pattern: even rows left->right, odd rows right->left
            val leftToRight = (row % 2 == 0)

            if (leftToRight) {
                // rapid to row start
                sb.appendLine("G0 X0 Y${fmt(yMm)}")
                for (col in 0 until w) {
                    val xMm = col * stepMm
                    val s = pixelToPowerS(bmp.getPixel(col, h - 1 - row), p)
                    // Move with power
                    sb.appendLine("G1 X${fmt(xMm)} Y${fmt(yMm)} F${p.feedRate} S$s")
                }
            } else {
                sb.appendLine("G0 X${fmt((w - 1) * stepMm)} Y${fmt(yMm)}")
                for (col in (w - 1) downTo 0) {
                    val xMm = col * stepMm
                    val s = pixelToPowerS(bmp.getPixel(col, h - 1 - row), p)
                    sb.appendLine("G1 X${fmt(xMm)} Y${fmt(yMm)} F${p.feedRate} S$s")
                }
            }
        }
    }

    private fun rasterVertical(sb: StringBuilder, bmp: Bitmap, p: Params, stepMm: Float) {
        val w = bmp.width
        val h = bmp.height

        for (col in 0 until w) {
            val xMm = col * stepMm
            val bottomToTop = (col % 2 == 0)

            if (bottomToTop) {
                sb.appendLine("G0 X${fmt(xMm)} Y0")
                for (row in 0 until h) {
                    val yMm = row * stepMm
                    val s = pixelToPowerS(bmp.getPixel(col, h - 1 - row), p)
                    sb.appendLine("G1 X${fmt(xMm)} Y${fmt(yMm)} F${p.feedRate} S$s")
                }
            } else {
                sb.appendLine("G0 X${fmt(xMm)} Y${fmt((h - 1) * stepMm)}")
                for (row in (h - 1) downTo 0) {
                    val yMm = row * stepMm
                    val s = pixelToPowerS(bmp.getPixel(col, h - 1 - row), p)
                    sb.appendLine("G1 X${fmt(xMm)} Y${fmt(yMm)} F${p.feedRate} S$s")
                }
            }
        }
    }

    // Convert pixel color -> laser power S
    // Dark pixel -> higher power, light pixel -> lower power
    private fun pixelToPowerS(color: Int, p: Params): Int {
        val r = (color shr 16) and 0xFF
        val g = (color shr 8) and 0xFF
        val b = (color) and 0xFF

        // luminance (0=black, 255=white)
        val lum = (0.2126f * r + 0.7152f * g + 0.0722f * b)

        // invert so black -> 1.0, white -> 0.0
        val burn = 1f - (lum / 255f)

        // quality affects intensity too (high quality => stronger engraving)
        val q = p.quality.coerceIn(0, 100) / 100f
        val intensity = (burn * (0.35f + 0.65f * q)).coerceIn(0f, 1f)

        return (intensity * p.maxPowerS).roundToInt().coerceIn(0, p.maxPowerS)
    }

    private fun qualityToStepMm(q: Int): Float {
        // quality 0 -> 0.40mm (fast)
        // quality 100 -> 0.10mm (detailed)
        return (0.40f - (q / 100f) * 0.30f).coerceIn(0.10f, 0.40f)
    }

    private fun fmt(v: Float): String = String.format(java.util.Locale.US, "%.3f", v)
}