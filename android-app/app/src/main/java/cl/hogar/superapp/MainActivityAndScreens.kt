package cl.hogar.superapp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import cl.hogar.superapp.data.local.AppDatabase
import cl.hogar.superapp.data.local.HogarDao
import cl.hogar.superapp.data.local.HomeEntity
import cl.hogar.superapp.data.local.HomeMembershipEntity
import cl.hogar.superapp.data.local.InventoryDetailView
import cl.hogar.superapp.data.local.MiDepartamento3DSeeder
import cl.hogar.superapp.data.local.PastPurchaseReceiptEntity
import cl.hogar.superapp.data.local.PriceRecordEntity
import cl.hogar.superapp.data.local.ProductEntity
import cl.hogar.superapp.data.local.PurchaseRequestEntity
import cl.hogar.superapp.data.local.ReceiptItemEntity
import cl.hogar.superapp.data.local.ReceiptWithItems
import cl.hogar.superapp.data.local.SectorWithLocations
import cl.hogar.superapp.data.local.SyncState
import cl.hogar.superapp.data.local.UserAccountEntity
import cl.hogar.superapp.data.local.VisibilityMode
import cl.hogar.superapp.data.ocr_and_sync.AppSessionPrefs
import cl.hogar.superapp.data.ocr_and_sync.AppVersionInfo
import cl.hogar.superapp.data.ocr_and_sync.FullBiDirectionalSyncManager
import cl.hogar.superapp.data.ocr_and_sync.LiderReceiptOcrParser
import cl.hogar.superapp.data.ocr_and_sync.LiderShelfTagOcrParser
import cl.hogar.superapp.data.ocr_and_sync.ReceiptDateUtils
import cl.hogar.superapp.data.ocr_and_sync.SelfHostedApkUpdater
import cl.hogar.superapp.data.ocr_and_sync.ServerAuthClient
import cl.hogar.superapp.ui.auth.ServerUserSwitcherDialog
import cl.hogar.superapp.ui.components.FixedLiveCameraScanner
import cl.hogar.superapp.ui.components.PdfReceiptImportAndReviewPanel
import cl.hogar.superapp.ui.components.SafeClickableApartment3DCanvas
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val database = AppDatabase.getInstance(applicationContext)
        val dao = database.hogarDao()
        val sessionPrefs = AppSessionPrefs(applicationContext)
        val syncManager = FullBiDirectionalSyncManager(dao)
        val apkUpdater = SelfHostedApkUpdater(applicationContext)

        setContent {
            MaterialTheme {
                HogarSuperAppV2(
                    dao = dao,
                    sessionPrefs = sessionPrefs,
                    syncManager = syncManager,
                    apkUpdater = apkUpdater
                )
            }
        }
    }
}

data class ReceiptItemDraft(
    val realItemName: String,
    val quantity: Int = 1,
    val realUnitPriceClp: Int,
    val visibilityMode: String = VisibilityMode.PUBLIC,
    val apparentItemName: String? = null,
    val apparentUnitPriceClp: Int? = null
)

fun InventoryDetailView.isVisibleTo(viewerUserId: String): Boolean {
    if (inventory.ownerUserId == viewerUserId || inventory.visibilityMode == VisibilityMode.PUBLIC) return true
    return inventory.visibilityMode != VisibilityMode.HIDDEN
}

fun InventoryDetailView.displayNameFor(viewerUserId: String): String {
    if (inventory.ownerUserId == viewerUserId || inventory.visibilityMode == VisibilityMode.PUBLIC) return product.name
    return when (inventory.visibilityMode) {
        VisibilityMode.CAMOUFLAGED -> inventory.apparentItemName ?: "Artículo de Hogar"
        else -> product.name
    }
}

fun InventoryDetailView.displayUnitPriceFor(viewerUserId: String): Int {
    if (inventory.ownerUserId == viewerUserId || inventory.visibilityMode == VisibilityMode.PUBLIC) return product.lastKnownPrice
    return when (inventory.visibilityMode) {
        VisibilityMode.CAMOUFLAGED -> inventory.apparentValueClp ?: product.lastKnownPrice
        else -> product.lastKnownPrice
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HogarSuperAppV2(
    dao: HogarDao,
    sessionPrefs: AppSessionPrefs,
    syncManager: FullBiDirectionalSyncManager,
    apkUpdater: SelfHostedApkUpdater
) {
    val initialSession = remember { sessionPrefs.load() }
    var selectedTab by remember { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val users by dao.observeUsers().collectAsState(initial = emptyList())
    var activeUserId by remember { mutableStateOf(initialSession.userId) }
    var activeUsername by remember { mutableStateOf(initialSession.username) }
    var activeDisplayName by remember { mutableStateOf(initialSession.displayName) }
    var activeHomeId by remember { mutableStateOf(initialSession.selectedHomeId) }
    var manualServerUrl by remember { mutableStateOf(initialSession.serverBaseUrl) }
    var activeApiToken by remember { mutableStateOf(initialSession.apiToken) }
    var showUserSwitcherDialog by remember { mutableStateOf(false) }

    val authClient = remember(dao) { ServerAuthClient(dao) }

    val allowedHomes by dao.observeHomesForUser(activeUserId).collectAsState(initial = emptyList())
    val pastReceipts by dao.observeReceiptsForHome(activeHomeId).collectAsState(initial = emptyList())
    val priceRecords by dao.observePriceRecordsForHome(activeHomeId).collectAsState(initial = emptyList())
    val sectorsWithLocations by dao.observeSectorsForHome(activeHomeId).collectAsState(initial = emptyList())
    val inventoryItems by dao.observeInventoryForHome(activeHomeId).collectAsState(initial = emptyList())
    val purchaseRequests by dao.observeRequestsForHome(activeHomeId).collectAsState(initial = emptyList())

    LaunchedEffect(Unit) {
        scope.launch(Dispatchers.IO) {
            dao.upsertUser(UserAccountEntity("user_admin", "Administrador del Hogar", "token-admin-local"))
            dao.upsertUser(UserAccountEntity("user_2", "Integrante Familiar", "token-user-2"))
            dao.upsertUser(UserAccountEntity(activeUserId, activeDisplayName, activeApiToken))
            dao.upsertHome(HomeEntity(homeId = activeHomeId, name = "Departamento Principal"))
            dao.upsertMembership(HomeMembershipEntity(userId = activeUserId, homeId = activeHomeId, role = "MEMBER"))
            authClient.refreshAllowedHomes(manualServerUrl, activeUserId, activeApiToken)
            syncManager.syncFullHome(manualServerUrl, activeHomeId, activeUserId, activeApiToken)
        }
    }

    if (showUserSwitcherDialog) {
        ServerUserSwitcherDialog(
            serverBaseUrl = manualServerUrl,
            authClient = authClient,
            onDismiss = { showUserSwitcherDialog = false },
            onAuthenticated = { uid, username, displayName, token ->
                activeUserId = uid
                activeUsername = username
                activeDisplayName = displayName
                activeApiToken = token
                sessionPrefs.saveAuthenticatedUser(uid, username, displayName, token)
                scope.launch(Dispatchers.IO) {
                    dao.upsertUser(UserAccountEntity(uid, displayName, token))
                    val homesResult = authClient.refreshAllowedHomes(manualServerUrl, uid, token)
                    val firstAllowed = homesResult.getOrNull()?.firstOrNull()?.homeId
                    if (firstAllowed != null && homesResult.getOrNull()?.none { it.homeId == activeHomeId } == true) {
                        sessionPrefs.saveSelectedHome(firstAllowed)
                        withContext(Dispatchers.Main) {
                            activeHomeId = firstAllowed
                        }
                    }
                    syncManager.syncFullHome(manualServerUrl, activeHomeId, uid, token)
                    withContext(Dispatchers.Main) {
                        snackbarHostState.showSnackbar("Sesión iniciada como $displayName (@$username)")
                    }
                }
            }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            when (selectedTab) {
                                0 -> "Gastos y Boletas"
                                1 -> "Escáner OCR y Precios"
                                2 -> "Hogar 3D y Stock"
                                3 -> "Solicitudes y Miembros"
                                else -> "Sincronización Cloud"
                            },
                            style = MaterialTheme.typography.titleMedium
                        )
                        val shownUser = users.find { it.userId == activeUserId }?.displayName ?: activeDisplayName
                        Text(
                            text = "Viendo como: $shownUser (@$activeUsername) · $activeHomeId",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                actions = {
                    AssistChip(
                        onClick = { showUserSwitcherDialog = true },
                        label = { Text("Cambiar Usuario") }
                    )
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.AccountBalanceWallet, contentDescription = null) },
                    label = { Text("Gastos") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.ReceiptLong, contentDescription = null) },
                    label = { Text("OCR/PDF") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.ViewInAr, contentDescription = null) },
                    label = { Text("Hogar 3D") }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Default.Group, contentDescription = null) },
                    label = { Text("Solicitudes") }
                )
                NavigationBarItem(
                    selected = selectedTab == 4,
                    onClick = { selectedTab = 4 },
                    icon = { Icon(Icons.Default.CloudSync, contentDescription = null) },
                    label = { Text("Servidor") }
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(12.dp)
        ) {
            when (selectedTab) {
                0 -> BudgetAndApparentPriceScreen(
                    activeUserId = activeUserId,
                    pastReceipts = pastReceipts
                )
                1 -> OcrPricesAndReceiptsScreen(
                    activeUserId = activeUserId,
                    activeHomeId = activeHomeId,
                    manualServerUrl = manualServerUrl,
                    activeApiToken = activeApiToken,
                    priceRecords = priceRecords,
                    dao = dao,
                    syncManager = syncManager,
                    onShowMessage = { msg ->
                        scope.launch { snackbarHostState.showSnackbar(msg) }
                    }
                )
                2 -> Apartment3DAndStockScreen(
                    activeUserId = activeUserId,
                    sectorsWithLocations = sectorsWithLocations,
                    inventoryItems = inventoryItems,
                    onSeed3DApartment = {
                        scope.launch(Dispatchers.IO) {
                            MiDepartamento3DSeeder.seedRealApartment3D(dao, activeHomeId)
                            val syncRes = syncManager.syncFullHome(manualServerUrl, activeHomeId, activeUserId, activeApiToken)
                            withContext(Dispatchers.Main) {
                                snackbarHostState.showSnackbar(
                                    syncRes.getOrElse { "Maqueta 3D cargada localmente." }
                                )
                            }
                        }
                    }
                )
                3 -> MultiUserPurchaseRequestsScreen(
                    activeUserId = activeUserId,
                    activeDisplayName = activeDisplayName,
                    activeHomeId = activeHomeId,
                    manualServerUrl = manualServerUrl,
                    activeApiToken = activeApiToken,
                    requests = purchaseRequests,
                    dao = dao,
                    syncManager = syncManager,
                    onShowMessage = { msg ->
                        scope.launch { snackbarHostState.showSnackbar(msg) }
                    }
                )
                4 -> ServerSyncAndPlaceholdersScreen(
                    manualServerUrl = manualServerUrl,
                    activeHomeId = activeHomeId,
                    activeUserId = activeUserId,
                    activeApiToken = activeApiToken,
                    allowedHomes = allowedHomes,
                    syncManager = syncManager,
                    apkUpdater = apkUpdater,
                    onServerUrlChange = { newUrl ->
                        manualServerUrl = newUrl
                        sessionPrefs.saveServerUrl(newUrl)
                    },
                    onSelectHome = { homeId ->
                        activeHomeId = homeId
                        sessionPrefs.saveSelectedHome(homeId)
                        scope.launch(Dispatchers.IO) {
                            syncManager.syncFullHome(manualServerUrl, homeId, activeUserId, activeApiToken)
                        }
                    },
                    onShowMessage = { msg ->
                        scope.launch { snackbarHostState.showSnackbar(msg) }
                    }
                )
            }
        }
    }
}

// =========================================================================
// 1. PANTALLA DE PRESUPUESTO Y PRECIO APARENTE
// =========================================================================

@Composable
fun BudgetAndApparentPriceScreen(
    activeUserId: String,
    pastReceipts: List<ReceiptWithItems>
) {
    val recentReceipts = remember(pastReceipts) {
        pastReceipts
            .filter { ReceiptDateUtils.isWithinPastFourWeeks(it.receipt.purchaseDateText) }
            .sortedWith(
                compareByDescending<ReceiptWithItems> {
                    ReceiptDateUtils.parseReceiptDate(it.receipt.purchaseDateText)?.toEpochDay() ?: Long.MIN_VALUE
                }.thenByDescending { it.receipt.updatedAtMillis }
            )
    }
    val excludedCount = (pastReceipts.size - recentReceipts.size).coerceAtLeast(0)
    val undatedCount = remember(pastReceipts) {
        pastReceipts.count { ReceiptDateUtils.parseReceiptDate(it.receipt.purchaseDateText) == null }
    }
    val visiblePastSpentTotal = recentReceipts.sumOf { it.apparentTotalFor(activeUserId) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "Resumen de Gastos (Últimas 4 Semanas)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Gasto Total (Últimas 4 Semanas): ${formatClp(visiblePastSpentTotal)}",
                    fontWeight = FontWeight.SemiBold
                )
                if (excludedCount > 0) {
                    Spacer(modifier = Modifier.height(4.dp))
                    val undatedNote = if (undatedCount > 0) {
                        " ($undatedCount sin fecha: agrégalas en /admin)"
                    } else ""
                    Text(
                        text = "Mostrando ${recentReceipts.size} de ${pastReceipts.size} boletas · $excludedCount anteriores o sin fecha ocultas$undatedNote.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        Text("Boletas de las Últimas 4 Semanas (${recentReceipts.size})", fontWeight = FontWeight.Bold)
        if (recentReceipts.isEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "No hay boletas registradas con fecha dentro de las últimas 4 semanas. Si tienes boletas sin fecha, edítalas en el Dashboard Admin (/admin).",
                    modifier = Modifier.padding(14.dp),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(recentReceipts, key = { it.receipt.receiptId }) { receiptWithItems ->
                    val r = receiptWithItems.receipt
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${r.storeName} (Folio #${r.folioOrNumber})",
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "Total: ${formatClp(receiptWithItems.apparentTotalFor(activeUserId))}",
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            val branchSuffix = r.branchName.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""
                            Text(
                                text = "Fecha: ${r.purchaseDateText}$branchSuffix",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            receiptWithItems.items.forEach { item ->
                                val visibleName = item.visibleNameFor(activeUserId)
                                if (visibleName != null) {
                                    val visibleSub = item.visibleSubtotalFor(activeUserId)
                                    val privacyTag = if (activeUserId == item.ownerUserId && item.visibilityMode != VisibilityMode.PUBLIC) {
                                        " [${item.visibilityMode}: otros ven '${item.apparentItemName ?: "Oculto"}' a ${formatClp(item.apparentUnitPriceClp ?: 0)}]"
                                    } else ""
                                    Text(
                                        text = "• ${item.quantity}x $visibleName: ${formatClp(visibleSub)}$privacyTag",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                            if (r.globalDiscountClp > 0) {
                                Text(
                                    text = "• Descuento global boleta: -${formatClp(r.globalDiscountClp)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// =========================================================================
// 2. PANTALLA DE FOTO A PRECIOS, CÁMARA OCR Y BOLETAS PDF / MANUALES
// =========================================================================

@Composable
fun OcrPricesAndReceiptsScreen(
    activeUserId: String,
    activeHomeId: String,
    manualServerUrl: String,
    activeApiToken: String,
    priceRecords: List<PriceRecordEntity>,
    dao: HogarDao,
    syncManager: FullBiDirectionalSyncManager,
    onShowMessage: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var mode by remember { mutableIntStateOf(0) } // 0 = Cámara OCR, 1 = Boleta PDF, 2 = Boleta Manual

    var scannedProductName by remember { mutableStateOf("") }
    var scannedStoreName by remember { mutableStateOf("Lider") }
    var scannedPriceClp by remember { mutableStateOf("") }
    var scannedNormalPriceClp by remember { mutableStateOf("") }
    var lastPhotoUriString by remember { mutableStateOf<String?>(null) }
    var showCameraView by remember { mutableStateOf(false) }

    var receiptStore by remember { mutableStateOf("Lider") }
    var receiptFolio by remember { mutableStateOf("984120") }
    var receiptDateText by remember { mutableStateOf(ReceiptDateUtils.todayDdMmYyyy()) }
    var itemRealName by remember { mutableStateOf("") }
    var itemRealPrice by remember { mutableStateOf("") }
    var itemVisibility by remember { mutableStateOf(VisibilityMode.PUBLIC) }
    var itemApparentName by remember { mutableStateOf("") }
    var itemApparentPrice by remember { mutableStateOf("") }
    val draftItems = remember { mutableStateListOf<ReceiptItemDraft>() }

    if (showCameraView) {
        Column(modifier = Modifier.fillMaxSize()) {
            Button(onClick = { showCameraView = false }, modifier = Modifier.padding(8.dp)) {
                Text("Volver")
            }
            FixedLiveCameraScanner(
                onScanResultText = { scanMode, rawText, uri ->
                    lastPhotoUriString = uri.toString()
                    showCameraView = false
                    if (scanMode == "PRECIO") {
                        val parsedTag = LiderShelfTagOcrParser.parse(rawText)
                        scannedProductName = parsedTag.productName
                        scannedPriceClp = parsedTag.currentPriceClp.toString()
                        parsedTag.normalPriceClp?.let { scannedNormalPriceClp = it.toString() }
                        onShowMessage("Precio escaneado: ${parsedTag.productName}")
                    } else {
                        val parsedReceipt = LiderReceiptOcrParser.parse(rawText)
                        receiptFolio = parsedReceipt.folioNumber.ifBlank { receiptFolio }
                        receiptDateText = parsedReceipt.dateText.ifBlank { receiptDateText }
                        draftItems.clear()
                        parsedReceipt.items.forEach { ri ->
                            draftItems.add(
                                ReceiptItemDraft(
                                    realItemName = ri.description,
                                    quantity = ri.quantity,
                                    realUnitPriceClp = ri.unitPriceClp,
                                    visibilityMode = VisibilityMode.PUBLIC
                                )
                            )
                        }
                        mode = 2
                        onShowMessage("Boleta escaneada: ${parsedReceipt.items.size} ítems detectados.")
                    }
                }
            )
        }
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = mode == 0,
                onClick = { mode = 0 },
                label = { Text("Cámara OCR") }
            )
            FilterChip(
                selected = mode == 1,
                onClick = { mode = 1 },
                label = { Text("Boleta PDF") }
            )
            FilterChip(
                selected = mode == 2,
                onClick = { mode = 2 },
                label = { Text("Boleta Manual") }
            )
        }

        when (mode) {
            0 -> {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Capturar Precios en Supermercado con ML Kit", fontWeight = FontWeight.Bold)
                        Button(
                            onClick = { showCameraView = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.CameraAlt, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Abrir Cámara en Vivo (Góndola / Boleta)")
                        }
                        OutlinedTextField(
                            value = scannedProductName,
                            onValueChange = { scannedProductName = it },
                            label = { Text("Producto Detectado") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = scannedPriceClp,
                                onValueChange = { scannedPriceClp = it.filter { c -> c.isDigit() } },
                                label = { Text("Precio Oferta/Foto ($)") },
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = scannedNormalPriceClp,
                                onValueChange = { scannedNormalPriceClp = it.filter { c -> c.isDigit() } },
                                label = { Text("Precio Normal ($)") },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Button(
                            onClick = {
                                val price = scannedPriceClp.toIntOrNull() ?: return@Button
                                val normal = scannedNormalPriceClp.toIntOrNull()
                                val prodName = scannedProductName.trim()
                                if (prodName.isNotBlank()) {
                                    scope.launch(Dispatchers.IO) {
                                        val prodId = dao.upsertProduct(ProductEntity(name = prodName, lastKnownPrice = price))
                                        dao.insertPriceRecord(
                                            PriceRecordEntity(
                                                homeId = activeHomeId,
                                                productId = prodId,
                                                storeName = scannedStoreName,
                                                capturedPriceClp = price,
                                                normalPriceClp = normal,
                                                photoUri = lastPhotoUriString,
                                                capturedByUserId = activeUserId
                                            )
                                        )
                                        syncManager.syncFullHome(manualServerUrl, activeHomeId, activeUserId, activeApiToken)
                                    }
                                    scannedProductName = ""
                                    scannedPriceClp = ""
                                    scannedNormalPriceClp = ""
                                    onShowMessage("Precio guardado en Room.")
                                }
                            }
                        ) {
                            Text("Guardar Precio")
                        }
                    }
                }

                Text("Precios Registrados (${priceRecords.size})", fontWeight = FontWeight.Bold)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(priceRecords, key = { it.recordId }) { rec ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Tienda: ${rec.storeName}")
                                Text(
                                    text = formatClp(rec.capturedPriceClp),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            1 -> {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        PdfReceiptImportAndReviewPanel(
                            onConfirmAndSaveReceipt = { store, branch, folio, dateText, globalDiscountClp, items ->
                                val total = (items.sumOf { (it.unitPriceClp * it.quantity) - it.discountClp } - globalDiscountClp).coerceAtLeast(0)
                                val now = System.currentTimeMillis()
                                val normalizedDate = ReceiptDateUtils.normalizeDateText(dateText)
                                val dateMillis = ReceiptDateUtils.toEpochMillis(normalizedDate, 0L)
                                scope.launch(Dispatchers.IO) {
                                    val receiptId = dao.insertReceipt(
                                        PastPurchaseReceiptEntity(
                                            receiptId = now,
                                            homeId = activeHomeId,
                                            storeName = store.ifBlank { "Lider" },
                                            branchName = branch,
                                            folioOrNumber = folio.ifBlank { now.toString() },
                                            purchaseDateText = normalizedDate,
                                            purchaseDateMillis = dateMillis,
                                            buyerUserId = activeUserId,
                                            realTotalClp = total,
                                            globalDiscountClp = globalDiscountClp,
                                            updatedAtMillis = now,
                                            syncStatus = SyncState.PENDING_UPLOAD
                                        )
                                    )
                                    items.forEachIndexed { idx, it ->
                                        dao.insertReceiptItem(
                                            ReceiptItemEntity(
                                                receiptItemId = now + idx + 1L,
                                                receiptId = receiptId,
                                                ownerUserId = activeUserId,
                                                barcodeEan = it.barcodeEan,
                                                realItemName = it.description,
                                                quantity = it.quantity,
                                                realUnitPriceClp = it.unitPriceClp,
                                                discountClp = it.discountClp,
                                                visibilityMode = it.visibilityMode,
                                                syncStatus = SyncState.PENDING_UPLOAD
                                            )
                                        )
                                    }
                                    val syncRes = syncManager.syncFullHome(manualServerUrl, activeHomeId, activeUserId, activeApiToken)
                                    onShowMessage(
                                        syncRes.getOrElse { "Boleta PDF guardada localmente (${items.size} ítems)." }
                                    )
                                }
                            }
                        )
                    }
                }
            }

            else -> {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Importar Boleta (con Privacidad y Precio Aparente)", fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = receiptStore,
                                onValueChange = { receiptStore = it },
                                label = { Text("Supermercado") },
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = receiptFolio,
                                onValueChange = { receiptFolio = it },
                                label = { Text("Folio Boleta") },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        OutlinedTextField(
                            value = receiptDateText,
                            onValueChange = { receiptDateText = it },
                            label = { Text("Fecha (DD/MM/AAAA)") },
                            placeholder = { Text("Ej: 19/11/2026") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = itemRealName,
                                onValueChange = { itemRealName = it },
                                label = { Text("Artículo") },
                                modifier = Modifier.weight(1.4f)
                            )
                            OutlinedTextField(
                                value = itemRealPrice,
                                onValueChange = { itemRealPrice = it.filter { c -> c.isDigit() } },
                                label = { Text("Precio ($)") },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = itemVisibility == VisibilityMode.PUBLIC,
                                onClick = { itemVisibility = VisibilityMode.PUBLIC },
                                label = { Text("Público") }
                            )
                            FilterChip(
                                selected = itemVisibility == VisibilityMode.HIDDEN,
                                onClick = { itemVisibility = VisibilityMode.HIDDEN },
                                label = { Text("Oculto ($0)") }
                            )
                            FilterChip(
                                selected = itemVisibility == VisibilityMode.CAMOUFLAGED,
                                onClick = { itemVisibility = VisibilityMode.CAMOUFLAGED },
                                label = { Text("Camuflado") }
                            )
                        }

                        if (itemVisibility == VisibilityMode.CAMOUFLAGED) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = itemApparentName,
                                    onValueChange = { itemApparentName = it },
                                    label = { Text("Nombre Falso") },
                                    modifier = Modifier.weight(1.4f)
                                )
                                OutlinedTextField(
                                    value = itemApparentPrice,
                                    onValueChange = { itemApparentPrice = it.filter { c -> c.isDigit() } },
                                    label = { Text("Precio Falso ($)") },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val p = itemRealPrice.toIntOrNull() ?: return@OutlinedButton
                                    if (itemRealName.isNotBlank()) {
                                        draftItems.add(
                                            ReceiptItemDraft(
                                                realItemName = itemRealName,
                                                quantity = 1,
                                                realUnitPriceClp = p,
                                                visibilityMode = itemVisibility,
                                                apparentItemName = itemApparentName.takeIf { it.isNotBlank() },
                                                apparentUnitPriceClp = itemApparentPrice.toIntOrNull()
                                            )
                                        )
                                        itemRealName = ""
                                        itemRealPrice = ""
                                        itemApparentName = ""
                                        itemApparentPrice = ""
                                    }
                                }
                            ) {
                                Text("+ Línea (${draftItems.size})")
                            }

                            Button(
                                onClick = {
                                    if (draftItems.isNotEmpty()) {
                                        val listCopy = draftItems.toList()
                                        val total = listCopy.sumOf { it.realUnitPriceClp * it.quantity }
                                        val now = System.currentTimeMillis()
                                        val normalizedDate = ReceiptDateUtils.normalizeDateText(receiptDateText)
                                        val dateMillis = ReceiptDateUtils.toEpochMillis(normalizedDate, 0L)
                                        scope.launch(Dispatchers.IO) {
                                            val receiptId = dao.insertReceipt(
                                                PastPurchaseReceiptEntity(
                                                    receiptId = now,
                                                    homeId = activeHomeId,
                                                    storeName = receiptStore,
                                                    folioOrNumber = receiptFolio,
                                                    purchaseDateText = normalizedDate,
                                                    purchaseDateMillis = dateMillis,
                                                    buyerUserId = activeUserId,
                                                    realTotalClp = total,
                                                    updatedAtMillis = now,
                                                    syncStatus = SyncState.PENDING_UPLOAD
                                                )
                                            )
                                            listCopy.forEachIndexed { idx, d ->
                                                dao.insertReceiptItem(
                                                    ReceiptItemEntity(
                                                        receiptItemId = now + idx + 1L,
                                                        receiptId = receiptId,
                                                        ownerUserId = activeUserId,
                                                        realItemName = d.realItemName,
                                                        quantity = d.quantity,
                                                        realUnitPriceClp = d.realUnitPriceClp,
                                                        visibilityMode = d.visibilityMode,
                                                        apparentItemName = d.apparentItemName,
                                                        apparentUnitPriceClp = d.apparentUnitPriceClp,
                                                        syncStatus = SyncState.PENDING_UPLOAD
                                                    )
                                                )
                                            }
                                            syncManager.syncFullHome(manualServerUrl, activeHomeId, activeUserId, activeApiToken)
                                        }
                                        draftItems.clear()
                                        onShowMessage("Boleta guardada con éxito.")
                                    }
                                }
                            ) {
                                Text("Guardar Boleta")
                            }
                        }
                    }
                }
            }
        }
    }
}

// =========================================================================
// 3. PANTALLA DE HOGAR 3D Y STOCK (CON VISOR SEGURO Y TOCAR CUADROS AMARILLOS)
// =========================================================================

@Composable
fun Apartment3DAndStockScreen(
    activeUserId: String,
    sectorsWithLocations: List<SectorWithLocations>,
    inventoryItems: List<InventoryDetailView>,
    onSeed3DApartment: () -> Unit
) {
    var zoomScale by remember { mutableFloatStateOf(38f) }
    var is3DMinimized by remember { mutableStateOf(false) }
    val visibleInventory = inventoryItems.filter { it.isVisibleTo(activeUserId) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "header_card") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = "Maqueta 3D del Departamento", fontWeight = FontWeight.Bold)
                            Text(
                                text = "${sectorsWithLocations.size} sectores · ${visibleInventory.size} objetos en stock",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        OutlinedButton(onClick = { is3DMinimized = !is3DMinimized }) {
                            Icon(
                                imageVector = if (is3DMinimized) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                                contentDescription = null
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (is3DMinimized) "Mostrar 3D" else "Minimizar 3D")
                        }
                    }

                    if (!is3DMinimized) {
                        Text(
                            text = "Toca cualquier cuadro amarillo para ver sus compartimentos y stock actual.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Button(onClick = onSeed3DApartment) {
                            Text("Cargar Base 3D (8 Sectores + 28 Muebles)")
                        }
                    }
                }
            }
        }

        if (!is3DMinimized) {
            item(key = "canvas_3d") {
                SafeClickableApartment3DCanvas(
                    sectorsWithLocations = sectorsWithLocations,
                    visibleInventory = visibleInventory,
                    viewerUserId = activeUserId,
                    scale = zoomScale,
                    canvasHeight = 235.dp
                )
            }

            item(key = "zoom_slider") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Zoom 3D:", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = zoomScale,
                        onValueChange = { zoomScale = it },
                        valueRange = 25f..70f,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item(key = "stock_title") {
            Text(
                text = "Stock Visible (${visibleInventory.size})",
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        if (visibleInventory.isEmpty()) {
            item(key = "stock_empty") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "No hay objetos visibles en stock para este usuario.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        } else {
            items(visibleInventory, key = { it.inventory.inventoryId }) { itemView ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(itemView.displayNameFor(activeUserId), fontWeight = FontWeight.SemiBold)
                            Text(
                                "Ubicación: ${itemView.location.name} · Cant: ${itemView.inventory.currentQuantity}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        val price = itemView.displayUnitPriceFor(activeUserId)
                        if (price > 0) {
                            Text(
                                text = formatClp(price),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

// =========================================================================
// 4. PANTALLA DE SOLICITUDES DE COMPRA MULTI-USUARIO
// =========================================================================

@Composable
fun MultiUserPurchaseRequestsScreen(
    activeUserId: String,
    activeDisplayName: String,
    activeHomeId: String,
    manualServerUrl: String,
    activeApiToken: String,
    requests: List<PurchaseRequestEntity>,
    dao: HogarDao,
    syncManager: FullBiDirectionalSyncManager,
    onShowMessage: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var reqItemName by remember { mutableStateOf("") }
    var reqPrice by remember { mutableStateOf("") }
    var reqVisibility by remember { mutableStateOf(VisibilityMode.PUBLIC) }
    var reqApparentName by remember { mutableStateOf("") }
    var reqApparentPrice by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Solicitar Compra como '$activeDisplayName'", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = reqItemName,
                        onValueChange = { reqItemName = it },
                        label = { Text("Producto") },
                        modifier = Modifier.weight(1.5f)
                    )
                    OutlinedTextField(
                        value = reqPrice,
                        onValueChange = { reqPrice = it.filter { c -> c.isDigit() } },
                        label = { Text("Precio ($)") },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = reqVisibility == VisibilityMode.PUBLIC,
                        onClick = { reqVisibility = VisibilityMode.PUBLIC },
                        label = { Text("Público") }
                    )
                    FilterChip(
                        selected = reqVisibility == VisibilityMode.CAMOUFLAGED,
                        onClick = { reqVisibility = VisibilityMode.CAMOUFLAGED },
                        label = { Text("Camuflado") }
                    )
                    FilterChip(
                        selected = reqVisibility == VisibilityMode.HIDDEN,
                        onClick = { reqVisibility = VisibilityMode.HIDDEN },
                        label = { Text("Privado") }
                    )
                }
                if (reqVisibility == VisibilityMode.CAMOUFLAGED) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = reqApparentName,
                            onValueChange = { reqApparentName = it },
                            label = { Text("Nombre Falso") },
                            modifier = Modifier.weight(1.4f)
                        )
                        OutlinedTextField(
                            value = reqApparentPrice,
                            onValueChange = { reqApparentPrice = it.filter { c -> c.isDigit() } },
                            label = { Text("Precio Falso ($)") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Button(
                    onClick = {
                        val itemTrimmed = reqItemName.trim()
                        if (itemTrimmed.isNotBlank()) {
                            val now = System.currentTimeMillis()
                            val estimated = reqPrice.toIntOrNull() ?: 0
                            val appName = reqApparentName.takeIf { it.isNotBlank() }
                            val appPrice = reqApparentPrice.toIntOrNull()
                            scope.launch(Dispatchers.IO) {
                                dao.insertPurchaseRequest(
                                    PurchaseRequestEntity(
                                        requestId = now,
                                        homeId = activeHomeId,
                                        requesterUserId = activeUserId,
                                        requesterName = activeDisplayName,
                                        requestedItemName = itemTrimmed,
                                        estimatedPriceClp = estimated,
                                        visibilityMode = reqVisibility,
                                        apparentItemName = appName,
                                        apparentPriceClp = appPrice,
                                        updatedAtMillis = now,
                                        syncStatus = SyncState.PENDING_UPLOAD
                                    )
                                )
                                val syncRes = syncManager.syncFullHome(manualServerUrl, activeHomeId, activeUserId, activeApiToken)
                                onShowMessage(
                                    syncRes.getOrElse { "Solicitud guardada localmente (se subirá al sincronizar)." }
                                )
                            }
                            reqItemName = ""
                            reqPrice = ""
                            reqApparentName = ""
                            reqApparentPrice = ""
                        }
                    }
                ) {
                    Text("Enviar Solicitud")
                }
            }
        }

        Text("Solicitudes Activas", fontWeight = FontWeight.Bold)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val visibleRequests = requests.filter {
                it.requesterUserId == activeUserId || it.visibilityMode != VisibilityMode.HIDDEN
            }
            items(visibleRequests, key = { it.requestId }) { req ->
                val isOwner = req.requesterUserId == activeUserId
                val shownName = if (isOwner || req.visibilityMode == VisibilityMode.PUBLIC) {
                    req.requestedItemName
                } else {
                    req.apparentItemName ?: "Encargo"
                }
                val shownPrice = if (isOwner || req.visibilityMode == VisibilityMode.PUBLIC) {
                    req.estimatedPriceClp
                } else {
                    req.apparentPriceClp ?: req.estimatedPriceClp
                }

                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(shownName, fontWeight = FontWeight.Bold)
                            Text(
                                "Por: ${req.requesterName} | Precio: ${formatClp(shownPrice)} | Estado: ${req.status}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (req.status == "PENDIENTE") {
                            Button(
                                onClick = {
                                    scope.launch(Dispatchers.IO) {
                                        dao.updatePurchaseRequest(
                                            req.copy(
                                                status = "APROBADA",
                                                updatedAtMillis = System.currentTimeMillis(),
                                                syncStatus = SyncState.PENDING_UPLOAD
                                            )
                                        )
                                        syncManager.syncFullHome(manualServerUrl, activeHomeId, activeUserId, activeApiToken)
                                    }
                                }
                            ) {
                                Text("Aprobar")
                            }
                        }
                    }
                }
            }
        }
    }
}

// =========================================================================
// 5. PANTALLA DE SERVIDOR, SINCRONIZACIÓN COMPLETA Y AUTO-ACTUALIZACIÓN OTA
// =========================================================================

@Composable
fun ServerSyncAndPlaceholdersScreen(
    manualServerUrl: String,
    activeHomeId: String,
    activeUserId: String,
    activeApiToken: String,
    allowedHomes: List<HomeEntity>,
    syncManager: FullBiDirectionalSyncManager,
    apkUpdater: SelfHostedApkUpdater,
    onServerUrlChange: (String) -> Unit,
    onSelectHome: (String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    fun readInstalledVersion(): Pair<Int, String> {
        val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        return PackageInfoCompat.getLongVersionCode(pInfo).toInt() to (pInfo.versionName ?: "1.0")
    }

    var currentVersionCode by remember { mutableIntStateOf(readInstalledVersion().first) }
    var currentVersionName by remember { mutableStateOf(readInstalledVersion().second) }
    var availableUpdate by remember { mutableStateOf<AppVersionInfo?>(null) }
    var otaStatusText by remember { mutableStateOf("Versión instalada: v$currentVersionName (código $currentVersionCode)") }
    var isOtaBusy by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val (code, name) = readInstalledVersion()
                currentVersionCode = code
                currentVersionName = name
                if (!isOtaBusy && availableUpdate == null) {
                    otaStatusText = "Versión instalada: v$name (código $code)"
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Sincronización Offline-First con Servidor Cloud", fontWeight = FontWeight.Bold)
                Text(
                    "Los ajustes (URL, usuario y hogar) se guardan automáticamente aunque cierres la app.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = manualServerUrl,
                    onValueChange = onServerUrlChange,
                    label = { Text("URL del Servidor (IP:Puerto)") },
                    modifier = Modifier.fillMaxWidth()
                )
                if (allowedHomes.isNotEmpty()) {
                    Text("Hogar Activo:", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        allowedHomes.forEach { home ->
                            FilterChip(
                                selected = home.homeId == activeHomeId,
                                onClick = { onSelectHome(home.homeId) },
                                label = { Text(home.name) }
                            )
                        }
                    }
                }
                Button(
                    onClick = {
                        scope.launch {
                            val res = syncManager.syncFullHome(manualServerUrl, activeHomeId, activeUserId, activeApiToken)
                            onShowMessage(res.getOrElse { it.message ?: "Error de sincronización" })
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.CloudSync, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Sincronizar Hogar Completo (3D, Stock y Solicitudes)")
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Actualización OTA desde HogarCoreServer", fontWeight = FontWeight.Bold)

                OutlinedButton(
                    enabled = !isOtaBusy,
                    onClick = {
                        isOtaBusy = true
                        otaStatusText = "Buscando nueva versión en $manualServerUrl..."
                        scope.launch {
                            val res = apkUpdater.checkForUpdate(manualServerUrl, currentVersionCode)
                            isOtaBusy = false
                            res.onSuccess { info ->
                                availableUpdate = info
                                otaStatusText = if (info != null) {
                                    "Nueva versión disponible: v${info.versionName} (código ${info.versionCode}) — ${info.changelog}"
                                } else {
                                    "Tienes la última versión instalada (v$currentVersionName)."
                                }
                            }.onFailure { err ->
                                otaStatusText = "No se pudo consultar actualizaciones: ${err.localizedMessage}"
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.SystemUpdate, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Buscar Actualización en Servidor")
                }

                availableUpdate?.let { info ->
                    Button(
                        enabled = !isOtaBusy,
                        onClick = {
                            isOtaBusy = true
                            otaStatusText = "Descargando APK v${info.versionName}..."
                            scope.launch {
                                val res = apkUpdater.downloadAndInstallApk(manualServerUrl, info.apkPath, info.versionCode)
                                isOtaBusy = false
                                res.onSuccess { msg ->
                                    otaStatusText = msg
                                }.onFailure { err ->
                                    val msg = err.message ?: "Error instalando APK."
                                    otaStatusText = msg
                                    onShowMessage(msg)
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Descargar e Instalar v${info.versionName}")
                    }
                }

                Text(otaStatusText, style = MaterialTheme.typography.bodySmall)
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}

private fun formatClp(amount: Int): String {
    val format = NumberFormat.getCurrencyInstance(Locale("es", "CL"))
    format.maximumFractionDigits = 0
    return format.format(amount)
}
