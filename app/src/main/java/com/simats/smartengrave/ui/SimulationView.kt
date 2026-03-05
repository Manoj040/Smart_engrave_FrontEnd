package com.simats.smartengrave.ui

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import kotlin.math.max
import kotlin.math.min

class SimulationView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var material: String = "Wood"
    private var burnQuality: Int = 50 // 0..100

    // User work area in mm
    private var workWmm: Float = 100f
    private var workHmm: Float = 100f
    private var marginPx: Float = 20f

    // Mapping mm -> screen
    private var scale: Float = 1f
    private var offX: Float = 0f
    private var offY: Float = 0f

    // Source image
    private var sourceBitmap: Bitmap? = null

    // Full “engraved look” bitmap (sized to work area) + reveal mask
    private var shadedBitmap: Bitmap? = null
    private var maskBitmap: Bitmap? = null
    private var maskCanvas: Canvas? = null

    // Paints
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
        isDither = true
    }

    private val laserPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1A73E8")
        style = Paint.Style.FILL
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    // Laser point in screen coords
    private var laserX = 0f
    private var laserY = 0f

    // Layer paint for masking
    private val dstInPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }

    fun setMaterial(m: String) {
        material = m
        invalidate()
    }

    fun setBurnQuality(q: Int) {
        burnQuality = q.coerceIn(0, 100)
        rebuildShadedBitmap()
        invalidate()
    }

    fun setSourceImage(bitmap: Bitmap?) {
        sourceBitmap?.recycle()
        sourceBitmap = bitmap
        rebuildShadedBitmap()
        invalidate()
    }

    /**
     * MUST be called by Activities BEFORE parsing/drawing so mapping is exact.
     */
    fun setWorkArea(widthMm: Float, heightMm: Float, marginPx: Float = 20f) {
        workWmm = max(0.0001f, widthMm)
        workHmm = max(0.0001f, heightMm)
        this.marginPx = max(0f, marginPx)
        computeMapping()
        rebuildShadedBitmap()
        invalidate()
    }

    /**
     * Convert mm coordinate -> screen coordinate (inside this view).
     * 0,0 is bottom-left in mm space.
     */
    fun mmToScreen(xMm: Float, yMm: Float): PointF {
        val sx = xMm * scale + offX
        val sy = height.toFloat() - (yMm * scale + offY)
        return PointF(sx, sy)
    }

    fun resetSimulation() {
        ensureMaskReady(force = true)
        maskCanvas?.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        laserX = 0f
        laserY = 0f
        invalidate()
    }

    fun moveLaser(x: Float, y: Float) = moveLaserScreen(x, y)
    fun moveLaserScreen(x: Float, y: Float) {
        laserX = x
        laserY = y
        invalidate()
    }

    fun burnPoint(x: Float, y: Float) = burnPointScreen(x, y)
    fun burnPointScreen(x: Float, y: Float) {
        if (!ensureMaskReady()) return
        val r = burnRadiusPx()
        maskCanvas?.drawCircle(x, y, r, maskPaint)
        laserX = x
        laserY = y
        invalidate()
    }

    fun burnLine(x1: Float, y1: Float, x2: Float, y2: Float) = burnLineScreen(x1, y1, x2, y2)
    fun burnLineScreen(x1: Float, y1: Float, x2: Float, y2: Float) {
        if (!ensureMaskReady()) return
        val r = burnRadiusPx()

        val p = Paint(maskPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = r * 2f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        maskCanvas?.drawLine(x1, y1, x2, y2, p)

        laserX = x2
        laserY = y2
        invalidate()
    }

    // ---------- Internals ----------

    private fun burnRadiusPx(): Float {
        return 1.2f + (burnQuality / 100f) * 3.2f
    }

    private fun computeMapping() {
        if (width <= 0 || height <= 0) return

        val vw = width.toFloat()
        val vh = height.toFloat()

        val usableW = max(1f, vw - marginPx * 2f)
        val usableH = max(1f, vh - marginPx * 2f)

        scale = min(usableW / workWmm, usableH / workHmm)
        offX = (vw - workWmm * scale) / 2f
        offY = (vh - workHmm * scale) / 2f
    }

    private fun ensureMaskReady(force: Boolean = false): Boolean {
        if (width <= 0 || height <= 0) return false
        if (force || maskBitmap == null || maskBitmap?.width != width || maskBitmap?.height != height) {
            maskBitmap?.recycle()
            maskBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            maskCanvas = Canvas(maskBitmap!!)
            maskCanvas?.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        }
        return true
    }

    private fun rebuildShadedBitmap() {
        val src = sourceBitmap ?: return
        if (width <= 0 || height <= 0) return

        val targetW = (workWmm * scale).toInt().coerceAtLeast(1)
        val targetH = (workHmm * scale).toInt().coerceAtLeast(1)

        val scaled = Bitmap.createScaledBitmap(src, targetW, targetH, true)
        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)

        val alpha = (25 + (burnQuality / 100f) * 200f).toInt().coerceIn(0, 255)

        val cm = ColorMatrix().apply { setSaturation(0.15f) }
        val dark = ColorMatrix(
            floatArrayOf(
                0.55f, 0f,    0f,    0f, 0f,
                0f,    0.55f, 0f,    0f, 0f,
                0f,    0f,    0.55f, 0f, 0f,
                0f,    0f,    0f,    1f, 0f
            )
        )
        cm.postConcat(dark)

        imagePaint.alpha = alpha
        imagePaint.colorFilter = ColorMatrixColorFilter(cm)

        c.drawBitmap(scaled, 0f, 0f, imagePaint)

        imagePaint.colorFilter = null
        imagePaint.alpha = 255
        scaled.recycle()

        shadedBitmap?.recycle()
        shadedBitmap = out
    }
//    private fun rebuildShadedBitmap() {
//
//        val src = sourceBitmap ?: return
//        if (width == 0 || height == 0) return
//
//        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
//        val canvas = Canvas(out)
//
//        // size of engraving area on screen
//        val imgW = workWmm * scale
//        val imgH = workHmm * scale
//
//        // center position
//        val left = offX
//        val top = height - (offY + imgH)
//
//        val dest = RectF(
//            left,
//            top,
//            left + imgW,
//            top + imgH
//        )
//
//        val alpha = (30 + (burnQuality / 100f) * 210).toInt()
//
//        val cm = ColorMatrix().apply {
//            setSaturation(0f)   // full grayscale
//        }
//
//        val dark = ColorMatrix(
//            floatArrayOf(
//                0.55f,0f,0f,0f,0f,
//                0f,0.55f,0f,0f,0f,
//                0f,0f,0.55f,0f,0f,
//                0f,0f,0f,1f,0f
//            )
//        )
//
//        cm.postConcat(dark)
//
//        imagePaint.alpha = alpha
//        imagePaint.colorFilter = ColorMatrixColorFilter(cm)
//
//        canvas.drawBitmap(src, null, dest, imagePaint)
//
//        imagePaint.alpha = 255
//        imagePaint.colorFilter = null
//
//        shadedBitmap?.recycle()
//        shadedBitmap = out
//    }

    private fun drawMaterialBackground(canvas: Canvas) {
        when (material.lowercase()) {
            "wood", "plywood", "mdf", "cork", "cardboard", "leather", "fabric" -> {
                canvas.drawColor(Color.parseColor("#DEB887"))
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(28, 0, 0, 0)
                    strokeWidth = 2f
                }
                var y = 8f
                while (y < height) {
                    canvas.drawLine(0f, y, width.toFloat(), y + 4f, p)
                    y += 18f
                }
            }
            "metal" -> canvas.drawColor(Color.parseColor("#C0C0C0"))
            "acrylic" -> canvas.drawColor(Color.parseColor("#E0F0FF"))
            else -> canvas.drawColor(Color.parseColor("#F5F5F5"))
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        computeMapping()
        ensureMaskReady(force = true)
        rebuildShadedBitmap()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        // 1) Background
        drawMaterialBackground(canvas)

        // 2) Reveal shaded engraving using mask
        val shaded = shadedBitmap
        val mask = maskBitmap
        if (shaded != null && mask != null) {
            val save = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
            
            // Draw shaded bitmap centered in work area
            // offY is from top/bottom, but we want to draw in work area.
            // mmToScreen(0,0) is (offX, height - offY)
            // mmToScreen(0, workHmm) is (offX, height - (workHmm*scale + offY)) = (offX, offY)
            canvas.drawBitmap(shaded, offX, offY, null)
            
            canvas.drawBitmap(mask, 0f, 0f, dstInPaint)
            canvas.restoreToCount(save)
        }

        // 3) Laser dot + glow
        if (laserX != 0f || laserY != 0f) {
            canvas.drawCircle(laserX, laserY, 6f, laserPaint)

            val glowR = 12f + (burnQuality / 100f) * 10f
            glowPaint.shader = RadialGradient(
                laserX, laserY, glowR,
                intArrayOf(Color.argb(160, 255, 200, 0), Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(laserX, laserY, glowR, glowPaint)
            glowPaint.shader = null
        }
    }
}
