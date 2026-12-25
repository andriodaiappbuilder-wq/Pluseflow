package com.example.device

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Display
import android.view.Surface
import com.example.data.GestureType
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.sqrt

class GestureSensorEngine(context: Context) : SensorEventListener {

    private val appContext = context.applicationContext
    private val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val accelerometer: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val displayManager = appContext.getSystemService(DisplayManager::class.java)

    private var sensitivity: Float = 1.0f
    private var lastTriggerMs: Long = 0L
    private var tiltStartMs: Long = 0L
    private var isRegistered = false

    private val _detectedGesture = MutableSharedFlow<GestureType>(extraBufferCapacity = 4)
    val detectedGesture: SharedFlow<GestureType> = _detectedGesture.asSharedFlow()

    private val _tiltNormalized = MutableStateFlow(0f)
    val tiltNormalized: StateFlow<Float> = _tiltNormalized.asStateFlow()

    val hasAccelerometer: Boolean get() = accelerometer != null

    fun setSensitivity(value: Double) {
        sensitivity = value.toFloat().coerceIn(0.5f, 2.0f)
    }

    fun start() {
        if (isRegistered || accelerometer == null || sensorManager == null) return
        sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI)
        isRegistered = true
    }

    fun stop() {
        if (!isRegistered || sensorManager == null) return
        sensorManager.unregisterListener(this)
        isRegistered = false
    }

    fun pulseHaptic() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.vibrate(
                    VibrationEffect.createOneShot(45L, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                val v = appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v?.vibrate(VibrationEffect.createOneShot(45L, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    v?.vibrate(45L)
                }
            }
        } catch (_: Exception) {
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type != Sensor.TYPE_ACCELEROMETER) return
        val rawX = event.values[0]
        val rawY = event.values[1]
        val rawZ = event.values[2]

        // Remap horizontal axis using DisplayManager per platform guidance
        val rotation = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        val mappedX = when (rotation) {
            Surface.ROTATION_90 -> -rawY
            Surface.ROTATION_180 -> -rawX
            Surface.ROTATION_270 -> rawY
            else -> rawX
        }
        _tiltNormalized.value = (mappedX / SensorManager.GRAVITY_EARTH).coerceIn(-1f, 1f)

        val now = System.currentTimeMillis()
        if (now - lastTriggerMs < 1400L) return

        // 1. Shake detection (magnitude delta from gravity)
        val gForce = sqrt(rawX * rawX + rawY * rawY + rawZ * rawZ) / SensorManager.GRAVITY_EARTH
        val shakeThreshold = (2.15f / sensitivity).coerceIn(1.35f, 3.0f)
        if (gForce > shakeThreshold) {
            lastTriggerMs = now
            tiltStartMs = 0L
            pulseHaptic()
            _detectedGesture.tryEmit(GestureType.SHAKE)
            return
        }

        // 2. Sustained Tilt Left detection
        val tiltThreshold = (6.4f / sensitivity).coerceIn(4.2f, 8.2f)
        if (mappedX > tiltThreshold) {
            if (tiltStartMs == 0L) {
                tiltStartMs = now
            } else if (now - tiltStartMs > 380L) {
                lastTriggerMs = now
                tiltStartMs = 0L
                pulseHaptic()
                _detectedGesture.tryEmit(GestureType.TILT_LEFT)
            }
        } else {
            tiltStartMs = 0L
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
