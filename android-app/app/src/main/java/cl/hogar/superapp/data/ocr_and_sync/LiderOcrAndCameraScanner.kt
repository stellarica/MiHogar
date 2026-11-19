package cl.hogar.superapp.data.ocr_and_sync

import android.content.Context
import androidx.camera.core.ImageCapture
import androidx.camera.lifecycle.ProcessCameraProvider
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import okhttp3.OkHttpClient

class LiderOcrAndCameraScanner(
    private val context: Context,
    private val cameraProvider: ProcessCameraProvider,
    private val syncClient: OkHttpClient = OkHttpClient()
) {
    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    fun createImageCapture(): ImageCapture = ImageCapture.Builder()
        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
        .build()

    fun synchronizedRequest(url: String) {
        // Offline queueing and conflict resolution are to be handled by the sync repository.
        syncClient.newCall(okhttp3.Request.Builder().url(url).build()).execute().close()
    }
}
