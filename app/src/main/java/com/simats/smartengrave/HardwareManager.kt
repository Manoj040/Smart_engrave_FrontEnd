package com.simats.smartengrave

import android.bluetooth.BluetoothSocket
import com.hoho.android.usbserial.driver.UsbSerialPort
import java.io.InputStream
import java.io.OutputStream
import java.net.Socket
import java.util.*

object HardwareManager {
    var isConnected = false
    var connectionType = "USB"
    var deviceName = ""
    
    var outputStream: OutputStream? = null
    var inputStream: InputStream? = null
    
    // Connection specific handles
    var btSocket: BluetoothSocket? = null
    var wifiSocket: Socket? = null
    var usbSerialPort: UsbSerialPort? = null
    
    val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    fun disconnect() {
        try {
            outputStream?.close()
            inputStream?.close()
            btSocket?.close()
            wifiSocket?.close()
            usbSerialPort?.close()
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            outputStream = null
            inputStream = null
            btSocket = null
            wifiSocket = null
            usbSerialPort = null
            isConnected = false
            deviceName = ""
        }
    }
}
