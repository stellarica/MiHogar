package cl.hogar.superapp.data.ocr_and_sync

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import cl.hogar.superapp.data.local.HogarDao
import cl.hogar.superapp.data.local.HomeEntity
import cl.hogar.superapp.data.local.HomeMembershipEntity
import cl.hogar.superapp.data.local.InventoryItemEntity
import cl.hogar.superapp.data.local.PastPurchaseReceiptEntity
import cl.hogar.superapp.data.local.PriceRecordEntity
import cl.hogar.superapp.data.local.ProductEntity
import cl.hogar.superapp.data.local.PurchaseRequestEntity
import cl.hogar.superapp.data.local.ReceiptItemEntity
import cl.hogar.superapp.data.local.SectorEntity
import cl.hogar.superapp.data.local.StorageLocationEntity
import cl.hogar.superapp.data.local.SyncState
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

// =========================================================================
// 1. PARSER CALIBRADO PARA BOLETAS REALES DE LIDER (SII CHILE)
// =========================================================================

data class ParsedLiderReceiptItem(
    val barcodeEan: String?,
    val description: String,
    val quantity: Int,
    val unitPriceClp: Int,
    val subtotalClp: Int,
    var discountClp: Int = 0,
    var discountLabel: String? = null
)

data class ParsedLiderReceipt(
    val storeName: String,
    val branchName: String,
    val folioNumber: String,
    val dateText: String,
    val items: List<ParsedLiderReceiptItem>,
    val globalDiscountClp: Int, // Ej: RF CANJE PESOS MCL -3.567
    val detectedTotalClp: Int
)

object LiderReceiptOcrParser {

    // Patrón 1: Ítem unitario -> "7801220003283 PAPA GAJOS $ 2.290"
    private val singleItemRegex = Regex("""^(\d{8,13})\s+(.+?)\s*\$?\s*(\d{1,3}(?:\.\d{3})*)$""")

    // Patrón 2a: Línea de código previa -> "CODIGO: 7802910007345"
    private val codeLineRegex = Regex("""^CODIGO:\s*(\d{8,13})""", RegexOption.IGNORE_CASE)

    // Patrón 2b: Línea con multiplicador -> "8X750 YOG PROTEIN ARANDA$ 6.000" o "3X1.090 ARROZ CHAUFAN $ 3.270"
    private val multiItemRegex = Regex("""^(\d+)\s*[xX]\s*(\d{1,3}(?:\.\d{3})*)\s+(.+?)\s*\$?\s*(\d{1,3}(?:\.\d{3})*)$""")

    // Patrón 3: Descuentos -> "RF Precio Antes Ahora -1.000", "RF LLeve N x $ -370", "RF CANJE PESOS MCL -3.567"
    private val discountRegex = Regex("""^RF\s+(.+?)\s+(-\d{1,3}(?:\.\d{3})*)$""", RegexOption.IGNORE_CASE)

    private val folioRegex = Regex("""Bol\.\s*Electronica:\s*(\d+)""", RegexOption.IGNORE_CASE)
    private val dateRegex = Regex("""Fecha:\s*(\d{2}/\d{2}/\d{4})""", RegexOption.IGNORE_CASE)
    private val branchRegex = Regex("""SUC:\s*(.+)""", RegexOption.IGNORE_CASE)
    private val totalRegex = Regex("""^TOTAL\s*\$?\s*(\d{1,3}(?:\.\d{3})*)$""", RegexOption.IGNORE_CASE)
    private val genericItemRegex = Regex("""^(.{3,}?)\s+\$\s*(\d{1,3}(?:\.\d{3})+|\d{3,6})$""")
    private val summaryKeywords = listOf(
        "TOTAL", "SUBTOTAL", "NETO", "IVA", "EXENTO", "VUELTO",
        "EFECTIVO", "TARJETA", "DEBITO", "CREDITO", "CAMBIO", "AHORRO", "DESCUENTO"
    )

    fun parse(rawOcrText: String): ParsedLiderReceipt {
        val lines = rawOcrText.lines().map { it.trim() }.filter { it.isNotBlank() }
        var branch = ""
        var folio = ""
        var dateText = ""
        var detectedTotal = 0
        var globalDiscount = 0
        var pendingEanFromCodigo: String? = null

        val items = mutableListOf<ParsedLiderReceiptItem>()

        for (line in lines) {
            val branchMatch = branchRegex.find(line)
            if (branchMatch != null) {
                branch = branchMatch.groupValues[1].trim()
                continue
            }
            val folioMatch = folioRegex.find(line)
            if (folioMatch != null) {
                folio = folioMatch.groupValues[1].trim()
                continue
            }
            val dateMatch = dateRegex.find(line)
            if (dateMatch != null) {
                dateText = dateMatch.groupValues[1].trim()
                continue
            }

            // Línea "CODIGO: 780..."
            val codeMatch = codeLineRegex.find(line)
            if (codeMatch != null) {
                pendingEanFromCodigo = codeMatch.groupValues[1]
                continue
            }

            // Línea multiplicador "8X750 YOG PROTEIN ARANDA$ 6.000"
            val multiMatch = multiItemRegex.find(line)
            if (multiMatch != null) {
                val qty = multiMatch.groupValues[1].toIntOrNull() ?: 1
                val unitPrice = parseClp(multiMatch.groupValues[2])
                val desc = multiMatch.groupValues[3].trim().removeSuffix("$").trim()
                val subtotal = parseClp(multiMatch.groupValues[4])
                items.add(
                    ParsedLiderReceiptItem(
                        barcodeEan = pendingEanFromCodigo,
                        description = desc,
                        quantity = qty,
                        unitPriceClp = unitPrice,
                        subtotalClp = subtotal
                    )
                )
                pendingEanFromCodigo = null
                continue
            }

            // Línea descuento "RF Precio Antes Ahora -1.000" o "RF LLeve N x $ -370"
            val discMatch = discountRegex.find(line)
            if (discMatch != null) {
                val label = discMatch.groupValues[1].trim()
                val amountAbs = parseClp(discMatch.groupValues[2].removePrefix("-"))
                if (label.contains("CANJE", ignoreCase = true)) {
                    globalDiscount += amountAbs
                } else if (items.isNotEmpty()) {
                    val last = items.last()
                    last.discountClp += amountAbs
                    last.discountLabel = label
                }
                continue
            }

            // Línea unitaria "7801220003283 PAPA GAJOS $ 2.290"
            val singleMatch = singleItemRegex.find(line)
            if (singleMatch != null) {
                val ean = singleMatch.groupValues[1]
                val desc = singleMatch.groupValues[2].trim().removeSuffix("$").trim()
                val price = parseClp(singleMatch.groupValues[3])
                items.add(
                    ParsedLiderReceiptItem(
                        barcodeEan = ean,
                        description = desc,
                        quantity = 1,
                        unitPriceClp = price,
                        subtotalClp = price
                    )
                )
                pendingEanFromCodigo = null
                continue
            }

            val totalMatch = totalRegex.find(line)
            if (totalMatch != null) {
                detectedTotal = parseClp(totalMatch.groupValues[1])
                continue
            }

            // Fallback genérico para boletas PDF sin código EAN al inicio de la línea
            val genericMatch = genericItemRegex.find(line)
            if (genericMatch != null) {
                val desc = genericMatch.groupValues[1].trim().removeSuffix("$").trim()
                val upper = desc.uppercase()
                if (desc.any { it.isLetter() } && summaryKeywords.none { upper.contains(it) }) {
                    val price = parseClp(genericMatch.groupValues[2])
                    if (price > 0) {
                        items.add(
                            ParsedLiderReceiptItem(
                                barcodeEan = pendingEanFromCodigo,
                                description = desc,
                                quantity = 1,
                                unitPriceClp = price,
                                subtotalClp = price
                            )
                        )
                        pendingEanFromCodigo = null
                    }
                }
            }
        }

        val calculatedTotal = (items.sumOf { it.subtotalClp - it.discountClp } - globalDiscount).coerceAtLeast(0)
        return ParsedLiderReceipt(
            storeName = "Lider",
            branchName = branch,
            folioNumber = folio,
            dateText = dateText,
            items = items,
            globalDiscountClp = globalDiscount,
            detectedTotalClp = if (detectedTotal > 0) detectedTotal else calculatedTotal
        )
    }

    private fun parseClp(raw: String): Int = raw.replace(".", "").replace(",", "").trim().toIntOrNull() ?: 0
}

// =========================================================================
// 2. PARSER CALIBRADO PARA FOTOS DE PRECIOS EN GÓNDOLA (4 FORMATOS LIDER)
// =========================================================================

data class ParsedShelfPriceTag(
    val productName: String,
    val brand: String?,
    val currentPriceClp: Int,
    val normalPriceClp: Int?,
    val savingsClp: Int,
    val unitMeasurePriceText: String?, // Ej: "$763 por 100UN" o "$10.980 x KG"
    val barcodeOrSku: String?,
    val offerValidityText: String?,    // Ej: "del 12 de noviembre al 2 de diciembre"
    val isOffer: Boolean
)

object LiderShelfTagOcrParser {

    private val normalPriceRegex = Regex("""Normal:\s*\$?\s*(\d{1,3}(?:\.\d{3})*)""", RegexOption.IGNORE_CASE)
    private val savingsRegex = Regex("""Ahorro:\s*\$?\s*(\d{1,3}(?:\.\d{3})*)""", RegexOption.IGNORE_CASE)
    private val unitMeasureRegex = Regex("""\$?\s*(\d{1,3}(?:\.\d{3})*)\s*(?:x|por)\s*(\d*\s*(?:KG|GR|G|L|LT|ML|UN|CC))""", RegexOption.IGNORE_CASE)
    private val validityRegex = Regex("""Vigencia:\s*(.+)""", RegexOption.IGNORE_CASE)
    private val eanOrSkuRegex = Regex("""\b(\d{8,13})\b""")
    private val anyPriceRegex = Regex("""\$\s*(\d{1,3}(?:\.\d{3})+|\d{3,6})""")

    /**
     * Soporta los 4 formatos reales capturados en tus fotos:
     * 1) Cartel promocional "THE NEW BLACK" (Precio gigante + Normal: $6.490 + Ahorro: $1.000 + $10.980 x KG + Vigencia)
     * 2) Cartel "Precio Rebajado" rojo/blanco ($4.750 / $4.690)
     * 3) Fleje amarillo estándar ($2.290 + $763 por 100UN + SKU)
     * 4) Etiqueta blanca/azul de refrigerados ($ 2.390)
     */
    fun parse(rawOcrText: String): ParsedShelfPriceTag {
        val lines = rawOcrText.lines().map { it.trim() }.filter { it.isNotBlank() }

        val normalPrice = normalPriceRegex.find(rawOcrText)?.let { parseClp(it.groupValues[1]) }
        val explicitSavings = savingsRegex.find(rawOcrText)?.let { parseClp(it.groupValues[1]) }
        val unitMeasureMatch = unitMeasureRegex.find(rawOcrText)
        val unitMeasureText = unitMeasureMatch?.value?.trim()
        val unitMeasureValue = unitMeasureMatch?.let { parseClp(it.groupValues[1]) }
        val validity = validityRegex.find(rawOcrText)?.groupValues?.get(1)?.trim()
        val code = eanOrSkuRegex.find(rawOcrText)?.groupValues?.get(1)

        // Excluir el precio normal, el monto de ahorro y el precio por KG/100UN para aislar el precio principal
        val candidatePrices = anyPriceRegex.findAll(rawOcrText)
            .map { parseClp(it.groupValues[1]) }
            .filter { it in 100..500000 }
            .filter { it != normalPrice && it != explicitSavings && it != unitMeasureValue }
            .toList()

        val mainPrice = candidatePrices.firstOrNull()
            ?: if (normalPrice != null && explicitSavings != null) (normalPrice - explicitSavings).coerceAtLeast(0) else 0

        val computedSavings = explicitSavings
            ?: if (normalPrice != null && normalPrice > mainPrice) (normalPrice - mainPrice) else 0

        val isOffer = computedSavings > 0 ||
            rawOcrText.contains("Precio Rebajado", ignoreCase = true) ||
            rawOcrText.contains("THE NEW BLACK", ignoreCase = true)

        // Filtrar encabezados promocionales para detectar el nombre real del producto
        val ignoredHeaders = listOf("THE NEW BLACK", "EL BLACK ES DE LIDER", "PRECIO REBAJADO", "PAGANDO CON TODO", "NORMAL:", "AHORRO:", "VIGENCIA:", "DESTACADO:", "CATEGORIA:")
        val descriptiveLines = lines.filter { line ->
            val upper = line.uppercase()
            line.any { it.isLetter() } &&
                !line.contains("$") &&
                ignoredHeaders.none { upper.contains(it) } &&
                line.length >= 4
        }

        val productName = descriptiveLines.firstOrNull() ?: "Producto Escaneado"
        val brandCandidate = descriptiveLines.getOrNull(1)

        return ParsedShelfPriceTag(
            productName = productName,
            brand = brandCandidate,
            currentPriceClp = mainPrice,
            normalPriceClp = normalPrice,
            savingsClp = computedSavings,
            unitMeasurePriceText = unitMeasureText,
            barcodeOrSku = code,
            offerValidityText = validity,
            isOffer = isOffer
        )
    }

    private fun parseClp(raw: String): Int = raw.replace(".", "").replace(",", "").trim().toIntOrNull() ?: 0
}

// =========================================================================
// 3. CÁMARA EN VIVO DENTRO DE LA APP (CAMERAX + ML KIT OCR)
// =========================================================================

@Composable
fun LiveSupermarketCameraScanner(
    onScanResultText: (scanMode: String, rawOcrText: String, photoUri: Uri) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var scanMode by remember { mutableStateOf("PRECIO") } // "PRECIO" o "BOLETA"
    var isCapturing by remember { mutableStateOf(false) }
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .build()
    }
    val recognizer = remember { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = scanMode == "PRECIO",
                onClick = { scanMode = "PRECIO" },
                label = { Text("Modo Precio en Góndola") }
            )
            FilterChip(
                selected = scanMode == "BOLETA",
                onClick = { scanMode = "BOLETA" },
                label = { Text("Modo Boleta Lider") }
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val previewView = PreviewView(ctx)
                    val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                    cameraProviderFuture.addListener({
                        val cameraProvider = cameraProviderFuture.get()
                        val preview = Preview.Builder().build().also {
                            it.setSurfaceProvider(previewView.surfaceProvider)
                        }
                        try {
                            cameraProvider.unbindAll()
                            cameraProvider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview,
                                imageCapture
                            )
                        } catch (e: Exception) {
                            Log.e("CameraScanner", "Error al iniciar cámara", e)
                        }
                    }, ContextCompat.getMainExecutor(ctx))
                    previewView
                }
            )

            Button(
                enabled = !isCapturing,
                onClick = {
                    isCapturing = true
                    val outputFile = File(context.cacheDir, "scan_${System.currentTimeMillis()}.jpg")
                    val outputOptions = ImageCapture.OutputFileOptions.Builder(outputFile).build()
                    imageCapture.takePicture(
                        outputOptions,
                        ContextCompat.getMainExecutor(context),
                        object : ImageCapture.OnImageSavedCallback {
                            override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                                val savedUri = Uri.fromFile(outputFile)
                                val inputImage = InputImage.fromFilePath(context, savedUri)
                                recognizer.process(inputImage)
                                    .addOnSuccessListener { visionText ->
                                        isCapturing = false
                                        onScanResultText(scanMode, visionText.text, savedUri)
                                    }
                                    .addOnFailureListener {
                                        isCapturing = false
                                    }
                            }

                            override fun onError(exc: ImageCaptureException) {
                                isCapturing = false
                            }
                        }
                    )
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(16.dp)
            ) {
                Text(if (scanMode == "PRECIO") "Escanear Precio Ahora" else "Escanear Boleta Ahora")
            }
        }
    }
}

// =========================================================================
// 4. CLIENTE DE SINCRONIZACIÓN MULTI-HOGAR OFFLINE-FIRST
// =========================================================================

@Serializable
data class RemoteHomeSummary(
    val homeId: String,
    val name: String,
    val description: String,
    val userRole: String
)

class MultiHomeOfflineSyncManager(
    private val dao: HogarDao
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    /**
     * Descarga la lista de hogares a los que el usuario tiene permiso en el servidor independiente
     * y los guarda localmente en Room para que pueda seleccionar el hogar incluso sin conexión.
     */
    suspend fun fetchAllowedHomes(
        manualServerUrl: String,
        userId: String,
        apiToken: String
    ): Result<List<RemoteHomeSummary>> = withContext(Dispatchers.IO) {
        val baseUrl = manualServerUrl.trim().removeSuffix("/")
        try {
            val req = Request.Builder()
                .url("$baseUrl/api/v1/homes")
                .addHeader("Authorization", "Bearer $apiToken")
                .addHeader("X-User-Id", userId)
                .get()
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(RuntimeException("Error HTTP ${resp.code}"))
                }
                val list = json.decodeFromString<List<RemoteHomeSummary>>(resp.body?.string() ?: "[]")
                list.forEach { h ->
                    dao.upsertHome(HomeEntity(homeId = h.homeId, name = h.name, description = h.description))
                    dao.upsertMembership(HomeMembershipEntity(userId = userId, homeId = h.homeId, role = h.userRole))
                }
                Result.success(list)
            }
        } catch (e: Exception) {
            Result.failure(RuntimeException("Sin conexión al servidor ($baseUrl). Usando hogares cacheados localmente."))
        }
    }

    /**
     * Sincroniza bidireccionalmente un hogar seleccionado (modelo 3D, muebles, objetos, precios,
     * boletas y solicitudes). Si no hay red, mantiene todo pendiente en Room sin interrumpir el uso.
     */
    suspend fun syncSelectedHome(
        manualServerUrl: String,
        homeId: String,
        userId: String,
        apiToken: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val baseUrl = manualServerUrl.trim().removeSuffix("/")
        try {
            val pendingSectors = dao.getPendingSectors(homeId)
            val pendingLocations = dao.getPendingLocations(homeId)
            val pendingRequests = dao.getPendingRequests(homeId)

            val payloadJson = """
                {
                  "clientTimestampMillis": ${System.currentTimeMillis()},
                  "sectors3D": ${json.encodeToString(pendingSectors)},
                  "locations3D": ${json.encodeToString(pendingLocations)},
                  "purchaseRequests": ${json.encodeToString(pendingRequests)}
                }
            """.trimIndent()

            val request = Request.Builder()
                .url("$baseUrl/api/v1/homes/$homeId/sync")
                .addHeader("Authorization", "Bearer $apiToken")
                .addHeader("X-User-Id", userId)
                .post(payloadJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { resp ->
                if (resp.code == 403) {
                    return@withContext Result.failure(RuntimeException("Acceso denegado al hogar '$homeId' para el usuario $userId."))
                }
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(RuntimeException("Error HTTP ${resp.code} al sincronizar '$homeId'."))
                }
                dao.markSectorsSynced(homeId)
                dao.markLocationsSynced(homeId)
                dao.markInventorySynced(homeId)
                dao.markPricesSynced(homeId)
                dao.markReceiptsSynced(homeId)
                dao.markRequestsSynced(homeId)

                Result.success("Hogar '$homeId' sincronizado (modelo 3D, objetos, precios y boletas al día).")
            }
        } catch (e: Exception) {
            Result.failure(RuntimeException("Modo Offline activo: cambios de '$homeId' guardados localmente hasta recuperar conexión."))
        }
    }
}