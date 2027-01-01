package dev.gestureblast.service

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import dev.gestureblast.core.PocketGuard

/** The proximity sensor for a [PocketGuard], on the main thread. Needs no permission. */
class PocketSource(context: Context) : SensorEventListener {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val sensor: Sensor? = sensors.getDefaultSensor(Sensor.TYPE_PROXIMITY)
    private val guard = PocketGuard()
    private var running = false

    val supported get() = sensor != null

    /** Whether the phone seems to be in a pocket. [tMs] is on the clock of [android.os.SystemClock.elapsedRealtime], like the sensors. */
    fun blocks(tMs: Long) = running && guard.blocks(tMs)

    fun start() {
        if (running || !supported) return
        running = sensors.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL, Handler(Looper.getMainLooper()))
    }

    fun stop() {
        if (!running) return
        running = false
        sensors.unregisterListener(this)
        guard.reset()
    }

    override fun onSensorChanged(e: SensorEvent) {
        if (running) guard.onReading(PocketGuard.near(e.values[0], e.sensor.maximumRange), e.timestamp / 1_000_000)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
