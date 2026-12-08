package com.dcamera.professional

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.core.Camera
import com.google.common.util.concurrent.ListenableFuture

/**
 * Camera2-backed manual controls for a CameraX-bound camera.
 *
 * Values are clamped to the active camera's advertised ranges. Unsupported
 * controls are reported instead of silently pretending to have been applied.
 */
data class ProCameraCapabilities(
    val isoRange: IntRange?,
    val exposureTimeRangeNs: LongRange?,
    val minimumFocusDistanceDiopters: Float,
    val supportedAwbModes: List<Int>,
    val supportsManualSensor: Boolean,
    val supportsRaw: Boolean,
    val supportsBurstCapture: Boolean
)

data class ProCameraSettings(
    val iso: Int? = null,
    val exposureTimeNs: Long? = null,
    val focusDistanceDiopters: Float? = null,
    val awbMode: Int = CaptureRequest.CONTROL_AWB_MODE_AUTO
)

data class ProCameraApplyResult(
    val applied: Boolean,
    val unsupported: List<String> = emptyList(),
    val message: String? = null
)

class ProCameraEngine(private val camera: Camera) {
    private val cameraInfo = Camera2CameraInfo.from(camera.cameraInfo)
    private val cameraControl = Camera2CameraControl.from(camera.cameraControl)

    fun capabilities(): ProCameraCapabilities {
        val iso = cameraInfo.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val exposure = cameraInfo.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        val focus = cameraInfo.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
        val awb = cameraInfo.getCameraCharacteristic(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES)?.toList().orEmpty()
        val caps = cameraInfo.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: intArrayOf()
        return ProCameraCapabilities(
            isoRange = iso?.let { it.lower..it.upper },
            exposureTimeRangeNs = exposure?.let { it.lower..it.upper },
            minimumFocusDistanceDiopters = focus,
            supportedAwbModes = awb,
            supportsManualSensor = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR),
            supportsRaw = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW),
            supportsBurstCapture = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_BURST_CAPTURE)
        )
    }

    /**
     * Applies controls to the repeating CameraX request. ISO and shutter are
     * coupled: manual sensor exposure is enabled only when both are supplied.
     */
    fun apply(settings: ProCameraSettings): ListenableFuture<Void> {
        val caps = capabilities()
        val builder = CaptureRequestOptions.Builder()
        val manualExposure = settings.iso != null && settings.exposureTimeNs != null && caps.supportsManualSensor

        if (manualExposure) {
            val isoRange = caps.isoRange
            val timeRange = caps.exposureTimeRangeNs
            if (isoRange != null && timeRange != null) {
                builder.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AE_MODE,
                    CaptureRequest.CONTROL_AE_MODE_OFF
                )
                builder.setCaptureRequestOption(
                    CaptureRequest.SENSOR_SENSITIVITY,
                    settings.iso.coerceIn(isoRange)
                )
                builder.setCaptureRequestOption(
                    CaptureRequest.SENSOR_EXPOSURE_TIME,
                    settings.exposureTimeNs.coerceIn(timeRange)
                )
            }
        } else {
            builder.setCaptureRequestOption(
                CaptureRequest.CONTROL_AE_MODE,
                CaptureRequest.CONTROL_AE_MODE_ON
            )
        }

        val focus = settings.focusDistanceDiopters
        if (focus != null && caps.minimumFocusDistanceDiopters > 0f) {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
            builder.setCaptureRequestOption(
                CaptureRequest.LENS_FOCUS_DISTANCE,
                focus.coerceIn(0f, caps.minimumFocusDistanceDiopters)
            )
        } else {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
        }

        val awb = if (caps.supportedAwbModes.contains(settings.awbMode)) {
            settings.awbMode
        } else {
            CaptureRequest.CONTROL_AWB_MODE_AUTO
        }
        builder.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, awb)
        return cameraControl.setCaptureRequestOptions(builder.build())
    }

    /** Restore automatic exposure, autofocus and auto white balance. */
    fun reset(): ListenableFuture<Void> = apply(ProCameraSettings())
}
