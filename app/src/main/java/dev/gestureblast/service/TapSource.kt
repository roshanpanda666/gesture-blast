package dev.gestureblast.service

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import dev.gestureblast.core.Vec

/**
 * The raw accelerometer on the main thread, as fast as Android gives it without a permission: 200
 * readings a second. A tap is over in a few hundredths of a second.
 */
class TapSource(context: Context, private val onSample: (tMs: Long, acc: Vec) -> Unit) : SensorEventListener {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val sensor: Sensor? = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    val supported get() = sensor != null

    private var running = false

    fun start() {
        if (running || !supported) return
        running = sensors.registerListener(this, sensor, PERIOD_US, Handler(Looper.getMainLooper()))
    }

    fun stop() {
        if (!running) return
        running = false
        sensors.unregisterListener(this)
    }

    override fun onSensorChanged(e: SensorEvent) {
        if (!running) return
        val t = e.timestamp / 1_000_000
        val acc = Vec(e.values[0], e.values[1], e.values[2])
        TapLog.sample(t, acc)
        onSample(t, acc)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private companion object {
        const val PERIOD_US = 5000
    }
}
