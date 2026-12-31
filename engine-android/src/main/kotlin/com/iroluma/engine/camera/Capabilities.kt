@file:androidx.annotation.OptIn(ExperimentalCamera2Interop::class)

package com.iroluma.engine.camera

import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics as C
import android.hardware.camera2.CameraMetadata as M
import android.hardware.camera2.params.ColorSpaceTransform
import android.util.SizeF
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.video.Quality
import androidx.camera.video.Recorder
import androidx.camera.core.DynamicRange
import com.iroluma.core.camera.CameraCapabilities
import com.iroluma.core.camera.LensOption
import com.iroluma.core.model.*
import com.iroluma.core.render.PixelSize
import kotlin.math.hypot
import kotlin.math.roundToInt

internal val VideoResolution.quality: Quality
    get() = when (this) { VideoResolution.HD720 -> Quality.HD; VideoResolution.FHD1080 -> Quality.FHD; VideoResolution.UHD4K -> Quality.UHD }

/** Étalonnage du capteur nécessaire au réglage en kelvins. */
internal class SensorCalibration(
    val matrix1: DoubleArray, val kelvin1: Double, val matrix2: DoubleArray, val kelvin2: Double,
    val forward1: DoubleArray, val forward2: DoubleArray,
)

/** Lit sur le matériel ce qui est réellement réglable. Rien n'est supposé. */
internal object CapabilityReader {
    private val RATES = listOf(24, 25, 30, 60)

    fun id(info: CameraInfo): String = Camera2CameraInfo.from(info).cameraId

    fun lens(info: CameraInfo): LensOption? {
        val c = Camera2CameraInfo.from(info)
        val facing = when (info.lensFacing) { CameraSelector.LENS_FACING_BACK -> LensFacing.BACK; CameraSelector.LENS_FACING_FRONT -> LensFacing.FRONT; else -> return null }
        val focal = c.getCameraCharacteristic(C.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull()
        val size: SizeF? = c.getCameraCharacteristic(C.SENSOR_INFO_PHYSICAL_SIZE)
        val eq = if (focal != null && size != null && size.width > 0) (focal * 43.27f / hypot(size.width, size.height)).roundToInt() else null
        return LensOption(c.cameraId, facing, eq)
    }

    fun read(info: CameraInfo, lenses: List<LensOption>): CameraCapabilities {
        val c = Camera2CameraInfo.from(info)
        val flags = c.getCameraCharacteristic(C.REQUEST_AVAILABLE_CAPABILITIES) ?: intArrayOf()
        val manualSensor = M.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR in flags
        val manualPost = M.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_POST_PROCESSING in flags
        val video = Recorder.getVideoCapabilities(info)
        val supported = video.getSupportedQualities(DynamicRange.SDR)
        val map = c.getCameraCharacteristic(C.SCALER_STREAM_CONFIGURATION_MAP)
        val ranges = c.getCameraCharacteristic(C.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)?.toList().orEmpty()

        val rates = VideoResolution.entries.filter { it.quality in supported }.associateWith { res ->
            // Durée d'image minimale annoncée par le capteur pour les tailles de cette définition.
            val sizes = map?.getOutputSizes(SurfaceTexture::class.java).orEmpty().filter { minOf(it.width, it.height) == res.shortSide }
            val minNs = sizes.minOfOrNull { map!!.getOutputMinFrameDuration(ImageFormat.PRIVATE, it).takeIf { d -> d > 0 } ?: 33_333_333L } ?: 33_333_333L
            RATES.filter { f -> ranges.any { it.lower == f && it.upper == f } && minNs <= 1_000_000_000L / f + 400_000 }
                // Un capteur sans plage fixe garde au moins sa cadence maximale courante.
                .ifEmpty { listOfNotNull(ranges.map { it.upper }.filter { it <= 30 }.maxOrNull()) }
        }.filterValues { it.isNotEmpty() }

        val awb = c.getCameraCharacteristic(C.CONTROL_AWB_AVAILABLE_MODES) ?: intArrayOf()
        val ev = info.exposureState
        val zoom = info.zoomState.value
        val focusMin = c.getCameraCharacteristic(C.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
        return CameraCapabilities(
            photoSizes = CameraCapabilities.photoSizes(map?.getOutputSizes(ImageFormat.JPEG).orEmpty().map { PixelSize(it.width, it.height) }),
            lenses = lenses,
            zoomMin = zoom?.minZoomRatio ?: 1f, zoomMax = zoom?.maxZoomRatio ?: 1f,
            evMin = ev.exposureCompensationRange.lower * ev.exposureCompensationStep.toFloat(),
            evMax = ev.exposureCompensationRange.upper * ev.exposureCompensationStep.toFloat(),
            evStep = if (ev.isExposureCompensationSupported) ev.exposureCompensationStep.toFloat() else 0f,
            frameRates = rates,
            isoRange = if (manualSensor) c.getCameraCharacteristic(C.SENSOR_INFO_SENSITIVITY_RANGE)?.let { it.lower..it.upper } else null,
            shutterRangeNs = if (manualSensor) c.getCameraCharacteristic(C.SENSOR_INFO_EXPOSURE_TIME_RANGE)?.let { it.lower..it.upper } else null,
            kelvin = manualPost && calibration(info) != null,
            whiteBalances = WhiteBalance.entries.filter { awbMode(it) in awb },
            manualFocus = manualSensor && focusMin > 0f,
            stabilization = video.isStabilizationSupported,
            focusMetering = (c.getCameraCharacteristic(C.CONTROL_MAX_REGIONS_AF) ?: 0) > 0 || (c.getCameraCharacteristic(C.CONTROL_MAX_REGIONS_AE) ?: 0) > 0,
        )
    }

    /** Plage AE la plus serrée atteignant cette cadence : fixe si possible. */
    fun fpsRange(info: CameraInfo, fps: Int): android.util.Range<Int>? =
        Camera2CameraInfo.from(info).getCameraCharacteristic(C.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)?.filter { it.upper == fps }?.maxByOrNull { it.lower }

    fun awbMode(w: WhiteBalance): Int = when (w) {
        WhiteBalance.AUTO -> M.CONTROL_AWB_MODE_AUTO
        WhiteBalance.TUNGSTEN -> M.CONTROL_AWB_MODE_INCANDESCENT
        WhiteBalance.FLUORESCENT -> M.CONTROL_AWB_MODE_FLUORESCENT
        WhiteBalance.DAYLIGHT -> M.CONTROL_AWB_MODE_DAYLIGHT
        WhiteBalance.CLOUDY -> M.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT
        WhiteBalance.SHADE -> M.CONTROL_AWB_MODE_SHADE
    }

    /** Réglage le plus proche de cet objectif, et si ses distances sont en mètres. */
    fun focusScale(context: android.content.Context, id: String): Pair<Float?, Boolean> = try {
        val c = context.getSystemService(android.hardware.camera2.CameraManager::class.java).getCameraCharacteristics(id)
        c.get(C.LENS_INFO_MINIMUM_FOCUS_DISTANCE) to ((c.get(C.LENS_INFO_FOCUS_DISTANCE_CALIBRATION) ?: 0) != M.LENS_INFO_FOCUS_DISTANCE_CALIBRATION_UNCALIBRATED)
    } catch (e: Exception) { null to false }

    fun minFocusDistance(info: CameraInfo): Float = Camera2CameraInfo.from(info).getCameraCharacteristic(C.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f

    fun calibration(info: CameraInfo): SensorCalibration? {
        val c = Camera2CameraInfo.from(info)
        val m1 = c.getCameraCharacteristic(C.SENSOR_COLOR_TRANSFORM1)?.rows() ?: return null
        val f1 = c.getCameraCharacteristic(C.SENSOR_FORWARD_MATRIX1)?.rows() ?: return null
        val k1 = illuminant(c.getCameraCharacteristic(C.SENSOR_REFERENCE_ILLUMINANT1)) ?: return null
        val m2 = c.getCameraCharacteristic(C.SENSOR_COLOR_TRANSFORM2)?.rows() ?: m1
        val f2 = c.getCameraCharacteristic(C.SENSOR_FORWARD_MATRIX2)?.rows() ?: f1
        val k2 = illuminant(c.getCameraCharacteristic(C.SENSOR_REFERENCE_ILLUMINANT2)?.toInt()) ?: k1
        if (m1.all { it == 0.0 } || f1.all { it == 0.0 }) return null
        return SensorCalibration(m1, k1, m2, k2, f1, f2)
    }

    private fun ColorSpaceTransform.rows() = DoubleArray(9) { getElement(it % 3, it / 3).toDouble() }

    private fun illuminant(v: Int?): Double? = when (v) {
        M.SENSOR_REFERENCE_ILLUMINANT1_TUNGSTEN, M.SENSOR_REFERENCE_ILLUMINANT1_STANDARD_A -> 2856.0
        M.SENSOR_REFERENCE_ILLUMINANT1_ISO_STUDIO_TUNGSTEN -> 3200.0
        M.SENSOR_REFERENCE_ILLUMINANT1_FLUORESCENT, M.SENSOR_REFERENCE_ILLUMINANT1_COOL_WHITE_FLUORESCENT -> 4200.0
        M.SENSOR_REFERENCE_ILLUMINANT1_D50, M.SENSOR_REFERENCE_ILLUMINANT1_STANDARD_B -> 5000.0
        M.SENSOR_REFERENCE_ILLUMINANT1_D55, M.SENSOR_REFERENCE_ILLUMINANT1_DAYLIGHT, M.SENSOR_REFERENCE_ILLUMINANT1_FINE_WEATHER -> 5500.0
        M.SENSOR_REFERENCE_ILLUMINANT1_D65, M.SENSOR_REFERENCE_ILLUMINANT1_STANDARD_C, M.SENSOR_REFERENCE_ILLUMINANT1_CLOUDY_WEATHER -> 6504.0
        M.SENSOR_REFERENCE_ILLUMINANT1_D75, M.SENSOR_REFERENCE_ILLUMINANT1_SHADE -> 7504.0
        else -> null
    }
}
