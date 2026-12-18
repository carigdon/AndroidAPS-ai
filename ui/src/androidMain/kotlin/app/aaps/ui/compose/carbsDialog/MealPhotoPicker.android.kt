package app.aaps.ui.compose.carbsDialog

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

private const val MAX_SIDE_PX = 1024
private const val JPEG_QUALITY = 80

/**
 * Android: the system camera (through the app's existing FileProvider, into the cache folder) and the system
 * photo picker. The photo is shrunk and re-encoded before it leaves the phone, which also drops its location
 * and other metadata. The cached photo is overwritten by the next one and never kept anywhere else.
 */
@Composable
internal actual fun rememberMealPhotoPicker(
    onPhoto: (ByteArray) -> Unit,
    onError: (String) -> Unit
): MealPhotoPicker? {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentOnPhoto by rememberUpdatedState(onPhoto)
    val currentOnError by rememberUpdatedState(onError)

    val photoUri: Uri? = remember {
        runCatching {
            val file = File(context.cacheDir, "meal_estimator_photo.jpg")
            FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        }.getOrNull()
    }

    fun load(uri: Uri) {
        scope.launch {
            val jpeg = withContext(Dispatchers.IO) { runCatching { shrinkToJpeg(context, uri) }.getOrNull() }
            if (jpeg != null) currentOnPhoto(jpeg) else currentOnError("Couldn't read that photo.")
        }
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        if (saved && photoUri != null) load(photoUri)
    }
    fun launchCamera() {
        if (photoUri == null) return currentOnError("The camera isn't available here. Pick a photo instead.")
        runCatching { camera.launch(photoUri) }.onFailure { currentOnError("No camera app found. Pick a photo instead.") }
    }
    // AAPS declares the camera permission (for QR codes), so Android asks for it before the camera opens.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCamera() else currentOnError("Camera permission was not given. Pick a photo instead.")
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) load(uri)
    }

    return remember(camera, permission, gallery) {
        MealPhotoPicker(
            takePhoto = {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) launchCamera()
                else permission.launch(Manifest.permission.CAMERA)
            },
            pickPhoto = {
                runCatching { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    .onFailure { currentOnError("The photo picker isn't available.") }
            }
        )
    }
}

/** Decodes [uri] upright, scales the longest side down to [MAX_SIDE_PX] and re-encodes as JPEG. */
private fun shrinkToJpeg(context: Context, uri: Uri): ByteArray {
    val source = ImageDecoder.createSource(context.contentResolver, uri)
    val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        val longest = max(info.size.width, info.size.height)
        if (longest > MAX_SIDE_PX) {
            val scale = MAX_SIDE_PX.toDouble() / longest
            decoder.setTargetSize((info.size.width * scale).roundToInt().coerceAtLeast(1), (info.size.height * scale).roundToInt().coerceAtLeast(1))
        }
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
    return ByteArrayOutputStream().use { out ->
        bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
        bitmap.recycle()
        out.toByteArray()
    }
}
