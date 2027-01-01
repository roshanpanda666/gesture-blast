package dev.gestureblast.service

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler

/** Follows the flashlight, so that a toggle is right even if something else switched it. */
class Torch(context: Context, private val handler: Handler) {
    private val cameras = context.getSystemService(CameraManager::class.java)
    private var on = false
    private val id: String? by lazy { runCatching { findFlash() }.getOrNull() }

    private val callback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == id) on = enabled
        }
    }

    fun start() = cameras.registerTorchCallback(callback, handler)

    fun stop() = cameras.unregisterTorchCallback(callback)

    /** Returns what went wrong, or null. */
    fun toggle(): String? {
        val camera = id ?: return "This phone has no flashlight"
        return runCatching { cameras.setTorchMode(camera, !on) }
            .fold({ null }, { "The flashlight is not available, the camera may be in use" })
    }

    private fun findFlash(): String? {
        val withFlash = cameras.cameraIdList.filter {
            cameras.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
        return withFlash.find {
            cameras.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) ==
                CameraCharacteristics.LENS_FACING_BACK
        } ?: withFlash.firstOrNull()
    }
}
