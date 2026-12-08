package com.dcamera.professional.camera

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.util.Range
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfo

/**
 * Camera2 capability discovery and manual request controls for D.Camera Pro.
 *
 * This class deliberately reports device capabilities instead of assuming that
 * every Android camera supports every manual control.
 */
data class ProCameraCapabilities(
    val cameraId: String,
    val hardwareLevel: Int?,
    val isoRange: Range<Int>?,
    val exposureTimeRangeNs: Range<Long>?,
    val minimumFocusDistanceDiopters: Float,
    val supportsManualSensor: Boolean,
    val supportsManualPostProcessing: Boolean,
    val supportsRaw: Boolean,
    val awbModes: List<Int>,
    val maxDigitalZoom: Float
) {
    val supportsManualFocus: Boolean get() = minimumFocusDistanceDiopters > 0f
    val supportsWhiteBalancePresets: Boolean get() = awbModes.isNotEmpty()
}

data class ExposureBracketFrame(val iso: Int, val exposureTimeNs: Long, val evOffset: Float)

/** Values for a sequential 3/5-frame exposure bracket. Each frame must be
 * applied and captured in sequence by the caller; this does not claim to be
 * a single atomic Camera2 burst. */
object ExposureBracketing {
    fun create(
        capabilities: ProCameraCapabilities,
        baseIso: Int,
        baseExposureTimeNs: Long,
        evOffsets: List<Float> = listOf(-2f, 0f, 2f)
    ): List<ExposureBracketFrame> {
        require(capabilities.supportsManualSensor) { "Exposure bracketing requires manual sensor support." }
        require(evOffsets.size in 3..5) { "Choose three to five bracket frames." }
        require(evOffsets.all { it.isFinite() } && evOffsets.distinct().size == evOffsets.size) {
            "EV offsets must be finite and unique."
        }
        val isoRange = requireNotNull(capabilities.isoRange)
        val timeRange = requireNotNull(capabilities.exposureTimeRangeNs)
        require(baseIso in isoRange && baseExposureTimeNs in timeRange) { "Base exposure is outside the camera range." }

        return evOffsets.map { ev ->
            // Keep ISO fixed and vary shutter time to preserve consistent noise characteristics.
            val scaled = (baseExposureTimeNs.toDouble() * Math.pow(2.0, ev.toDouble()))
                .coerceIn(timeRange.lower.toDouble(), timeRange.upper.toDouble())
                .toLong()
            ExposureBracketFrame(baseIso, scaled, ev)
        }
    }
}

object ProCameraEngine {

    fun discover(context: Context, cameraInfo: CameraInfo): ProCameraCapabilities {
        val cameraId = Camera2CameraInfo.from(cameraInfo).cameraId
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as android.hardware.camera2.CameraManager
        val c = manager.getCameraCharacteristics(cameraId)
        val available = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
            ?: intArrayOf()
        val hardwareLevel = c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)
        val zoom = c.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1f

        return ProCameraCapabilities(
            cameraId = cameraId,
            hardwareLevel = hardwareLevel,
            isoRange = c.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE),
            exposureTimeRangeNs = c.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE),
            minimumFocusDistanceDiopters = c.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f,
            supportsManualSensor = available.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR),
            supportsManualPostProcessing = available.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_POST_PROCESSING),
            supportsRaw = available.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW),
            awbModes = c.get(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES)?.toList() ?: emptyList(),
            maxDigitalZoom = zoom
        )
    }

    /**
     * Apply a fully manual exposure pair. ISO and exposure time are applied
     * together because disabling AE while leaving either value unspecified
     * can produce unexpectedly dark or overexposed frames.
     */
    fun applyManualExposure(camera: Camera, capabilities: ProCameraCapabilities, iso: Int, exposureTimeNs: Long) {
        require(capabilities.supportsManualSensor) { "Manual sensor control is not supported by this camera." }
        val isoRange = requireNotNull(capabilities.isoRange) { "ISO range is unavailable." }
        val timeRange = requireNotNull(capabilities.exposureTimeRangeNs) { "Exposure-time range is unavailable." }
        require(iso in isoRange) { "ISO is outside the camera's supported range." }
        require(exposureTimeNs in timeRange) { "Shutter speed is outside the camera's supported range." }

        val options = CaptureRequestOptions.Builder()
            .setCaptureRequestOption(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
            .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
            .setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, iso)
            .setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, exposureTimeNs)
            .build()
        Camera2CameraControl.from(camera.cameraControl).setCaptureRequestOptions(options)
    }

    fun applyBracketFrame(camera: Camera, capabilities: ProCameraCapabilities, frame: ExposureBracketFrame) =\n        applyManualExposure(camera, capabilities, frame.iso, frame.exposureTimeNs)\n\n    fun restoreAutoExposure(camera: Camera) {
        val options = CaptureRequestOptions.Builder()
            .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON)
            .build()
        Camera2CameraControl.from(camera.cameraControl).setCaptureRequestOptions(options)
    }

    fun applyManualFocus(camera: Camera, capabilities: ProCameraCapabilities, diopters: Float) {
        require(capabilities.supportsManualFocus) { "Manual focus is not supported by this lens." }
        require(diopters.isFinite() && diopters >= 0f && diopters <= capabilities.minimumFocusDistanceDiopters) {
            "Focus distance is outside the lens range."
        }
        val options = CaptureRequestOptions.Builder()
            .setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_OFF)
            .setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, diopters)
            .build()
        Camera2CameraControl.from(camera.cameraControl).setCaptureRequestOptions(options)
    }

    fun restoreAutoFocus(camera: Camera) {
        val options = CaptureRequestOptions.Builder()
            .setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
            .build()
        Camera2CameraControl.from(camera.cameraControl).setCaptureRequestOptions(options)
    }

    fun applyWhiteBalancePreset(camera: Camera, mode: Int, capabilities: ProCameraCapabilities) {
        require(capabilities.awbModes.contains(mode)) { "This white-balance preset is not supported by this camera." }
        val options = CaptureRequestOptions.Builder()
            .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, mode)
            .build()
        Camera2CameraControl.from(camera.cameraControl).setCaptureRequestOptions(options)
    }

    fun whiteBalanceModes(): Map<String, Int> = linkedMapOf(
        "Auto" to CameraMetadata.CONTROL_AWB_MODE_AUTO,
        "Incandescent" to CameraMetadata.CONTROL_AWB_MODE_INCANDESCENT,
        "Fluorescent" to CameraMetadata.CONTROL_AWB_MODE_FLUORESCENT,
        "Daylight" to CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT,
        "Cloudy" to CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT,
        "Shade" to CameraMetadata.CONTROL_AWB_MODE_SHADE
    )
}
