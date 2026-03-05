package com.simats.smartengrave

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import com.simats.smartengrave.ui.SimulationView
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

class PreviewSimulationActivity : AppCompatActivity() {

    private lateinit var simView: SimulationView
    private lateinit var originalImage: ImageView

    private lateinit var btnBack: Button
    private lateinit var btnContinue: Button
    private lateinit var btnPlay: Button
    private lateinit var btnReset: Button
    private lateinit var btnExport: Button

    private lateinit var gcodeText: TextView
    private lateinit var gcodeLineInfo: TextView
    private lateinit var btnToggleGcode: TextView
    private lateinit var gcodeContainer: FrameLayout

    private lateinit var progressBar: ProgressBar
    private lateinit var progressText: TextView

    private lateinit var valTime: TextView
    private lateinit var valSpeed: TextView
    private lateinit var previewBounds: TextView

    private val handler = Handler(Looper.getMainLooper())

    private data class Cmd(val xMm: Float, val yMm: Float, val burn: Boolean, val raw: String)
    private val commands = ArrayList<Cmd>()

    private var currentStep = 0
    private var lastSX = -1f
    private var lastSY = -1f

    private var isRunning = false
    private var isGcodeVisible = true

    private var material: String = "Wood"
    private var quality: Int = 50
    private var widthMm: Float = 100f
    private var heightMm: Float = 100f
    private var gcodePathOrUri: String? = null
    private var gcodeTextFallback: String? = null
    private var imageUriString: String? = null
    private var speedValue: Int = 2000

    private var loadedGcodeText: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_preview)

        bindViews()
        readIntentExtras()
        bindUiValues()
        setupClicks()
        loadImageIntoViews()
        loadGcodeAndPrepareSimulation()
    }

    private fun bindViews() {
        originalImage = findViewById(R.id.original_image)
        simView = findViewById(R.id.simulation_view)

        btnBack = findViewById(R.id.btn_back)
        btnContinue = findViewById(R.id.btn_next_to_control)
        btnPlay = findViewById(R.id.btn_play)
        btnReset = findViewById(R.id.btn_reset)
        btnExport = findViewById(R.id.btn_export)

        gcodeText = findViewById(R.id.gcode_text)
        gcodeLineInfo = findViewById(R.id.gcode_line_info)
        btnToggleGcode = findViewById(R.id.btn_toggle_gcode)
        gcodeContainer = findViewById(R.id.gcode_container)

        progressBar = findViewById(R.id.progress_bar)
        progressText = findViewById(R.id.progress_text)

        valTime = findViewById(R.id.val_time)
        valSpeed = findViewById(R.id.val_speed)
        previewBounds = findViewById(R.id.preview_status_borders)
    }

    private fun readIntentExtras() {
        material = intent.getStringExtra(Keys.MATERIAL) ?: "Wood"
        quality = intent.getIntExtra(Keys.QUALITY, 50)

        widthMm = intent.getFloatExtra(Keys.WIDTH, 100f)
        heightMm = intent.getFloatExtra(Keys.HEIGHT, 100f)

        gcodePathOrUri = intent.getStringExtra(Keys.GCODE_FILE_PATH)
        gcodeTextFallback = intent.getStringExtra(Keys.GCODE_TEXT)
        imageUriString = intent.getStringExtra(Keys.IMAGE_URI)

        speedValue = intent.getIntExtra(Keys.SPEED, 2000)
    }

    private fun bindUiValues() {
        simView.setMaterial(material)
        simView.setBurnQuality(quality)

        // MUST set this before mmToScreen + masking
        simView.setWorkArea(widthMm, heightMm, 20f)

        previewBounds.text = "BOUNDS: ${fmt1(widthMm)}x${fmt1(heightMm)}mm"
        valSpeed.text = speedValue.toString()
        valTime.text = "--:--"

        progressBar.progress = 0
        progressText.text = "0%"
        gcodeLineInfo.text = "Line: 0 / 0"
    }

    private fun setupClicks() {
        btnBack.setOnClickListener { finish() }

        btnContinue.setOnClickListener {
            val i = Intent(this, MachineControlActivity::class.java).apply {
                putExtra(Keys.MATERIAL, material)
                putExtra(Keys.QUALITY, quality)
                putExtra(Keys.WIDTH, widthMm)
                putExtra(Keys.HEIGHT, heightMm)
                putExtra(Keys.GCODE_FILE_PATH, gcodePathOrUri)
                putExtra(Keys.GCODE_TEXT, loadedGcodeText) // ✅ always send text too
                putExtra(Keys.IMAGE_URI, imageUriString)
                putExtra(Keys.SPEED, speedValue)
            }
            startActivity(i)
        }

        btnToggleGcode.setOnClickListener {
            isGcodeVisible = !isGcodeVisible
            gcodeContainer.visibility = if (isGcodeVisible) View.VISIBLE else View.GONE
            btnToggleGcode.text = if (isGcodeVisible) "HIDE" else "SHOW"
        }

        btnPlay.setOnClickListener {
            if (commands.isEmpty()) {
                toast("No G-code loaded")
                return@setOnClickListener
            }
            if (isRunning) return@setOnClickListener
            isRunning = true
            loop()
        }

        btnReset.setOnClickListener { stopAndReset() }

        btnExport.setOnClickListener {
            if (loadedGcodeText.isBlank()) {
                toast("No G-code to export")
                return@setOnClickListener
            }
            val uri = GcodeStorage.saveToDownloads(this, loadedGcodeText)
            toast(if (uri != null) "Exported to Downloads" else "Export failed")
        }
    }

    private fun loadImageIntoViews() {
        val uriStr = imageUriString ?: return
        val uri = Uri.parse(uriStr)

        originalImage.setImageURI(uri)

        try {
            contentResolver.openInputStream(uri)?.use { input ->
                val bmp = android.graphics.BitmapFactory.decodeStream(input)
                simView.setSourceImage(bmp) // ✅ shaded image created here
            }
        } catch (e: Exception) {
            toast("Image load failed: ${e.message}")
        }
    }

    private fun readGcodeText(pathOrUri: String): String? {
        return try {
            if (pathOrUri.startsWith("content://")) {
                val uri = Uri.parse(pathOrUri)
                contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            } else {
                val f = File(pathOrUri)
                if (!f.exists() || !f.canRead()) null else f.readText()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun loadGcodeAndPrepareSimulation() {
        val text = when {
            !gcodePathOrUri.isNullOrBlank() -> readGcodeText(gcodePathOrUri!!)
            !gcodeTextFallback.isNullOrBlank() -> gcodeTextFallback
            else -> null
        }

        if (text.isNullOrBlank()) {
            gcodeText.text = "(No G-code received. Generate/Save G-code before preview.)"
            toast("G-code not loaded")
            return
        }

        loadedGcodeText = text
        gcodeText.text = loadedGcodeText

        simView.post {
            commands.clear()
            commands.addAll(parseToMmCommands(loadedGcodeText))

            simView.resetSimulation()
            currentStep = 0
            lastSX = -1f
            lastSY = -1f

            progressBar.max = commands.size.coerceAtLeast(1)
            gcodeLineInfo.text = "Line: 0 / ${commands.size}"
            updateProgressUI()

            val seconds = (commands.size / 120f) * (16f / 1000f)
            valTime.text = secondsToMMSS(seconds)
        }
    }

    private fun loop() {
        if (!isRunning) return

        val batch = 200 // ✅ increase = faster simulation, reduce if lag
        var i = 0

        while (i < batch && currentStep < commands.size) {
            val c = commands[currentStep]

            val p = simView.mmToScreen(c.xMm, c.yMm)

            if (c.burn && lastSX != -1f) simView.burnLineScreen(lastSX, lastSY, p.x, p.y)
            else if (c.burn) simView.burnPointScreen(p.x, p.y)
            else simView.moveLaserScreen(p.x, p.y)

            lastSX = p.x
            lastSY = p.y

            currentStep++
            i++
        }

        updateProgressUI()

        if (currentStep < commands.size) {
            handler.postDelayed({ loop() }, 16)
        } else {
            isRunning = false
            toast("Simulation complete")
        }
    }

    private fun updateProgressUI() {
        progressBar.progress = currentStep
        val percent = (currentStep * 100 / commands.size.coerceAtLeast(1))
        progressText.text = "$percent%"
        gcodeLineInfo.text = "Line: ${currentStep.coerceAtMost(commands.size)} / ${commands.size}"
    }

    private fun stopAndReset() {
        isRunning = false
        handler.removeCallbacksAndMessages(null)

        simView.resetSimulation()
        currentStep = 0
        lastSX = -1f
        lastSY = -1f
        updateProgressUI()
    }

    private fun parseToMmCommands(gcode: String): ArrayList<Cmd> {
        val xP = Regex("(?i)X([-+]?[0-9]*\\.?[0-9]+)")
        val yP = Regex("(?i)Y([-+]?[0-9]*\\.?[0-9]+)")
        val sP = Regex("(?i)S([0-9]+)")

        var lastX = 0f
        var lastY = 0f
        var lastS = 0

        val out = ArrayList<Cmd>()

        for (line in gcode.lineSequence()) {
            val l = line.trim()
            if (l.isEmpty() || l.startsWith(";")) continue

            val up = l.uppercase(Locale.US)
            val isG0 = up.contains("G0") || up.contains("G00")
            val isG1 = up.contains("G1") || up.contains("G01")
            if (!isG0 && !isG1) continue

            val fX = xP.find(l)?.groupValues?.get(1)?.toFloatOrNull()
            val fY = yP.find(l)?.groupValues?.get(1)?.toFloatOrNull()
            val fS = sP.find(l)?.groupValues?.get(1)?.toIntOrNull()

            val x = fX ?: lastX
            val y = fY ?: lastY
            val s = fS ?: lastS

            val burn = isG1 && s > 0
            out.add(Cmd(x, y, burn, l))

            if (fX != null) lastX = x
            if (fY != null) lastY = y
            if (fS != null) lastS = s
        }

        return out
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    private fun fmt1(v: Float): String = String.format(Locale.US, "%.1f", v)

    private fun secondsToMMSS(seconds: Float): String {
        val total = seconds.roundToInt().coerceAtLeast(0)
        val mm = total / 60
        val ss = total % 60
        return String.format(Locale.US, "%02d:%02d", mm, ss)
    }
}