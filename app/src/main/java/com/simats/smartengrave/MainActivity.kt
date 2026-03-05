package com.simats.smartengrave

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.util.Log
import android.util.Patterns
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import com.simats.smartengrave.network.*
import com.simats.smartengrave.ui.SplashParticleView
import com.google.gson.Gson
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.*
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private var isDarkMode = true
    private var resetToken: String? = null
    
    private var selectedImageUri: Uri? = null
    private var selectedGCodeUri: Uri? = null

    private lateinit var splashContent: View
    private lateinit var loginContent: View
    private lateinit var signupContent: View
    private lateinit var forgotPasswordContent: View
    private lateinit var verifyOtpContent: View
    private lateinit var resetPasswordContent: View
    private lateinit var homeContent: View
    private lateinit var commandButtonContainer: View

    private lateinit var recentFilesSection: View
    private lateinit var imageLoadedCard: View
    private lateinit var recentImagePreview: ImageView
    private lateinit var mainImagePreview: ImageView
    private lateinit var recentFileName: TextView
    private lateinit var loadedFileName: TextView
    private lateinit var loadedConnType: TextView
    private lateinit var welcomeText: TextView
    
    private lateinit var btnBluetooth: View
    private lateinit var btnWifi: View
    private lateinit var btnUsb: View
    private lateinit var spinnerPort: Spinner
    private lateinit var btnConnect: Button
    private lateinit var textConnStatus: TextView
    
    private lateinit var editHomeCommand: EditText
    private lateinit var btnHomeSendCommand: ImageButton
    private lateinit var editHomeJogStep: EditText

    private val ACTION_USB_PERMISSION = "com.simats.smartengrave.USB_PERMISSION"
    
    private val selectImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { selectedImageUri = it; selectedGCodeUri = null; updateFileStatusUI(it, isImage = true) }
    }

    private val importGCodeLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { selectedGCodeUri = it; selectedImageUri = null; updateFileStatusUI(it, isImage = false) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val sharedPrefs = getSharedPreferences("AppPrefs", Context.MODE_PRIVATE)
        isDarkMode = sharedPrefs.getBoolean("dark_mode", true)
        AppCompatDelegate.setDefaultNightMode(if (isDarkMode) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO)
        
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)
        
        val mainRoot = findViewById<View>(R.id.main_root)
        ViewCompat.setOnApplyWindowInsetsListener(mainRoot) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        initViews()
        setupAuthListeners()
        setupConnectionUI()
        setupFileImportUI()
        setupTerminalUI()
        setupJogUI()

        val skipSplash = savedInstanceState != null || intent.getBooleanExtra("SKIP_TO_HOME", false)
        if (skipSplash) {
            splashContent.visibility = View.GONE
            val userName = sharedPrefs.getString("user_full_name", null)
            if (userName != null) {
                welcomeText.text = userName
                homeContent.visibility = View.VISIBLE
                homeContent.alpha = 1f
                commandButtonContainer.visibility = View.VISIBLE
            } else {
                loginContent.visibility = View.VISIBLE
                loginContent.alpha = 1f
            }
        } else {
            findViewById<SplashParticleView>(R.id.particle_view).startAnimation()
            Handler(Looper.getMainLooper()).postDelayed({ transition(splashContent, loginContent) }, 2500)
        }
    }

    private fun initViews() {
        splashContent = findViewById(R.id.splash_content)
        loginContent = findViewById(R.id.login_content)
        signupContent = findViewById(R.id.signup_content)
        forgotPasswordContent = findViewById(R.id.forgot_password_content)
        verifyOtpContent = findViewById(R.id.verify_otp_content)
        resetPasswordContent = findViewById(R.id.reset_password_content)
        homeContent = findViewById(R.id.home_content)
        commandButtonContainer = findViewById(R.id.command_button_container)
        welcomeText = findViewById(R.id.welcome_text)
        btnBluetooth = findViewById(R.id.btn_bluetooth)
        btnWifi = findViewById(R.id.btn_wifi)
        btnUsb = findViewById(R.id.btn_usb)
        spinnerPort = findViewById(R.id.spinner_port)
        btnConnect = findViewById(R.id.btn_connect)
        textConnStatus = findViewById(R.id.text_conn_status)
        recentFilesSection = findViewById(R.id.recent_files_section)
        imageLoadedCard = findViewById(R.id.image_loaded_card)
        recentImagePreview = findViewById(R.id.recent_image_preview)
        mainImagePreview = findViewById(R.id.main_image_preview)
        recentFileName = findViewById(R.id.recent_file_name)
        loadedFileName = findViewById(R.id.loaded_file_name)
        loadedConnType = findViewById(R.id.loaded_conn_type)
        editHomeCommand = findViewById(R.id.home_edit_command)
        btnHomeSendCommand = findViewById(R.id.home_btn_send_command)
        editHomeJogStep = findViewById(R.id.home_edit_jog_step)
        
        editHomeJogStep.setText("1.0")
    }

    private fun setupTerminalUI() {
        btnHomeSendCommand.setOnClickListener { performTerminalSend() }
        editHomeCommand.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) { performTerminalSend(); true } else false
        }
    }

    private fun performTerminalSend() {
        val cmd = editHomeCommand.text.toString().trim()
        if (cmd.isNotEmpty() && HardwareManager.isConnected) {
            sendCommandToHardware(cmd); editHomeCommand.text.clear()
            Toast.makeText(this, "Sent: $cmd", Toast.LENGTH_SHORT).show()
        } else if (!HardwareManager.isConnected) {
            Toast.makeText(this, "Link Device First", Toast.LENGTH_SHORT).show()
        }
    }

    private fun setupJogUI() {
        val stepSize = { editHomeJogStep.text.toString().toFloatOrNull() ?: 1.0f }
        findViewById<ImageButton>(R.id.home_btn_up).setOnClickListener { moveManual(0f, stepSize()) }
        findViewById<ImageButton>(R.id.home_btn_down).setOnClickListener { moveManual(0f, -stepSize()) }
        findViewById<ImageButton>(R.id.home_btn_left).setOnClickListener { moveManual(-stepSize(), 0f) }
        findViewById<ImageButton>(R.id.home_btn_right).setOnClickListener { moveManual(stepSize(), 0f) }
        findViewById<ImageButton>(R.id.home_btn_up_left).setOnClickListener { moveManual(-stepSize(), stepSize()) }
        findViewById<ImageButton>(R.id.home_btn_up_right).setOnClickListener { moveManual(stepSize(), stepSize()) }
        findViewById<ImageButton>(R.id.home_btn_down_left).setOnClickListener { moveManual(-stepSize(), -stepSize()) }
        findViewById<ImageButton>(R.id.home_btn_down_right).setOnClickListener { moveManual(stepSize(), -stepSize()) }
        
        findViewById<ImageButton>(R.id.home_btn_home).setOnClickListener { 
            if (HardwareManager.isConnected) {
                sendCommandToHardware("G28\nG90\nG0 X0 Y0 F2000")
                Toast.makeText(this, "Homing Both Axes...", Toast.LENGTH_SHORT).show()
            } else Toast.makeText(this, "Link Device First", Toast.LENGTH_SHORT).show()
        }
        
        findViewById<View>(R.id.home_btn_x_home).setOnClickListener {
            if (HardwareManager.isConnected) {
                sendCommandToHardware("G28 X\nG90\nG0 X0 F2000")
                Toast.makeText(this, "Homing X Axis...", Toast.LENGTH_SHORT).show()
            } else Toast.makeText(this, "Link Device First", Toast.LENGTH_SHORT).show()
        }
        
        findViewById<View>(R.id.home_btn_y_home).setOnClickListener {
            if (HardwareManager.isConnected) {
                sendCommandToHardware("G28 Y\nG90\nG0 Y0 F2000")
                Toast.makeText(this, "Homing Y Axis...", Toast.LENGTH_SHORT).show()
            } else Toast.makeText(this, "Link Device First", Toast.LENGTH_SHORT).show()
        }
    }

    private fun moveManual(dx: Float, dy: Float) {
        if (!HardwareManager.isConnected) {
            Toast.makeText(this, "Link Device First", Toast.LENGTH_SHORT).show()
            return
        }
        val axis = if (dx != 0f && dy != 0f) "X$dx Y$dy" else if (dx != 0f) "X$dx" else "Y$dy"
        sendCommandToHardware("G91\nG1 $axis F2000\nG90")
    }

    private fun sendCommandToHardware(gcode: String) {
        if (HardwareManager.outputStream == null) return
        thread {
            try {
                HardwareManager.outputStream?.write((gcode + "\n").toByteArray())
                HardwareManager.outputStream?.flush()
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this, "Send Error", Toast.LENGTH_SHORT).show() }
            }
        }
    }

    private fun setupAuthListeners() {
        val sharedPrefs = getSharedPreferences("AppPrefs", Context.MODE_PRIVATE)
        
        findViewById<Button>(R.id.sign_in_button).setOnClickListener {
            val etEmail = findViewById<EditText>(R.id.login_email_input)
            val etPass = findViewById<EditText>(R.id.login_password_input)
            val email = etEmail.text.toString().trim()
            val password = etPass.text.toString().trim()
            
            if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                etEmail.error = "Enter a valid email address"
                etEmail.requestFocus()
                return@setOnClickListener
            }
            if (password.length < 6) {
                etPass.error = "Password must be at least 6 characters"
                etPass.requestFocus()
                return@setOnClickListener
            }

            it.isEnabled = false
            (it as Button).text = "SIGNING IN..."
            
            RetrofitClient.instance.login(LoginRequest(email, password)).enqueue(object : Callback<AuthResponse> {
                override fun onResponse(call: Call<AuthResponse>, response: Response<AuthResponse>) {
                    findViewById<Button>(R.id.sign_in_button).isEnabled = true
                    findViewById<Button>(R.id.sign_in_button).text = "SIGN IN"
                    if (response.isSuccessful && response.body()?.status == "success") {
                        val name = response.body()?.user?.full_name ?: "User"
                        sharedPrefs.edit().putString("user_full_name", name).apply()
                        welcomeText.text = name
                        checkInitialPermissions()
                        transition(loginContent, homeContent)
                        commandButtonContainer.visibility = View.VISIBLE
                    } else {
                        val msg = response.body()?.message ?: parseError(response)
                        Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                    }
                }
                override fun onFailure(call: Call<AuthResponse>, t: Throwable) {
                    findViewById<Button>(R.id.sign_in_button).isEnabled = true
                    findViewById<Button>(R.id.sign_in_button).text = "SIGN IN"
                    val errorMsg = if (t.message != null) "Network Error: ${t.message}" else "Server Unreachable"
                    Toast.makeText(this@MainActivity, errorMsg, Toast.LENGTH_LONG).show()
                    Log.e("NetworkError", "Login failed", t)
                }
            })
        }
        
        findViewById<Button>(R.id.create_account_button).setOnClickListener {
            val etName = findViewById<EditText>(R.id.name_input)
            val etEmail = findViewById<EditText>(R.id.signup_email_input)
            val etPass = findViewById<EditText>(R.id.signup_password_input)
            val etConf = findViewById<EditText>(R.id.signup_confirm_password_input)
            
            val name = etName.text.toString().trim()
            val email = etEmail.text.toString().trim()
            val pass = etPass.text.toString().trim()
            val conf = etConf.text.toString().trim()
            
            if (name.isEmpty()) { etName.error = "Name required"; return@setOnClickListener }
            if (email.isEmpty()) { etEmail.error = "Email required"; return@setOnClickListener }
            if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) { etEmail.error = "Invalid email"; return@setOnClickListener }
            if (pass.length < 6) { etPass.error = "Min 6 characters"; return@setOnClickListener }
            if (pass != conf) { etConf.error = "Passwords mismatch"; return@setOnClickListener }
            
            it.isEnabled = false
            (it as Button).text = "CREATING ACCOUNT..."

            RetrofitClient.instance.signup(SignupRequest(name, email, pass, conf)).enqueue(object : Callback<AuthResponse> {
                override fun onResponse(call: Call<AuthResponse>, response: Response<AuthResponse>) {
                    findViewById<Button>(R.id.create_account_button).isEnabled = true
                    findViewById<Button>(R.id.create_account_button).text = "SIGN UP"
                    if (response.isSuccessful && response.body()?.status == "success") {
                        transition(signupContent, loginContent)
                        Toast.makeText(this@MainActivity, "Account created! Please sign in.", Toast.LENGTH_LONG).show()
                    } else {
                        val msg = response.body()?.message ?: parseError(response)
                        Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                    }
                }
                override fun onFailure(call: Call<AuthResponse>, t: Throwable) {
                    findViewById<Button>(R.id.create_account_button).isEnabled = true
                    findViewById<Button>(R.id.create_account_button).text = "SIGN UP"
                    val errorMsg = if (t.message != null) "Network Error: ${t.message}" else "Connection Failed"
                    Toast.makeText(this@MainActivity, errorMsg, Toast.LENGTH_LONG).show()
                    Log.e("NetworkError", "Signup failed", t)
                }
            })
        }
        
        findViewById<TextView>(R.id.sign_up).setOnClickListener { transition(loginContent, signupContent) }
        findViewById<TextView>(R.id.sign_in_link).setOnClickListener { transition(signupContent, loginContent) }
        
        findViewById<TextView>(R.id.forgot_password).setOnClickListener { transition(loginContent, forgotPasswordContent) }
        findViewById<ImageButton>(R.id.forgot_back_button).setOnClickListener { transition(forgotPasswordContent, loginContent) }
        findViewById<ImageButton>(R.id.verify_back_button).setOnClickListener { transition(verifyOtpContent, forgotPasswordContent) }
        findViewById<ImageButton>(R.id.reset_back_button).setOnClickListener { transition(resetPasswordContent, verifyOtpContent) }
        
        findViewById<Button>(R.id.send_otp_button).setOnClickListener {
            val etEmail = findViewById<EditText>(R.id.forgot_email_input)
            val email = etEmail.text.toString().trim()
            if (email.isEmpty()) { etEmail.error = "Email required"; return@setOnClickListener }
            if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) { etEmail.error = "Invalid email"; return@setOnClickListener }
            
            RetrofitClient.instance.forgotPassword(ForgotPasswordRequest(email)).enqueue(object : Callback<BaseResponse> {
                override fun onResponse(call: Call<BaseResponse>, response: Response<BaseResponse>) {
                    if (response.isSuccessful && response.body()?.status == "success") {
                        findViewById<TextView>(R.id.otp_sent_to).text = "Sent to: $email"
                        transition(forgotPasswordContent, verifyOtpContent)
                    } else {
                        val msg = response.body()?.message ?: parseError(response)
                        Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                    }
                }
                override fun onFailure(call: Call<BaseResponse>, t: Throwable) { 
                    val errorMsg = if (t.message != null) "Network Error: ${t.message}" else "Check Connection"
                    Toast.makeText(this@MainActivity, errorMsg, Toast.LENGTH_LONG).show()
                    Log.e("NetworkError", "Forgot password failed", t)
                }
            })
        }

        findViewById<Button>(R.id.verify_otp_button).setOnClickListener {
            val email = findViewById<EditText>(R.id.forgot_email_input).text.toString().trim()
            val otp = findViewById<EditText>(R.id.otp_input).text.toString().trim()
            if (otp.isEmpty()) return@setOnClickListener
            RetrofitClient.instance.verifyOtp(VerifyOtpRequest(email, otp)).enqueue(object : Callback<VerifyOtpResponse> {
                override fun onResponse(call: Call<VerifyOtpResponse>, response: Response<VerifyOtpResponse>) {
                    if (response.isSuccessful && response.body()?.status == "success") {
                        resetToken = response.body()?.reset_token
                        transition(verifyOtpContent, resetPasswordContent)
                    } else {
                        val msg = response.body()?.message ?: parseError(response)
                        Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                    }
                }
                override fun onFailure(call: Call<VerifyOtpResponse>, t: Throwable) {
                    Toast.makeText(this@MainActivity, "Network Error: ${t.message}", Toast.LENGTH_SHORT).show()
                }
            })
        }

        findViewById<Button>(R.id.reset_password_button).setOnClickListener {
            val pass = findViewById<EditText>(R.id.new_password_input).text.toString().trim()
            val conf = findViewById<EditText>(R.id.confirm_password_input_reset).text.toString().trim()
            if (pass.isEmpty() || resetToken == null) return@setOnClickListener
            RetrofitClient.instance.resetPassword(ResetPasswordRequest(resetToken!!, pass, conf)).enqueue(object : Callback<BaseResponse> {
                override fun onResponse(call: Call<BaseResponse>, response: Response<BaseResponse>) {
                    if (response.isSuccessful && response.body()?.status == "success") {
                        Toast.makeText(this@MainActivity, "Password Reset Successful", Toast.LENGTH_SHORT).show()
                        transition(resetPasswordContent, loginContent)
                    } else {
                        val msg = response.body()?.message ?: parseError(response)
                        Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                    }
                }
                override fun onFailure(call: Call<BaseResponse>, t: Throwable) { Toast.makeText(this@MainActivity, "Network Error: ${t.message}", Toast.LENGTH_SHORT).show() }
            })
        }
        
        findViewById<ImageView>(R.id.theme).setOnClickListener {
            isDarkMode = !isDarkMode
            sharedPrefs.edit().putBoolean("dark_mode", isDarkMode).apply()
            AppCompatDelegate.setDefaultNightMode(if (isDarkMode) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO)
            recreate()
        }
        
        findViewById<View>(R.id.logout_button).setOnClickListener {
            sharedPrefs.edit().remove("user_full_name").apply()
            recreate()
        }
    }

    private fun parseError(response: Response<*>): String {
        return try {
            val errorJson = response.errorBody()?.string()
            val errorResponse = Gson().fromJson(errorJson, BaseResponse::class.java)
            errorResponse.message
        } catch (e: Exception) {
            "Request failed: ${response.code()}"
        }
    }

    private fun setupConnectionUI() {
        val connectionBtns = listOf(btnBluetooth, btnWifi, btnUsb)
        connectionBtns.forEach { btn ->
            btn.setOnClickListener {
                connectionBtns.forEach { it.isSelected = false }
                btn.isSelected = true
                HardwareManager.connectionType = when(btn) {
                    btnBluetooth -> "Bluetooth"
                    btnWifi -> "WiFi"
                    else -> "USB"
                }
                updateConnectionButtonColors()
                refreshDeviceList()
            }
        }
        btnBluetooth.isSelected = true
        updateConnectionButtonColors()
        refreshDeviceList()
        
        btnConnect.setOnClickListener {
            if (HardwareManager.isConnected) {
                HardwareManager.disconnect()
                updateHardwareStatusUI()
            } else {
                val selection = spinnerPort.selectedItem?.toString() ?: ""
                if (selection.isNotEmpty() && !selection.startsWith("No ") && !selection.startsWith("Enable ")) {
                    connectToHardware(selection)
                }
            }
        }
        updateHardwareStatusUI()
    }

    private fun updateConnectionButtonColors() {
        val color = ContextCompat.getColor(this, R.color.primary_blue_light)
        val normal = ContextCompat.getColor(this, if (isDarkMode) R.color.card_bg_dark else R.color.white)
        listOf(btnBluetooth, btnWifi, btnUsb).forEach { 
            it.backgroundTintList = ColorStateList.valueOf(if (it.isSelected) color else normal) 
        }
    }

    private fun refreshDeviceList() {
        val list = mutableListOf<String>()
        when (HardwareManager.connectionType) {
            "Bluetooth" -> {
                val adapter = (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
                if (adapter?.isEnabled == true && ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) {
                    adapter.bondedDevices.forEach { list.add("${it.name}\n${it.address}") }
                } else list.add("Enable Bluetooth")
            }
            "USB" -> {
                val prober = UsbSerialProber.getDefaultProber().findAllDrivers(getSystemService(Context.USB_SERVICE) as UsbManager)
                if (prober.isEmpty()) list.add("No USB Devices") 
                else prober.forEach { list.add("USB: ${it.device.productName}") }
            }
            "WiFi" -> list.add("192.168.4.1 (Default)")
        }
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, list)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinnerPort.adapter = adapter
    }

    private fun connectToHardware(selection: String) {
        thread {
            try {
                if (HardwareManager.connectionType == "Bluetooth") {
                    val adapter = (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
                    val device = adapter.getRemoteDevice(selection.substringAfterLast("\n"))
                    val socket = device.createRfcommSocketToServiceRecord(HardwareManager.SPP_UUID)
                    socket.connect()
                    HardwareManager.btSocket = socket
                    HardwareManager.outputStream = socket.outputStream
                    HardwareManager.inputStream = socket.inputStream
                } else if (HardwareManager.connectionType == "WiFi") {
                    val socket = Socket()
                    socket.connect(InetSocketAddress("192.168.4.1", 8888), 3000)
                    HardwareManager.wifiSocket = socket
                    HardwareManager.outputStream = socket.outputStream
                    HardwareManager.inputStream = socket.inputStream
                } else if (HardwareManager.connectionType == "USB") {
                    connectToUsb()
                    return@thread
                }
                
                HardwareManager.isConnected = true
                HardwareManager.deviceName = selection.substringBefore("\n")
                runOnUiThread { updateHardwareStatusUI() }
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this, "Connect Failed", Toast.LENGTH_SHORT).show() }
            }
        }
    }

    private fun connectToUsb() {
        val usbManager = getSystemService(Context.USB_SERVICE) as UsbManager
        val drivers = UsbSerialProber.getDefaultProber().findAllDrivers(usbManager)
        if (drivers.isEmpty()) return
        
        val driver = drivers[0]
        val device = driver.device
        
        if (!usbManager.hasPermission(device)) {
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
            val permissionIntent = PendingIntent.getBroadcast(this, 0, Intent(ACTION_USB_PERMISSION), flags)
            usbManager.requestPermission(device, permissionIntent)
            return
        }
        
        try {
            val connection = usbManager.openDevice(device)
            val port = driver.ports[0]
            port.open(connection)
            port.setParameters(115200, 8, UsbSerialPort.DATABITS_8, UsbSerialPort.STOPBITS_1)
            
            HardwareManager.usbSerialPort = port
            HardwareManager.isConnected = true
            HardwareManager.deviceName = "USB Device"
            
            HardwareManager.outputStream = object : OutputStream() {
                override fun write(b: Int) { port.write(byteArrayOf(b.toByte()), 1000) }
                override fun write(b: ByteArray) { port.write(b, 1000) }
            }
            HardwareManager.inputStream = object : InputStream() {
                override fun read(): Int {
                    val b = ByteArray(1)
                    while (HardwareManager.isConnected) {
                        try {
                            val n = HardwareManager.usbSerialPort?.read(b, 1000) ?: -1
                            if (n > 0) return b[0].toInt() and 0xFF
                            if (n < 0) return -1
                        } catch (e: Exception) { return -1 }
                    }
                    return -1
                }
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    if (len == 0) return 0
                    while (HardwareManager.isConnected) {
                        try {
                            val count = HardwareManager.usbSerialPort?.read(b, 1000) ?: -1
                            if (count > 0) return count
                            if (count < 0) return -1
                        } catch (e: Exception) { return -1 }
                    }
                    return -1
                }
            }
            runOnUiThread { updateHardwareStatusUI() }
        } catch (e: Exception) {
            runOnUiThread { Toast.makeText(this, "USB Error", Toast.LENGTH_SHORT).show() }
        }
    }

    private fun updateHardwareStatusUI() {
        if (HardwareManager.isConnected) {
            textConnStatus.text = "● CONNECTED"
            textConnStatus.setTextColor(ContextCompat.getColor(this, R.color.green_ok))
            btnConnect.text = "DISCONNECT"
            btnConnect.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(this, R.color.error_red))
        } else {
            textConnStatus.text = "○ DISCONNECTED"
            textConnStatus.setTextColor(ContextCompat.getColor(this, R.color.error_red))
            btnConnect.text = "LINK DEVICE"
            btnConnect.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(this, R.color.primary_blue))
        }
    }

    private fun setupFileImportUI() {
        findViewById<Button>(R.id.btn_select_image).setOnClickListener { selectImageLauncher.launch("image/*") }
        findViewById<Button>(R.id.btn_import_gcode).setOnClickListener { importGCodeLauncher.launch("*/*") }
        findViewById<Button>(R.id.next_button).setOnClickListener {
            if (selectedImageUri == null && selectedGCodeUri == null) return@setOnClickListener
            
            val intent = if (selectedImageUri != null) {
                Intent(this, ImageParametersActivity::class.java).apply { putExtra("IMAGE_URI", selectedImageUri.toString()) }
            } else {
                Intent(this, LaserSettingsActivity::class.java).apply { putExtra("GCODE_URI", selectedGCodeUri.toString()) }
            }
            intent.putExtra("CONNECTION_TYPE", HardwareManager.connectionType)
            startActivity(intent)
        }
    }

    private fun updateFileStatusUI(uri: Uri, isImage: Boolean) {
        val fileName = getFileName(uri)
        imageLoadedCard.visibility = View.VISIBLE
        loadedFileName.text = fileName
        loadedConnType.text = if (isImage) "Image" else "G-Code"
        
        if (isImage) {
            mainImagePreview.setImageURI(uri)
            recentImagePreview.setImageURI(uri)
            recentFileName.text = fileName
            recentFilesSection.visibility = View.VISIBLE
        }
    }

    @SuppressLint("Range")
    private fun getFileName(uri: Uri): String {
        var res: String? = null
        if (uri.scheme == "content") {
            contentResolver.query(uri, null, null, null, null).use { cursor ->
                if (cursor != null && cursor.moveToFirst()) {
                    res = cursor.getString(cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME))
                }
            }
        }
        return res ?: uri.path?.substringAfterLast('/') ?: "file"
    }

    private fun transition(from: View, to: View) {
        from.animate().alpha(0f).setDuration(400).withEndAction { from.visibility = View.GONE }.start()
        to.alpha = 0f
        to.visibility = View.VISIBLE
        to.animate().alpha(1f).setDuration(400).start()
    }

    private fun checkInitialPermissions() {
        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.ACCESS_FINE_LOCATION
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        
        val missing = perms.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        
        if (missing.isNotEmpty()) {
            if (ActivityCompat.shouldShowRequestPermissionRationale(this, missing[0])) {
                AlertDialog.Builder(this)
                    .setTitle("Permissions Needed")
                    .setMessage("This app needs Bluetooth and Location permissions to link with your engraving machine.")
                    .setPositiveButton("OK") { _, _ ->
                        ActivityCompat.requestPermissions(this, missing.toTypedArray(), 101)
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            } else {
                ActivityCompat.requestPermissions(this, missing.toTypedArray(), 101)
            }
        }
    }
}
