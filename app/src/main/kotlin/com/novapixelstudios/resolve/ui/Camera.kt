package com.novapixelstudios.resolve.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.Image
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import android.util.Size
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

fun Context.hasCamera(): Boolean = packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
fun Context.mayUse(permission: String): Boolean = ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

/** Takes a picture with the camera that is on the page. */
@Stable
class Shutter {
    internal var camera: Camera? = null

    /** The picture as a JPEG, or null when the camera did not give one. */
    suspend fun take(): ByteArray? = withTimeoutOrNull(5000) { camera?.take() }
}

/**
 * What the back camera sees, in whatever shape [modifier] gives it. The camera is only open while this can be seen.
 *
 * With [onCode] it also looks for codes. [onFail] is called when there is no camera, or it does not open.
 */
@Composable
fun Viewfinder(modifier: Modifier = Modifier, shutter: Shutter? = null, onCode: ((String) -> Unit)? = null, onFail: () -> Unit) {
    val context = LocalContext.current
    val seen by rememberUpdatedState(onCode)
    val fail by rememberUpdatedState(onFail)
    val reads = onCode != null
    var view by remember { mutableStateOf<TextureView?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    LifecycleResumeEffect(view, reads) {
        val open = view?.let { v -> v.surfaceTexture?.let { Camera(context, it, if (reads) ({ text -> seen?.invoke(text) }) else null) { fail() } } }
        camera = open
        shutter?.camera = open
        view?.let { open?.fit(it) }
        open?.open()
        onPauseOrDispose {
            shutter?.camera = null
            camera = null
            open?.close()
        }
    }
    AndroidView(
        factory = { here ->
            TextureView(here).also { made ->
                made.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) { view = made }
                    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) { camera?.fit(made) }
                    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean { view = null; return true }
                    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                }
            }
        },
        modifier = modifier,
    )
}

/**
 * The back camera, from open to closed. Everything about it happens on its own thread, and what it finds is told on the
 * main one.
 *
 * Two small jobs, a code and one picture, do not need a camera library, so this talks to Android's own.
 */
internal class Camera(context: Context, private val texture: SurfaceTexture, private val reads: ((String) -> Unit)?, private val fails: () -> Unit) {
    private val manager = context.getSystemService(CameraManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val thread = HandlerThread("camera").apply { start() }
    private val hand = Handler(thread.looper)
    private val id: String?
    private val shown: Size

    /** How far the sensor is turned in the phone, and how far the screen is. */
    private val sensor: Int
    private var turned = 0
    private val pages: ImageReader
    private val codes = Codes()

    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var opening = false
    @Volatile private var closed = false

    init {
        val all = quietly { manager.cameraIdList.mapNotNull { id -> quietly { id to manager.getCameraCharacteristics(id) } } }.orEmpty()
        val best = all.firstOrNull { it.second[CameraCharacteristics.LENS_FACING] == CameraMetadata.LENS_FACING_BACK } ?: all.firstOrNull()
        val sizes = best?.second?.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        id = best?.first
        sensor = best?.second?.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        shown = near(sizes?.getOutputSizes(SurfaceTexture::class.java), 1280)
        val format = if (reads != null) ImageFormat.YUV_420_888 else ImageFormat.JPEG
        val page = near(sizes?.getOutputSizes(format), if (reads != null) 1280 else 1920)
        pages = ImageReader.newInstance(page.width, page.height, format, 2)
        if (reads != null) pages.setOnImageAvailableListener({ quietly { it.acquireLatestImage() }?.use(::read) }, hand)
    }

    /** The size that is closest to [long] on its long side. Four to three is the whole picture, the others are cut. */
    private fun near(sizes: Array<Size>?, long: Int): Size =
        sizes?.minByOrNull { abs(max(it.width, it.height) - long) + if (it.width * 3 == it.height * 4) 0 else 500 } ?: Size(1280, 960)

    /** Opens it. Whoever draws this has asked for the permission first. */
    @SuppressLint("MissingPermission")
    fun open() {
        val id = id ?: return fail()
        opening = true
        val asked = quietly {
            manager.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    opening = false
                    device = camera
                    if (closed) end() else start(camera)
                }

                override fun onDisconnected(camera: CameraDevice) = gone(camera)
                override fun onError(camera: CameraDevice, error: Int) { gone(camera); fail() }
            }, hand)
        }
        if (asked == null) { opening = false; fail() }
    }

    private fun gone(camera: CameraDevice) {
        opening = false
        quietly { camera.close() }
        device = null
        session = null
        if (closed) end()
    }

    private fun start(camera: CameraDevice) {
        texture.setDefaultBufferSize(shown.width, shown.height)
        val face = Surface(texture)
        val ready = object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(made: CameraCaptureSession) {
                if (closed) return
                session = made
                quietly {
                    val look = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
                    look.addTarget(face)
                    if (reads != null) look.addTarget(pages.surface)
                    look.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                    made.setRepeatingRequest(look.build(), null, hand)
                } ?: fail()
            }

            override fun onConfigureFailed(made: CameraCaptureSession) = fail()
        }
        val asked = quietly {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                camera.createCaptureSession(SessionConfiguration(SessionConfiguration.SESSION_REGULAR, listOf(OutputConfiguration(face), OutputConfiguration(pages.surface)), hand::post, ready))
            } else @Suppress("DEPRECATION") camera.createCaptureSession(listOf(face, pages.surface), ready, hand)
        }
        if (asked == null) fail()
    }

    private fun read(image: Image) {
        if (closed) return
        val text = codes.read(image) ?: return
        main.post { if (!closed) reads?.invoke(text) }
    }

    suspend fun take(): ByteArray? = suspendCancellableCoroutine { waits ->
        fun give(bytes: ByteArray?) { if (waits.isActive) waits.resume(bytes) }
        hand.post {
            val camera = device
            val on = session
            if (camera == null || on == null) return@post give(null)
            val asked = quietly {
                pages.setOnImageAvailableListener({ from ->
                    give(quietly { from.acquireLatestImage() }?.use { image -> image.planes[0].buffer.let { b -> ByteArray(b.remaining()).also(b::get) } })
                }, hand)
                val still = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
                still.addTarget(pages.surface)
                still.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                still.set(CaptureRequest.JPEG_ORIENTATION, (sensor - turned * 90 + 360) % 360)
                still.set(CaptureRequest.JPEG_QUALITY, 90.toByte())
                on.capture(still.build(), null, hand)
            }
            if (asked == null) give(null)
        }
    }

    /** Fills [view] with the picture, upright, and lets what does not fit fall off. */
    fun fit(view: TextureView) {
        val w = view.width.toFloat()
        val h = view.height.toFloat()
        if (w == 0f || h == 0f) return
        turned = view.display?.rotation ?: Surface.ROTATION_0
        // Android turns the picture for a phone that is held upright. Every other way is up to us.
        val (pw, ph) = if (sensor % 180 == 90) shown.height.toFloat() to shown.width.toFloat() else shown.width.toFloat() to shown.height.toFloat()
        val lies = turned % 2 == 1
        val scale = if (lies) max(h / pw, w / ph) else max(w / pw, h / ph)
        view.setTransform(
            Matrix().apply {
                setRectToRect(RectF(0f, 0f, w, h), RectF((w - pw) / 2, (h - ph) / 2, (w + pw) / 2, (h + ph) / 2), Matrix.ScaleToFit.FILL)
                postScale(scale, scale, w / 2, h / 2)
                postRotate(-90f * turned, w / 2, h / 2)
            },
        )
    }

    fun close() {
        closed = true
        // A camera that is still opening closes itself once it is there. Otherwise it would stay on.
        hand.post { if (!opening) end() }
    }

    private fun end() {
        quietly { session?.close() }
        quietly { device?.close() }
        session = null
        device = null
        quietly { pages.close() }
        thread.quitSafely()
    }

    private fun fail() { main.post { if (!closed) fails() } }

    /** Another app can take the camera away at any moment, and then every call to it throws. */
    private fun <T> quietly(work: () -> T): T? = try {
        work()
    } catch (e: CameraAccessException) {
        Log.w("RESOLVE", "The camera did not do it", e)
        null
    } catch (e: IllegalStateException) {
        Log.w("RESOLVE", "The camera is gone", e)
        null
    } catch (e: IllegalArgumentException) {
        Log.w("RESOLVE", "The camera can not do it", e)
        null
    } catch (e: SecurityException) {
        Log.w("RESOLVE", "The camera is not allowed", e)
        null
    }
}

/** Reads the codes that things come with, and writes the ones that can be printed. */
internal class Codes {
    private val reader = MultiFormatReader().apply { setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to KINDS, DecodeHintType.TRY_HARDER to true)) }
    private var looks = 0

    /** The text of the code in the middle of [image], or null. */
    fun read(image: Image): String? {
        val light = image.planes[0]
        val bytes = ByteArray(light.buffer.remaining()).also(light.buffer::get)
        return read(bytes, light.rowStride, image.width, image.height)
    }

    /**
     * One look at the middle of a picture. [bytes] is how light every point is, in rows of [row].
     *
     * Every look is another one: the lines on a pack can only be read along, so half of them are turned, and in a dark room
     * the grain is worse than the size, so half of them take four points as one.
     */
    fun read(bytes: ByteArray, row: Int, width: Int, height: Int): String? {
        val turned = looks % 2 == 1
        val small = looks % 4 >= 2
        looks++
        val side = min(width, height)
        val from = (height - side) / 2 * row + (width - side) / 2
        val n = if (small) side / 2 else side
        val middle = ByteArray(n * n)
        for (y in 0 until n) for (x in 0 until n) {
            val light = if (small) {
                val i = from + 2 * y * row + 2 * x
                ((bytes[i].toInt() and 255) + (bytes[i + 1].toInt() and 255) + (bytes[i + row].toInt() and 255) + (bytes[i + row + 1].toInt() and 255)) / 4
            } else bytes[from + y * row + x].toInt()
            middle[if (turned) x * n + (n - 1 - y) else y * n + x] = light.toByte()
        }
        return try {
            reader.decodeWithState(BinaryBitmap(HybridBinarizer(PlanarYUVLuminanceSource(middle, n, n, 0, 0, n, n, false)))).text.takeIf { it.isNotBlank() }
        } catch (_: ReaderException) {
            null
        } finally {
            reader.reset()
        }
    }

    companion object {
        private val KINDS = listOf(
            BarcodeFormat.QR_CODE, BarcodeFormat.AZTEC, BarcodeFormat.DATA_MATRIX, BarcodeFormat.EAN_13, BarcodeFormat.EAN_8,
            BarcodeFormat.UPC_A, BarcodeFormat.UPC_E, BarcodeFormat.CODE_128, BarcodeFormat.CODE_39,
        )

        /** A square code with [text] in it, dark on light. It still reads with a coffee stain on it. */
        fun write(text: String, side: Int, dark: Int, light: Int): Bitmap {
            val dots = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, side, side, mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.Q))
            return createBitmap(side, side).apply { setPixels(IntArray(side * side) { if (dots[it % side, it / side]) dark else light }, 0, side, 0, 0, side, side) }
        }
    }
}

const val CAMERA = Manifest.permission.CAMERA
const val MICROPHONE = Manifest.permission.RECORD_AUDIO
