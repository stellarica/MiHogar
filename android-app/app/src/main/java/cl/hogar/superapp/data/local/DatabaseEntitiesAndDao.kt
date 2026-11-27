package cl.hogar.superapp.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

object SyncState {
    const val SYNCED = "SYNCED"
    const val PENDING_UPLOAD = "PENDING_UPLOAD"
}

object VisibilityMode {
    const val PUBLIC = "PUBLIC"
    const val HIDDEN = "HIDDEN"
    const val CAMOUFLAGED = "CAMOUFLAGED"
}

// =========================================================================
// 1. MULTI-HOGAR, USUARIOS Y PERMISOS DE ACCESO (ACLs LOCALES Y REMOTOS)
// =========================================================================

@Serializable
@Entity(tableName = "homes")
data class HomeEntity(
    @PrimaryKey val homeId: String, // Ej: "depto_principal", "casa_playa"
    val name: String,
    val description: String = "",
    val lastSyncedAtMillis: Long = 0L
)

@Serializable
@Entity(tableName = "users")
data class UserAccountEntity(
    @PrimaryKey val userId: String,
    val displayName: String,
    val apiToken: String = ""
)

@Serializable
@Entity(
    tableName = "home_memberships",
    primaryKeys = ["userId", "homeId"]
)
data class HomeMembershipEntity(
    val userId: String,
    val homeId: String,
    val role: String = "MEMBER" // OWNER, MEMBER, READ_ONLY
)

// =========================================================================
// 2. MODELO 3D DEL HOGAR (SECTORES Y ESPACIOS DE ALMACENAMIENTO POR homeId)
// =========================================================================

@Serializable
@Entity(
    tableName = "sectors",
    indices = [Index("homeId")]
)
data class SectorEntity(
    @PrimaryKey(autoGenerate = true) val sectorId: Long = 0,
    val homeId: String = "depto_principal",
    val name: String,
    val posX: Float = 0f,
    val posY: Float = 0f,
    val posZ: Float = 0f,
    val widthX: Float = 3.0f,
    val heightY: Float = 2.4f,
    val depthZ: Float = 3.0f,
    val colorHex: Long = 0xFF7FD4BC,
    val rotYDeg: Float = 0f,
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val syncStatus: String = SyncState.PENDING_UPLOAD
)

@Serializable
@Entity(
    tableName = "storage_locations",
    foreignKeys = [
        ForeignKey(
            entity = SectorEntity::class,
            parentColumns = ["sectorId"],
            childColumns = ["sectorId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sectorId"), Index("homeId")]
)
data class StorageLocationEntity(
    @PrimaryKey(autoGenerate = true) val locationId: Long = 0,
    val homeId: String = "depto_principal",
    val sectorId: Long,
    val name: String,
    val subCompartment: String,
    val storageType: String = "AMBIENTE",
    val relX: Float = 0.5f,
    val relY: Float = 0.0f,
    val relZ: Float = 0.5f,
    val boxWidth: Float = 0.8f,
    val boxHeight: Float = 1.6f,
    val boxDepth: Float = 0.7f,
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val syncStatus: String = SyncState.PENDING_UPLOAD
)

data class SectorWithLocations(
    @Embedded val sector: SectorEntity,
    @Relation(parentColumn = "sectorId", entityColumn = "sectorId")
    val locations: List<StorageLocationEntity>
)

// =========================================================================
// 3. PRODUCTOS Y REGISTRO OCR DE PRECIOS EN SUPERMERCADO
// =========================================================================

@Serializable
@Entity(
    tableName = "products",
    indices = [Index("barcodeEan")]
)
data class ProductEntity(
    @PrimaryKey(autoGenerate = true) val productId: Long = 0,
    val name: String,
    val brand: String = "",
    val barcodeEan: String? = null,
    val lastKnownPrice: Int = 0,
    val regularPrice: Int = 0,
    val unitMeasurePriceText: String? = null, // Ej: "$763 por 100UN" o "$10.980 x KG"
    val isOnOffer: Boolean = false,
    val offerValidityText: String? = null,    // Ej: "del 12 de noviembre al 2 de diciembre"
    val syncStatus: String = SyncState.PENDING_UPLOAD
)

@Serializable
@Entity(
    tableName = "price_records",
    foreignKeys = [
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["productId"],
            childColumns = ["productId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("productId"), Index("homeId")]
)
data class PriceRecordEntity(
    @PrimaryKey(autoGenerate = true) val recordId: Long = 0,
    val homeId: String = "depto_principal",
    val productId: Long,
    val productName: String = "",
    val barcodeEan: String? = null,
    val storeName: String = "Lider",
    val capturedPriceClp: Int,
    val normalPriceClp: Int? = null,
    val promoMinQty: Int? = null,
    val promoBundlePriceClp: Int? = null,
    val savingsClp: Int = 0,
    val unitMeasurePriceText: String? = null,
    val isOffer: Boolean = false,
    val offerValidityText: String? = null,
    val photoUri: String? = null,
    val capturedByUserId: String = "user_1",
    val recordedDateText: String = "",
    val recordedAtMillis: Long = System.currentTimeMillis(),
    val syncStatus: String = SyncState.PENDING_UPLOAD
)

data class PriceRecordWithProduct(
    @Embedded val record: PriceRecordEntity,
    @Relation(parentColumn = "productId", entityColumn = "productId")
    val product: ProductEntity?
) {
    fun resolvedProductName(): String =
        record.productName.ifBlank { product?.name ?: "Producto" }
}

// =========================================================================
// 4. BOLETAS DE COMPRAS PASADAS (CALIBRADO CON BOLETAS LIDER) + PRIVACIDAD
// =========================================================================

@Serializable
@Entity(
    tableName = "past_receipts",
    indices = [Index("homeId")]
)
data class PastPurchaseReceiptEntity(
    @PrimaryKey(autoGenerate = true) val receiptId: Long = 0,
    val homeId: String = "depto_principal",
    val storeName: String = "Lider",
    val branchName: String = "",
    val folioOrNumber: String = "",
    val purchaseDateText: String = "",
    val purchaseDateMillis: Long = System.currentTimeMillis(),
    val buyerUserId: String = "user_1",
    val realTotalClp: Int = 0,
    val globalDiscountClp: Int = 0, // Ej: "RF CANJE PESOS MCL -3.567"
    val photoUri: String? = null,
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val syncStatus: String = SyncState.PENDING_UPLOAD
)

@Serializable
@Entity(
    tableName = "receipt_items",
    foreignKeys = [
        ForeignKey(
            entity = PastPurchaseReceiptEntity::class,
            parentColumns = ["receiptId"],
            childColumns = ["receiptId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("receiptId")]
)
data class ReceiptItemEntity(
    @PrimaryKey(autoGenerate = true) val receiptItemId: Long = 0,
    val receiptId: Long,
    val productId: Long? = null,
    val barcodeEan: String? = null,
    val ownerUserId: String,
    val realItemName: String,
    val quantity: Int = 1,
    val realUnitPriceClp: Int,
    val discountClp: Int = 0, // Ej: "RF Precio Antes Ahora -1.000" o "RF LLeve N x $ -370"
    val visibilityMode: String = VisibilityMode.PUBLIC,
    val apparentItemName: String? = null,
    val apparentUnitPriceClp: Int? = null,
    val syncStatus: String = SyncState.PENDING_UPLOAD
) {
    fun visibleNameFor(viewerUserId: String): String? {
        if (viewerUserId == ownerUserId || visibilityMode == VisibilityMode.PUBLIC) return realItemName
        return when (visibilityMode) {
            VisibilityMode.HIDDEN -> null
            VisibilityMode.CAMOUFLAGED -> apparentItemName?.takeIf { it.isNotBlank() } ?: "Artículo de Hogar"
            else -> realItemName
        }
    }

    fun visibleSubtotalFor(viewerUserId: String): Int {
        val realNet = (realUnitPriceClp * quantity) - discountClp
        if (viewerUserId == ownerUserId || visibilityMode == VisibilityMode.PUBLIC) return realNet
        return when (visibilityMode) {
            VisibilityMode.HIDDEN -> 0
            VisibilityMode.CAMOUFLAGED -> (apparentUnitPriceClp ?: realUnitPriceClp) * quantity
            else -> realNet
        }
    }
}

data class ReceiptWithItems(
    @Embedded val receipt: PastPurchaseReceiptEntity,
    @Relation(parentColumn = "receiptId", entityColumn = "receiptId")
    val items: List<ReceiptItemEntity>
) {
    fun apparentTotalFor(viewerUserId: String): Int {
        if (items.isEmpty()) return receipt.realTotalClp
        return (items.sumOf { it.visibleSubtotalFor(viewerUserId) } - receipt.globalDiscountClp).coerceAtLeast(0)
    }
}

// =========================================================================
// 5. INVENTARIO / OBJETOS DEL HOGAR EN 3D (POR homeId)
// =========================================================================

@Serializable
@Entity(
    tableName = "inventory_items",
    foreignKeys = [
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["productId"],
            childColumns = ["productId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = StorageLocationEntity::class,
            parentColumns = ["locationId"],
            childColumns = ["locationId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("productId"), Index("locationId"), Index("homeId")]
)
data class InventoryItemEntity(
    @PrimaryKey(autoGenerate = true) val inventoryId: Long = 0,
    val homeId: String = "depto_principal",
    val productId: Long,
    val locationId: Long,
    val ownerUserId: String,
    val currentQuantity: Double,
    val minThreshold: Double = 1.0,
    val shelfHeightRatio: Float = 0.5f,
    val visibilityMode: String = VisibilityMode.PUBLIC,
    val apparentItemName: String? = null,
    val apparentValueClp: Int? = null,
    val isDeleted: Boolean = false,
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val syncStatus: String = SyncState.PENDING_UPLOAD
)

data class InventoryDetailView(
    @Embedded val inventory: InventoryItemEntity,
    @Relation(parentColumn = "productId", entityColumn = "productId")
    val product: ProductEntity,
    @Relation(parentColumn = "locationId", entityColumn = "locationId")
    val location: StorageLocationEntity
)

fun formatStockQuantity(qty: Double): String {
    val clean = if (qty < 0.0) 0.0 else qty
    return if (clean % 1.0 == 0.0) {
        clean.toLong().toString()
    } else {
        clean.toBigDecimal().stripTrailingZeros().toPlainString()
    }
}

// =========================================================================
// 6. SOLICITUDES DE COMPRA MULTI-USUARIO Y LISTA EN TIEMPO REAL (POR homeId)
// =========================================================================

@Serializable
data class RequestedShoppingItem(
    val name: String,
    val quantity: Int = 1
)

object RequestScope {
    const val EVERYONE = "EVERYONE"
    const val SELF = "SELF"
}

object RequestStatus {
    const val PENDIENTE = "PENDIENTE"
    const val COMPRADA = "COMPRADA"
    const val APROBADA_LEGACY = "APROBADA"
}

object RequestItemsCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(items: List<RequestedShoppingItem>): String =
        json.encodeToString(items)

    fun decode(itemsJson: String, fallbackName: String, fallbackQty: Int): List<RequestedShoppingItem> {
        val decoded = runCatching {
            if (itemsJson.isBlank() || itemsJson == "[]") emptyList()
            else json.decodeFromString<List<RequestedShoppingItem>>(itemsJson)
        }.getOrDefault(emptyList()).filter { it.name.isNotBlank() }

        return if (decoded.isNotEmpty()) {
            decoded
        } else if (fallbackName.isNotBlank()) {
            listOf(RequestedShoppingItem(fallbackName.trim(), fallbackQty.coerceAtLeast(1)))
        } else {
            emptyList()
        }
    }
}

@Serializable
@Entity(
    tableName = "purchase_requests",
    indices = [Index("homeId")]
)
data class PurchaseRequestEntity(
    @PrimaryKey(autoGenerate = true) val requestId: Long = 0,
    val homeId: String = "depto_principal",
    val requesterUserId: String,
    val requesterName: String,
    val requestedItemName: String,
    val quantity: Int = 1,
    val estimatedPriceClp: Int = 0,
    val visibilityMode: String = VisibilityMode.PUBLIC,
    val apparentItemName: String? = null,
    val apparentPriceClp: Int? = null,
    val status: String = RequestStatus.PENDIENTE,
    val targetScope: String = RequestScope.EVERYONE,
    val itemsJson: String = "[]",
    val boughtAtMillis: Long? = null,
    val boughtByUserId: String? = null,
    val boughtByName: String? = null,
    val isDeleted: Boolean = false,
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val syncStatus: String = SyncState.PENDING_UPLOAD
) {
    fun parsedItems(): List<RequestedShoppingItem> =
        RequestItemsCodec.decode(itemsJson, requestedItemName, quantity)

    fun resolvedScope(): String =
        if (targetScope == RequestScope.SELF || visibilityMode == VisibilityMode.HIDDEN) {
            RequestScope.SELF
        } else {
            RequestScope.EVERYONE
        }

    fun isBought(): Boolean =
        status == RequestStatus.COMPRADA || status == RequestStatus.APROBADA_LEGACY

    fun itemsSummaryText(): String {
        val parsed = parsedItems()
        return if (parsed.isNotEmpty()) {
            parsed.joinToString(", ") { "${it.quantity}x ${it.name}" }
        } else {
            requestedItemName
        }
    }

    fun shouldNotifyHouseholdMember(viewerUserId: String): Boolean {
        return !isDeleted &&
            !isBought() &&
            resolvedScope() == RequestScope.EVERYONE &&
            requesterUserId.isNotBlank() &&
            viewerUserId.isNotBlank() &&
            requesterUserId != viewerUserId
    }

    fun isExpired(nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (isDeleted) return true
        if (!isBought()) return false
        val fulfilledAt = boughtAtMillis ?: updatedAtMillis
        return (nowMillis - fulfilledAt) > 7L * 24L * 60L * 60L * 1000L
    }
}

@Serializable
@Entity(
    tableName = "shopping_cart_items",
    indices = [Index("homeId")]
)
data class ShoppingCartItemEntity(
    @PrimaryKey(autoGenerate = true) val cartItemId: Long = 0,
    val homeId: String = "depto_principal",
    val productName: String,
    val storeName: String = "Lider",
    val quantity: Int = 1,
    val unitPriceClp: Int,
    val normalUnitPriceClp: Int? = null,
    val promoMinQty: Int? = null,
    val promoBundlePriceClp: Int? = null,
    val barcodeEan: String? = null,
    val isChecked: Boolean = false,
    val addedAtMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "calendar_activities",
    indices = [Index("homeId")]
)
data class CalendarActivityEntity(
    @PrimaryKey val activityId: Long = System.currentTimeMillis(),
    val homeId: String = "depto_principal",
    val ownerUserId: String,
    val ownerName: String = "",
    val title: String,
    val activityType: String = "EVENT",
    val visibilityScope: String = RequestScope.EVERYONE,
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
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val syncStatus: String = SyncState.PENDING_UPLOAD
)

@Serializable
@Entity(
    tableName = "calendar_days_off",
    indices = [Index("homeId")]
)
data class CalendarDayOffEntity(
    @PrimaryKey val dayOffId: Long = System.currentTimeMillis(),
    val homeId: String = "depto_principal",
    val ownerUserId: String,
    val ownerName: String = "",
    val title: String,
    val startDateIso: String,
    val endDateIso: String,
    val isFullDay: Boolean = true,
    val startTimeText: String = "",
    val endTimeText: String = "",
    val targetActivityType: String = "ALL",
    val targetActivityId: Long? = null,
    val colorHex: Long = 0xFFF59E0B,
    val visibilityScope: String = RequestScope.EVERYONE,
    val isDeleted: Boolean = false,
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val syncStatus: String = SyncState.PENDING_UPLOAD
)

@Serializable
@Entity(
    tableName = "calendar_tasks",
    indices = [Index("homeId")]
)
data class CalendarTaskEntity(
    @PrimaryKey val taskId: Long = System.currentTimeMillis(),
    val homeId: String = "depto_principal",
    val ownerUserId: String,
    val ownerName: String = "",
    val title: String,
    val notes: String = "",
    val dueDateIso: String,
    val dueTimeText: String = "",
    val priority: String = "NORMAL",
    val visibilityScope: String = RequestScope.EVERYONE,
    val isCompleted: Boolean = false,
    val completedAtMillis: Long? = null,
    val isDeleted: Boolean = false,
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val syncStatus: String = SyncState.PENDING_UPLOAD
)

@Serializable
@Entity(
    tableName = "household_chores",
    indices = [Index("homeId")]
)
data class HouseholdChoreEntity(
    @PrimaryKey val choreId: Long = System.currentTimeMillis(),
    val homeId: String = "depto_principal",
    val title: String,
    val notes: String = "",
    val scheduleMode: String = "EVERY_N_DAYS",
    val repeatEveryDays: Int = 3,
    val daysOfWeekCsv: String = "",
    val scheduledTimeText: String = "",
    val nextDueDateIso: String,
    val assignedUserId: String? = null,
    val assignedUserName: String? = null,
    val visibilityScope: String = RequestScope.EVERYONE,
    val createdByUserId: String = "",
    val lastDoneByUserId: String? = null,
    val lastDoneByName: String? = null,
    val lastDoneAtMillis: Long? = null,
    val lastDoneDateText: String? = null,
    val completionHistoryJson: String = "[]",
    val isDeleted: Boolean = false,
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val syncStatus: String = SyncState.PENDING_UPLOAD
)

// =========================================================================
// 7. DAO MULTI-HOGAR OFFLINE-FIRST
// =========================================================================

@Dao
interface HogarDao {
    // --- Hogares y Permisos ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHome(home: HomeEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMembership(membership: HomeMembershipEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUser(user: UserAccountEntity)

    @Query("SELECT * FROM users")
    fun observeUsers(): Flow<List<UserAccountEntity>>

    @Query("""
        SELECT h.* FROM homes h
        INNER JOIN home_memberships m ON h.homeId = m.homeId
        WHERE m.userId = :userId
        ORDER BY h.name ASC
    """)
    fun observeHomesForUser(userId: String): Flow<List<HomeEntity>>

    // --- Modelo 3D filtrado por hogar seleccionado ---
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSectorIgnore(sector: SectorEntity): Long

    @Update
    suspend fun updateSectorRow(sector: SectorEntity)

    @Transaction
    suspend fun upsertSector(sector: SectorEntity): Long {
        if (sector.sectorId == 0L) return insertSectorIgnore(sector)
        val inserted = insertSectorIgnore(sector)
        return if (inserted == -1L) {
            updateSectorRow(sector)
            sector.sectorId
        } else {
            inserted
        }
    }

    suspend fun insertSector(sector: SectorEntity): Long = upsertSector(sector)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertLocationIgnore(location: StorageLocationEntity): Long

    @Update
    suspend fun updateLocationRow(location: StorageLocationEntity)

    @Transaction
    suspend fun upsertLocation(location: StorageLocationEntity): Long {
        if (location.locationId == 0L) return insertLocationIgnore(location)
        val inserted = insertLocationIgnore(location)
        return if (inserted == -1L) {
            updateLocationRow(location)
            location.locationId
        } else {
            inserted
        }
    }

    suspend fun insertLocation(location: StorageLocationEntity): Long = upsertLocation(location)

    @Transaction
    @Query("SELECT * FROM sectors WHERE homeId = :homeId ORDER BY sectorId ASC")
    fun observeSectorsForHome(homeId: String): Flow<List<SectorWithLocations>>

    @Query("SELECT * FROM sectors WHERE homeId = :homeId ORDER BY sectorId ASC")
    suspend fun getSectorsForHomeOnce(homeId: String): List<SectorEntity>

    @Query("SELECT * FROM storage_locations WHERE homeId = :homeId ORDER BY locationId ASC")
    suspend fun getLocationsForHomeOnce(homeId: String): List<StorageLocationEntity>

    @Query("SELECT * FROM sectors WHERE homeId = :homeId AND syncStatus = 'PENDING_UPLOAD'")
    suspend fun getPendingSectors(homeId: String): List<SectorEntity>

    @Query("SELECT * FROM storage_locations WHERE homeId = :homeId AND syncStatus = 'PENDING_UPLOAD'")
    suspend fun getPendingLocations(homeId: String): List<StorageLocationEntity>

    @Query("DELETE FROM sectors WHERE homeId = :homeId AND syncStatus = 'SYNCED' AND sectorId NOT IN (:keepIds)")
    suspend fun deleteSyncedSectorsNotIn(homeId: String, keepIds: List<Long>)

    @Query("DELETE FROM sectors WHERE homeId = :homeId AND syncStatus = 'SYNCED'")
    suspend fun deleteAllSyncedSectors(homeId: String)

    @Query("DELETE FROM storage_locations WHERE homeId = :homeId AND syncStatus = 'SYNCED' AND locationId NOT IN (:keepIds)")
    suspend fun deleteSyncedLocationsNotIn(homeId: String, keepIds: List<Long>)

    @Query("DELETE FROM storage_locations WHERE homeId = :homeId AND syncStatus = 'SYNCED'")
    suspend fun deleteAllSyncedLocations(homeId: String)

    // --- Inventario 3D filtrado por hogar ---
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertInventoryIgnore(item: InventoryItemEntity): Long

    @Update
    suspend fun updateInventoryRow(item: InventoryItemEntity)

    @Transaction
    suspend fun upsertInventoryItem(item: InventoryItemEntity): Long {
        if (item.inventoryId == 0L) return insertInventoryIgnore(item)
        val inserted = insertInventoryIgnore(item)
        return if (inserted == -1L) {
            updateInventoryRow(item)
            item.inventoryId
        } else {
            inserted
        }
    }

    @Transaction
    @Query("SELECT * FROM inventory_items WHERE homeId = :homeId AND isDeleted = 0 ORDER BY updatedAtMillis DESC")
    fun observeInventoryForHome(homeId: String): Flow<List<InventoryDetailView>>

    @Transaction
    @Query("SELECT * FROM inventory_items WHERE homeId = :homeId AND syncStatus = 'PENDING_UPLOAD'")
    suspend fun getPendingInventory(homeId: String): List<InventoryDetailView>

    @Query("DELETE FROM inventory_items WHERE homeId = :homeId AND syncStatus = 'SYNCED' AND isDeleted = 1")
    suspend fun pruneSyncedDeletedInventory(homeId: String)

    @Transaction
    suspend fun ensureDefaultLocationForHome(homeId: String): Long {
        val existingLoc = getLocationsForHomeOnce(homeId).firstOrNull()
        if (existingLoc != null) return existingLoc.locationId
        val sectorId = getSectorsForHomeOnce(homeId).firstOrNull()?.sectorId
            ?: upsertSector(
                SectorEntity(
                    homeId = homeId,
                    name = "General",
                    syncStatus = SyncState.PENDING_UPLOAD
                )
            )
        return upsertLocation(
            StorageLocationEntity(
                homeId = homeId,
                sectorId = sectorId,
                name = "Sin asignar",
                subCompartment = "General",
                storageType = "AMBIENTE",
                syncStatus = SyncState.PENDING_UPLOAD
            )
        )
    }

    @Query("DELETE FROM inventory_items WHERE homeId = :homeId AND syncStatus = 'SYNCED' AND (ownerUserId = :viewerUserId OR visibilityMode != 'HIDDEN') AND inventoryId NOT IN (:keepIds)")
    suspend fun deleteSyncedVisibleInventoryNotIn(homeId: String, viewerUserId: String, keepIds: List<Long>)

    @Query("DELETE FROM inventory_items WHERE homeId = :homeId AND syncStatus = 'SYNCED' AND (ownerUserId = :viewerUserId OR visibilityMode != 'HIDDEN')")
    suspend fun deleteAllSyncedVisibleInventory(homeId: String, viewerUserId: String)

    // --- Productos y Precios OCR ---
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertProductIgnore(product: ProductEntity): Long

    @Update
    suspend fun updateProductRow(product: ProductEntity)

    @Transaction
    suspend fun upsertProduct(product: ProductEntity): Long {
        if (product.productId == 0L) {
            val existingByEan = product.barcodeEan?.takeIf { it.isNotBlank() }?.let { findProductByEan(it) }
            val existing = existingByEan ?: findProductByName(product.name)
            if (existing != null) {
                val updated = existing.copy(
                    barcodeEan = product.barcodeEan?.takeIf { it.isNotBlank() } ?: existing.barcodeEan,
                    lastKnownPrice = if (product.lastKnownPrice > 0) product.lastKnownPrice else existing.lastKnownPrice,
                    regularPrice = if (product.regularPrice > 0) product.regularPrice else existing.regularPrice,
                    isOnOffer = product.isOnOffer,
                    syncStatus = product.syncStatus
                )
                updateProductRow(updated)
                return existing.productId
            }
            return insertProductIgnore(product)
        }
        val inserted = insertProductIgnore(product)
        return if (inserted == -1L) {
            updateProductRow(product)
            product.productId
        } else {
            inserted
        }
    }

    @Query("SELECT * FROM products ORDER BY name ASC")
    fun observeProducts(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE productId = :productId LIMIT 1")
    suspend fun getProductById(productId: Long): ProductEntity?

    @Query("SELECT * FROM products WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun findProductByName(name: String): ProductEntity?

    @Query("SELECT * FROM products WHERE barcodeEan = :ean LIMIT 1")
    suspend fun findProductByEan(ean: String): ProductEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPriceRecord(record: PriceRecordEntity): Long

    @Query("SELECT * FROM price_records WHERE recordId = :recordId LIMIT 1")
    suspend fun getPriceRecordById(recordId: Long): PriceRecordEntity?

    @Query("SELECT * FROM price_records WHERE homeId = :homeId ORDER BY recordedAtMillis DESC")
    fun observePriceRecordsForHome(homeId: String): Flow<List<PriceRecordEntity>>

    @Transaction
    @Query("SELECT * FROM price_records WHERE homeId = :homeId ORDER BY recordedAtMillis DESC")
    fun observePriceRecordsWithProductForHome(homeId: String): Flow<List<PriceRecordWithProduct>>

    @Query("SELECT * FROM price_records WHERE homeId = :homeId AND syncStatus = 'PENDING_UPLOAD'")
    suspend fun getPendingPriceRecords(homeId: String): List<PriceRecordEntity>

    // --- Boletas Pasadas ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReceipt(receipt: PastPurchaseReceiptEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReceiptItem(item: ReceiptItemEntity): Long

    @Query("SELECT * FROM past_receipts WHERE receiptId = :receiptId LIMIT 1")
    suspend fun getReceiptById(receiptId: Long): PastPurchaseReceiptEntity?

    @Query("SELECT * FROM past_receipts WHERE homeId = :homeId AND storeName = :storeName AND folioOrNumber = :folio LIMIT 1")
    suspend fun findReceiptByFolio(homeId: String, storeName: String, folio: String): PastPurchaseReceiptEntity?

    @Query("DELETE FROM past_receipts WHERE homeId = :homeId AND syncStatus = 'SYNCED' AND receiptId NOT IN (:keepIds)")
    suspend fun deleteSyncedReceiptsNotIn(homeId: String, keepIds: List<Long>)

    @Query("DELETE FROM past_receipts WHERE homeId = :homeId AND syncStatus = 'SYNCED'")
    suspend fun deleteAllSyncedReceipts(homeId: String)

    @Query("DELETE FROM receipt_items WHERE receiptId = :receiptId")
    suspend fun deleteReceiptItemsForReceipt(receiptId: Long)

    @Transaction
    @Query("SELECT * FROM past_receipts WHERE homeId = :homeId ORDER BY purchaseDateMillis DESC")
    fun observeReceiptsForHome(homeId: String): Flow<List<ReceiptWithItems>>

    @Transaction
    @Query("SELECT * FROM past_receipts WHERE homeId = :homeId AND syncStatus = 'PENDING_UPLOAD'")
    suspend fun getPendingReceipts(homeId: String): List<ReceiptWithItems>

    // --- Solicitudes de Compra ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPurchaseRequest(req: PurchaseRequestEntity): Long

    suspend fun updatePurchaseRequest(req: PurchaseRequestEntity) {
        insertPurchaseRequest(req)
    }

    @Query("SELECT * FROM purchase_requests WHERE homeId = :homeId ORDER BY updatedAtMillis DESC")
    fun observeRequestsForHome(homeId: String): Flow<List<PurchaseRequestEntity>>

    @Query("SELECT * FROM purchase_requests WHERE homeId = :homeId")
    suspend fun getRequestsForHomeOnce(homeId: String): List<PurchaseRequestEntity>

    @Query("SELECT * FROM purchase_requests WHERE homeId = :homeId AND syncStatus = 'PENDING_UPLOAD'")
    suspend fun getPendingRequests(homeId: String): List<PurchaseRequestEntity>

    @Query(
        "DELETE FROM purchase_requests WHERE homeId = :homeId AND syncStatus = 'SYNCED' AND " +
            "(isDeleted = 1 OR ((status = 'COMPRADA' OR status = 'APROBADA') AND COALESCE(boughtAtMillis, updatedAtMillis) < :cutoffMillis))"
    )
    suspend fun pruneExpiredRequests(homeId: String, cutoffMillis: Long)

    // --- Lista de Compras en Tiempo Real ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCartItem(item: ShoppingCartItemEntity): Long

    @Update
    suspend fun updateCartItem(item: ShoppingCartItemEntity)

    @Query("SELECT * FROM shopping_cart_items WHERE homeId = :homeId ORDER BY isChecked ASC, addedAtMillis DESC")
    fun observeCartForHome(homeId: String): Flow<List<ShoppingCartItemEntity>>

    @Query("DELETE FROM shopping_cart_items WHERE cartItemId = :cartItemId")
    suspend fun deleteCartItem(cartItemId: Long)

    @Query("DELETE FROM shopping_cart_items WHERE homeId = :homeId")
    suspend fun clearCartForHome(homeId: String)

    // --- Marcar sincronizados tras respuesta exitosa del servidor ---
    @Query("UPDATE sectors SET syncStatus = 'SYNCED' WHERE homeId = :homeId")
    suspend fun markSectorsSynced(homeId: String)

    @Query("UPDATE storage_locations SET syncStatus = 'SYNCED' WHERE homeId = :homeId")
    suspend fun markLocationsSynced(homeId: String)

    @Query("UPDATE inventory_items SET syncStatus = 'SYNCED' WHERE homeId = :homeId")
    suspend fun markInventorySynced(homeId: String)

    @Query("UPDATE price_records SET syncStatus = 'SYNCED' WHERE homeId = :homeId")
    suspend fun markPricesSynced(homeId: String)

    @Query("UPDATE past_receipts SET syncStatus = 'SYNCED' WHERE homeId = :homeId")
    suspend fun markReceiptsSynced(homeId: String)

    @Query("UPDATE purchase_requests SET syncStatus = 'SYNCED' WHERE homeId = :homeId")
    suspend fun markRequestsSynced(homeId: String)

    // --- Calendario, Horarios, Días Libres, Tareas y Quehaceres del Hogar ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCalendarActivity(item: CalendarActivityEntity): Long

    @Query("SELECT * FROM calendar_activities WHERE homeId = :homeId AND isDeleted = 0 ORDER BY updatedAtMillis DESC")
    fun observeCalendarActivitiesForHome(homeId: String): Flow<List<CalendarActivityEntity>>

    @Query("SELECT * FROM calendar_activities WHERE homeId = :homeId AND isDeleted = 0")
    suspend fun getCalendarActivitiesForHomeOnce(homeId: String): List<CalendarActivityEntity>

    @Query("SELECT * FROM calendar_activities WHERE homeId = :homeId AND syncStatus = 'PENDING_UPLOAD'")
    suspend fun getPendingCalendarActivities(homeId: String): List<CalendarActivityEntity>

    @Query("UPDATE calendar_activities SET syncStatus = 'SYNCED' WHERE homeId = :homeId")
    suspend fun markCalendarActivitiesSynced(homeId: String)

    @Query("DELETE FROM calendar_activities WHERE homeId = :homeId AND syncStatus = 'SYNCED' AND (ownerUserId = :viewerUserId OR visibilityScope != 'SELF') AND activityId NOT IN (:keepIds)")
    suspend fun deleteSyncedVisibleCalendarActivitiesNotIn(homeId: String, viewerUserId: String, keepIds: List<Long>)

    @Query("DELETE FROM calendar_activities WHERE homeId = :homeId AND syncStatus = 'SYNCED' AND (ownerUserId = :viewerUserId OR visibilityScope != 'SELF')")
    suspend fun deleteAllSyncedVisibleCalendarActivities(homeId: String, viewerUserId: String)

    @Query("DELETE FROM calendar_activities WHERE homeId = :homeId AND syncStatus = 'SYNCED' AND isDeleted = 1")
    suspend fun pruneSyncedDeletedCalendarActivities(homeId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCalendarDayOff(item: CalendarDayOffEntity): Long

    @Query("SELECT * FROM calendar_days_off WHERE homeId = :homeId AND isDeleted = 0 ORDER BY startDateIso ASC")
    fun observeCalendarDaysOffForHome(homeId: String): Flow<List<CalendarDayOffEntity>>

    @Query("SELECT * FROM calendar_days_off WHERE homeId = :homeId AND isDeleted = 0")
    suspend fun getCalendarDaysOffForHomeOnce(homeId: String): List<CalendarDayOffEntity>

    @Query("SELECT * FROM calendar_days_off WHERE homeId = :homeId AND syncStatus = 'PENDING_UPLOAD'")
    suspend fun getPendingCalendarDaysOff(homeId: String): List<CalendarDayOffEntity>

    @Query("UPDATE calendar_days_off SET syncStatus = 'SYNCED' WHERE homeId = :homeId")
    suspend fun markCalendarDaysOffSynced(homeId: String)

    @Query("DELETE FROM calendar_days_off WHERE homeId = :homeId AND syncStatus = 'SYNCED' AND (ownerUserId = :viewerUserId OR visibilityScope != 'SELF') AND dayOffId NOT IN (:keepIds)")
    suspend fun deleteSyncedVisibleCalendarDaysOffNotIn(homeId: String, viewerUserId: String, keepIds: List<Long>)

    @Query("DELETE FROM calendar_days_off WHERE homeId = :homeId AND syncStatus = 'SYNCED' AND (ownerUserId = :viewerUserId OR visibilityScope != 'SELF')")
    suspend fun deleteAllSyncedVisibleCalendarDaysOff(homeId: String, viewerUserId: String)

    @Query("DELETE FROM calendar_days_off WHERE homeId = :homeId AND syncStatus = 'SYNCED' AND isDeleted = 1")
    suspend fun pruneSyncedDeletedCalendarDaysOff(homeId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCalendarTask(item: CalendarTaskEntity): Long

    @Query("SELECT * FROM calendar_tasks WHERE homeId = :homeId AND isDeleted = 0 ORDER BY isCompleted ASC, dueDateIso ASC")
    fun observeCalendarTasksForHome(homeId: String): Flow<List<CalendarTaskEntity>>

    @Query("SELECT * FROM calendar_tasks WHERE homeId = :homeId AND isDeleted = 0")
    suspend fun getCalendarTasksForHomeOnce(homeId: String): List<CalendarTaskEntity>

    @Query("SELECT * FROM calendar_tasks WHERE homeId = :homeId AND syncStatus = 'PENDING_UPLOAD'")
    suspend fun getPendingCalendarTasks(homeId: String): List<CalendarTaskEntity>

    @Query("UPDATE calendar_tasks SET syncStatus = 'SYNCED' WHERE homeId = :homeId")
    suspend fun markCalendarTasksSynced(homeId: String)

    @Query("DELETE FROM calendar_tasks WHERE homeId = :homeId AND syncStatus = 'SYNCED' AND (ownerUserId = :viewerUserId OR visibilityScope != 'SELF') AND taskId NOT IN (:keepIds)")
    suspend fun deleteSyncedVisibleCalendarTasksNotIn(homeId: String, viewerUserId: String, keepIds: List<Long>)

    @Query("DELETE FROM calendar_tasks WHERE homeId = :homeId AND syncStatus = 'SYNCED' AND (ownerUserId = :viewerUserId OR visibilityScope != 'SELF')")
    suspend fun deleteAllSyncedVisibleCalendarTasks(homeId: String, viewerUserId: String)

    @Query("DELETE FROM calendar_tasks WHERE homeId = :homeId AND syncStatus = 'SYNCED' AND isDeleted = 1")
    suspend fun pruneSyncedDeletedCalendarTasks(homeId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHouseholdChore(item: HouseholdChoreEntity): Long

    @Query("SELECT * FROM household_chores WHERE homeId = :homeId AND isDeleted = 0 ORDER BY nextDueDateIso ASC, scheduledTimeText ASC")
    fun observeHouseholdChoresForHome(homeId: String): Flow<List<HouseholdChoreEntity>>

    @Query("SELECT * FROM household_chores WHERE homeId = :homeId AND isDeleted = 0")
    suspend fun getHouseholdChoresForHomeOnce(homeId: String): List<HouseholdChoreEntity>

    @Query("SELECT * FROM household_chores WHERE homeId = :homeId AND syncStatus = 'PENDING_UPLOAD'")
    suspend fun getPendingHouseholdChores(homeId: String): List<HouseholdChoreEntity>

    @Query("UPDATE household_chores SET syncStatus = 'SYNCED' WHERE homeId = :homeId")
    suspend fun markHouseholdChoresSynced(homeId: String)

    @Query("DELETE FROM household_chores WHERE homeId = :homeId AND syncStatus = 'SYNCED' AND (createdByUserId = :viewerUserId OR assignedUserId = :viewerUserId OR visibilityScope != 'SELF') AND choreId NOT IN (:keepIds)")
    suspend fun deleteSyncedVisibleHouseholdChoresNotIn(homeId: String, viewerUserId: String, keepIds: List<Long>)

    @Query("DELETE FROM household_chores WHERE homeId = :homeId AND syncStatus = 'SYNCED' AND (createdByUserId = :viewerUserId OR assignedUserId = :viewerUserId OR visibilityScope != 'SELF')")
    suspend fun deleteAllSyncedVisibleHouseholdChores(homeId: String, viewerUserId: String)

    @Query("DELETE FROM household_chores WHERE homeId = :homeId AND syncStatus = 'SYNCED' AND isDeleted = 1")
    suspend fun pruneSyncedDeletedHouseholdChores(homeId: String)
}

@Database(
    entities = [
        HomeEntity::class,
        UserAccountEntity::class,
        HomeMembershipEntity::class,
        SectorEntity::class,
        StorageLocationEntity::class,
        ProductEntity::class,
        PriceRecordEntity::class,
        PastPurchaseReceiptEntity::class,
        ReceiptItemEntity::class,
        InventoryItemEntity::class,
        PurchaseRequestEntity::class,
        ShoppingCartItemEntity::class,
        CalendarActivityEntity::class,
        CalendarDayOffEntity::class,
        CalendarTaskEntity::class,
        HouseholdChoreEntity::class
    ],
    version = 7,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun hogarDao(): HogarDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sectors ADD COLUMN rotYDeg REAL NOT NULL DEFAULT 0.0")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE price_records ADD COLUMN productName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE price_records ADD COLUMN promoMinQty INTEGER")
                db.execSQL("ALTER TABLE price_records ADD COLUMN promoBundlePriceClp INTEGER")
                db.execSQL("ALTER TABLE price_records ADD COLUMN recordedDateText TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    "UPDATE price_records SET productName = COALESCE((SELECT name FROM products WHERE products.productId = price_records.productId), '') WHERE productName = ''"
                )

                db.execSQL("ALTER TABLE purchase_requests ADD COLUMN targetScope TEXT NOT NULL DEFAULT 'EVERYONE'")
                db.execSQL("ALTER TABLE purchase_requests ADD COLUMN itemsJson TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE purchase_requests ADD COLUMN boughtAtMillis INTEGER")
                db.execSQL("ALTER TABLE purchase_requests ADD COLUMN boughtByUserId TEXT")
                db.execSQL("ALTER TABLE purchase_requests ADD COLUMN boughtByName TEXT")
                db.execSQL("ALTER TABLE purchase_requests ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "UPDATE purchase_requests SET status = 'COMPRADA', boughtAtMillis = updatedAtMillis WHERE status = 'APROBADA'"
                )
                db.execSQL(
                    "UPDATE purchase_requests SET targetScope = CASE WHEN visibilityMode = 'HIDDEN' THEN 'SELF' ELSE 'EVERYONE' END"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS shopping_cart_items (
                        cartItemId INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        homeId TEXT NOT NULL,
                        productName TEXT NOT NULL,
                        storeName TEXT NOT NULL,
                        quantity INTEGER NOT NULL,
                        unitPriceClp INTEGER NOT NULL,
                        normalUnitPriceClp INTEGER,
                        promoMinQty INTEGER,
                        promoBundlePriceClp INTEGER,
                        barcodeEan TEXT,
                        isChecked INTEGER NOT NULL,
                        addedAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_shopping_cart_items_homeId ON shopping_cart_items (homeId)"
                )
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE inventory_items ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS calendar_activities (
                        activityId INTEGER NOT NULL PRIMARY KEY,
                        homeId TEXT NOT NULL,
                        ownerUserId TEXT NOT NULL,
                        ownerName TEXT NOT NULL,
                        title TEXT NOT NULL,
                        activityType TEXT NOT NULL,
                        visibilityScope TEXT NOT NULL,
                        colorHex INTEGER NOT NULL,
                        location TEXT NOT NULL,
                        notes TEXT NOT NULL,
                        isRecurringWeekly INTEGER NOT NULL,
                        startDateIso TEXT NOT NULL,
                        endDateIso TEXT NOT NULL,
                        isAllDay INTEGER NOT NULL,
                        startTimeText TEXT NOT NULL,
                        endTimeText TEXT NOT NULL,
                        blocksJson TEXT NOT NULL,
                        lunchBreaksJson TEXT NOT NULL,
                        googleCalendarId TEXT,
                        googleEventId TEXT,
                        isDeleted INTEGER NOT NULL,
                        updatedAtMillis INTEGER NOT NULL,
                        syncStatus TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_calendar_activities_homeId ON calendar_activities (homeId)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS calendar_days_off (
                        dayOffId INTEGER NOT NULL PRIMARY KEY,
                        homeId TEXT NOT NULL,
                        ownerUserId TEXT NOT NULL,
                        ownerName TEXT NOT NULL,
                        title TEXT NOT NULL,
                        startDateIso TEXT NOT NULL,
                        endDateIso TEXT NOT NULL,
                        isFullDay INTEGER NOT NULL,
                        startTimeText TEXT NOT NULL,
                        endTimeText TEXT NOT NULL,
                        targetActivityType TEXT NOT NULL,
                        targetActivityId INTEGER,
                        colorHex INTEGER NOT NULL,
                        visibilityScope TEXT NOT NULL,
                        isDeleted INTEGER NOT NULL,
                        updatedAtMillis INTEGER NOT NULL,
                        syncStatus TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_calendar_days_off_homeId ON calendar_days_off (homeId)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS calendar_tasks (
                        taskId INTEGER NOT NULL PRIMARY KEY,
                        homeId TEXT NOT NULL,
                        ownerUserId TEXT NOT NULL,
                        ownerName TEXT NOT NULL,
                        title TEXT NOT NULL,
                        notes TEXT NOT NULL,
                        dueDateIso TEXT NOT NULL,
                        dueTimeText TEXT NOT NULL,
                        priority TEXT NOT NULL,
                        visibilityScope TEXT NOT NULL,
                        isCompleted INTEGER NOT NULL,
                        completedAtMillis INTEGER,
                        isDeleted INTEGER NOT NULL,
                        updatedAtMillis INTEGER NOT NULL,
                        syncStatus TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_calendar_tasks_homeId ON calendar_tasks (homeId)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS household_chores (
                        choreId INTEGER NOT NULL PRIMARY KEY,
                        homeId TEXT NOT NULL,
                        title TEXT NOT NULL,
                        notes TEXT NOT NULL,
                        scheduleMode TEXT NOT NULL,
                        repeatEveryDays INTEGER NOT NULL,
                        daysOfWeekCsv TEXT NOT NULL,
                        scheduledTimeText TEXT NOT NULL,
                        nextDueDateIso TEXT NOT NULL,
                        assignedUserId TEXT,
                        assignedUserName TEXT,
                        visibilityScope TEXT NOT NULL,
                        createdByUserId TEXT NOT NULL,
                        lastDoneByUserId TEXT,
                        lastDoneByName TEXT,
                        lastDoneAtMillis INTEGER,
                        lastDoneDateText TEXT,
                        completionHistoryJson TEXT NOT NULL,
                        isDeleted INTEGER NOT NULL,
                        updatedAtMillis INTEGER NOT NULL,
                        syncStatus TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_household_chores_homeId ON household_chores (homeId)")
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "hogar_superapp_v3.db"
                )
                    .addMigrations(MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}