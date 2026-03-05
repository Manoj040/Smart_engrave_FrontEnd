package com.simats.smartengrave

object Keys {
    const val MATERIAL = "MATERIAL"
    const val QUALITY = "QUALITY"
    const val WIDTH = "WIDTH"
    const val HEIGHT = "HEIGHT"
    const val OFFSET_X = "OFFSET_X"
    const val OFFSET_Y = "OFFSET_Y"
    const val SPEED = "SPEED"
    const val DIRECTION = "DIRECTION"
    
    const val BRIGHTNESS = "BRIGHTNESS"
    const val CONTRAST = "CONTRAST"
    const val IS_BW = "IS_BW"
    const val IS_INVERTED = "IS_INVERTED"
    const val IS_MIRRORED = "IS_MIRRORED"
    const val CONNECTION_TYPE = "CONNECTION_TYPE"

    // Image & Gcode inputs
    const val IMAGE_URI = "IMAGE_URI"
    const val GCODE_FILE_PATH = "GCODE_FILE_PATH" // can be file path or content://
    const val GCODE_TEXT = "GCODE_TEXT"            // fallback if you don't have a saved file
}
