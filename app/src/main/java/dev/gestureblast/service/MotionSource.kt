package dev.gestureblast.service

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import dev.gestureblast.core.MotionSample
import dev.gestureblast.core.Vec

/** The motion sensors as one stream, about 50 samples a second, on the main thread. Needs no permission. */
class MotionSource(context: Context, private val onSample: (MotionSample) -> Unit) : SensorEventListener {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val linear: Sensor? = sensors.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
    private val gyro: Sensor? = sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private var acc: Vec? = null

    val supported get() = linear != null && gyro != null

    var running = false
        private set

    fun start() {
        if (running || !supported) return
        running = true
        acc = null
        val main = Handler(Looper.getMainLooper())
        sensors.registerListener(this, linear, SensorManager.SENSOR_DELAY_GAME, main)
        sensors.registerListener(this, gyro, SensorManager.SENSOR_DELAY_GAME, main)
    }

    fun stop() {
        if (!running) return
        running = false
        sensors.unregisterListener(this)
    }

    override fun onSensorChanged(e: SensorEvent) {
        if (!running) return
        val v = Vec(e.values[0], e.values[1], e.values[2])
        if (e.sensor.type == Sensor.TYPE_LINEAR_ACCELERATION) {
            acc = v
        } else {
            // One sample for each reading of the gyroscope, with the newest acceleration.
            acc?.let { onSample(MotionSample(e.timestamp / 1_000_000, it, v)) }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
