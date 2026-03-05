package com.simats.smartengrave

import android.content.ContentValues
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.simats.smartengrave.ui.SimulationView
import java.io.File
import java.util.Locale

class OfflineSimulationActivity : AppCompatActivity() {

    private lateinit var simulationView: SimulationView
    private lateinit var progressEngrave: ProgressBar
    private lateinit var valProgress: TextView
    private lateinit var valStatus: TextView
    private lateinit var btnPlay: ImageButton
    private lateinit var btnPause: ImageButton
    private lateinit var btnStop: ImageButton
    private lateinit var textLog: TextView
    private lateinit var logScroll: ScrollView

    private var isPlaying = false
    private var isPaused = false
    private var currentStep = 0
    private val handler = Handler(Looper.getMainLooper())

    private data class EngraveCommand(val x: Float, val y: Float, val burn: Boolean, val gcode: String)
    private val commands = ArrayList<EngraveCommand>()

    private var simScale = 1.0f
    private var simOffsetX = 0f
    private var simOffsetY = 0f
    private var targetWidth = 100f
    private var targetHeight = 100f
    private var lastSimX = -1f
    private var lastSimY = -1f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_offline_simulation)

        initViews()
        setupExportButton()     // ✅ export setup
        loadJobData()
        setupListeners()
        applyTheme()
    }

    private fun initViews() {
        simulationView = findViewById(R.id.simulation_view_offline)
        progressEngrave = findViewById(R.id.progress_offline)
        valProgress = findViewById(R.id.val_progress_offline)
        valStatus = findViewById(R.id.val_status_offline)
        btnPlay = findViewById(R.id.btn_offline_play)
        btnPause = findViewById(R.id.btn_offline_pause)
        btnStop = findViewById(R.id.btn_offline_stop)
        textLog = findViewById(R.id.text_log_offline)
        logScroll = findViewById(R.id.log_scroll_offline)
    }

    // ✅ Export button click handler
    private fun setupExportButton() {
        val btnExport = findViewById<Button?>(R.id.btn_export_offline)
        btnExport?.setOnClickListener {
            val path = intent.getStringExtra("GCODE_FILE_PATH")
            if (path.isNullOrBlank()) {
                Toast.makeText(this, "G-code file path not found", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val file = File(path)
            if (!file.exists()) {
                Toast.makeText(this, "G-code file not found", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            exportTextAsNc(file.readText())
        }
    }

    // ✅ MUST be outside onCreate (class function)
    private fun exportTextAsNc(gcode: String) {
        try {
            val fileName = "SmartEngrave_${System.currentTimeMillis()}.nc"

            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }

            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri == null) {
                Toast.makeText(this, "Export failed: Unable to create file", Toast.LENGTH_SHORT).show()
                return
            }

            contentResolver.openOutputStream(uri)?.use { out ->
                out.write(gcode.toByteArray())
                out.flush()
            }

            Toast.makeText(this, "Exported to Downloads: $fileName", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(this, "Export error: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun loadJobData() {
        val material = intent.getStringExtra("MATERIAL") ?: "Wood"
        val gcodeFilePath = intent.getStringExtra("GCODE_FILE_PATH")
        val quality = intent.getIntExtra("QUALITY", 50)
        targetWidth = intent.getFloatExtra("WIDTH", 100f)
        targetHeight = intent.getFloatExtra("HEIGHT", 100f)

        simulationView.setMaterial(material)
        simulationView.setBurnQuality(quality)

        if (gcodeFilePath.isNullOrBlank()) {
            logToConsole("Error: No G-Code path provided")
            return
        }

        val file = File(gcodeFilePath)
        if (!file.exists()) {
            logToConsole("Error: G-Code file not found at $gcodeFilePath")
            return
        }

        parseGCode(file.readText())
    }

    private fun parseGCode(gcode: String) {
        val lines = gcode.split("\n")
        val xP = Regex("(?i)X([-+]?[0-9]*\\.?[0-9]+)")
        val yP = Regex("(?i)Y([-+]?[0-9]*\\.?[0-9]+)")
        val sP = Regex("(?i)S([0-9]+)")

        simulationView.post {
            val viewW = simulationView.width.toFloat()
            val viewH = simulationView.height.toFloat()
            if (viewW == 0f || viewH == 0f) {
                handler.postDelayed({ parseGCode(gcode) }, 100)
                return@post
            }

            val gW = targetWidth.coerceAtLeast(1f)
            val gH = targetHeight.coerceAtLeast(1f)
            simScale = minOf((viewW - 60f) / gW, (viewH - 60f) / gH)
            simOffsetX = (viewW - gW * simScale) / 2f
            simOffsetY = (viewH - gH * simScale) / 2f

            var lastX = 0f
            var lastY = 0f
            var lastS = 0
            commands.clear()

            for (line in lines) {
                val l = line.trim()
                if (l.isEmpty() || l.startsWith(";")) continue

                val fX = xP.find(l)?.groupValues?.get(1)?.toFloatOrNull()
                val fY = yP.find(l)?.groupValues?.get(1)?.toFloatOrNull()
                val fS = sP.find(l)?.groupValues?.get(1)?.toIntOrNull()

                val curX = fX ?: lastX
                val curY = fY ?: lastY
                val curS = fS ?: lastS

                // Screen coordinates (invert Y)
                val sX = curX * simScale + simOffsetX
                val sY = viewH - (curY * simScale + simOffsetY)

                val isG1 = l.uppercase(Locale.US).contains("G1")
                val isBurn = isG1 && curS > 0

                commands.add(EngraveCommand(sX, sY, isBurn, l))

                if (fX != null) lastX = curX
                if (fY != null) lastY = curY
                if (fS != null) lastS = curS
            }

            progressEngrave.max = commands.size.coerceAtLeast(1)
            logToConsole("Loaded ${commands.size} commands. Scale: ${String.format(Locale.US, "%.2f", simScale)}")
        }
    }

    private fun setupListeners() {
        btnPlay.setOnClickListener { startSimulation() }

        btnPause.setOnClickListener {
            isPaused = !isPaused
            valStatus.text = if (isPaused) "PAUSED" else "RUNNING"
            if (!isPaused && isPlaying) runLoop()
        }

        btnStop.setOnClickListener { stopSimulation() }

        findViewById<Button>(R.id.btn_offline_back).setOnClickListener { finish() }
    }

    private fun startSimulation() {
        if (isPlaying && !isPaused) return

        if (isPaused) {
            isPaused = false
            valStatus.text = "RUNNING"
            runLoop()
            return
        }

        isPlaying = true
        isPaused = false
        currentStep = 0
        lastSimX = -1f
        lastSimY = -1f
        simulationView.resetSimulation()
        valStatus.text = "RUNNING"
        runLoop()
    }

    private fun runLoop() {
        if (!isPlaying || isPaused) return

        val speedup = 100
        var i = 0
        while (i < speedup && currentStep < commands.size) {
            val c = commands[currentStep]
            updateSim(c)
            currentStep++
            i++
        }

        progressEngrave.progress = currentStep
        valProgress.text = "${(currentStep * 100 / commands.size.coerceAtLeast(1))}%"

        if (currentStep < commands.size) {
            handler.postDelayed({ runLoop() }, 1)
        } else {
            isPlaying = false
            valStatus.text = "COMPLETE"
            logToConsole("Simulation Finished")
        }
    }

    private fun updateSim(c: EngraveCommand) {
        if (c.burn && lastSimX != -1f) {
            simulationView.burnLine(lastSimX, lastSimY, c.x, c.y)
        } else if (c.burn) {
            simulationView.burnPoint(c.x, c.y)
        } else {
            simulationView.moveLaser(c.x, c.y)
        }
        lastSimX = c.x
        lastSimY = c.y
    }

    private fun stopSimulation() {
        isPlaying = false
        isPaused = false
        currentStep = 0
        valStatus.text = "IDLE"
        simulationView.resetSimulation()
        progressEngrave.progress = 0
        valProgress.text = "0%"
    }

    private fun logToConsole(msg: String) {
        textLog.text = "${textLog.text}\n> $msg"
        logScroll.post { logScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun applyTheme() {
        val isDark = getSharedPreferences("AppPrefs", MODE_PRIVATE).getBoolean("dark_mode", true)
        findViewById<View>(R.id.root_offline).setBackgroundColor(
            ContextCompat.getColor(this, if (isDark) R.color.bg_dark else R.color.bg_light)
        )
    }
}