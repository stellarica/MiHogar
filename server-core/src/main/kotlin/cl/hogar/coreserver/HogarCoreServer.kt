package cl.hogar.coreserver

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID

/**
 * =========================================================================
 * HOGAR CORE SERVER v4.1 (Multi-Hogar + Admin Dashboard + Lista de Usuarios Auth)
 * =========================================================================
 *
 * Incluye:
 * - GET  /api/v1/auth/users  -> Lista pública segura de usuarios (userId, username, displayName, mustSetPin)
 *                               para que la app Android muestre los usuarios reales del servidor.
 * - POST /api/v1/auth/login  -> Si mustSetPin=true responde MUST_SET_PIN; si ya tiene PIN lo valida.
 * - POST /api/v1/auth/set-pin-> Registra el PIN de 4 dígitos (SHA-256) y entrega apiToken.
 * - GET  /admin              -> Sirve AdminDashboard.html.
 * - GET/PUT /api/v1/admin/state & POST /api/v1/admin/users
 * - GET  /api/v1/homes, GET /api/v1/homes/{homeId}/model3d, POST /api/v1/homes/{homeId}/sync
 */

@Serializable
data class ServerUser(
    val userId: String,
    val username: String,
    val displayName: String,
    val pinHash: String? = null,
    val mustSetPin: Boolean = true,
    val isAdmin: Boolean = false,
    val apiToken: String = ""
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
data class HomeRecord(
    val homeId: String,
    val name: String,
    val description: String = "",
    val sectors3D: MutableList<Sector3DDto> = mutableListOf(),
    val locations3D: MutableList<StorageLocation3DDto> = mutableListOf(),
    val inventoryObjects: MutableList<InventoryObjectDto> = mutableListOf(),
    val priceRecords: MutableList<PriceRecordDto> = mutableListOf(),
    val pastReceipts: MutableList<PastReceiptDto> = mutableListOf(),
    val purchaseRequests: MutableList<PurchaseRequestDto> = mutableListOf()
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
    val message: String = ""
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
    val purchaseRequests: List<PurchaseRequestDto> = emptyList()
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
    val purchaseRequests: List<PurchaseRequestDto>
)

@Serializable
data class ServerDatabaseState(
    val users: MutableList<ServerUser> = mutableListOf(),
    val memberships: MutableList<HomeMembership> = mutableListOf(),
    val homes: MutableMap<String, HomeRecord> = mutableMapOf()
)

@Serializable
data class ErrorResponse(val error: String)

data class ApiOutcome<T>(
    val statusCode: Int,
    val body: T? = null,
    val error: String? = null
)

object CoreRepository {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
    private val dbFile = File(System.getProperty("hogar.db.file") ?: "hogar_core_data.json").absoluteFile
    val dbFilePath: String get() = dbFile.path
    var state: ServerDatabaseState = loadOrInitialize()
        private set

    fun hashPin(pin: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(pin.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun generateToken(): String = "tok-${UUID.randomUUID().toString().take(12)}"

    private fun normalizeUsers(target: ServerDatabaseState): Boolean {
        var changed = false
        for (i in target.users.indices) {
            val u = target.users[i]
            val fixedToken = u.apiToken.ifBlank {
                changed = true
                generateToken()
            }
            val fixedMustSetPin = if (u.pinHash == null && !u.mustSetPin) {
                changed = true
                true
            } else {
                u.mustSetPin
            }
            if (fixedToken != u.apiToken || fixedMustSetPin != u.mustSetPin) {
                target.users[i] = u.copy(apiToken = fixedToken, mustSetPin = fixedMustSetPin)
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
                ServerUser("user_admin", "admin", "Administrador del Hogar", null, true, true, "token-admin-local"),
                ServerUser("user_2", "familiar", "Integrante Familiar", null, true, false, "token-user-2")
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
    fun getStateJson(): String = json.encodeToString(state)

    @Synchronized
    fun replaceState(newState: ServerDatabaseState): ServerDatabaseState {
        normalizeUsers(newState)
        state = newState
        persist(newState)
        return state
    }

    @Synchronized
    fun getPublicUsers(): List<PublicUserInfoDto> {
        return state.users.map {
            PublicUserInfoDto(it.userId, it.username, it.displayName, it.mustSetPin || it.pinHash == null)
        }
    }

    @Synchronized
    fun loginUser(username: String, pin: String?): Pair<Int, AuthResponse> {
        val idx = state.users.indexOfFirst { it.username.equals(username.trim(), ignoreCase = true) }
        if (idx == -1) {
            return 401 to AuthResponse("INVALID_CREDENTIALS", message = "Usuario no encontrado.")
        }
        var user = state.users[idx]
        if (user.mustSetPin || user.pinHash == null) {
            return 200 to AuthResponse(
                status = "MUST_SET_PIN",
                userId = user.userId,
                username = user.username,
                displayName = user.displayName,
                message = "Primer inicio de sesión: debes establecer un PIN de 4 dígitos."
            )
        }
        val pinInput = pin?.trim() ?: ""
        if (hashPin(pinInput) != user.pinHash) {
            return 401 to AuthResponse("INVALID_CREDENTIALS", message = "PIN incorrecto.")
        }
        if (user.apiToken.isBlank()) {
            user = user.copy(apiToken = generateToken())
            state.users[idx] = user
            persist()
        }
        return 200 to AuthResponse("OK", user.userId, user.username, user.displayName, user.apiToken, "Sesión iniciada.")
    }

    @Synchronized
    fun setUserPin(username: String, rawPin: String): ApiOutcome<AuthResponse> {
        val pin = rawPin.trim()
        if (!pin.matches(Regex("""^\d{4}$"""))) {
            return ApiOutcome(400, error = "El PIN debe tener exactamente 4 dígitos numéricos.")
        }
        val idx = state.users.indexOfFirst { it.username.equals(username.trim(), ignoreCase = true) }
        if (idx == -1) {
            return ApiOutcome(404, error = "Usuario no encontrado.")
        }
        val current = state.users[idx]
        val newToken = current.apiToken.ifBlank { generateToken() }
        val updated = current.copy(pinHash = hashPin(pin), mustSetPin = false, apiToken = newToken)
        state.users[idx] = updated
        persist()
        return ApiOutcome(
            200,
            body = AuthResponse("OK", updated.userId, updated.username, updated.displayName, updated.apiToken, "PIN configurado con éxito.")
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
            apiToken = generateToken()
        )
        state.users.add(newUser)
        req.homeRoles.forEach { (homeId, role) ->
            if (homeId.isNotBlank() && role.isNotBlank()) {
                state.memberships.add(HomeMembership(newUser.userId, homeId, role))
            }
        }
        persist()
        return ApiOutcome(201, body = newUser)
    }

    @Synchronized
    fun updateUser(userId: String, req: UpdateUserAdminRequest): ApiOutcome<ServerUser> {
        val idx = state.users.indexOfFirst { it.userId == userId }
        if (idx == -1) {
            return ApiOutcome(404, error = "Usuario '$userId' no encontrado.")
        }
        val current = state.users[idx]
        val newUsername = req.username?.trim()?.lowercase() ?: current.username
        val newDisplayName = req.displayName?.trim() ?: current.displayName
        if (newUsername.isBlank() || newDisplayName.isBlank()) {
            return ApiOutcome(400, error = "username y displayName no pueden quedar vacíos.")
        }
        if (state.users.any { it.userId != userId && it.username.equals(newUsername, ignoreCase = true) }) {
            return ApiOutcome(409, error = "El username '$newUsername' ya existe.")
        }
        val newPinHash = if (req.resetPin) null else current.pinHash
        val newMustSetPin = when {
            req.resetPin -> true
            newPinHash == null -> true
            req.mustSetPin != null -> req.mustSetPin
            else -> current.mustSetPin
        }
        val updated = current.copy(
            username = newUsername,
            displayName = newDisplayName,
            pinHash = newPinHash,
            mustSetPin = newMustSetPin,
            isAdmin = req.isAdmin ?: current.isAdmin,
            apiToken = current.apiToken.ifBlank { generateToken() }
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
        return ApiOutcome(200, body = updated)
    }

    @Synchronized
    fun resetUserPin(userId: String): ApiOutcome<ServerUser> {
        val idx = state.users.indexOfFirst { it.userId == userId }
        if (idx == -1) {
            return ApiOutcome(404, error = "Usuario '$userId' no encontrado.")
        }
        val updated = state.users[idx].copy(pinHash = null, mustSetPin = true)
        state.users[idx] = updated
        persist()
        return ApiOutcome(200, body = updated)
    }

    @Synchronized
    fun deleteUser(userId: String): Boolean {
        val removed = state.users.removeAll { it.userId == userId }
        if (removed) {
            state.memberships.removeAll { it.userId == userId }
            persist()
        }
        return removed
    }

    @Synchronized
    fun authenticateUser(exchange: HttpExchange): ServerUser? {
        val tokenHeader = exchange.requestHeaders.getFirst("Authorization")?.removePrefix("Bearer ")?.trim()
        val userIdHeader = exchange.requestHeaders.getFirst("X-User-Id")?.trim()
        return state.users.firstOrNull {
            (tokenHeader != null && it.apiToken.isNotBlank() && it.apiToken == tokenHeader) ||
                (userIdHeader != null && (it.userId == userIdHeader || it.username == userIdHeader))
        }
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
        mergeHomeSync(home, req)
        return ApiOutcome(200, body = buildPrivacyFilteredResponse(home, userId))
    }

    fun buildPrivacyFilteredResponse(home: HomeRecord, viewerUserId: String): HomeSyncResponse {
        val filteredInventory = home.inventoryObjects.mapNotNull { obj ->
            if (obj.ownerUserId == viewerUserId || obj.visibilityMode == "PUBLIC") obj
            else if (obj.visibilityMode == "HIDDEN") null
            else obj.copy(productName = obj.apparentItemName ?: "Artículo reservado")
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
        return HomeSyncResponse(
            homeId = home.homeId,
            homeName = home.name,
            serverTimestampMillis = System.currentTimeMillis(),
            sectors3D = home.sectors3D.toList(),
            locations3D = home.locations3D.toList(),
            inventoryObjects = filteredInventory,
            priceRecords = home.priceRecords.toList(),
            pastReceipts = filteredReceipts,
            purchaseRequests = filteredRequests
        )
    }

    @Synchronized
    fun mergeHomeSync(home: HomeRecord, req: HomeSyncRequest) {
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
            if (idx == -1) home.inventoryObjects.add(inc) else if (inc.updatedAtMillis >= home.inventoryObjects[idx].updatedAtMillis) home.inventoryObjects[idx] = inc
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
            sendJson(ex, 200, """{"status":"OK","service":"HogarCoreServer v4.1"}""")
        }
    }

    server.createContext("/admin") { ex ->
        safeHandle(ex, json) {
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
            sendJson(ex, 200, json.encodeToString(CoreRepository.getPublicUsers()))
        }
    }

    server.createContext("/api/v1/auth/login") { ex ->
        safeHandle(ex, json) {
            if (handleCorsPreflight(ex)) return@safeHandle
            if (ex.requestMethod != "POST") { sendError(ex, json, 405, "Method Not Allowed"); return@safeHandle }
            val req = json.decodeFromString<LoginRequest>(readBodyUtf8(ex))
            val (code, response) = CoreRepository.loginUser(req.username, req.pin)
            sendJson(ex, code, json.encodeToString(response))
        }
    }

    server.createContext("/api/v1/auth/set-pin") { ex ->
        safeHandle(ex, json) {
            if (handleCorsPreflight(ex)) return@safeHandle
            if (ex.requestMethod != "POST") { sendError(ex, json, 405, "Method Not Allowed"); return@safeHandle }
            val req = json.decodeFromString<SetPinRequest>(readBodyUtf8(ex))
            val outcome = CoreRepository.setUserPin(req.username, req.newPin)
            if (outcome.body != null) {
                sendJson(ex, outcome.statusCode, json.encodeToString(outcome.body))
            } else {
                sendError(ex, json, outcome.statusCode, outcome.error ?: "Error al configurar PIN.")
            }
        }
    }

    server.createContext("/api/v1/admin") { ex ->
        safeHandle(ex, json) {
            if (handleCorsPreflight(ex)) return@safeHandle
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
                    if (CoreRepository.deleteUser(userId)) {
                        sendJson(ex, 200, """{"status":"DELETED"}""")
                    } else {
                        sendError(ex, json, 404, "Usuario '$userId' no encontrado.")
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

    server.executor = null
    server.start()
    println("=== HogarCoreServer v4.1 iniciado en http://0.0.0.0:$port ===")
    println("Base de datos persistente: $dbPath")
    println("Dashboard Admin: http://localhost:$port/admin")
}

private fun readBodyUtf8(exchange: HttpExchange): String =
    exchange.requestBody.bufferedReader(StandardCharsets.UTF_8).readText()

private fun safeHandle(exchange: HttpExchange, json: Json, block: () -> Unit) {
    try {
        block()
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

private fun handleCorsPreflight(exchange: HttpExchange): Boolean {
    exchange.responseHeaders.add("Access-Control-Allow-Origin", "*")
    exchange.responseHeaders.add("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS")
    exchange.responseHeaders.add("Access-Control-Allow-Headers", "Content-Type, Authorization, X-User-Id")
    if (exchange.requestMethod.equals("OPTIONS", ignoreCase = true)) {
        exchange.sendResponseHeaders(204, -1)
        return true
    }
    return false
}

private fun sendJson(exchange: HttpExchange, statusCode: Int, jsonBody: String) {
    val bytes = jsonBody.toByteArray(StandardCharsets.UTF_8)
    exchange.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
    exchange.sendResponseHeaders(statusCode, bytes.size.toLong())
    exchange.responseBody.use { it.write(bytes) }
}

private fun sendHtml(exchange: HttpExchange, statusCode: Int, htmlBody: String) {
    val bytes = htmlBody.toByteArray(StandardCharsets.UTF_8)
    exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
    exchange.sendResponseHeaders(statusCode, bytes.size.toLong())
    exchange.responseBody.use { it.write(bytes) }
}