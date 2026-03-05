package com.simats.smartengrave

import android.content.Intent
import android.graphics.*
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.io.File
import java.util.Locale

class LaserSettingsActivity : AppCompatActivity() {

    private lateinit var targetImage: ImageView
    private lateinit var editSpeed: EditText
    private lateinit var editPower: EditText
    private lateinit var editPasses: EditText
    private lateinit var editDpi: EditText

    private lateinit var editWidth: EditText
    private lateinit var editHeight: EditText
    private lateinit var editX: EditText
    private lateinit var editY: EditText
    private lateinit var editZ: EditText

    private var selectedMaterialName = "Wood"
    private var selectedDirection = "Horizontal"

    private var gcodePathOrUri: String? = null
    private var imageUriString: String? = null

    // Params from previous ImageParametersActivity
    private var darknessParam = 0
    private var brightnessParam = 50
    private var contrastParam = 50
    private var isBwParam = false
    private var isInvertedParam = false
    private var isMirroredParam = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_laser_settings)

        initViews()
        loadInitialData()
        setupMaterialButtons()
        setupListeners()
        applyTheme()
    }

    private fun initViews() {
        targetImage = findViewById(R.id.target_image_preview)

        editSpeed = findViewById(R.id.edit_speed)
        editPower = findViewById(R.id.edit_power)
        editPasses = findViewById(R.id.edit_passes)
        editDpi = findViewById(R.id.edit_dpi)

        editWidth = findViewById(R.id.edit_width)
        editHeight = findViewById(R.id.edit_height)
        editX = findViewById(R.id.edit_x)
        editY = findViewById(R.id.edit_y)
        editZ = findViewById(R.id.edit_z)

        // Default values to prevent empty field crashes
        if (editWidth.text.isEmpty()) editWidth.setText("100")
        if (editHeight.text.isEmpty()) editHeight.setText("100")
        if (editX.text.isEmpty()) editX.setText("0")
        if (editY.text.isEmpty()) editY.setText("0")
        if (editZ.text.isEmpty()) editZ.setText("0")
        if (editDpi.text.isEmpty()) editDpi.setText("300")
    }

    private fun loadInitialData() {
        imageUriString = intent.getStringExtra(Keys.IMAGE_URI)
        if (!imageUriString.isNullOrBlank()) {
            targetImage.setImageURI(Uri.parse(imageUriString))
        }

        selectedDirection = intent.getStringExtra(Keys.DIRECTION) ?: "Horizontal"
        
        darknessParam = intent.getIntExtra(Keys.QUALITY, 0) 
        brightnessParam = intent.getIntExtra(Keys.BRIGHTNESS, 50)
        contrastParam = intent.getIntExtra(Keys.CONTRAST, 50)
        isBwParam = intent.getBooleanExtra(Keys.IS_BW, false)
        isInvertedParam = intent.getBooleanExtra(Keys.IS_INVERTED, false)
        isMirroredParam = intent.getBooleanExtra(Keys.IS_MIRRORED, false)

        gcodePathOrUri = intent.getStringExtra(Keys.GCODE_FILE_PATH)
        
        // Reflect mirroring in preview
        targetImage.scaleX = if (isMirroredParam) -1f else 1f
    }

    private fun saveGcodeToCacheFile(gcodeText: String): String {
        val dir = File(cacheDir, "gcode")
        if (!dir.exists()) dir.mkdirs()
        val f = File(dir, "job.nc")
        f.writeText(gcodeText)
        return f.absolutePath
    }

    private fun setupMaterialButtons() {
        val materialButtons = listOf(
            findViewById<Button>(R.id.btn_mat_wood),
            findViewById<Button>(R.id.btn_mat_plywood),
            findViewById<Button>(R.id.btn_mat_mdf),
            findViewById<Button>(R.id.btn_mat_leather),
            findViewById<Button>(R.id.btn_mat_metal),
            findViewById<Button>(R.id.btn_mat_acrylic),
            findViewById<Button>(R.id.btn_mat_cardboard),
            findViewById<Button>(R.id.btn_mat_fabric),
            findViewById<Button>(R.id.btn_mat_cork)
        )

        fun selectMaterial(btn: Button, name: String, speed: String, power: String, passes: String) {
            materialButtons.forEach {
                it.isSelected = false
                it.setTextColor(ContextCompat.getColor(this, R.color.text_grey))
            }
            btn.isSelected = true
            btn.setTextColor(ContextCompat.getColor(this, R.color.primary_blue))

            selectedMaterialName = name
            editSpeed.setText(speed)
            editPower.setText(power)
            editPasses.setText(passes)
        }

        materialButtons[0].setOnClickListener { selectMaterial(it as Button, "Wood", "2000", "80", "1") }
        materialButtons[1].setOnClickListener { selectMaterial(it as Button, "Plywood", "1500", "85", "1") }
        materialButtons[2].setOnClickListener { selectMaterial(it as Button, "MDF", "1200", "90", "1") }
        materialButtons[3].setOnClickListener { selectMaterial(it as Button, "Leather", "2500", "60", "1") }
        materialButtons[4].setOnClickListener { selectMaterial(it as Button, "Metal", "500", "100", "2") }
        materialButtons[5].setOnClickListener { selectMaterial(it as Button, "Acrylic", "1000", "100", "1") }
        materialButtons[6].setOnClickListener { selectMaterial(it as Button, "Cardboard", "3000", "40", "1") }
        materialButtons[7].setOnClickListener { selectMaterial(it as Button, "Fabric", "3000", "30", "1") }
        materialButtons[8].setOnClickListener { selectMaterial(it as Button, "Cork", "2200", "70", "1") }

        materialButtons[0].performClick()
    }

    private fun setupListeners() {
        findViewById<Button>(R.id.btn_back).setOnClickListener { finish() }

        findViewById<Button>(R.id.btn_create_preview).setOnClickListener {
            if (!imageUriString.isNullOrBlank()) {
                generateGcodeAndProceed()
            } else if (!gcodePathOrUri.isNullOrBlank()) {
                proceedToPreview()
            } else {
                Toast.makeText(this, "Select an image first", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun generateGcodeAndProceed() {
        val imageUriStr = imageUriString ?: return
        
        // SAFE PARSING: Use defaults if empty to prevent crash
        val widthVal = editWidth.text.toString().toFloatOrNull()?.coerceAtLeast(1f) ?: 100f
        val heightVal = editHeight.text.toString().toFloatOrNull()?.coerceAtLeast(1f) ?: 100f
        val dpi = editDpi.text.toString().toIntOrNull()?.coerceIn(10, 1200) ?: 300
        
        val speed = editSpeed.text.toString().toIntOrNull() ?: 2000
        val power = editPower.text.toString().toIntOrNull() ?: 80
        val passes = editPasses.text.toString().toIntOrNull() ?: 1
        val offsetX = editX.text.toString().toFloatOrNull() ?: 0f
        val offsetY = editY.text.toString().toFloatOrNull() ?: 0f
        val offsetZ = editZ.text.toString().toFloatOrNull() ?: 0f

        Thread {
            try {
                val uri = Uri.parse(imageUriStr)
                val inputStream = contentResolver.openInputStream(uri)
                val original = BitmapFactory.decodeStream(inputStream)
                inputStream?.close()

                if (original == null) throw Exception("Could not load image")

                // Calculate required pixels for physical dimensions at specified DPI
                val step = 25.4f / dpi
                val cols = (widthVal / step).toInt().coerceAtLeast(1)
                val rows = (heightVal / step).toInt().coerceAtLeast(1)
                
                // Scale immediately to target resolution to save memory and avoid crashes
                var scaled = Bitmap.createScaledBitmap(original, cols, rows, true)
                original.recycle()

                // Mirror if requested
                if (isMirroredParam) {
                    val m = Matrix()
                    m.preScale(-1f, 1f)
                    val mirrored = Bitmap.createBitmap(scaled, 0, 0, scaled.width, scaled.height, m, false)
                    scaled.recycle()
                    scaled = mirrored
                }

                // Apply image processing filters (brightness, contrast, grayscale, invert)
                val filtered = applyFilters(scaled, brightnessParam, contrastParam, darknessParam, isBwParam, isInvertedParam)
                scaled.recycle()

                // Generate precision G-code with zig-zag movement
                val gcode = generateExactGcode(filtered, widthVal, heightVal, step, speed, power, offsetX, offsetY, offsetZ, passes)
                filtered.recycle()
                
                val path = saveGcodeToCacheFile(gcode)
                
                runOnUiThread {
                    gcodePathOrUri = path
                    proceedToPreview()
                }
            } catch (e: Exception) {
                e.printStackTrace()
                runOnUiThread {
                    Toast.makeText(this, "Generation failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun applyFilters(src: Bitmap, b: Int, c: Int, darkness: Int, isBw: Boolean, isInverted: Boolean): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val matrix = ColorMatrix()

        // 1. Darkness offset: softens the effect when set to zero
        val darknessOffset = darkness * -1.5f 
        matrix.postConcat(ColorMatrix(floatArrayOf(
            1f, 0f, 0f, 0f, darknessOffset,
            0f, 1f, 0f, 0f, darknessOffset,
            0f, 0f, 1f, 0f, darknessOffset,
            0f, 0f, 0f, 1f, 0f
        )))

        // 2. Brightness adjustment
        val bright = (b - 50) * 2f
        matrix.postConcat(ColorMatrix(floatArrayOf(
            1f, 0f, 0f, 0f, bright,
            0f, 1f, 0f, 0f, bright,
            0f, 0f, 1f, 0f, bright,
            0f, 0f, 0f, 1f, 0f
        )))

        // 3. Contrast adjustment
        val scale = 1f + ((c - 50) / 100f)
        val translate = (-.5f * scale + .5f) * 255f
        matrix.postConcat(ColorMatrix(floatArrayOf(
            scale, 0f, 0f, 0f, translate,
            0f, scale, 0f, 0f, translate,
            0f, 0f, scale, 0f, translate,
            0f, 0f, 0f, 1f, 0f
        )))

        if (isBw) matrix.postConcat(ColorMatrix().apply { setSaturation(0f) })
        if (isInverted) matrix.postConcat(ColorMatrix(floatArrayOf(-1f,0f,0f,0f,255f, 0f,-1f,0f,0f,255f, 0f,0f,-1f,0f,255f, 0f,0f,0f,1f,0f)))

        canvas.drawBitmap(src, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(matrix) })
        return out
    }

    private fun generateExactGcode(
        bitmap: Bitmap,
        wMm: Float,
        hMm: Float,
        step: Float,
        speed: Int,
        power: Int,
        ox: Float,
        oy: Float,
        oz: Float,
        passes: Int
    ): String {
        val sb = StringBuilder()
        sb.append("; Precision G-code generated by SmartEngrave\n")
        sb.append("G21 ; mm\nG90 ; absolute\nG0 Z$oz\nM3 S0\n")

        val cols = bitmap.width
        val rows = bitmap.height

        for (p in 1..passes) {
            for (r in 0 until rows) {
                val y = oy + hMm - (r * step)
                val isForward = r % 2 == 0
                val startX = if (isForward) ox else ox + wMm
                
                sb.append("G0 X${fmt(startX)} Y${fmt(y)}\n")
                sb.append("G1 F$speed\n")
                
                val colRange = if (isForward) 0 until cols else (cols - 1) downTo 0
                var lastS = -1
                
                for (c in colRange) {
                    val x = ox + (c * step)
                    val s = calculatePower(bitmap.getPixel(c, r), power)
                    
                    if (s != lastS) {
                        sb.append("G1 X${fmt(x)} S$s\n")
                        lastS = s
                    } else if (c == if (isForward) cols - 1 else 0) {
                        sb.append("G1 X${fmt(x)}\n")
                    }
                }
            }
        }

        sb.append("M5\nG0 X0 Y0\n")
        return sb.toString()
    }

    private fun calculatePower(pixel: Int, maxPower: Int): Int {
        val gray = (Color.red(pixel) * 0.299 + Color.green(pixel) * 0.587 + Color.blue(pixel) * 0.114).toInt()
        // In G-code, S0 is off, S1000 is max. We map gray (0-255) to power (0-maxPower)
        // Usually, darker pixel (low gray) means more power.
        val normalized = (255 - gray) / 255f
        return (normalized * maxPower * 10).toInt().coerceIn(0, 1000)
    }

    private fun fmt(v: Float) = String.format(Locale.US, "%.3f", v)

    private fun proceedToPreview() {
        val intent = Intent(this, PreviewSimulationActivity::class.java).apply {
            putExtra(Keys.GCODE_FILE_PATH, gcodePathOrUri)
            putExtra(Keys.IMAGE_URI, imageUriString)
            putExtra(Keys.WIDTH, editWidth.text.toString().toFloatOrNull() ?: 100f)
            putExtra(Keys.HEIGHT, editHeight.text.toString().toFloatOrNull() ?: 100f)
            putExtra(Keys.SPEED, editSpeed.text.toString().toIntOrNull() ?: 2000)
            putExtra(Keys.QUALITY, darknessParam)
            putExtra(Keys.MATERIAL, selectedMaterialName)
        }
        startActivity(intent)
    }

    private fun applyTheme() {
        val isDark = getSharedPreferences("AppPrefs", MODE_PRIVATE).getBoolean("dark_mode", true)
        val root = findViewById<View>(R.id.main_root)
        root?.setBackgroundColor(ContextCompat.getColor(this, if (isDark) R.color.bg_dark else R.color.bg_light))
    }
}
