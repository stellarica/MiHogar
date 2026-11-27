package cl.hogar.superapp.data.ocr_and_sync

import cl.hogar.superapp.data.local.HogarDao
import cl.hogar.superapp.data.local.HomeEntity
import cl.hogar.superapp.data.local.HomeMembershipEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

@Serializable
data class ServerPublicUser(
    val userId: String,
    val username: String,
    val displayName: String,
    val mustSetPin: Boolean
)

@Serializable
data class ClientLoginRequest(
    val username: String,
    val pin: String? = null
)

@Serializable
data class ClientSetPinRequest(
    val username: String,
    val newPin: String
)

@Serializable
data class ClientAuthResponse(
    val status: String, // "OK", "MUST_SET_PIN", "INVALID_CREDENTIALS", "RATE_LIMITED"
    val userId: String? = null,
    val username: String? = null,
    val displayName: String? = null,
    val apiToken: String? = null,
    val message: String = "",
    val isAdmin: Boolean = false
)

/**
 * Cliente de Autenticación por PIN de 4 dígitos y Selector de Usuarios del Servidor.
 * Conecta directamente con:
 * - GET  /api/v1/auth/users
 * - POST /api/v1/auth/login
 * - POST /api/v1/auth/set-pin
 * - GET  /api/v1/homes
 */
class ServerAuthClient(private val dao: HogarDao) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private fun extractErrorMessage(raw: String, fallback: String): String {
        return runCatching {
            val obj = json.parseToJsonElement(raw).jsonObject
            obj["error"]?.jsonPrimitive?.content
                ?: obj["message"]?.jsonPrimitive?.content
                ?: fallback
        }.getOrDefault(fallback)
    }

    suspend fun fetchServerUsers(manualServerUrl: String): Result<List<ServerPublicUser>> = withContext(Dispatchers.IO) {
        val baseUrl = manualServerUrl.trim().removeSuffix("/")
        try {
            val req = Request.Builder().url("$baseUrl/api/v1/auth/users").get().build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string() ?: "[]"
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(RuntimeException(extractErrorMessage(raw, "Error HTTP ${resp.code} al listar usuarios.")))
                }
                val users = json.decodeFromString<List<ServerPublicUser>>(raw)
                Result.success(users)
            }
        } catch (e: Exception) {
            Result.failure(RuntimeException("No se pudo conectar a $baseUrl (${e.localizedMessage})"))
        }
    }

    suspend fun login(
        manualServerUrl: String,
        username: String,
        pin: String? = null
    ): Result<ClientAuthResponse> = withContext(Dispatchers.IO) {
        val baseUrl = manualServerUrl.trim().removeSuffix("/")
        try {
            val body = json.encodeToString(ClientLoginRequest(username = username, pin = pin))
                .toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = Request.Builder().url("$baseUrl/api/v1/auth/login").post(body).build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string() ?: "{}"
                val parsed = runCatching { json.decodeFromString<ClientAuthResponse>(raw) }.getOrNull()
                if (parsed != null) {
                    Result.success(parsed)
                } else {
                    Result.failure(RuntimeException(extractErrorMessage(raw, "Error HTTP ${resp.code} en login.")))
                }
            }
        } catch (e: Exception) {
            Result.failure(RuntimeException("Error de red en login: ${e.localizedMessage}"))
        }
    }

    suspend fun setFirstTimePin(
        manualServerUrl: String,
        username: String,
        newPin: String
    ): Result<ClientAuthResponse> = withContext(Dispatchers.IO) {
        val baseUrl = manualServerUrl.trim().removeSuffix("/")
        try {
            val body = json.encodeToString(ClientSetPinRequest(username = username, newPin = newPin))
                .toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = Request.Builder().url("$baseUrl/api/v1/auth/set-pin").post(body).build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string() ?: "{}"
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(RuntimeException(extractErrorMessage(raw, "Error al guardar PIN (HTTP ${resp.code}).")))
                }
                val parsed = json.decodeFromString<ClientAuthResponse>(raw)
                Result.success(parsed)
            }
        } catch (e: Exception) {
            Result.failure(RuntimeException("Error de red al guardar PIN: ${e.localizedMessage}"))
        }
    }

    suspend fun refreshAllowedHomes(
        manualServerUrl: String,
        userId: String,
        apiToken: String
    ): Result<List<RemoteHomeSummary>> = withContext(Dispatchers.IO) {
        val baseUrl = manualServerUrl.trim().removeSuffix("/")
        if (apiToken.isBlank()) {
            return@withContext Result.failure(AuthRequiredException("Inicia sesión con tu PIN para cargar hogares."))
        }
        try {
            val req = Request.Builder()
                .url("$baseUrl/api/v1/homes")
                .addHeader("Authorization", "Bearer $apiToken")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.code == 401) {
                    return@withContext Result.failure(AuthRequiredException("Sesión expirada (HTTP 401). Ingresa tu PIN."))
                }
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(RuntimeException("Error HTTP ${resp.code} al cargar hogares."))
                }
                val homes = json.decodeFromString<List<RemoteHomeSummary>>(resp.body?.string() ?: "[]")
                homes.forEach { h ->
                    dao.upsertHome(HomeEntity(homeId = h.homeId, name = h.name, description = h.description))
                    dao.upsertMembership(HomeMembershipEntity(userId = userId, homeId = h.homeId, role = h.userRole))
                }
                Result.success(homes)
            }
        } catch (e: Exception) {
            Result.failure(RuntimeException("Sin conexión para refrescar hogares (${e.localizedMessage})"))
        }
    }
}