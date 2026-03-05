package com.simats.smartengrave

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import com.simats.smartengrave.ui.SimulationView
import java.io.File
import java.util.Locale
import kotlin.concurrent.thread

class MachineControlActivity : AppCompatActivity() {

    private lateinit var simulationView: SimulationView
    private lateinit var progressEngrave: ProgressBar
    private lateinit var valProgress: TextView
    private lateinit var valStatus: TextView

    private lateinit var btnPlay: ImageButton
    private lateinit var btnPause: ImageButton
    private lateinit var btnStop: ImageButton
    private lateinit var qualitySeek: SeekBar

    private lateinit var wX: TextView
    private lateinit var wY: TextView
    private lateinit var wZ: TextView
    private lateinit var mX: TextView
    private lateinit var mY: TextView
    private lateinit var mZ: TextView

    private lateinit var editJogStep: EditText
    private lateinit var btnStepInc: Button
    private lateinit var btnStepDec: Button
    
    private lateinit var btnUp: ImageButton
    private lateinit var btnDown: ImageButton
    private lateinit var btnLeft: ImageButton
    private lateinit var btnRight: ImageButton
    private lateinit var btnUpLeft: ImageButton
    private lateinit var btnUpRight: ImageButton
    private lateinit var btnDownLeft: ImageButton
    private lateinit var btnDownRight: ImageButton
    private lateinit var btnOrigin: ImageButton
    
    private lateinit var btnXHome: Button
    private lateinit var btnYHome: Button
    private lateinit var btnZeroX: Button
    private lateinit var btnZeroY: Button
    private lateinit var btnZeroAll: Button

    private lateinit var textLog: TextView
    private lateinit var logScroll: ScrollView
    private lateinit var editCommand: EditText
    private lateinit var btnSendCommand: ImageButton

    private var isPlaying = false
    private var isPaused = false
    private var currentStep = 0

    private data class Cmd(
        val xMm: Float,
        val yMm: Float,
        val burn: Boolean,
        val rawGcode: String
    )

    private val commands = ArrayList<Cmd>()
    private var lastSX = -1f
    private var lastSY = -1f

    private var material: String = "Wood"
    private var quality: Int = 50
    private var gcodePath: String? = null
    private var gcodeTextFallback: String? = null
    private var targetW: Float = 100f
    private var targetH: Float = 100f
    private var imageUriString: String? = null

    // Coordinates
    private var wPosX = 0f
    private var wPosY = 0f
    private var wPosZ = 0f
    private var mPosX = 0f
    private var mPosY = 0f
    private var mPosZ = 0f
    
    // Offsets (Work Coordinate Offset)
    private var wcoX = 0f
    private var wcoY = 0f
    private var wcoZ = 0f

    private var isActive = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_machine_control)

        bindViews()
        readIntent()
        setupUi()
        loadSourceImageIntoSimulation()

        simulationView.post { loadCommands() }
        
        startStatusListener()
    }

    override fun onDestroy() {
        super.onDestroy()
        isActive = false
    }

    private fun bindViews() {
        simulationView = findViewById(R.id.simulationView)
        progressEngrave = findViewById(R.id.progress_engrave)
        valProgress = findViewById(R.id.val_progress)
        valStatus = findViewById(R.id.val_status)

        btnPlay = findViewById(R.id.btn_engrave_play)
        btnPause = findViewById(R.id.btn_engrave_pause)
        btnStop = findViewById(R.id.btn_engrave_stop)
        qualitySeek = findViewById(R.id.qualitySeek)

        wX = findViewById(R.id.val_x)
        wY = findViewById(R.id.val_y)
        wZ = findViewById(R.id.val_z)
        mX = findViewById(R.id.mval_x)
        mY = findViewById(R.id.mval_y)
        mZ = findViewById(R.id.mval_z)

        editJogStep = findViewById(R.id.edit_jog_step)
        btnStepInc = findViewById(R.id.btn_step_inc)
        btnStepDec = findViewById(R.id.btn_step_dec)
        
        btnUp = findViewById(R.id.btn_up)
        btnDown = findViewById(R.id.btn_down)
        btnLeft = findViewById(R.id.btn_left)
        btnRight = findViewById(R.id.btn_right)
        btnUpLeft = findViewById(R.id.btn_up_left)
        btnUpRight = findViewById(R.id.btn_up_right)
        btnDownLeft = findViewById(R.id.btn_down_left)
        btnDownRight = findViewById(R.id.btn_down_right)
        btnOrigin = findViewById(R.id.btn_origin)
        
        btnXHome = findViewById(R.id.btn_x_home)
        btnYHome = findViewById(R.id.btn_y_home)
        btnZeroX = findViewById(R.id.btn_zero_x)
        btnZeroY = findViewById(R.id.btn_zero_y)
        btnZeroAll = findViewById(R.id.btn_zero_all)

        textLog = findViewById(R.id.text_log_output)
        logScroll = findViewById(R.id.log_scroll)
        editCommand = findViewById(R.id.edit_command)
        btnSendCommand = findViewById(R.id.btn_send_command)
    }

    private fun readIntent() {
        material = intent.getStringExtra(Keys.MATERIAL) ?: "Wood"
        quality = intent.getIntExtra(Keys.QUALITY, 50)

        gcodePath = intent.getStringExtra(Keys.GCODE_FILE_PATH)
        gcodeTextFallback = intent.getStringExtra(Keys.GCODE_TEXT)

        targetW = intent.getFloatExtra(Keys.WIDTH, 100f)
        targetH = intent.getFloatExtra(Keys.HEIGHT, 100f)
        imageUriString = intent.getStringExtra(Keys.IMAGE_URI)

        simulationView.setMaterial(material)
        simulationView.setBurnQuality(quality)
        simulationView.setWorkArea(targetW, targetH, 20f)

        qualitySeek.progress = quality
    }

    private fun setupUi() {
        valStatus.text = "CONNECTED: ${HardwareManager.deviceName}"
        updatePositionUI()

        btnPlay.setOnClickListener { startJob() }
        btnPause.setOnClickListener { togglePause() }
        btnStop.setOnClickListener { stopJob() }

        val getStep = { editJogStep.text.toString().toFloatOrNull() ?: 10f }
        
        btnStepInc.setOnClickListener {
            val s = getStep()
            val next = if (s < 1f) s + 0.1f else if (s < 10f) s + 1f else s + 10f
            editJogStep.setText(String.format(Locale.US, "%.1f", next))
        }
        
        btnStepDec.setOnClickListener {
            val s = getStep()
            val next = if (s <= 0.1f) 0.1f else if (s <= 1f) s - 0.1f else if (s <= 10f) s - 1f else s - 10f
            editJogStep.setText(String.format(Locale.US, "%.1f", next))
        }
        
        btnUp.setOnClickListener { jog(0f, getStep()) }
        btnDown.setOnClickListener { jog(0f, -getStep()) }
        btnLeft.setOnClickListener { jog(-getStep(), 0f) }
        btnRight.setOnClickListener { jog(getStep(), 0f) }
        
        btnUpLeft.setOnClickListener { jog(-getStep(), getStep()) }
        btnUpRight.setOnClickListener { jog(getStep(), getStep()) }
        btnDownLeft.setOnClickListener { jog(-getStep(), -getStep()) }
        btnDownRight.setOnClickListener { jog(getStep(), -getStep()) }

        btnOrigin.setOnClickListener {
            sendGcode("G90\nG0 X0 Y0")
            log("> Move to Work Origin")
        }

        btnXHome.setOnClickListener {
            sendGcode("$22 X\nG90\nG0 X0") 
            log("> Homing X")
        }

        btnYHome.setOnClickListener {
            sendGcode("$22 Y\nG90\nG0 Y0")
            log("> Homing Y")
        }
        
        btnZeroX.setOnClickListener { sendGcode("G10 L20 P1 X0") }
        btnZeroY.setOnClickListener { sendGcode("G10 L20 P1 Y0") }
        btnZeroAll.setOnClickListener { sendGcode("G10 L20 P1 X0 Y0 Z0") }

        btnSendCommand.setOnClickListener {
            val cmd = editCommand.text.toString().trim()
            if (cmd.isNotEmpty()) {
                sendGcode(cmd)
                log("> $cmd")
                editCommand.text.clear()
            }
        }

        findViewById<Button>(R.id.btn_new_job).setOnClickListener {
            stopJob()
            val i = Intent(this, MainActivity::class.java)
            i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            i.putExtra("SKIP_TO_HOME", true)
            startActivity(i)
            finish()
        }
        
        findViewById<Button>(R.id.btn_export_data).setOnClickListener {
             val text = when {
                !gcodePath.isNullOrBlank() -> runCatching { File(gcodePath!!).readText() }.getOrNull()
                !gcodeTextFallback.isNullOrBlank() -> gcodeTextFallback
                else -> null
            }
            if (text != null) {
                val uri = GcodeStorage.saveToDownloads(this, text)
                if (uri != null) Toast.makeText(this, "Exported to Downloads", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun startJob() {
        if (commands.isEmpty()) {
            Toast.makeText(this, "No G-code loaded", Toast.LENGTH_SHORT).show()
            return
        }
        if (isPlaying && !isPaused) return
        
        if (isPaused) {
            isPaused = false
            valStatus.text = "STREAMING"
            return
        }

        isPlaying = true
        isPaused = false
        currentStep = 0
        lastSX = -1f
        lastSY = -1f

        progressEngrave.progress = 0
        simulationView.resetSimulation()
        valStatus.text = "STREAMING"
        log("> Starting Job...")

        thread {
            val reader = HardwareManager.inputStream?.bufferedReader()

            while (currentStep < commands.size && isPlaying) {
                if (isPaused) {
                    Thread.sleep(50)
                    continue
                }

                val cmd = commands[currentStep]
                sendGcodeRaw(cmd.rawGcode)

                // Wait for controller ack
                while (isPlaying) {
                    val response = try { reader?.readLine() } catch(e: Exception) { null }
                    if (response == null) break
                    
                    if (response.startsWith("<")) {
                        parseGrblStatus(response)
                        continue
                    }
                    
                    if (response.contains("ok", true)) {
                        runOnUiThread {
                            val p = simulationView.mmToScreen(cmd.xMm, cmd.yMm)

                            if (cmd.burn && lastSX != -1f) {
                                simulationView.burnLine(lastSX, lastSY, p.x, p.y)
                            } else if (cmd.burn) {
                                simulationView.burnPoint(p.x, p.y)
                            } else {
                                simulationView.moveLaser(p.x, p.y)
                            }

                            lastSX = p.x
                            lastSY = p.y

                            currentStep++
                            progressEngrave.progress = currentStep
                            valPercent()
                        }
                        break
                    } else if (response.contains("error", true)) {
                        runOnUiThread { log("! GRBL $response") }
                        break
                    }
                }
            }

            runOnUiThread {
                isPlaying = false
                valStatus.text = "FINISHED"
                log("> Job Complete")
            }
        }
    }

    private fun togglePause() {
        isPaused = !isPaused
        valStatus.text = if (isPaused) "PAUSED" else "STREAMING"
        if (isPaused) sendGcodeRaw("!") else sendGcodeRaw("~")
    }

    private fun stopJob() {
        isPlaying = false
        isPaused = false
        sendGcodeRaw("\u0018") // GRBL Reset (Soft reset)
        Thread.sleep(100)
        sendGcode("M5\nG0 X0 Y0")
        valStatus.text = "STOPPED"
        log("> Job Stopped")
    }

    private fun jog(dx: Float, dy: Float) {
        if (isPlaying) return
        sendGcode("G91\nG1 X$dx Y$dy F3000\nG90")
    }

    private fun sendGcode(gcode: String) {
        thread { sendGcodeRaw(gcode) }
    }

    private fun sendGcodeRaw(gcode: String) {
        try {
            val out = HardwareManager.outputStream
            if (out != null) {
                out.write((gcode.trim() + "\n").toByteArray())
                out.flush()
            }
        } catch (e: Exception) {
            Log.e("Hardware", "Send error", e)
        }
    }

    private fun startStatusListener() {
        thread {
            val reader = HardwareManager.inputStream?.bufferedReader()
            while (isActive) {
                try {
                    val line = reader?.readLine() ?: break
                    if (line.startsWith("<") && line.endsWith(">")) {
                        parseGrblStatus(line)
                    } else if (line.isNotEmpty()) {
                        runOnUiThread { 
                            if (!line.contains("ok", true)) log("< $line") 
                        }
                    }
                } catch (e: Exception) { break }
            }
        }
        
        // Status Polling
        thread {
            while (isActive) {
                if (HardwareManager.isConnected) {
                    sendGcodeRaw("?")
                }
                Thread.sleep(if (isPlaying) 1000 else 400)
            }
        }
    }

    private fun parseGrblStatus(line: String) {
        val clean = line.trim().removePrefix("<").removeSuffix(">")
        val parts = clean.split("|")
        
        // State is first part
        val state = parts[0]
        
        for (i in 1 until parts.size) {
            val part = parts[i]
            when {
                part.startsWith("WCO:") -> {
                    val coords = part.substring(4).split(",")
                    if (coords.size >= 3) {
                        wcoX = coords[0].toFloatOrNull() ?: wcoX
                        wcoY = coords[1].toFloatOrNull() ?: wcoY
                        wcoZ = coords[2].toFloatOrNull() ?: wcoZ
                    }
                }
                part.startsWith("WPos:") -> {
                    val coords = part.substring(5).split(",")
                    if (coords.size >= 3) {
                        wPosX = coords[0].toFloatOrNull() ?: wPosX
                        wPosY = coords[1].toFloatOrNull() ?: wPosY
                        wPosZ = coords[2].toFloatOrNull() ?: wPosZ
                        // Calculate MPos: MPos = WPos + WCO
                        mPosX = wPosX + wcoX
                        mPosY = wPosY + wcoY
                        mPosZ = wPosZ + wcoZ
                    }
                }
                part.startsWith("MPos:") -> {
                    val coords = part.substring(5).split(",")
                    if (coords.size >= 3) {
                        mPosX = coords[0].toFloatOrNull() ?: mPosX
                        mPosY = coords[1].toFloatOrNull() ?: mPosY
                        mPosZ = coords[2].toFloatOrNull() ?: mPosZ
                        // Calculate WPos: WPos = MPos - WCO
                        wPosX = mPosX - wcoX
                        wPosY = mPosY - wcoY
                        wPosZ = mPosZ - wcoZ
                    }
                }
            }
        }
        runOnUiThread { 
            updatePositionUI() 
            if (!isPlaying) valStatus.text = state.uppercase()
        }
    }

    private fun updatePositionUI() {
        wX.text = "X: ${fmt(wPosX)}"
        wY.text = "Y: ${fmt(wPosY)}"
        wZ.text = "Z: ${fmt(wPosZ)}"

        mX.text = "X: ${fmt(mPosX)}"
        mY.text = "Y: ${fmt(mPosY)}"
        mZ.text = "Z: ${fmt(mPosZ)}"
    }

    private fun loadCommands() {
        val text = when {
            !gcodePath.isNullOrBlank() -> runCatching { File(gcodePath!!).readText() }.getOrNull()
            !gcodeTextFallback.isNullOrBlank() -> gcodeTextFallback
            else -> null
        }

        if (text.isNullOrBlank()) {
            log("> No G-code received")
            return
        }

        thread {
            val parsed = parseToMmCommands(text)
            runOnUiThread {
                commands.clear()
                commands.addAll(parsed)
                progressEngrave.max = commands.size.coerceAtLeast(1)
                log("> Loaded ${commands.size} commands")
            }
        }
    }

    private fun parseToMmCommands(gcode: String): List<Cmd> {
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

    private fun loadSourceImageIntoSimulation() {
        val uriStr = imageUriString ?: return
        try {
            contentResolver.openInputStream(Uri.parse(uriStr))?.use {
                simulationView.setSourceImage(BitmapFactory.decodeStream(it))
            }
        } catch (_: Exception) {}
    }

    private fun valPercent() {
        val p = if (commands.isEmpty()) 0 else (currentStep * 100 / commands.size)
        valProgress.text = "$p%"
    }

    private fun log(msg: String) {
        textLog.append("\n$msg")
        logScroll.post { logScroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun fmt(v: Float) = String.format(Locale.US, "%.2f", v)
}