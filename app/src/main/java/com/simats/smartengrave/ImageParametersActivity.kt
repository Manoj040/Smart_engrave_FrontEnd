package com.simats.smartengrave

import android.content.Intent
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat

class ImageParametersActivity : AppCompatActivity() {

    private lateinit var previewImage: ImageView
    private lateinit var brightnessSeek: SeekBar
    private lateinit var contrastSeek: SeekBar
    private lateinit var qualitySeek: SeekBar
    private lateinit var bwSwitch: SwitchCompat
    private lateinit var invertSwitch: SwitchCompat
    private lateinit var mirrorSwitch: SwitchCompat
    private lateinit var valBrightness: TextView
    private lateinit var valContrast: TextView
    private lateinit var valQuality: TextView
    
    private lateinit var btnHoriz: Button
    private lateinit var btnVert: Button
    private lateinit var btnDiag: Button
    private lateinit var btnBi: Button
    
    private var currentImageUri: Uri? = null
    private var connectionType: String? = null
    private var brightnessValue = 50
    private var contrastValue = 50
    private var qualityValue = 0
    private var isBwMode = false
    private var isInvertMode = false
    private var isMirrorMode = false
    private var selectedDirection = "Horizontal"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_image_parameters)
        
        initViews()
        loadIntentData()
        setupListeners()
        applyTheme()
        applyFilters() // Apply initial filters
    }
    
    private fun initViews() {
        previewImage = findViewById(R.id.preview_image)
        brightnessSeek = findViewById(R.id.seek_brightness)
        contrastSeek = findViewById(R.id.seek_contrast)
        qualitySeek = findViewById(R.id.seek_quality)
        bwSwitch = findViewById(R.id.switch_bw)
        invertSwitch = findViewById(R.id.switch_invert)
        mirrorSwitch = findViewById(R.id.switch_mirror)
        valBrightness = findViewById(R.id.val_brightness)
        valContrast = findViewById(R.id.val_contrast)
        valQuality = findViewById(R.id.val_quality)
        btnHoriz = findViewById(R.id.btn_dir_horiz)
        btnVert = findViewById(R.id.btn_dir_vert)
        btnDiag = findViewById(R.id.btn_dir_diag)
        btnBi = findViewById(R.id.btn_dir_bi)
    }

    private fun loadIntentData() {
        intent.getStringExtra(Keys.IMAGE_URI)?.let {
            currentImageUri = Uri.parse(it)
            previewImage.setImageURI(currentImageUri)
        }
        connectionType = intent.getStringExtra(Keys.CONNECTION_TYPE)
    }
    
    private fun setupListeners() {
        brightnessSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) {
                brightnessValue = p
                valBrightness.text = "$p%"
                applyFilters()
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        
        contrastSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) {
                contrastValue = p
                valContrast.text = "$p%"
                applyFilters()
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })

        qualitySeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) {
                qualityValue = p
                valQuality.text = "$p%"
                applyFilters()
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        
        bwSwitch.setOnCheckedChangeListener { _, isChecked -> 
            isBwMode = isChecked
            applyFilters()
        }
        
        invertSwitch.setOnCheckedChangeListener { _, isChecked -> 
            isInvertMode = isChecked
            applyFilters()
        }

        mirrorSwitch.setOnCheckedChangeListener { _, isChecked ->
            isMirrorMode = isChecked
            applyFilters()
        }
        
        val dirButtons = listOf(btnHoriz, btnVert, btnDiag, btnBi)
        dirButtons.forEach { btn ->
            btn.setOnClickListener {
                selectedDirection = btn.text.toString()
                dirButtons.forEach { b -> 
                    b.setBackgroundResource(R.drawable.home_card_bg)
                    b.setTextColor(ContextCompat.getColor(this, R.color.text_grey))
                }
                btn.setBackgroundResource(R.drawable.btn_direction_bg)
                btn.setTextColor(ContextCompat.getColor(this, R.color.white))
            }
        }
        btnHoriz.performClick()
        
        findViewById<Button>(R.id.btn_back).setOnClickListener { finish() }
        
        findViewById<Button>(R.id.btn_next).setOnClickListener {
             val intent = Intent(this, LaserSettingsActivity::class.java).apply {
                 putExtra(Keys.IMAGE_URI, currentImageUri?.toString())
                 putExtra(Keys.IS_INVERTED, isInvertMode)
                 putExtra(Keys.IS_MIRRORED, isMirrorMode)
                 putExtra(Keys.BRIGHTNESS, brightnessValue)
                 putExtra(Keys.CONTRAST, contrastValue)
                 putExtra(Keys.QUALITY, qualityValue)
                 putExtra(Keys.IS_BW, isBwMode)
                 putExtra(Keys.DIRECTION, selectedDirection)
                 putExtra(Keys.CONNECTION_TYPE, connectionType)
             }
             startActivity(intent)
        }
    }
    
    private fun applyFilters() {
        if (currentImageUri == null) return
        val matrix = ColorMatrix()
        
        // Brightness + Quality (Darkness)
        // Quality increases darkness by subtracting from brightness
        val bright = (brightnessValue - 50) * 2f 
        val darknessFactor = qualityValue * -2.55f // Subtracting up to 255
        val finalBrightness = bright + darknessFactor
        
        matrix.postConcat(ColorMatrix(floatArrayOf(
            1f, 0f, 0f, 0f, finalBrightness,
            0f, 1f, 0f, 0f, finalBrightness,
            0f, 0f, 1f, 0f, finalBrightness,
            0f, 0f, 0f, 1f, 0f
        )))
        
        // Contrast
        val scale = 1f + ((contrastValue - 50) / 100f)
        val translate = (-.5f * scale + .5f) * 255f
        matrix.postConcat(ColorMatrix(floatArrayOf(
            scale, 0f, 0f, 0f, translate,
            0f, scale, 0f, 0f, translate,
            0f, 0f, scale, 0f, translate,
            0f, 0f, 0f, 1f, 0f
        )))
        
        if (isBwMode) {
            val bwMatrix = ColorMatrix()
            bwMatrix.setSaturation(0f)
            matrix.postConcat(bwMatrix)
        }
        
        if (isInvertMode) {
            matrix.postConcat(ColorMatrix(floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f
            )))
        }

        previewImage.colorFilter = ColorMatrixColorFilter(matrix)

        // Mirroring
        previewImage.scaleX = if (isMirrorMode) -1f else 1f
    }

    private fun applyTheme() {
        val isDark = getSharedPreferences("AppPrefs", MODE_PRIVATE).getBoolean("dark_mode", true)
        findViewById<View>(R.id.root_layout).setBackgroundColor(ContextCompat.getColor(this, if (isDark) R.color.bg_dark else R.color.bg_light))
    }
}
