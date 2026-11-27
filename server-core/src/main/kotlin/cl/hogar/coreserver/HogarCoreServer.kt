package cl.hogar.coreserver

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlin.math.ceil

/**
 * =========================================================================
 * HOGAR CORE SERVER v4.3.1 (Auth Estricta Bearer + PBKDF2 + Anti-Fuerza Bruta)
 * =========================================================================
 */

@Serializable
data class ServerUser(
    val userId: String,
    val username: String,
    val displayName: String,
    val pinHash: String? = null,
    val mustSetPin: Boolean = true,
    val isAdmin: Boolean = false,
    val apiToken: String = "",
    val sessionTokens: MutableList<String> = mutableListOf()
)

@Serializable
data class PublicUserInfoDto(
    val userId: String,
    val username: String,
    val displayName: String,
    val mustSetPin: Boolean
)

@Serializable
data class HomeMembership(
    val userId: String,
    val homeId: String,
    val role: String
)

@Serializable
data class Sector3DDto(
    val sectorId: Long,
    val homeId: String,
    val name: String,
    val posX: Float, val posY: Float, val posZ: Float,
    val widthX: Float, val heightY: Float, val depthZ: Float,
    val colorHex: Long,
    val rotYDeg: Float = 0f,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Serializable
data class StorageLocation3DDto(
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
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Serializable
data class InventoryObjectDto(
    val inventoryId: Long,
    val homeId: String,
    val productId: Long,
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
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Serializable
data class PriceRecordDto(
    val recordId: Long,
    val homeId: String,
    val barcodeEan: String? = null,
    val productName: String = "",
    val storeName: String = "Lider",
    val capturedPriceClp: Int,
    val normalPriceClp: Int? = null,
    val promoMinQty: Int? = null,
    val promoBundlePriceClp: Int? = null,
    val unitMeasurePriceText: String? = null,
    val isOffer: Boolean = false,
    val offerValidityText: String? = null,
    val capturedByUserId: String,
    val recordedDateText: String = "",
    val recordedAtMillis: Long = System.currentTimeMillis()
)

@Serializable
data class ReceiptItemDto(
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
data class PastReceiptDto(
    val receiptId: Long,
    val homeId: String,
    val storeName: String = "Lider",
    val branchName: String = "",
    val folioNumber: String = "",
    val purchaseDateText: String = "",
    val buyerUserId: String = "user_admin",
    val realTotalClp: Int = 0,
    val globalDiscountClp: Int = 0,
    val items: List<ReceiptItemDto> = emptyList(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Serializable
data class PurchaseRequestDto(
    val requestId: Long,
    val homeId: String,
    val requesterUserId: String,
    val requesterName: String,
    val requestedItemName: String,
    val quantity: Int = 1,
    val estimatedPriceClp: Int = 0,
    val visibilityMode: String = "PUBLIC",
    val apparentItemName: String? = null,
    val apparentPriceClp: Int? = null,
    val status: String = "PENDIENTE",
    val targetScope: String = "EVERYONE",
    val itemsJson: String = "[]",
    val boughtAtMillis: Long? = null,
    val boughtByUserId: String? = null,
    val boughtByName: String? = null,
    val isDeleted: Boolean = false,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Serializable
data class CalendarActivityDto(
    val activityId: Long,
    val homeId: String,
    val ownerUserId: String,
    val ownerName: String = "",
    val title: String,
    val activityType: String = "EVENT", // CLASS, WORK, EVENT
    val visibilityScope: String = "EVERYONE", // EVERYONE | SELF
    val colorHex: Long = 0xFF38BDF8,
    val location: String = "",
    val notes: String = "",
    val isRecurringWeekly: Boolean = false,
    val startDateIso: String,
    val endDateIso: String = "",
    val isAllDay: Boolean = false,
    val startTimeText: String = "",
    val endTimeText: String = "",
    val blocksJson: String = "[]",
    val lunchBreaksJson: String = "[]",
    val googleCalendarId: String? = null,
    val googleEventId: String? = null,
    val isDeleted: Boolean = false,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Serializable
data class CalendarDayOffDto(
    val dayOffId: Long,
    val homeId: String,
    val ownerUserId: String,
    val ownerName: String = "",
    val title: String,
    val startDateIso: String,
    val endDateIso: String,
    val isFullDay: Boolean = true,
    val startTimeText: String = "",
    val endTimeText: String = "",
    val targetActivityType: String = "ALL", // ALL, WORK, CLASS, EVENT, SPECIFIC
    val targetActivityId: Long? = null,
    val colorHex: Long = 0xFFF59E0B,
    val visibilityScope: String = "EVERYONE",
    val isDeleted: Boolean = false,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Serializable
data class CalendarTaskDto(
    val taskId: Long,
    val homeId: String,
    val ownerUserId: String,
    val ownerName: String = "",
    val title: String,
    val notes: String = "",
    val dueDateIso: String,
    val dueTimeText: String = "",
    val priority: String = "NORMAL",
    val visibilityScope: String = "EVERYONE",
    val isCompleted: Boolean = false,
    val completedAtMillis: Long? = null,
    val isDeleted: Boolean = false,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Serializable
data class HouseholdChoreDto(
    val choreId: Long,
    val homeId: String,
    val title: String,
    val notes: String = "",
    val scheduleMode: String = "EVERY_N_DAYS", // EVERY_N_DAYS, WEEKLY_DAYS, ONCE
    val repeatEveryDays: Int = 3,
    val daysOfWeekCsv: String = "",
    val scheduledTimeText: String = "",
    val nextDueDateIso: String,
    val assignedUserId: String? = null,
    val assignedUserName: String? = null,
    val visibilityScope: String = "EVERYONE",
    val createdByUserId: String = "",
    val lastDoneByUserId: String? = null,
    val lastDoneByName: String? = null,
    val lastDoneAtMillis: Long? = null,
    val lastDoneDateText: String? = null,
    val completionHistoryJson: String = "[]",
    val isDeleted: Boolean = false,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Serializable
data class HomeRecord(
    val homeId: String,
    val name: String,
    val description: String = "",
    val sectors3D: MutableList<Sector3DDto> = mutableListOf(),
    val locations3D: MutableList<StorageLocation3DDto> = mutableListOf(),
    val inventoryObjects: MutableList<InventoryObjectDto> = mutableListOf(),
    val priceRecords: MutableList<PriceRecordDto> = mutableListOf(),
    val pastReceipts: MutableList<PastReceiptDto> = mutableListOf(),
    val purchaseRequests: MutableList<PurchaseRequestDto> = mutableListOf(),
    val calendarActivities: MutableList<CalendarActivityDto> = mutableListOf(),
    val calendarDaysOff: MutableList<CalendarDayOffDto> = mutableListOf(),
    val calendarTasks: MutableList<CalendarTaskDto> = mutableListOf(),
    val householdChores: MutableList<HouseholdChoreDto> = mutableListOf()
)

@Serializable
data class HomeSummaryDto(
    val homeId: String,
    val name: String,
    val description: String,
    val userRole: String,
    val sectorCount: Int,
    val storageCount: Int,
    val objectCount: Int
)

@Serializable
data class LoginRequest(val username: String, val pin: String? = null)

@Serializable
data class SetPinRequest(val username: String, val newPin: String)

@Serializable
data class AuthResponse(
    val status: String,
    val userId: String? = null,
    val username: String? = null,
    val displayName: String? = null,
    val apiToken: String? = null,
    val message: String = "",
    val isAdmin: Boolean = false
)

@Serializable
data class CreateUserAdminRequest(
    val username: String,
    val displayName: String,
    val isAdmin: Boolean = false,
    val homeRoles: Map<String, String> = emptyMap()
)

@Serializable
data class UpdateUserAdminRequest(
    val username: String? = null,
    val displayName: String? = null,
    val isAdmin: Boolean? = null,
    val mustSetPin: Boolean? = null,
    val resetPin: Boolean = false,
    val homeRoles: Map<String, String>? = null
)

@Serializable
data class HomeSyncRequest(
    val clientTimestampMillis: Long,
    val sectors3D: List<Sector3DDto> = emptyList(),
    val locations3D: List<StorageLocation3DDto> = emptyList(),
    val inventoryObjects: List<InventoryObjectDto> = emptyList(),
    val priceRecords: List<PriceRecordDto> = emptyList(),
    val pastReceipts: List<PastReceiptDto> = emptyList(),
    val purchaseRequests: List<PurchaseRequestDto> = emptyList(),
    val calendarActivities: List<CalendarActivityDto> = emptyList(),
    val calendarDaysOff: List<CalendarDayOffDto> = emptyList(),
    val calendarTasks: List<CalendarTaskDto> = emptyList(),
    val householdChores: List<HouseholdChoreDto> = emptyList()
)

@Serializable
data class HomeSyncResponse(
    val homeId: String,
    val homeName: String,
    val serverTimestampMillis: Long,
    val sectors3D: List<Sector3DDto>,
    val locations3D: List<StorageLocation3DDto>,
    val inventoryObjects: List<InventoryObjectDto>,
    val priceRecords: List<PriceRecordDto>,
    val pastReceipts: List<PastReceiptDto>,
    val purchaseRequests: List<PurchaseRequestDto>,
    val calendarActivities: List<CalendarActivityDto> = emptyList(),
    val calendarDaysOff: List<CalendarDayOffDto> = emptyList(),
    val calendarTasks: List<CalendarTaskDto> = emptyList(),
    val householdChores: List<HouseholdChoreDto> = emptyList()
)

@Serializable
data class ServerDatabaseState(
    val users: MutableList<ServerUser> = mutableListOf(),
    val memberships: MutableList<HomeMembership> = mutableListOf(),
    val homes: MutableMap<String, HomeRecord> = mutableMapOf()
)

@Serializable
data class ErrorResponse(val error: String)

class PayloadTooLargeException(message: String) : RuntimeException(message)

data class ApiOutcome<T>(
    val statusCode: Int,
    val body: T? = null,
    val error: String? = null
)

object LoginRateLimiter {
    private const val WINDOW_MILLIS = 15L * 60L * 1000L
    private const val LOCKOUT_MILLIS = 15L * 60L * 1000L
    private const val MAX_USER_FAILURES = 5
    private const val MAX_IP_FAILURES = 15
    private const val AUTH_LIST_WINDOW_MILLIS = 60L * 1000L
    private const val MAX_AUTH_LIST_PER_MIN = 60

    private data class FailureBucket(
        var count: Int = 0,
        var windowStartMillis: Long = 0L,
        var lockedUntilMillis: Long = 0L
    )

    private data class RequestBucket(
        var count: Int = 0,
        var windowStartMillis: Long = 0L
    )

    private val failureBuckets = ConcurrentHashMap<String, FailureBucket>()
    private val authListBuckets = ConcurrentHashMap<String, RequestBucket>()

    @Synchronized
    fun checkLocked(username: String, clientIp: String, now: Long = System.currentTimeMillis()): Long? {
        val cleanUser = username.trim().lowercase()
        val keys = listOfNotNull(
            cleanUser.takeIf { it.isNotBlank() }?.let { "user:$it" },
            clientIp.takeIf { it.isNotBlank() }?.let { "ip:$it" }
        )
        var maxRemaining = 0L
        for (key in keys) {
            val b = failureBuckets[key] ?: continue
            if (b.lockedUntilMillis > now) {
                maxRemaining = maxOf(maxRemaining, b.lockedUntilMillis - now)
            } else if (b.lockedUntilMillis in 1..now) {
                failureBuckets.remove(key)
            }
        }
        return if (maxRemaining > 0L) maxRemaining else null
    }

    @Synchronized
    fun recordFailure(username: String?, clientIp: String, now: Long = System.currentTimeMillis()): Long? {
        val cleanUser = username?.trim()?.lowercase().orEmpty()
        var lockedMillis: Long? = null
        if (cleanUser.isNotBlank()) {
            val rem = bumpFailure("user:$cleanUser", MAX_USER_FAILURES, now)
            if (rem != null) lockedMillis = maxOf(lockedMillis ?: 0L, rem)
        }
        if (clientIp.isNotBlank()) {
            val rem = bumpFailure("ip:$clientIp", MAX_IP_FAILURES, now)
            if (rem != null) lockedMillis = maxOf(lockedMillis ?: 0L, rem)
        }
        return lockedMillis
    }

    private fun bumpFailure(key: String, maxFailures: Int, now: Long): Long? {
        val bucket = failureBuckets.getOrPut(key) { FailureBucket(windowStartMillis = now) }
        if (bucket.lockedUntilMillis > now) {
            return bucket.lockedUntilMillis - now
        }
        if (now - bucket.windowStartMillis > WINDOW_MILLIS) {
            bucket.count = 0
            bucket.windowStartMillis = now
            bucket.lockedUntilMillis = 0L
        }
        bucket.count += 1
        if (bucket.count >= maxFailures) {
            bucket.lockedUntilMillis = now + LOCKOUT_MILLIS
            return LOCKOUT_MILLIS
        }
        return null
    }

    @Synchronized
    fun clearUserFailures(username: String) {
        val cleanUser = username.trim().lowercase()
        if (cleanUser.isNotBlank()) {
            failureBuckets.remove("user:$cleanUser")
        }
    }

    @Synchronized
    fun allowAuthListRequest(clientIp: String, now: Long = System.currentTimeMillis()): Boolean {
        val key = "list:${clientIp.ifBlank { "unknown" }}"
        val bucket = authListBuckets.getOrPut(key) { RequestBucket(windowStartMillis = now) }
        if (now - bucket.windowStartMillis > AUTH_LIST_WINDOW_MILLIS) {
            bucket.count = 0
            bucket.windowStartMillis = now
        }
        bucket.count += 1
        return bucket.count <= MAX_AUTH_LIST_PER_MIN
    }
}

private fun resolveClientIp(exchange: HttpExchange): String {
    val remoteAddr = exchange.remoteAddress?.address
    val isLoopback = remoteAddr?.isLoopbackAddress == true
    if (isLoopback) {
        val cfIp = exchange.requestHeaders.getFirst("CF-Connecting-IP")?.trim()
        if (!cfIp.isNullOrBlank()) return cfIp
        val forwarded = exchange.requestHeaders.getFirst("X-Forwarded-For")
            ?.split(",")
            ?.firstOrNull()
            ?.trim()
        if (!forwarded.isNullOrBlank()) return forwarded
    }
    return remoteAddr?.hostAddress ?: "unknown"
}

object CoreRepository {
    const val REDACTED_SECRET = "[REDACTED]"
    private const val PBKDF2_PREFIX = "pbkdf2$"
    private const val PBKDF2_ITERATIONS = 120_000
    private const val PBKDF2_KEY_BITS = 256
    private const val MAX_SESSION_TOKENS = 10

    private val secureRandom = SecureRandom()
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
    private val dbFile = File(System.getProperty("hogar.db.file") ?: "hogar_core_data.json").absoluteFile
    val dbFilePath: String get() = dbFile.path
    var state: ServerDatabaseState = loadOrInitialize()
        private set

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun hexToBytes(hex: String): ByteArray? {
        if (hex.length % 2 != 0) return null
        return runCatching {
            ByteArray(hex.length / 2) { idx ->
                hex.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
            }
        }.getOrNull()
    }

    private fun derivePbkdf2(pin: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, PBKDF2_KEY_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    fun hashPin(pin: String): String {
        val salt = ByteArray(16)
        secureRandom.nextBytes(salt)
        val derived = derivePbkdf2(pin, salt, PBKDF2_ITERATIONS)
        return "$PBKDF2_PREFIX$PBKDF2_ITERATIONS$${salt.toHex()}$${derived.toHex()}"
    }

    private fun legacySha256Hex(pin: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(pin.toByteArray(StandardCharsets.UTF_8))
        return digest.toHex()
    }

    fun constantTimeEquals(a: String, b: String): Boolean =
        MessageDigest.isEqual(a.toByteArray(StandardCharsets.UTF_8), b.toByteArray(StandardCharsets.UTF_8))

    /**
     * Verifica el PIN contra hashes PBKDF2 modernos o SHA-256 heredados.
     * Retorna Pair(coincide, requiereUpgradeAPbkdf2).
     */
    private fun verifyPin(pin: String, storedHash: String?): Pair<Boolean, Boolean> {
        if (storedHash.isNullOrBlank()) return false to false
        if (storedHash.startsWith(PBKDF2_PREFIX)) {
            val parts = storedHash.split('$')
            if (parts.size != 4) return false to false
            val iterations = parts[1].toIntOrNull() ?: return false to false
            if (iterations < 10_000 || iterations > 1_000_000) return false to false
            val salt = hexToBytes(parts[2]) ?: return false to false
            val expected = hexToBytes(parts[3]) ?: return false to false
            val actual = derivePbkdf2(pin, salt, iterations)
            return MessageDigest.isEqual(actual, expected) to false
        }
        val legacyMatch = constantTimeEquals(legacySha256Hex(pin), storedHash)
        return legacyMatch to legacyMatch
    }

    private fun generateToken(): String {
        val bytes = ByteArray(32)
        secureRandom.nextBytes(bytes)
        return "tok_${bytes.toHex()}"
    }

    private fun isStrongToken(token: String?): Boolean {
        if (token.isNullOrBlank()) return false
        return token.startsWith("tok_") && token.length >= 68
    }

    private fun ServerUser.redacted(): ServerUser = copy(
        pinHash = if (pinHash.isNullOrBlank()) null else REDACTED_SECRET,
        apiToken = if (apiToken.isBlank()) "" else REDACTED_SECRET,
        sessionTokens = mutableListOf()
    )

    private fun normalizeUsers(target: ServerDatabaseState): Boolean {
        var changed = false
        for (i in target.users.indices) {
            val u = target.users[i]
            val fixedMustSetPin = u.mustSetPin || u.pinHash.isNullOrBlank()
            if (fixedMustSetPin != u.mustSetPin) changed = true

            val validSessions = u.sessionTokens.filter { isStrongToken(it) }.distinct().takeLast(MAX_SESSION_TOKENS).toMutableList()
            if (validSessions.size != u.sessionTokens.size) changed = true

            val fixedApiToken: String
            if (fixedMustSetPin) {
                fixedApiToken = ""
                if (validSessions.isNotEmpty()) changed = true
                validSessions.clear()
                if (u.apiToken.isNotEmpty()) changed = true
            } else {
                fixedApiToken = if (isStrongToken(u.apiToken)) {
                    u.apiToken
                } else {
                    changed = true
                    validSessions.lastOrNull() ?: generateToken()
                }
                if (!validSessions.contains(fixedApiToken)) {
                    validSessions.add(fixedApiToken)
                    if (validSessions.size > MAX_SESSION_TOKENS) {
                        validSessions.removeAt(0)
                    }
                    changed = true
                }
            }

            if (fixedApiToken != u.apiToken || fixedMustSetPin != u.mustSetPin || validSessions != u.sessionTokens) {
                target.users[i] = u.copy(
                    mustSetPin = fixedMustSetPin,
                    apiToken = fixedApiToken,
                    sessionTokens = validSessions
                )
            }
        }
        return changed
    }

    @Synchronized
    private fun loadOrInitialize(): ServerDatabaseState {
        if (dbFile.exists()) {
            val loaded = runCatching {
                val raw = dbFile.readText(StandardCharsets.UTF_8)
                require(raw.isNotBlank()) { "El archivo de base de datos está vacío." }
                json.decodeFromString<ServerDatabaseState>(raw)
            }.onFailure { err ->
                System.err.println("[CoreRepository] ERROR al leer ${dbFile.path}: ${err.message}")
                err.printStackTrace(System.err)
                val backup = File(dbFile.parentFile, "${dbFile.name}.corrupt.${System.currentTimeMillis()}")
                runCatching {
                    dbFile.copyTo(backup, overwrite = true)
                    System.err.println("[CoreRepository] Respaldo del archivo corrupto guardado en: ${backup.path}")
                }
            }.getOrNull()

            if (loaded != null) {
                val normalized = normalizeUsers(loaded)
                if (normalized) persist(loaded)
                println("[CoreRepository] Estado cargado desde ${dbFile.path} (${loaded.users.size} usuarios, ${loaded.homes.size} hogares)")
                return loaded
            }
        }
        val initial = createDefaultState()
        persist(initial)
        println("[CoreRepository] Estado inicial creado y guardado en ${dbFile.path}")
        return initial
    }

    private fun createDefaultState(): ServerDatabaseState {
        return ServerDatabaseState(
            users = mutableListOf(
                ServerUser("user_admin", "admin", "Administrador del Hogar", null, true, true, ""),
                ServerUser("user_2", "familiar", "Integrante Familiar", null, true, false, "")
            ),
            memberships = mutableListOf(
                HomeMembership("user_admin", "depto_principal", "OWNER"),
                HomeMembership("user_2", "depto_principal", "MEMBER"),
                HomeMembership("user_admin", "segundo_hogar", "OWNER")
            ),
            homes = mutableMapOf(
                "depto_principal" to HomeRecord(
                    homeId = "depto_principal",
                    name = "Departamento Principal",
                    description = "Departamento de 8 sectores reconstruido desde video",
                    sectors3D = mutableListOf(
                        Sector3DDto(1, "depto_principal", "Balcón", -5.4f, 0f, -2.4f, 1.4f, 2.3f, 3.6f, 0xFFB8A99A),
                        Sector3DDto(2, "depto_principal", "Living", -4.0f, 0f, -2.4f, 3.8f, 2.4f, 3.6f, 0xFF7FD4BC),
                        Sector3DDto(3, "depto_principal", "Comedor", -0.2f, 0f, -2.4f, 3.6f, 2.4f, 3.6f, 0xFF7FD4BC),
                        Sector3DDto(4, "depto_principal", "Cocina", -0.2f, 0f, -5.2f, 3.2f, 2.4f, 2.8f, 0xFF4FC3F7),
                        Sector3DDto(5, "depto_principal", "Pasillo", 3.4f, 0f, -2.0f, 2.6f, 2.4f, 1.4f, 0xFF7FD4BC),
                        Sector3DDto(6, "depto_principal", "Dormitorio Azul", 3.4f, 0f, -5.2f, 3.2f, 2.4f, 3.2f, 0xFF5B8AB8),
                        Sector3DDto(7, "depto_principal", "Dormitorio Lila", 3.4f, 0f, -0.6f, 3.6f, 2.4f, 3.6f, 0xFFB39DDB),
                        Sector3DDto(8, "depto_principal", "Baño", 6.0f, 0f, -3.2f, 2.2f, 2.4f, 2.6f, 0xFFE2E8F0)
                    )
                ),
                "segundo_hogar" to HomeRecord(
                    homeId = "segundo_hogar",
                    name = "Segundo Hogar / Bodega",
                    description = "Hogar independiente con lista propia de usuarios autorizados"
                )
            )
        )
    }

    @Synchronized
    fun persist(current: ServerDatabaseState = state) {
        dbFile.parentFile?.mkdirs()
        val tmpFile = File(dbFile.parentFile, "${dbFile.name}.tmp")
        val bytes = json.encodeToString(current).toByteArray(StandardCharsets.UTF_8)
        FileOutputStream(tmpFile).use { fos ->
            fos.write(bytes)
            fos.flush()
            fos.fd.sync()
        }
        try {
            Files.move(tmpFile.toPath(), dbFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: Exception) {
            Files.move(tmpFile.toPath(), dbFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    @Synchronized
    fun getStateJson(): String {
        val redactedState = state.copy(
            users = state.users.map { it.redacted() }.toMutableList()
        )
        return json.encodeToString(redactedState)
    }

    @Synchronized
    fun replaceState(newState: ServerDatabaseState): ServerDatabaseState {
        val existingById = state.users.associateBy { it.userId }
        val existingByUsername = state.users.associateBy { it.username.lowercase() }

        val mergedUsers = newState.users.map { inc ->
            val existing = existingById[inc.userId] ?: existingByUsername[inc.username.trim().lowercase()]
            val resolvedPinHash = when {
                inc.mustSetPin -> null
                inc.pinHash == REDACTED_SECRET -> existing?.pinHash
                inc.pinHash.isNullOrBlank() -> existing?.pinHash
                else -> inc.pinHash
            }
            val resolvedMustSetPin = inc.mustSetPin || resolvedPinHash.isNullOrBlank()
            val resolvedSessions = if (resolvedMustSetPin) {
                mutableListOf()
            } else {
                existing?.sessionTokens?.filter { isStrongToken(it) }?.toMutableList() ?: mutableListOf()
            }
            val resolvedApiToken = when {
                resolvedMustSetPin -> ""
                inc.apiToken == REDACTED_SECRET || !isStrongToken(inc.apiToken) ->
                    existing?.apiToken?.takeIf { isStrongToken(it) } ?: ""
                else -> inc.apiToken
            }
            inc.copy(
                username = inc.username.trim().lowercase(),
                displayName = inc.displayName.trim(),
                pinHash = resolvedPinHash,
                mustSetPin = resolvedMustSetPin,
                apiToken = resolvedApiToken,
                sessionTokens = resolvedSessions
            )
        }.toMutableList()

        require(mergedUsers.any { it.isAdmin }) {
            "Debe existir al menos un usuario con permisos de administrador (isAdmin = true)."
        }

        val sanitizedState = newState.copy(users = mergedUsers)
        normalizeUsers(sanitizedState)
        state = sanitizedState
        persist(sanitizedState)
        return state
    }

    @Synchronized
    fun getPublicUsers(): List<PublicUserInfoDto> {
        return state.users.map {
            PublicUserInfoDto(it.userId, it.username, it.displayName, it.mustSetPin || it.pinHash == null)
        }
    }

    @Synchronized
    fun loginUser(username: String, pin: String?, clientIp: String = "unknown"): Pair<Int, AuthResponse> {
        LoginRateLimiter.checkLocked(username, clientIp)?.let { remainingMs ->
            val mins = ceil(remainingMs / 60_000.0).toInt().coerceAtLeast(1)
            return 429 to AuthResponse(
                status = "RATE_LIMITED",
                message = "Demasiados intentos fallidos. Intenta nuevamente en $mins min."
            )
        }

        val idx = state.users.indexOfFirst { it.username.equals(username.trim(), ignoreCase = true) }
        if (idx == -1) {
            LoginRateLimiter.recordFailure(username, clientIp)
            return 401 to AuthResponse("INVALID_CREDENTIALS", message = "Credenciales inválidas.")
        }
        var user = state.users[idx]
        if (user.mustSetPin || user.pinHash.isNullOrBlank()) {
            return 200 to AuthResponse(
                status = "MUST_SET_PIN",
                userId = user.userId,
                username = user.username,
                displayName = user.displayName,
                message = "Primer inicio de sesión: debes establecer un PIN de 4 dígitos.",
                isAdmin = user.isAdmin
            )
        }
        val pinInput = pin?.trim() ?: ""
        if (pinInput.isBlank()) {
            return 401 to AuthResponse(
                status = "PIN_REQUIRED",
                userId = user.userId,
                username = user.username,
                displayName = user.displayName,
                message = "Ingresa tu PIN de 4 dígitos.",
                isAdmin = user.isAdmin
            )
        }
        val (matches, shouldUpgrade) = verifyPin(pinInput, user.pinHash)
        if (!matches) {
            val lockedMs = LoginRateLimiter.recordFailure(user.username, clientIp)
            if (lockedMs != null) {
                val mins = ceil(lockedMs / 60_000.0).toInt().coerceAtLeast(1)
                return 429 to AuthResponse(
                    status = "RATE_LIMITED",
                    message = "Demasiados intentos fallidos. Cuenta bloqueada temporalmente por $mins min."
                )
            }
            return 401 to AuthResponse("INVALID_CREDENTIALS", message = "PIN incorrecto.")
        }

        LoginRateLimiter.clearUserFailures(user.username)
        val sessionToken = generateToken()
        val updatedTokens = user.sessionTokens.filter { isStrongToken(it) }.toMutableList()
        updatedTokens.add(sessionToken)
        while (updatedTokens.size > MAX_SESSION_TOKENS) {
            updatedTokens.removeAt(0)
        }
        user = user.copy(
            pinHash = if (shouldUpgrade) hashPin(pinInput) else user.pinHash,
            mustSetPin = false,
            apiToken = sessionToken,
            sessionTokens = updatedTokens
        )
        state.users[idx] = user
        persist()
        return 200 to AuthResponse(
            status = "OK",
            userId = user.userId,
            username = user.username,
            displayName = user.displayName,
            apiToken = sessionToken,
            message = "Sesión iniciada.",
            isAdmin = user.isAdmin
        )
    }

    @Synchronized
    fun setUserPin(username: String, rawPin: String, clientIp: String = "unknown"): ApiOutcome<AuthResponse> {
        LoginRateLimiter.checkLocked(username, clientIp)?.let { remainingMs ->
            val mins = ceil(remainingMs / 60_000.0).toInt().coerceAtLeast(1)
            return ApiOutcome(429, error = "Demasiados intentos. Espera $mins min antes de reintentar.")
        }
        val pin = rawPin.trim()
        if (!pin.matches(Regex("""^\d{4}$"""))) {
            return ApiOutcome(400, error = "El PIN debe tener exactamente 4 dígitos numéricos.")
        }
        val idx = state.users.indexOfFirst { it.username.equals(username.trim(), ignoreCase = true) }
        if (idx == -1) {
            LoginRateLimiter.recordFailure(username, clientIp)
            return ApiOutcome(404, error = "Usuario no encontrado.")
        }
        val current = state.users[idx]
        if (!current.mustSetPin && !current.pinHash.isNullOrBlank()) {
            LoginRateLimiter.recordFailure(current.username, clientIp)
            return ApiOutcome(403, error = "Este usuario ya tiene un PIN activo. Solicita un reseteo al administrador.")
        }
        val newToken = generateToken()
        val updated = current.copy(
            pinHash = hashPin(pin),
            mustSetPin = false,
            apiToken = newToken,
            sessionTokens = mutableListOf(newToken)
        )
        state.users[idx] = updated
        LoginRateLimiter.clearUserFailures(updated.username)
        persist()
        return ApiOutcome(
            200,
            body = AuthResponse(
                status = "OK",
                userId = updated.userId,
                username = updated.username,
                displayName = updated.displayName,
                apiToken = newToken,
                message = "PIN configurado con éxito.",
                isAdmin = updated.isAdmin
            )
        )
    }

    @Synchronized
    fun createUser(req: CreateUserAdminRequest): ApiOutcome<ServerUser> {
        val cleanUsername = req.username.trim().lowercase()
        val cleanDisplayName = req.displayName.trim()
        if (cleanUsername.isBlank() || cleanDisplayName.isBlank()) {
            return ApiOutcome(400, error = "username y displayName son obligatorios.")
        }
        if (state.users.any { it.username.equals(cleanUsername, ignoreCase = true) }) {
            return ApiOutcome(409, error = "El username '$cleanUsername' ya existe.")
        }
        val newUser = ServerUser(
            userId = "user_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}",
            username = cleanUsername,
            displayName = cleanDisplayName,
            pinHash = null,
            mustSetPin = true,
            isAdmin = req.isAdmin,
            apiToken = "",
            sessionTokens = mutableListOf()
        )
        state.users.add(newUser)
        req.homeRoles.forEach { (homeId, role) ->
            if (homeId.isNotBlank() && role.isNotBlank()) {
                state.memberships.add(HomeMembership(newUser.userId, homeId, role))
            }
        }
        persist()
        return ApiOutcome(201, body = newUser.redacted())
    }

    @Synchronized
    fun updateUser(userId: String, req: UpdateUserAdminRequest): ApiOutcome<ServerUser> {
        val idx = state.users.indexOfFirst { it.userId == userId }
        if (idx == -1) {
            return ApiOutcome(404, error = "Usuario '$userId' no encontrado.")
        }
        val current = state.users[idx]
        if (req.isAdmin == false && current.isAdmin && state.users.count { it.isAdmin } <= 1) {
            return ApiOutcome(400, error = "No puedes quitar permisos al único administrador del servidor.")
        }
        val newUsername = req.username?.trim()?.lowercase() ?: current.username
        val newDisplayName = req.displayName?.trim() ?: current.displayName
        if (newUsername.isBlank() || newDisplayName.isBlank()) {
            return ApiOutcome(400, error = "username y displayName no pueden quedar vacíos.")
        }
        if (state.users.any { it.userId != userId && it.username.equals(newUsername, ignoreCase = true) }) {
            return ApiOutcome(409, error = "El username '$newUsername' ya existe.")
        }
        val resetRequested = req.resetPin
        val newPinHash = if (resetRequested) null else current.pinHash
        val newMustSetPin = when {
            resetRequested -> true
            newPinHash == null -> true
            req.mustSetPin != null -> req.mustSetPin
            else -> current.mustSetPin
        }
        val newSessions = if (resetRequested || newMustSetPin) mutableListOf() else current.sessionTokens
        val newApiToken = if (resetRequested || newMustSetPin) "" else current.apiToken
        val updated = current.copy(
            username = newUsername,
            displayName = newDisplayName,
            pinHash = newPinHash,
            mustSetPin = newMustSetPin,
            isAdmin = req.isAdmin ?: current.isAdmin,
            apiToken = newApiToken,
            sessionTokens = newSessions
        )
        state.users[idx] = updated
        if (req.homeRoles != null) {
            state.memberships.removeAll { it.userId == userId }
            req.homeRoles.forEach { (homeId, role) ->
                if (homeId.isNotBlank() && role.isNotBlank()) {
                    state.memberships.add(HomeMembership(userId, homeId, role))
                }
            }
        }
        persist()
        return ApiOutcome(200, body = updated.redacted())
    }

    @Synchronized
    fun resetUserPin(userId: String): ApiOutcome<ServerUser> {
        val idx = state.users.indexOfFirst { it.userId == userId }
        if (idx == -1) {
            return ApiOutcome(404, error = "Usuario '$userId' no encontrado.")
        }
        val updated = state.users[idx].copy(
            pinHash = null,
            mustSetPin = true,
            apiToken = "",
            sessionTokens = mutableListOf()
        )
        state.users[idx] = updated
        LoginRateLimiter.clearUserFailures(updated.username)
        persist()
        return ApiOutcome(200, body = updated.redacted())
    }

    @Synchronized
    fun deleteUser(userId: String): ApiOutcome<Unit> {
        val target = state.users.firstOrNull { it.userId == userId }
            ?: return ApiOutcome(404, error = "Usuario '$userId' no encontrado.")
        if (target.isAdmin && state.users.count { it.isAdmin } <= 1) {
            return ApiOutcome(400, error = "No puedes eliminar al único administrador del servidor.")
        }
        state.users.removeAll { it.userId == userId }
        state.memberships.removeAll { it.userId == userId }
        persist()
        return ApiOutcome(200, body = Unit)
    }

    private fun extractBearerToken(exchange: HttpExchange): String? {
        val authHeader = exchange.requestHeaders.getFirst("Authorization")?.trim() ?: return null
        if (!authHeader.startsWith("Bearer ", ignoreCase = true)) return null
        val token = authHeader.substring(7).trim()
        return token.takeIf { it.isNotBlank() }
    }

    @Synchronized
    fun authenticateToken(rawToken: String?): ServerUser? {
        val token = rawToken?.trim()
        if (!isStrongToken(token)) return null
        val nonNullToken = token!!
        var matchedUser: ServerUser? = null
        for (user in state.users) {
            if (user.mustSetPin || user.pinHash.isNullOrBlank()) continue
            var userMatch = false
            if (isStrongToken(user.apiToken) && constantTimeEquals(user.apiToken, nonNullToken)) {
                userMatch = true
            }
            for (sessToken in user.sessionTokens) {
                if (isStrongToken(sessToken) && constantTimeEquals(sessToken, nonNullToken)) {
                    userMatch = true
                }
            }
            if (userMatch && matchedUser == null) {
                matchedUser = user
            }
        }
        return matchedUser
    }

    @Synchronized
    fun authenticateUser(exchange: HttpExchange): ServerUser? =
        authenticateToken(extractBearerToken(exchange))

    @Synchronized
    fun authenticateAdmin(exchange: HttpExchange): ApiOutcome<ServerUser> {
        val user = authenticateUser(exchange)
            ?: return ApiOutcome(401, error = "No autorizado. Inicia sesión como administrador con tu PIN.")
        if (!user.isAdmin) {
            return ApiOutcome(403, error = "Acceso denegado: se requieren permisos de administrador.")
        }
        return ApiOutcome(200, body = user)
    }

    @Synchronized
    fun logoutToken(exchange: HttpExchange): Boolean {
        val token = extractBearerToken(exchange) ?: return false
        var changed = false
        for (i in state.users.indices) {
            val u = state.users[i]
            val remaining = u.sessionTokens.filterNot { constantTimeEquals(it, token) }.toMutableList()
            val apiMatches = u.apiToken.isNotBlank() && constantTimeEquals(u.apiToken, token)
            if (remaining.size != u.sessionTokens.size || apiMatches) {
                val nextApi = if (apiMatches) (remaining.lastOrNull() ?: "") else u.apiToken
                state.users[i] = u.copy(apiToken = nextApi, sessionTokens = remaining)
                changed = true
            }
        }
        if (changed) persist()
        return changed
    }

    @Synchronized
    fun getAllowedHomes(userId: String): List<HomeSummaryDto> {
        return state.memberships
            .filter { it.userId == userId }
            .mapNotNull { m ->
                val h = state.homes[m.homeId] ?: return@mapNotNull null
                HomeSummaryDto(h.homeId, h.name, h.description, m.role, h.sectors3D.size, h.locations3D.size, h.inventoryObjects.size)
            }
    }

    @Synchronized
    fun getHomeModel3D(userId: String, homeId: String): ApiOutcome<HomeSyncResponse> {
        state.memberships.firstOrNull { it.userId == userId && it.homeId == homeId }
            ?: return ApiOutcome(403, error = "Acceso denegado al hogar '$homeId'.")
        val home = state.homes[homeId]
            ?: return ApiOutcome(404, error = "Hogar '$homeId' no encontrado.")
        return ApiOutcome(200, body = buildPrivacyFilteredResponse(home, userId))
    }

    @Synchronized
    fun syncHome(userId: String, homeId: String, req: HomeSyncRequest): ApiOutcome<HomeSyncResponse> {
        val membership = state.memberships.firstOrNull { it.userId == userId && it.homeId == homeId }
            ?: return ApiOutcome(403, error = "Acceso denegado al hogar '$homeId'.")
        if (membership.role == "READ_ONLY") {
            return ApiOutcome(403, error = "Solo lectura.")
        }
        val home = state.homes[homeId]
            ?: return ApiOutcome(404, error = "Hogar '$homeId' no encontrado.")
        mergeHomeSync(home, req, userId)
        return ApiOutcome(200, body = buildPrivacyFilteredResponse(home, userId))
    }

    fun buildPrivacyFilteredResponse(home: HomeRecord, viewerUserId: String): HomeSyncResponse {
        val filteredInventory = home.inventoryObjects.mapNotNull { obj ->
            if (obj.isDeleted) null
            else if (obj.ownerUserId == viewerUserId || obj.visibilityMode == "PUBLIC") obj
            else if (obj.visibilityMode == "HIDDEN") null
            else obj.copy(
                productName = obj.apparentItemName ?: "Artículo reservado",
                unitPriceClp = obj.apparentValueClp ?: obj.unitPriceClp,
                apparentItemName = null
            )
        }
        val filteredReceipts = home.pastReceipts.map { receipt ->
            val visibleItems = receipt.items.mapNotNull { item ->
                if (item.ownerUserId == viewerUserId || item.visibilityMode == "PUBLIC") item
                else if (item.visibilityMode == "HIDDEN") null
                else item.copy(
                    realItemName = item.apparentItemName ?: "Artículo de hogar",
                    realUnitPriceClp = item.apparentUnitPriceClp ?: item.realUnitPriceClp
                )
            }
            val apparentTotal = (visibleItems.sumOf { (it.realUnitPriceClp * it.quantity) - it.discountClp } - receipt.globalDiscountClp).coerceAtLeast(0)
            receipt.copy(realTotalClp = apparentTotal, items = visibleItems)
        }
        val now = System.currentTimeMillis()
        val weekMillis = 7L * 24L * 60L * 60L * 1000L
        val filteredRequests = home.purchaseRequests.mapNotNull { rawReq ->
            val normalizedStatus = if (rawReq.status == "APROBADA") "COMPRADA" else rawReq.status
            val req = if (normalizedStatus != rawReq.status) {
                rawReq.copy(status = normalizedStatus, boughtAtMillis = rawReq.boughtAtMillis ?: rawReq.updatedAtMillis)
            } else {
                rawReq
            }
            if (req.isDeleted) return@mapNotNull null
            if (req.status == "COMPRADA") {
                val fulfilledAt = req.boughtAtMillis ?: req.updatedAtMillis
                if ((now - fulfilledAt) > weekMillis) return@mapNotNull null
            }
            val isPersonal = req.targetScope == "SELF" || req.visibilityMode == "HIDDEN"
            if (isPersonal && req.requesterUserId != viewerUserId) {
                null
            } else {
                req
            }
        }
        val filteredActivities = home.calendarActivities.mapNotNull { act ->
            if (act.isDeleted) return@mapNotNull null
            if (act.visibilityScope == "SELF" && act.ownerUserId != viewerUserId) null else act
        }
        val filteredDaysOff = home.calendarDaysOff.mapNotNull { off ->
            if (off.isDeleted) return@mapNotNull null
            if (off.visibilityScope == "SELF" && off.ownerUserId != viewerUserId) null else off
        }
        val filteredTasks = home.calendarTasks.mapNotNull { t ->
            if (t.isDeleted) return@mapNotNull null
            if (t.visibilityScope == "SELF" && t.ownerUserId != viewerUserId) null else t
        }
        val filteredChores = home.householdChores.mapNotNull { ch ->
            if (ch.isDeleted) return@mapNotNull null
            val isPersonal = ch.visibilityScope == "SELF"
            if (isPersonal && ch.createdByUserId != viewerUserId && ch.assignedUserId != viewerUserId) null else ch
        }
        return HomeSyncResponse(
            homeId = home.homeId,
            homeName = home.name,
            serverTimestampMillis = System.currentTimeMillis(),
            sectors3D = home.sectors3D.toList(),
            locations3D = home.locations3D.toList(),
            inventoryObjects = filteredInventory,
            priceRecords = home.priceRecords.toList(),
            pastReceipts = filteredReceipts,
            purchaseRequests = filteredRequests,
            calendarActivities = filteredActivities,
            calendarDaysOff = filteredDaysOff,
            calendarTasks = filteredTasks,
            householdChores = filteredChores
        )
    }

    @Synchronized
    fun mergeHomeSync(home: HomeRecord, req: HomeSyncRequest, actorUserId: String = "") {
        req.sectors3D.forEach { inc ->
            val idx = home.sectors3D.indexOfFirst { it.sectorId == inc.sectorId }
            if (idx == -1) home.sectors3D.add(inc) else if (inc.updatedAtMillis >= home.sectors3D[idx].updatedAtMillis) home.sectors3D[idx] = inc
        }
        req.locations3D.forEach { inc ->
            val idx = home.locations3D.indexOfFirst { it.locationId == inc.locationId }
            if (idx == -1) home.locations3D.add(inc) else if (inc.updatedAtMillis >= home.locations3D[idx].updatedAtMillis) home.locations3D[idx] = inc
        }
        req.inventoryObjects.forEach { inc ->
            val idx = home.inventoryObjects.indexOfFirst { it.inventoryId == inc.inventoryId }
            if (inc.isDeleted) {
                if (idx != -1 && inc.updatedAtMillis >= home.inventoryObjects[idx].updatedAtMillis) {
                    val existing = home.inventoryObjects[idx]
                    val canDelete = actorUserId.isBlank() ||
                        existing.ownerUserId == actorUserId ||
                        existing.visibilityMode != "HIDDEN"
                    if (canDelete) {
                        home.inventoryObjects.removeAt(idx)
                    }
                }
            } else if (idx == -1) {
                home.inventoryObjects.add(inc)
            } else if (inc.updatedAtMillis >= home.inventoryObjects[idx].updatedAtMillis) {
                val existing = home.inventoryObjects[idx]
                if (actorUserId.isNotBlank() && existing.ownerUserId != actorUserId && existing.visibilityMode != "PUBLIC") {
                    home.inventoryObjects[idx] = existing.copy(
                        locationId = inc.locationId,
                        currentQuantity = inc.currentQuantity,
                        minThreshold = inc.minThreshold,
                        updatedAtMillis = inc.updatedAtMillis
                    )
                } else {
                    home.inventoryObjects[idx] = inc
                }
            }
        }
        req.priceRecords.forEach { inc ->
            if (home.priceRecords.none { it.recordId == inc.recordId && it.recordedAtMillis == inc.recordedAtMillis }) home.priceRecords.add(inc)
        }
        req.pastReceipts.forEach { inc ->
            val idx = home.pastReceipts.indexOfFirst {
                it.receiptId == inc.receiptId ||
                    (inc.folioNumber.isNotBlank() && it.folioNumber == inc.folioNumber && it.storeName == inc.storeName)
            }
            if (idx == -1) home.pastReceipts.add(inc) else if (inc.updatedAtMillis >= home.pastReceipts[idx].updatedAtMillis) home.pastReceipts[idx] = inc
        }
        req.purchaseRequests.forEach { rawInc ->
            val inc = if (rawInc.status == "APROBADA") {
                rawInc.copy(status = "COMPRADA", boughtAtMillis = rawInc.boughtAtMillis ?: rawInc.updatedAtMillis)
            } else {
                rawInc
            }
            val idx = home.purchaseRequests.indexOfFirst { it.requestId == inc.requestId }
            if (idx == -1) home.purchaseRequests.add(inc) else if (inc.updatedAtMillis >= home.purchaseRequests[idx].updatedAtMillis) home.purchaseRequests[idx] = inc
        }
        val weekAgoCutoff = System.currentTimeMillis() - (7L * 24L * 60L * 60L * 1000L)
        home.purchaseRequests.removeAll { req ->
            val normalizedStatus = if (req.status == "APROBADA") "COMPRADA" else req.status
            val expiredBought = normalizedStatus == "COMPRADA" && ((req.boughtAtMillis ?: req.updatedAtMillis) < weekAgoCutoff)
            val expiredDelete = req.isDeleted && (req.updatedAtMillis < weekAgoCutoff)
            expiredBought || expiredDelete
        }
        req.calendarActivities.forEach { inc ->
            val idx = home.calendarActivities.indexOfFirst { it.activityId == inc.activityId }
            if (inc.isDeleted) {
                if (idx != -1 && inc.updatedAtMillis >= home.calendarActivities[idx].updatedAtMillis) {
                    val existing = home.calendarActivities[idx]
                    if (actorUserId.isBlank() || existing.ownerUserId == actorUserId || existing.visibilityScope != "SELF") {
                        home.calendarActivities.removeAt(idx)
                    }
                }
            } else if (idx == -1) {
                home.calendarActivities.add(inc)
            } else if (inc.updatedAtMillis >= home.calendarActivities[idx].updatedAtMillis) {
                val existing = home.calendarActivities[idx]
                if (actorUserId.isBlank() || existing.ownerUserId == actorUserId || existing.visibilityScope != "SELF") {
                    home.calendarActivities[idx] = inc
                }
            }
        }
        req.calendarDaysOff.forEach { inc ->
            val idx = home.calendarDaysOff.indexOfFirst { it.dayOffId == inc.dayOffId }
            if (inc.isDeleted) {
                if (idx != -1 && inc.updatedAtMillis >= home.calendarDaysOff[idx].updatedAtMillis) {
                    val existing = home.calendarDaysOff[idx]
                    if (actorUserId.isBlank() || existing.ownerUserId == actorUserId || existing.visibilityScope != "SELF") {
                        home.calendarDaysOff.removeAt(idx)
                    }
                }
            } else if (idx == -1) {
                home.calendarDaysOff.add(inc)
            } else if (inc.updatedAtMillis >= home.calendarDaysOff[idx].updatedAtMillis) {
                val existing = home.calendarDaysOff[idx]
                if (actorUserId.isBlank() || existing.ownerUserId == actorUserId || existing.visibilityScope != "SELF") {
                    home.calendarDaysOff[idx] = inc
                }
            }
        }
        req.calendarTasks.forEach { inc ->
            val idx = home.calendarTasks.indexOfFirst { it.taskId == inc.taskId }
            if (inc.isDeleted) {
                if (idx != -1 && inc.updatedAtMillis >= home.calendarTasks[idx].updatedAtMillis) {
                    val existing = home.calendarTasks[idx]
                    if (actorUserId.isBlank() || existing.ownerUserId == actorUserId || existing.visibilityScope != "SELF") {
                        home.calendarTasks.removeAt(idx)
                    }
                }
            } else if (idx == -1) {
                home.calendarTasks.add(inc)
            } else if (inc.updatedAtMillis >= home.calendarTasks[idx].updatedAtMillis) {
                val existing = home.calendarTasks[idx]
                if (actorUserId.isBlank() || existing.ownerUserId == actorUserId || existing.visibilityScope != "SELF") {
                    home.calendarTasks[idx] = inc
                }
            }
        }
        req.householdChores.forEach { inc ->
            val idx = home.householdChores.indexOfFirst { it.choreId == inc.choreId }
            if (inc.isDeleted) {
                if (idx != -1 && inc.updatedAtMillis >= home.householdChores[idx].updatedAtMillis) {
                    home.householdChores.removeAt(idx)
                }
            } else if (idx == -1) {
                home.householdChores.add(inc)
            } else if (inc.updatedAtMillis >= home.householdChores[idx].updatedAtMillis) {
                home.householdChores[idx] = inc
            }
        }
        persist()
    }
}

fun main() {
    val port = System.getProperty("hogar.port")?.toIntOrNull() ?: 8080
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    // Inicializa CoreRepository al arranque para cargar/validar hogar_core_data.json inmediatamente
    val dbPath = CoreRepository.dbFilePath
    Runtime.getRuntime().addShutdownHook(Thread {
        runCatching { CoreRepository.persist() }
            .onFailure { System.err.println("[CoreRepository] Error guardando estado al cerrar: ${it.message}") }
    })

    val server = HttpServer.create(InetSocketAddress("0.0.0.0", port), 0)

    server.createContext("/api/v1/health") { ex ->
        safeHandle(ex, json) {
            if (handleCorsPreflight(ex)) return@safeHandle
            if (ex.requestMethod != "GET" && ex.requestMethod != "HEAD") {
                sendError(ex, json, 405, "Method Not Allowed")
                return@safeHandle
            }
            sendJson(ex, 200, """{"status":"OK","service":"HogarCoreServer v4.3.1","authRequired":true}""")
        }
    }

    server.createContext("/admin") { ex ->
        safeHandle(ex, json) {
            if (ex.requestMethod != "GET" && ex.requestMethod != "HEAD") {
                sendError(ex, json, 405, "Method Not Allowed")
                return@safeHandle
            }
            val dashboardFile = File("AdminDashboard.html").takeIf { it.exists() }
                ?: File("server-core/AdminDashboard.html")
            if (dashboardFile.exists()) {
                sendHtml(ex, 200, dashboardFile.readText(StandardCharsets.UTF_8))
            } else {
                sendHtml(ex, 200, "<html><body><h2>Coloca AdminDashboard.html junto al servidor.</h2></body></html>")
            }
        }
    }

    // Lista pública segura de usuarios registrados en el servidor para el selector del cliente Android
    server.createContext("/api/v1/auth/users") { ex ->
        safeHandle(ex, json) {
            if (handleCorsPreflight(ex)) return@safeHandle
            if (ex.requestMethod != "GET") { sendError(ex, json, 405, "Method Not Allowed"); return@safeHandle }
            val clientIp = resolveClientIp(ex)
            if (!LoginRateLimiter.allowAuthListRequest(clientIp)) {
                sendError(ex, json, 429, "Demasiadas solicitudes. Intenta en un minuto.")
                return@safeHandle
            }
            sendJson(ex, 200, json.encodeToString(CoreRepository.getPublicUsers()))
        }
    }

    server.createContext("/api/v1/auth/login") { ex ->
        safeHandle(ex, json) {
            if (handleCorsPreflight(ex)) return@safeHandle
            if (ex.requestMethod != "POST") { sendError(ex, json, 405, "Method Not Allowed"); return@safeHandle }
            val req = json.decodeFromString<LoginRequest>(readBodyUtf8(ex))
            val clientIp = resolveClientIp(ex)
            val (code, response) = CoreRepository.loginUser(req.username, req.pin, clientIp)
            sendJson(ex, code, json.encodeToString(response))
        }
    }

    server.createContext("/api/v1/auth/set-pin") { ex ->
        safeHandle(ex, json) {
            if (handleCorsPreflight(ex)) return@safeHandle
            if (ex.requestMethod != "POST") { sendError(ex, json, 405, "Method Not Allowed"); return@safeHandle }
            val req = json.decodeFromString<SetPinRequest>(readBodyUtf8(ex))
            val clientIp = resolveClientIp(ex)
            val outcome = CoreRepository.setUserPin(req.username, req.newPin, clientIp)
            if (outcome.body != null) {
                sendJson(ex, outcome.statusCode, json.encodeToString(outcome.body))
            } else {
                sendError(ex, json, outcome.statusCode, outcome.error ?: "Error al configurar PIN.")
            }
        }
    }

    server.createContext("/api/v1/auth/me") { ex ->
        safeHandle(ex, json) {
            if (handleCorsPreflight(ex)) return@safeHandle
            if (ex.requestMethod != "GET") { sendError(ex, json, 405, "Method Not Allowed"); return@safeHandle }
            val user = CoreRepository.authenticateUser(ex)
                ?: return@safeHandle sendError(ex, json, 401, "No autorizado.")
            sendJson(
                ex,
                200,
                json.encodeToString(
                    AuthResponse(
                        status = "OK",
                        userId = user.userId,
                        username = user.username,
                        displayName = user.displayName,
                        message = "Sesión válida.",
                        isAdmin = user.isAdmin
                    )
                )
            )
        }
    }

    server.createContext("/api/v1/auth/logout") { ex ->
        safeHandle(ex, json) {
            if (handleCorsPreflight(ex)) return@safeHandle
            if (ex.requestMethod != "POST") { sendError(ex, json, 405, "Method Not Allowed"); return@safeHandle }
            CoreRepository.logoutToken(ex)
            sendJson(ex, 200, """{"status":"LOGGED_OUT"}""")
        }
    }

    server.createContext("/api/v1/admin") { ex ->
        safeHandle(ex, json) {
            if (handleCorsPreflight(ex)) return@safeHandle
            val adminOutcome = CoreRepository.authenticateAdmin(ex)
            if (adminOutcome.body == null) {
                sendError(ex, json, adminOutcome.statusCode, adminOutcome.error ?: "Acceso administrativo requerido.")
                return@safeHandle
            }
            val path = ex.requestURI.path.removeSuffix("/")
            val segments = path.split("/").filter { it.isNotBlank() }
            when {
                path == "/api/v1/admin/state" && ex.requestMethod == "GET" ->
                    sendJson(ex, 200, CoreRepository.getStateJson())

                path == "/api/v1/admin/state" && ex.requestMethod == "PUT" -> {
                    val newState = json.decodeFromString<ServerDatabaseState>(readBodyUtf8(ex))
                    CoreRepository.replaceState(newState)
                    sendJson(ex, 200, """{"status":"SAVED"}""")
                }

                path == "/api/v1/admin/users" && ex.requestMethod == "POST" -> {
                    val req = json.decodeFromString<CreateUserAdminRequest>(readBodyUtf8(ex))
                    val outcome = CoreRepository.createUser(req)
                    if (outcome.body != null) {
                        sendJson(ex, outcome.statusCode, json.encodeToString(outcome.body))
                    } else {
                        sendError(ex, json, outcome.statusCode, outcome.error ?: "Error al crear usuario.")
                    }
                }

                // PUT /api/v1/admin/users/{userId}
                segments.size == 5 && segments[2] == "admin" && segments[3] == "users" && ex.requestMethod == "PUT" -> {
                    val userId = URLDecoder.decode(segments[4], StandardCharsets.UTF_8)
                    val req = json.decodeFromString<UpdateUserAdminRequest>(readBodyUtf8(ex))
                    val outcome = CoreRepository.updateUser(userId, req)
                    if (outcome.body != null) {
                        sendJson(ex, outcome.statusCode, json.encodeToString(outcome.body))
                    } else {
                        sendError(ex, json, outcome.statusCode, outcome.error ?: "Error al actualizar usuario.")
                    }
                }

                // DELETE /api/v1/admin/users/{userId}
                segments.size == 5 && segments[2] == "admin" && segments[3] == "users" && ex.requestMethod == "DELETE" -> {
                    val userId = URLDecoder.decode(segments[4], StandardCharsets.UTF_8)
                    val outcome = CoreRepository.deleteUser(userId)
                    if (outcome.body != null) {
                        sendJson(ex, 200, """{"status":"DELETED"}""")
                    } else {
                        sendError(ex, json, outcome.statusCode, outcome.error ?: "No se pudo eliminar el usuario.")
                    }
                }

                // POST /api/v1/admin/users/{userId}/reset-pin
                segments.size == 6 && segments[2] == "admin" && segments[3] == "users" && segments[5] == "reset-pin" && ex.requestMethod == "POST" -> {
                    val userId = URLDecoder.decode(segments[4], StandardCharsets.UTF_8)
                    val outcome = CoreRepository.resetUserPin(userId)
                    if (outcome.body != null) {
                        sendJson(ex, outcome.statusCode, json.encodeToString(outcome.body))
                    } else {
                        sendError(ex, json, outcome.statusCode, outcome.error ?: "Error al resetear PIN.")
                    }
                }

                else -> sendError(ex, json, 404, "Ruta admin no encontrada.")
            }
        }
    }

    server.createContext("/api/v1/homes") { ex ->
        safeHandle(ex, json) {
            if (handleCorsPreflight(ex)) return@safeHandle
            val user = CoreRepository.authenticateUser(ex)
                ?: return@safeHandle sendError(ex, json, 401, "No autorizado.")
            val segments = ex.requestURI.path.removeSuffix("/").split("/").filter { it.isNotBlank() }

            if (segments.size == 3 && ex.requestMethod == "GET") {
                sendJson(ex, 200, json.encodeToString(CoreRepository.getAllowedHomes(user.userId)))
                return@safeHandle
            }

            if (segments.size >= 4) {
                val homeId = URLDecoder.decode(segments[3], StandardCharsets.UTF_8)
                if (segments.size == 5 && segments[4] == "model3d" && ex.requestMethod == "GET") {
                    val outcome = CoreRepository.getHomeModel3D(user.userId, homeId)
                    if (outcome.body != null) {
                        sendJson(ex, outcome.statusCode, json.encodeToString(outcome.body))
                    } else {
                        sendError(ex, json, outcome.statusCode, outcome.error ?: "Error.")
                    }
                    return@safeHandle
                }
                if (segments.size == 5 && segments[4] == "sync" && ex.requestMethod == "POST") {
                    val syncReq = json.decodeFromString<HomeSyncRequest>(readBodyUtf8(ex))
                    val outcome = CoreRepository.syncHome(user.userId, homeId, syncReq)
                    if (outcome.body != null) {
                        sendJson(ex, outcome.statusCode, json.encodeToString(outcome.body))
                    } else {
                        sendError(ex, json, outcome.statusCode, outcome.error ?: "Error.")
                    }
                    return@safeHandle
                }
            }
            sendError(ex, json, 404, "Ruta no encontrada.")
        }
    }

    registerOtaAppUpdateEndpoints(server)

    server.executor = Executors.newFixedThreadPool(8)
    server.start()
    println("=== HogarCoreServer v4.3.1 iniciado en http://0.0.0.0:$port ===")
    println("Base de datos persistente: $dbPath")
    println("Dashboard Admin (protegido con PIN Admin): http://localhost:$port/admin")
}

private fun readBodyUtf8(exchange: HttpExchange, maxBytes: Int = 5 * 1024 * 1024): String {
    val buffer = ByteArray(8192)
    val out = ByteArrayOutputStream()
    var total = 0
    exchange.requestBody.use { input ->
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes) {
                throw PayloadTooLargeException("El cuerpo de la solicitud supera el límite de 5 MB.")
            }
            out.write(buffer, 0, read)
        }
    }
    return String(out.toByteArray(), StandardCharsets.UTF_8)
}

private fun safeHandle(exchange: HttpExchange, json: Json, block: () -> Unit) {
    try {
        block()
    } catch (e: PayloadTooLargeException) {
        System.err.println("[HTTP] Payload demasiado grande en ${exchange.requestMethod} ${exchange.requestURI}: ${e.message}")
        runCatching { sendError(exchange, json, 413, e.message ?: "Payload demasiado grande.") }
    } catch (e: kotlinx.serialization.SerializationException) {
        System.err.println("[HTTP] JSON inválido en ${exchange.requestMethod} ${exchange.requestURI}: ${e.message}")
        runCatching { sendError(exchange, json, 400, "JSON inválido: ${e.message}") }
    } catch (e: IllegalArgumentException) {
        System.err.println("[HTTP] Solicitud inválida en ${exchange.requestMethod} ${exchange.requestURI}: ${e.message}")
        runCatching { sendError(exchange, json, 400, e.message ?: "Solicitud inválida.") }
    } catch (e: Exception) {
        System.err.println("[HTTP] Error interno en ${exchange.requestMethod} ${exchange.requestURI}: ${e.message}")
        e.printStackTrace(System.err)
        runCatching { sendError(exchange, json, 500, "Error interno del servidor.") }
    }
}

private fun sendError(exchange: HttpExchange, json: Json, statusCode: Int, message: String) {
    sendJson(exchange, statusCode, json.encodeToString(ErrorResponse(message)))
}

private fun addSecurityHeaders(exchange: HttpExchange, isApi: Boolean) {
    exchange.responseHeaders.set("X-Content-Type-Options", "nosniff")
    exchange.responseHeaders.set("X-Frame-Options", "DENY")
    exchange.responseHeaders.set("Referrer-Policy", "no-referrer")
    if (isApi) {
        exchange.responseHeaders.set("Cache-Control", "no-store")
    }
}

private fun handleCorsPreflight(exchange: HttpExchange): Boolean {
    exchange.responseHeaders.add("Access-Control-Allow-Origin", "*")
    exchange.responseHeaders.add("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS")
    exchange.responseHeaders.add("Access-Control-Allow-Headers", "Content-Type, Authorization, X-User-Id")
    addSecurityHeaders(exchange, isApi = true)
    if (exchange.requestMethod.equals("OPTIONS", ignoreCase = true)) {
        exchange.sendResponseHeaders(204, -1)
        return true
    }
    return false
}

private fun sendJson(exchange: HttpExchange, statusCode: Int, jsonBody: String) {
    val bytes = jsonBody.toByteArray(StandardCharsets.UTF_8)
    addSecurityHeaders(exchange, isApi = true)
    exchange.responseHeaders.set("Content-Type", "application/json; charset=utf-8")
    exchange.sendResponseHeaders(statusCode, bytes.size.toLong())
    exchange.responseBody.use { it.write(bytes) }
}

private fun sendHtml(exchange: HttpExchange, statusCode: Int, htmlBody: String) {
    val bytes = htmlBody.toByteArray(StandardCharsets.UTF_8)
    addSecurityHeaders(exchange, isApi = false)
    exchange.responseHeaders.set("Content-Type", "text/html; charset=utf-8")
    exchange.sendResponseHeaders(statusCode, bytes.size.toLong())
    exchange.responseBody.use { it.write(bytes) }
}