package cl.hogar.superapp.data.ocr_and_sync

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import cl.hogar.superapp.data.local.CalendarActivityEntity
import cl.hogar.superapp.data.local.CalendarDayOffEntity
import cl.hogar.superapp.data.local.CalendarTaskEntity
import cl.hogar.superapp.data.local.HogarDao
import cl.hogar.superapp.data.local.HouseholdChoreEntity
import cl.hogar.superapp.data.local.InventoryItemEntity
import cl.hogar.superapp.data.local.PastPurchaseReceiptEntity
import cl.hogar.superapp.data.local.PriceRecordEntity
import cl.hogar.superapp.data.local.ProductEntity
import cl.hogar.superapp.data.local.PurchaseRequestEntity
import cl.hogar.superapp.data.local.ReceiptItemEntity
import cl.hogar.superapp.data.local.SectorEntity
import cl.hogar.superapp.data.local.StorageLocationEntity
import cl.hogar.superapp.data.local.SyncState
import cl.hogar.superapp.widget.TodayCalendarWidgetProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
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
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// =========================================================================
// 1. PERSISTENCIA DE AJUSTES AL CERRAR LA APP (URL SERVIDOR, USUARIO, HOGAR)
// =========================================================================

class AuthRequiredException(message: String) : RuntimeException(message)

data class SavedSessionState(
    val serverBaseUrl: String,
    val userId: String,
    val username: String,
    val displayName: String,
    val apiToken: String,
    val selectedHomeId: String
)

class AppSessionPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("mihogar_session_prefs", Context.MODE_PRIVATE)

    private fun isLegacyOrWeakToken(token: String): Boolean {
        if (token.isBlank()) return false
        return token == "token-admin-local" ||
            token == "token-user-2" ||
            token.startsWith("tok-") ||
            token.length < 32
    }

    fun load(): SavedSessionState {
        val rawToken = prefs.getString("apiToken", "") ?: ""
        val cleanToken = if (isLegacyOrWeakToken(rawToken)) {
            prefs.edit().putString("apiToken", "").apply()
            ""
        } else {
            rawToken
        }
        return SavedSessionState(
            serverBaseUrl = prefs.getString("serverBaseUrl", "http://192.168.1.50:8080") ?: "http://192.168.1.50:8080",
            userId = prefs.getString("userId", "user_admin") ?: "user_admin",
            username = prefs.getString("username", "admin") ?: "admin",
            displayName = prefs.getString("displayName", "Administrador del Hogar") ?: "Administrador del Hogar",
            apiToken = cleanToken,
            selectedHomeId = prefs.getString("selectedHomeId", "depto_principal") ?: "depto_principal"
        )
    }

    fun saveServerUrl(url: String) {
        prefs.edit().putString("serverBaseUrl", url.trim()).apply()
    }

    fun saveAuthenticatedUser(userId: String, username: String, displayName: String, apiToken: String) {
        prefs.edit()
            .putString("userId", userId)
            .putString("username", username)
            .putString("displayName", displayName)
            .putString("apiToken", apiToken)
            .apply()
    }

    fun clearApiToken() {
        prefs.edit().putString("apiToken", "").apply()
    }

    fun saveSelectedHome(homeId: String) {
        prefs.edit().putString("selectedHomeId", homeId).apply()
    }

    fun getLastNotifiedUpdateVersionCode(): Int =
        prefs.getInt("last_notified_update_code", 0)

    fun setLastNotifiedUpdateVersionCode(code: Int) {
        prefs.edit().putInt("last_notified_update_code", code).apply()
    }

    fun wasRequestFulfillmentNotified(userId: String, requestId: Long): Boolean =
        prefs.getBoolean("req_fulfilled_notified_${userId}_$requestId", false)

    fun markRequestFulfillmentNotified(userId: String, requestId: Long) {
        prefs.edit().putBoolean("req_fulfilled_notified_${userId}_$requestId", true).apply()
    }

    fun getNotifiedPendingRequestSignature(userId: String, requestId: Long): String? =
        prefs.getString("req_pending_sig_${userId}_$requestId", null)

    fun setNotifiedPendingRequestSignature(userId: String, requestId: Long, signature: String) {
        prefs.edit().putString("req_pending_sig_${userId}_$requestId", signature).apply()
    }

    fun getLastOtaCheckMillis(): Long =
        prefs.getLong("last_ota_check_millis", 0L)

    fun setLastOtaCheckMillis(millis: Long) {
        prefs.edit().putLong("last_ota_check_millis", millis).apply()
    }

    fun getSelectedGoogleCalendarId(): Long =
        prefs.getLong("google_cal_id", -1L)

    fun getSelectedGoogleCalendarName(): String =
        prefs.getString("google_cal_name", "") ?: ""

    fun saveSelectedGoogleCalendar(calendarId: Long, calendarName: String) {
        prefs.edit()
            .putLong("google_cal_id", calendarId)
            .putString("google_cal_name", calendarName)
            .apply()
    }
}

// =========================================================================
// 2. IMPORTADOR DE BOLETAS EN FORMATO PDF (PdfRenderer + ML Kit OCR)
// =========================================================================

class PdfReceiptOcrImporter(private val context: Context) {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    /**
     * Renderiza cada página de una boleta PDF manteniendo proporción exacta en alta resolución,
     * detecta inclinación y endereza automáticamente (two-pass deskew) antes de reconstruir las filas.
     */
    suspend fun extractReceiptFromPdfUri(pdfUri: Uri): Result<ParsedLiderReceipt> = withContext(Dispatchers.IO) {
        try {
            val pfd = context.contentResolver.openFileDescriptor(pdfUri, "r")
                ?: return@withContext Result.failure(IllegalArgumentException("No se pudo abrir el archivo PDF."))

            val fullTextBuilder = StringBuilder()
            pfd.use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    for (pageIndex in 0 until renderer.pageCount) {
                        renderer.openPage(pageIndex).use { page ->
                            val pageW = page.width.coerceAtLeast(1)
                            val pageH = page.height.coerceAtLeast(1)
                            val targetScale = maxOf(3.0f, 1800f / pageW)
                                .coerceAtMost(3600f / maxOf(pageW, pageH))
                            val bmpW = (pageW * targetScale).roundToInt().coerceAtLeast(1)
                            val bmpH = (pageH * targetScale).roundToInt().coerceAtLeast(1)

                            val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(android.graphics.Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)

                            val pass1Vision = recognizeVisionText(bitmap)
                            val pageText = if (pass1Vision != null) {
                                val skewDeg = ReceiptVisionTextReconstructor.estimateSkewDegrees(pass1Vision)
                                if (abs(skewDeg) >= 1.5f) {
                                    val deskewed = rotateBitmapDeskew(bitmap, -skewDeg)
                                    try {
                                        val pass2Vision = recognizeVisionText(deskewed)
                                        if (pass2Vision != null) {
                                            ReceiptVisionTextReconstructor.reconstructLines(pass2Vision)
                                        } else {
                                            ReceiptVisionTextReconstructor.reconstructLines(pass1Vision)
                                        }
                                    } finally {
                                        deskewed.recycle()
                                    }
                                } else {
                                    ReceiptVisionTextReconstructor.reconstructLines(pass1Vision)
                                }
                            } else {
                                ""
                            }

                            fullTextBuilder.appendLine(pageText)
                            bitmap.recycle()
                        }
                    }
                }
            }
            val parsed = LiderReceiptOcrParser.parse(fullTextBuilder.toString())
            Result.success(parsed)
        } catch (e: Exception) {
            Result.failure(RuntimeException("Error leyendo PDF: ${e.localizedMessage}"))
        }
    }

    private suspend fun recognizeVisionText(bitmap: Bitmap): Text? = suspendCancellableCoroutine { cont ->
        val image = InputImage.fromBitmap(bitmap, 0)
        recognizer.process(image)
            .addOnSuccessListener { visionText -> cont.resume(visionText) }
            .addOnFailureListener { cont.resume(null) }
    }

    private fun rotateBitmapDeskew(src: Bitmap, angleDeg: Float): Bitmap {
        val rad = Math.toRadians(abs(angleDeg).toDouble())
        val sinA = sin(rad)
        val cosA = cos(rad)
        val newW = ceil(src.width * cosA + src.height * sinA).toInt().coerceAtLeast(src.width)
        val newH = ceil(src.width * sinA + src.height * cosA).toInt().coerceAtLeast(src.height)
        val out = Bitmap.createBitmap(newW, newH, Bitmap.Config.ARGB_8888)
        out.eraseColor(android.graphics.Color.WHITE)
        val matrix = Matrix().apply {
            postTranslate(-src.width / 2f, -src.height / 2f)
            postRotate(angleDeg)
            postTranslate(newW / 2f, newH / 2f)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        Canvas(out).drawBitmap(src, matrix, paint)
        return out
    }
}

// =========================================================================
// 3. SINCRONIZACIÓN BIDIRECCIONAL COMPLETA (SOLICITUDES, STOCK, BOLETAS, MODELO 3D)
// =========================================================================

@Serializable
data class RemoteSectorDto(
    val sectorId: Long,
    val homeId: String,
    val name: String,
    val posX: Float,
    val posY: Float,
    val posZ: Float,
    val widthX: Float,
    val heightY: Float,
    val depthZ: Float,
    val colorHex: Long,
    val rotYDeg: Float = 0f,
    val updatedAtMillis: Long = 0L
)

@Serializable
data class RemoteLocationDto(
    val locationId: Long,
    val homeId: String,
    val sectorId: Long,
    val name: String,
    val subCompartment: String = "General",
    val storageType: String = "AMBIENTE",
    val relX: Float = 0.2f,
    val relY: Float = 0f,
    val relZ: Float = 0.2f,
    val boxWidth: Float = 0.8f,
    val boxHeight: Float = 1.2f,
    val boxDepth: Float = 0.6f,
    val updatedAtMillis: Long = 0L
)

@Serializable
data class RemoteInventoryDto(
    val inventoryId: Long,
    val homeId: String,
    val productId: Long = 0L,
    val productName: String,
    val locationId: Long,
    val ownerUserId: String,
    val currentQuantity: Double,
    val minThreshold: Double = 1.0,
    val shelfHeightRatio: Float = 0.5f,
    val visibilityMode: String = "PUBLIC",
    val apparentItemName: String? = null,
    val apparentValueClp: Int? = null,
    val unitPriceClp: Int = 0,
    val isDeleted: Boolean = false,
    val updatedAtMillis: Long = 0L
)

@Serializable
data class RemotePriceRecordDto(
    val recordId: Long,
    val homeId: String,
    val barcodeEan: String? = null,
    val productName: String,
    val storeName: String,
    val capturedPriceClp: Int,
    val normalPriceClp: Int? = null,
    val promoMinQty: Int? = null,
    val promoBundlePriceClp: Int? = null,
    val unitMeasurePriceText: String? = null,
    val isOffer: Boolean = false,
    val offerValidityText: String? = null,
    val capturedByUserId: String,
    val recordedDateText: String = "",
    val recordedAtMillis: Long = 0L
)

@Serializable
data class RemoteReceiptItemDto(
    val receiptItemId: Long,
    val receiptId: Long,
    val ownerUserId: String,
    val barcodeEan: String? = null,
    val realItemName: String,
    val quantity: Int = 1,
    val realUnitPriceClp: Int,
    val discountClp: Int = 0,
    val visibilityMode: String = "PUBLIC",
    val apparentItemName: String? = null,
    val apparentUnitPriceClp: Int? = null
)

@Serializable
data class RemotePastReceiptDto(
    val receiptId: Long,
    val homeId: String,
    val storeName: String,
    val branchName: String = "",
    val folioNumber: String,
    val purchaseDateText: String = "",
    val buyerUserId: String,
    val realTotalClp: Int,
    val globalDiscountClp: Int = 0,
    val items: List<RemoteReceiptItemDto> = emptyList(),
    val updatedAtMillis: Long = 0L
)

@Serializable
data class RemoteSyncRequest(
    val clientTimestampMillis: Long,
    val sectors3D: List<RemoteSectorDto> = emptyList(),
    val locations3D: List<RemoteLocationDto> = emptyList(),
    val inventoryObjects: List<RemoteInventoryDto> = emptyList(),
    val priceRecords: List<RemotePriceRecordDto> = emptyList(),
    val pastReceipts: List<RemotePastReceiptDto> = emptyList(),
    val purchaseRequests: List<PurchaseRequestEntity> = emptyList(),
    val calendarActivities: List<CalendarActivityEntity> = emptyList(),
    val calendarDaysOff: List<CalendarDayOffEntity> = emptyList(),
    val calendarTasks: List<CalendarTaskEntity> = emptyList(),
    val householdChores: List<HouseholdChoreEntity> = emptyList()
)

@Serializable
data class RemoteSyncResponse(
    val homeId: String,
    val homeName: String = "",
    val serverTimestampMillis: Long = 0L,
    val sectors3D: List<RemoteSectorDto> = emptyList(),
    val locations3D: List<RemoteLocationDto> = emptyList(),
    val inventoryObjects: List<RemoteInventoryDto> = emptyList(),
    val priceRecords: List<RemotePriceRecordDto> = emptyList(),
    val pastReceipts: List<RemotePastReceiptDto> = emptyList(),
    val purchaseRequests: List<PurchaseRequestEntity> = emptyList(),
    val calendarActivities: List<CalendarActivityEntity> = emptyList(),
    val calendarDaysOff: List<CalendarDayOffEntity> = emptyList(),
    val calendarTasks: List<CalendarTaskEntity> = emptyList(),
    val householdChores: List<HouseholdChoreEntity> = emptyList()
)

class FullBiDirectionalSyncManager(
    private val dao: HogarDao,
    private val appContext: Context? = null
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    /**
     * Sube todos los cambios pendientes locales (sectores, almacenamientos, stock, precios,
     * boletas y solicitudes) y descarga e inserta en Room el estado actualizado del servidor.
     */
    suspend fun syncFullHome(
        serverBaseUrl: String,
        homeId: String,
        userId: String,
        apiToken: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val baseUrl = serverBaseUrl.trim().removeSuffix("/")
        if (apiToken.isBlank()) {
            return@withContext Result.failure(
                AuthRequiredException("Inicia sesión con tu PIN en 'Cambiar Usuario' para sincronizar.")
            )
        }
        try {
            val pendingSectors = dao.getPendingSectors(homeId).map {
                RemoteSectorDto(
                    sectorId = it.sectorId,
                    homeId = it.homeId,
                    name = it.name,
                    posX = it.posX,
                    posY = it.posY,
                    posZ = it.posZ,
                    widthX = it.widthX,
                    heightY = it.heightY,
                    depthZ = it.depthZ,
                    colorHex = it.colorHex,
                    rotYDeg = it.rotYDeg,
                    updatedAtMillis = it.updatedAtMillis
                )
            }
            val pendingLocations = dao.getPendingLocations(homeId).map {
                RemoteLocationDto(
                    locationId = it.locationId,
                    homeId = it.homeId,
                    sectorId = it.sectorId,
                    name = it.name,
                    subCompartment = it.subCompartment,
                    storageType = it.storageType,
                    relX = it.relX,
                    relY = it.relY,
                    relZ = it.relZ,
                    boxWidth = it.boxWidth,
                    boxHeight = it.boxHeight,
                    boxDepth = it.boxDepth,
                    updatedAtMillis = it.updatedAtMillis
                )
            }
            val pendingRequests = dao.getPendingRequests(homeId)
            val pendingInventory = dao.getPendingInventory(homeId).map {
                RemoteInventoryDto(
                    inventoryId = it.inventory.inventoryId,
                    homeId = it.inventory.homeId,
                    productId = it.product.productId,
                    productName = it.product.name,
                    locationId = it.inventory.locationId,
                    ownerUserId = it.inventory.ownerUserId,
                    currentQuantity = it.inventory.currentQuantity,
                    minThreshold = it.inventory.minThreshold,
                    shelfHeightRatio = it.inventory.shelfHeightRatio,
                    visibilityMode = it.inventory.visibilityMode,
                    apparentItemName = it.inventory.apparentItemName,
                    apparentValueClp = it.inventory.apparentValueClp,
                    unitPriceClp = it.product.lastKnownPrice,
                    isDeleted = it.inventory.isDeleted,
                    updatedAtMillis = it.inventory.updatedAtMillis
                )
            }
            val pendingPrices = dao.getPendingPriceRecords(homeId).map { rec ->
                val prod = dao.getProductById(rec.productId)
                val resolvedName = rec.productName.ifBlank { prod?.name ?: "Producto" }
                val resolvedDate = rec.recordedDateText.ifBlank { ReceiptDateUtils.formatEpochMillis(rec.recordedAtMillis) }
                RemotePriceRecordDto(
                    recordId = rec.recordId,
                    homeId = rec.homeId,
                    barcodeEan = rec.barcodeEan,
                    productName = resolvedName,
                    storeName = rec.storeName,
                    capturedPriceClp = rec.capturedPriceClp,
                    normalPriceClp = rec.normalPriceClp,
                    promoMinQty = rec.promoMinQty,
                    promoBundlePriceClp = rec.promoBundlePriceClp,
                    unitMeasurePriceText = rec.unitMeasurePriceText,
                    isOffer = rec.isOffer,
                    offerValidityText = rec.offerValidityText,
                    capturedByUserId = rec.capturedByUserId,
                    recordedDateText = resolvedDate,
                    recordedAtMillis = rec.recordedAtMillis
                )
            }
            val pendingReceipts = dao.getPendingReceipts(homeId).map { rw ->
                RemotePastReceiptDto(
                    receiptId = rw.receipt.receiptId,
                    homeId = rw.receipt.homeId,
                    storeName = rw.receipt.storeName,
                    branchName = rw.receipt.branchName,
                    folioNumber = rw.receipt.folioOrNumber,
                    purchaseDateText = rw.receipt.purchaseDateText,
                    buyerUserId = rw.receipt.buyerUserId,
                    realTotalClp = rw.receipt.realTotalClp,
                    globalDiscountClp = rw.receipt.globalDiscountClp,
                    updatedAtMillis = rw.receipt.updatedAtMillis,
                    items = rw.items.map { item ->
                        RemoteReceiptItemDto(
                            receiptItemId = item.receiptItemId,
                            receiptId = item.receiptId,
                            ownerUserId = item.ownerUserId,
                            barcodeEan = item.barcodeEan,
                            realItemName = item.realItemName,
                            quantity = item.quantity,
                            realUnitPriceClp = item.realUnitPriceClp,
                            discountClp = item.discountClp,
                            visibilityMode = item.visibilityMode,
                            apparentItemName = item.apparentItemName,
                            apparentUnitPriceClp = item.apparentUnitPriceClp
                        )
                    }
                )
            }

            val pendingCalendarActivities = dao.getPendingCalendarActivities(homeId)
            val pendingCalendarDaysOff = dao.getPendingCalendarDaysOff(homeId)
            val pendingCalendarTasks = dao.getPendingCalendarTasks(homeId)
            val pendingHouseholdChores = dao.getPendingHouseholdChores(homeId)

            val payloadJson = json.encodeToString(
                RemoteSyncRequest(
                    clientTimestampMillis = System.currentTimeMillis(),
                    sectors3D = pendingSectors,
                    locations3D = pendingLocations,
                    inventoryObjects = pendingInventory,
                    priceRecords = pendingPrices,
                    pastReceipts = pendingReceipts,
                    purchaseRequests = pendingRequests,
                    calendarActivities = pendingCalendarActivities,
                    calendarDaysOff = pendingCalendarDaysOff,
                    calendarTasks = pendingCalendarTasks,
                    householdChores = pendingHouseholdChores
                )
            )

            val request = Request.Builder()
                .url("$baseUrl/api/v1/homes/$homeId/sync")
                .addHeader("Authorization", "Bearer $apiToken")
                .post(payloadJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { resp ->
                if (resp.code == 401) {
                    appContext?.let { AppSessionPrefs(it).clearApiToken() }
                    return@withContext Result.failure(
                        AuthRequiredException("Sesión expirada o no autenticada (HTTP 401). Ingresa tu PIN.")
                    )
                }
                if (resp.code == 403) {
                    return@withContext Result.failure(RuntimeException("Acceso denegado al hogar '$homeId' para el usuario $userId."))
                }
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(RuntimeException("Error HTTP ${resp.code} al sincronizar '$homeId'."))
                }
                val rawBody = resp.body?.string() ?: "{}"
                val remote = json.decodeFromString<RemoteSyncResponse>(rawBody)

                // Marcar pendientes subidos como SYNCED antes de aplicar/podar estado remoto
                dao.markSectorsSynced(homeId)
                dao.markLocationsSynced(homeId)
                dao.markInventorySynced(homeId)
                dao.markPricesSynced(homeId)
                dao.markReceiptsSynced(homeId)
                dao.markRequestsSynced(homeId)
                dao.markCalendarActivitiesSynced(homeId)
                dao.markCalendarDaysOffSynced(homeId)
                dao.markCalendarTasksSynced(homeId)
                dao.markHouseholdChoresSynced(homeId)

                // 1) Aplicar sectores 3D del servidor en Room
                remote.sectors3D.forEach { s ->
                    dao.upsertSector(
                        SectorEntity(
                            sectorId = s.sectorId,
                            homeId = homeId,
                            name = s.name,
                            posX = s.posX,
                            posY = s.posY,
                            posZ = s.posZ,
                            widthX = s.widthX,
                            heightY = s.heightY,
                            depthZ = s.depthZ,
                            colorHex = s.colorHex,
                            rotYDeg = s.rotYDeg,
                            updatedAtMillis = s.updatedAtMillis,
                            syncStatus = SyncState.SYNCED
                        )
                    )
                }

                val fallbackSectorIds = mutableSetOf<Long>()
                val fallbackLocationIds = mutableSetOf<Long>()

                suspend fun ensureFallbackSectorId(): Long {
                    val existing = dao.getSectorsForHomeOnce(homeId).firstOrNull()
                    if (existing != null) {
                        fallbackSectorIds.add(existing.sectorId)
                        return existing.sectorId
                    }
                    val createdId = dao.upsertSector(
                        SectorEntity(
                            homeId = homeId,
                            name = "General",
                            syncStatus = SyncState.SYNCED
                        )
                    )
                    fallbackSectorIds.add(createdId)
                    return createdId
                }

                // 2) Aplicar ubicaciones/almacenamientos 3D del servidor en Room
                val knownSectorIds = dao.getSectorsForHomeOnce(homeId).map { it.sectorId }.toMutableSet()
                remote.locations3D.forEach { loc ->
                    val targetSectorId = if (knownSectorIds.contains(loc.sectorId)) {
                        loc.sectorId
                    } else {
                        ensureFallbackSectorId().also { knownSectorIds.add(it) }
                    }
                    dao.upsertLocation(
                        StorageLocationEntity(
                            locationId = loc.locationId,
                            homeId = homeId,
                            sectorId = targetSectorId,
                            name = loc.name,
                            subCompartment = loc.subCompartment,
                            storageType = loc.storageType,
                            relX = loc.relX,
                            relY = loc.relY,
                            relZ = loc.relZ,
                            boxWidth = loc.boxWidth,
                            boxHeight = loc.boxHeight,
                            boxDepth = loc.boxDepth,
                            updatedAtMillis = loc.updatedAtMillis,
                            syncStatus = SyncState.SYNCED
                        )
                    )
                }

                suspend fun ensureFallbackLocationId(): Long {
                    val existingLoc = dao.getLocationsForHomeOnce(homeId).firstOrNull()
                    if (existingLoc != null) {
                        fallbackLocationIds.add(existingLoc.locationId)
                        return existingLoc.locationId
                    }
                    val secId = ensureFallbackSectorId()
                    val createdLocId = dao.upsertLocation(
                        StorageLocationEntity(
                            homeId = homeId,
                            sectorId = secId,
                            name = "Sin asignar",
                            subCompartment = "General",
                            storageType = "AMBIENTE",
                            syncStatus = SyncState.SYNCED
                        )
                    )
                    fallbackLocationIds.add(createdLocId)
                    return createdLocId
                }

                // 3) Aplicar objetos de stock del servidor (incluidos los agregados o editados en Admin Dashboard o App)
                val knownLocationIds = dao.getLocationsForHomeOnce(homeId).map { it.locationId }.toMutableSet()
                val keptRemoteInvIds = mutableListOf<Long>()
                remote.inventoryObjects.forEach { inv ->
                    if (inv.isDeleted) return@forEach
                    keptRemoteInvIds.add(inv.inventoryId)
                    val targetLocationId = if (inv.locationId > 0L && knownLocationIds.contains(inv.locationId)) {
                        inv.locationId
                    } else {
                        ensureFallbackLocationId().also { knownLocationIds.add(it) }
                    }
                    val resolvedPrice = if (inv.unitPriceClp > 0) inv.unitPriceClp else (inv.apparentValueClp ?: 0)
                    val existingProd = dao.findProductByName(inv.productName)
                    val prodId = if (existingProd != null) {
                        if (resolvedPrice > 0 && resolvedPrice != existingProd.lastKnownPrice) {
                            dao.updateProductRow(
                                existingProd.copy(lastKnownPrice = resolvedPrice, syncStatus = SyncState.SYNCED)
                            )
                        }
                        existingProd.productId
                    } else {
                        dao.upsertProduct(
                            ProductEntity(
                                productId = 0L,
                                name = inv.productName,
                                lastKnownPrice = resolvedPrice,
                                syncStatus = SyncState.SYNCED
                            )
                        )
                    }
                    dao.upsertInventoryItem(
                        InventoryItemEntity(
                            inventoryId = inv.inventoryId,
                            homeId = homeId,
                            productId = prodId,
                            locationId = targetLocationId,
                            ownerUserId = inv.ownerUserId,
                            currentQuantity = inv.currentQuantity,
                            minThreshold = inv.minThreshold,
                            shelfHeightRatio = inv.shelfHeightRatio,
                            visibilityMode = inv.visibilityMode,
                            apparentItemName = inv.apparentItemName,
                            apparentValueClp = inv.apparentValueClp,
                            isDeleted = false,
                            updatedAtMillis = inv.updatedAtMillis,
                            syncStatus = SyncState.SYNCED
                        )
                    )
                }

                // Podar elementos SYNCED eliminados en el servidor/Admin Dashboard en orden seguro
                if (keptRemoteInvIds.isEmpty()) {
                    dao.deleteAllSyncedVisibleInventory(homeId, userId)
                } else {
                    dao.deleteSyncedVisibleInventoryNotIn(homeId, userId, keptRemoteInvIds)
                }
                dao.pruneSyncedDeletedInventory(homeId)

                val keepLocIds = (remote.locations3D.map { it.locationId } + fallbackLocationIds).distinct()
                if (keepLocIds.isEmpty()) {
                    dao.deleteAllSyncedLocations(homeId)
                } else {
                    dao.deleteSyncedLocationsNotIn(homeId, keepLocIds)
                }

                val keepSectorIds = (remote.sectors3D.map { it.sectorId } + fallbackSectorIds).distinct()
                if (keepSectorIds.isEmpty()) {
                    dao.deleteAllSyncedSectors(homeId)
                } else {
                    dao.deleteSyncedSectorsNotIn(homeId, keepSectorIds)
                }

                // 3b) Aplicar registros históricos de precios descargados del servidor
                remote.priceRecords.forEach { pr ->
                    if (dao.getPriceRecordById(pr.recordId) == null) {
                        val prodId = dao.upsertProduct(
                            ProductEntity(
                                name = pr.productName.ifBlank { "Producto" },
                                barcodeEan = pr.barcodeEan,
                                lastKnownPrice = pr.capturedPriceClp,
                                regularPrice = pr.normalPriceClp ?: pr.capturedPriceClp,
                                isOnOffer = pr.isOffer,
                                syncStatus = SyncState.SYNCED
                            )
                        )
                        val dateText = pr.recordedDateText.ifBlank { ReceiptDateUtils.formatEpochMillis(pr.recordedAtMillis) }
                        dao.insertPriceRecord(
                            PriceRecordEntity(
                                recordId = pr.recordId,
                                homeId = homeId,
                                productId = prodId,
                                productName = pr.productName.ifBlank { "Producto" },
                                barcodeEan = pr.barcodeEan,
                                storeName = pr.storeName,
                                capturedPriceClp = pr.capturedPriceClp,
                                normalPriceClp = pr.normalPriceClp,
                                promoMinQty = pr.promoMinQty,
                                promoBundlePriceClp = pr.promoBundlePriceClp,
                                unitMeasurePriceText = pr.unitMeasurePriceText,
                                isOffer = pr.isOffer,
                                offerValidityText = pr.offerValidityText,
                                capturedByUserId = pr.capturedByUserId,
                                recordedDateText = dateText,
                                recordedAtMillis = pr.recordedAtMillis,
                                syncStatus = SyncState.SYNCED
                            )
                        )
                    }
                }

                // 4) Aplicar boletas sincronizadas (incluidas fechas e ítems editados en /admin) y podar eliminadas
                val keptReceiptIds = mutableListOf<Long>()
                remote.pastReceipts.forEach { r ->
                    val existingReceipt = dao.getReceiptById(r.receiptId) ?: if (r.folioNumber.isNotBlank()) {
                        dao.findReceiptByFolio(homeId, r.storeName, r.folioNumber)
                    } else null
                    val normalizedDate = ReceiptDateUtils.normalizeDateText(r.purchaseDateText)
                    val dateMillis = ReceiptDateUtils.toEpochMillis(normalizedDate, 0L)
                    val targetReceiptId = dao.insertReceipt(
                        PastPurchaseReceiptEntity(
                            receiptId = existingReceipt?.receiptId ?: r.receiptId,
                            homeId = homeId,
                            storeName = r.storeName,
                            branchName = r.branchName,
                            folioOrNumber = r.folioNumber,
                            purchaseDateText = normalizedDate,
                            purchaseDateMillis = dateMillis,
                            buyerUserId = r.buyerUserId,
                            realTotalClp = r.realTotalClp,
                            globalDiscountClp = r.globalDiscountClp,
                            updatedAtMillis = r.updatedAtMillis,
                            syncStatus = SyncState.SYNCED
                        )
                    )
                    keptReceiptIds.add(targetReceiptId)
                    dao.deleteReceiptItemsForReceipt(targetReceiptId)
                    r.items.forEachIndexed { idx, item ->
                        val fallbackItemId = if (item.receiptItemId > 0L) item.receiptItemId else (targetReceiptId + idx + 1L)
                        dao.insertReceiptItem(
                            ReceiptItemEntity(
                                receiptItemId = fallbackItemId,
                                receiptId = targetReceiptId,
                                ownerUserId = item.ownerUserId,
                                barcodeEan = item.barcodeEan,
                                realItemName = item.realItemName,
                                quantity = item.quantity,
                                realUnitPriceClp = item.realUnitPriceClp,
                                discountClp = item.discountClp,
                                visibilityMode = item.visibilityMode,
                                apparentItemName = item.apparentItemName,
                                apparentUnitPriceClp = item.apparentUnitPriceClp,
                                syncStatus = SyncState.SYNCED
                            )
                        )
                    }
                }
                if (keptReceiptIds.isEmpty()) {
                    dao.deleteAllSyncedReceipts(homeId)
                } else {
                    dao.deleteSyncedReceiptsNotIn(homeId, keptReceiptIds.distinct())
                }

                // 5) Aplicar solicitudes de compra, notificar nuevas/compradas y podar > 7 días
                val sessionPrefs = appContext?.let { AppSessionPrefs(it) }
                val existingLocalById = dao.getRequestsForHomeOnce(homeId).associateBy { it.requestId }
                val nowMillis = System.currentTimeMillis()
                remote.purchaseRequests.forEach { reqItem ->
                    val normalizedStatus = if (reqItem.status == "APROBADA") "COMPRADA" else reqItem.status
                    val normalizedReq = reqItem.copy(
                        homeId = homeId,
                        status = normalizedStatus,
                        syncStatus = SyncState.SYNCED
                    )
                    if (appContext != null && sessionPrefs != null) {
                        if (normalizedReq.shouldNotifyHouseholdMember(userId)) {
                            val currentSig = normalizedReq.itemsSummaryText().trim()
                            val prevSig = sessionPrefs.getNotifiedPendingRequestSignature(userId, normalizedReq.requestId)
                            val existingLocal = existingLocalById[normalizedReq.requestId]
                            val isLegacyAlreadySynced = prevSig == null &&
                                existingLocal != null &&
                                existingLocal.syncStatus == SyncState.SYNCED &&
                                existingLocal.itemsSummaryText().trim() == currentSig &&
                                (nowMillis - normalizedReq.updatedAtMillis) > 24L * 60L * 60L * 1000L
                            if (isLegacyAlreadySynced) {
                                sessionPrefs.setNotifiedPendingRequestSignature(userId, normalizedReq.requestId, currentSig)
                            } else if (prevSig != currentSig) {
                                HogarNotificationHelper.notifyNewPurchaseRequest(
                                    appContext,
                                    normalizedReq,
                                    isUpdate = prevSig != null
                                )
                                sessionPrefs.setNotifiedPendingRequestSignature(userId, normalizedReq.requestId, currentSig)
                            }
                        }
                        if (!normalizedReq.isDeleted && normalizedReq.isBought() && normalizedReq.requesterUserId == userId) {
                            if (!sessionPrefs.wasRequestFulfillmentNotified(userId, normalizedReq.requestId)) {
                                if (normalizedReq.boughtByUserId != userId) {
                                    HogarNotificationHelper.notifyRequestFulfilled(appContext, normalizedReq)
                                }
                                sessionPrefs.markRequestFulfillmentNotified(userId, normalizedReq.requestId)
                            }
                        }
                    }
                    dao.insertPurchaseRequest(normalizedReq)
                }
                val weekAgoCutoff = System.currentTimeMillis() - (7L * 24L * 60L * 60L * 1000L)
                dao.pruneExpiredRequests(homeId, weekAgoCutoff)

                // 6) Aplicar calendario: actividades, días libres, tareas y quehaceres
                val keptCalActIds = mutableListOf<Long>()
                remote.calendarActivities.forEach { act ->
                    if (act.isDeleted) return@forEach
                    keptCalActIds.add(act.activityId)
                    dao.upsertCalendarActivity(act.copy(homeId = homeId, syncStatus = SyncState.SYNCED))
                }
                if (keptCalActIds.isEmpty()) {
                    dao.deleteAllSyncedVisibleCalendarActivities(homeId, userId)
                } else {
                    dao.deleteSyncedVisibleCalendarActivitiesNotIn(homeId, userId, keptCalActIds.distinct())
                }
                dao.pruneSyncedDeletedCalendarActivities(homeId)

                val keptOffIds = mutableListOf<Long>()
                remote.calendarDaysOff.forEach { off ->
                    if (off.isDeleted) return@forEach
                    keptOffIds.add(off.dayOffId)
                    dao.upsertCalendarDayOff(off.copy(homeId = homeId, syncStatus = SyncState.SYNCED))
                }
                if (keptOffIds.isEmpty()) {
                    dao.deleteAllSyncedVisibleCalendarDaysOff(homeId, userId)
                } else {
                    dao.deleteSyncedVisibleCalendarDaysOffNotIn(homeId, userId, keptOffIds.distinct())
                }
                dao.pruneSyncedDeletedCalendarDaysOff(homeId)

                val keptTaskIds = mutableListOf<Long>()
                remote.calendarTasks.forEach { t ->
                    if (t.isDeleted) return@forEach
                    keptTaskIds.add(t.taskId)
                    dao.upsertCalendarTask(t.copy(homeId = homeId, syncStatus = SyncState.SYNCED))
                }
                if (keptTaskIds.isEmpty()) {
                    dao.deleteAllSyncedVisibleCalendarTasks(homeId, userId)
                } else {
                    dao.deleteSyncedVisibleCalendarTasksNotIn(homeId, userId, keptTaskIds.distinct())
                }
                dao.pruneSyncedDeletedCalendarTasks(homeId)

                val keptChoreIds = mutableListOf<Long>()
                remote.householdChores.forEach { ch ->
                    if (ch.isDeleted) return@forEach
                    keptChoreIds.add(ch.choreId)
                    dao.upsertHouseholdChore(ch.copy(homeId = homeId, syncStatus = SyncState.SYNCED))
                }
                if (keptChoreIds.isEmpty()) {
                    dao.deleteAllSyncedVisibleHouseholdChores(homeId, userId)
                } else {
                    dao.deleteSyncedVisibleHouseholdChoresNotIn(homeId, userId, keptChoreIds.distinct())
                }
                dao.pruneSyncedDeletedHouseholdChores(homeId)

                TodayCalendarWidgetProvider.refreshAllWidgets(appContext)

                Result.success(
                    "Sincronizado: ${remote.sectors3D.size} sectores, ${remote.inventoryObjects.size} stock, ${remote.calendarActivities.size} agenda, ${remote.householdChores.size} quehaceres."
                )
            }
        } catch (e: AuthRequiredException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(RuntimeException("Sin conexión al servidor ($baseUrl). Tus cambios siguen guardados localmente."))
        }
    }
}

// =========================================================================
// 4. AUTO-ACTUALIZACIÓN OTA DESDE TU SERVIDOR (SIN COPIAR APK MANUALMENTE)
// =========================================================================

@Serializable
data class AppVersionInfo(
    val versionCode: Int,
    val versionName: String,
    val changelog: String = "",
    val apkPath: String = "/api/v1/app/latest.apk"
)

class SelfHostedApkUpdater(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    suspend fun checkForUpdate(
        serverBaseUrl: String,
        currentVersionCode: Int,
        apiToken: String = ""
    ): Result<AppVersionInfo?> =
        withContext(Dispatchers.IO) {
            val baseUrl = serverBaseUrl.trim().removeSuffix("/")
            try {
                val url = "$baseUrl/api/v1/app/version?t=${System.currentTimeMillis()}"
                val reqBuilder = Request.Builder()
                    .url(url)
                    .addHeader("Cache-Control", "no-cache, no-store")
                    .get()
                if (apiToken.isNotBlank()) {
                    reqBuilder.addHeader("Authorization", "Bearer $apiToken")
                }
                httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext Result.success(null)
                    val info = json.decodeFromString<AppVersionInfo>(
                        resp.body?.string() ?: return@withContext Result.success(null)
                    )
                    if (info.versionCode > currentVersionCode) Result.success(info) else Result.success(null)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /**
     * Descarga el APK desde tu servidor local, valida su versionCode real y abre el instalador nativo.
     * Requiere FileProvider configurado en AndroidManifest.xml con authority "${applicationId}.provider".
     */
    @Suppress("DEPRECATION")
    suspend fun downloadAndInstallApk(
        serverBaseUrl: String,
        apkPath: String = "/api/v1/app/latest.apk",
        expectedVersionCode: Int = 0,
        apiToken: String = ""
    ): Result<String> = withContext(Dispatchers.IO) {
        val baseUrl = serverBaseUrl.trim().removeSuffix("/")
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                withContext(Dispatchers.Main) {
                    context.startActivity(permIntent)
                }
                return@withContext Result.failure(
                    RuntimeException("Habilita 'Instalar apps desconocidas' para MiHogar y vuelve a tocar Actualizar.")
                )
            }

            context.cacheDir.listFiles { _, name ->
                name.startsWith("mihogar_update") && name.endsWith(".apk")
            }?.forEach { it.delete() }

            val now = System.currentTimeMillis()
            val normalizedPath = if (apkPath.startsWith("/")) apkPath else "/$apkPath"
            val separator = if (normalizedPath.contains("?")) "&" else "?"
            val reqBuilder = Request.Builder()
                .url("$baseUrl$normalizedPath${separator}t=$now")
                .addHeader("Cache-Control", "no-cache, no-store")
                .get()
            if (apiToken.isNotBlank()) {
                reqBuilder.addHeader("Authorization", "Bearer $apiToken")
            }
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(RuntimeException("No se encontró APK en el servidor (HTTP ${resp.code})."))
                }
                val apkFile = File(context.cacheDir, "mihogar_update_v${expectedVersionCode}_$now.apk")
                resp.body?.byteStream()?.use { input ->
                    apkFile.outputStream().use { output -> input.copyTo(output) }
                }

                val archiveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.packageManager.getPackageArchiveInfo(
                        apkFile.absolutePath,
                        PackageManager.PackageInfoFlags.of(0)
                    )
                } else {
                    context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)
                } ?: run {
                    apkFile.delete()
                    return@withContext Result.failure(RuntimeException("El archivo APK descargado está incompleto o corrupto."))
                }

                val downloadedCode = PackageInfoCompat.getLongVersionCode(archiveInfo).toInt()
                val downloadedName = archiveInfo.versionName ?: "?"
                if (expectedVersionCode > 0 && downloadedCode < expectedVersionCode) {
                    apkFile.delete()
                    return@withContext Result.failure(
                        RuntimeException("El servidor entregó un APK antiguo: v$downloadedName (código $downloadedCode).")
                    )
                }

                val contentUri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.provider",
                    apkFile
                )
                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(contentUri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                withContext(Dispatchers.Main) {
                    context.startActivity(installIntent)
                }
                Result.success("Instalador abierto para APK verificado v$downloadedName (código $downloadedCode). Confirma 'Actualizar' en Android.")
            }
        } catch (e: Exception) {
            Result.failure(RuntimeException("Error descargando actualización: ${e.localizedMessage}"))
        }
    }
}
