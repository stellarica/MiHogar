package cl.hogar.superapp

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import cl.hogar.superapp.data.local.AppDatabase
import cl.hogar.superapp.data.local.HogarDao
import cl.hogar.superapp.data.local.HomeEntity
import cl.hogar.superapp.data.local.HomeMembershipEntity
import cl.hogar.superapp.data.local.InventoryDetailView
import cl.hogar.superapp.data.local.InventoryItemEntity
import cl.hogar.superapp.data.local.MiDepartamento3DSeeder
import cl.hogar.superapp.data.local.PastPurchaseReceiptEntity
import cl.hogar.superapp.data.local.PriceRecordEntity
import cl.hogar.superapp.data.local.PriceRecordWithProduct
import cl.hogar.superapp.data.local.ProductEntity
import cl.hogar.superapp.data.local.PurchaseRequestEntity
import cl.hogar.superapp.data.local.ReceiptItemEntity
import cl.hogar.superapp.data.local.ReceiptWithItems
import cl.hogar.superapp.data.local.RequestItemsCodec
import cl.hogar.superapp.data.local.RequestScope
import cl.hogar.superapp.data.local.RequestStatus
import cl.hogar.superapp.data.local.RequestedShoppingItem
import cl.hogar.superapp.data.local.SectorEntity
import cl.hogar.superapp.data.local.SectorWithLocations
import cl.hogar.superapp.data.local.ShoppingCartItemEntity
import cl.hogar.superapp.data.local.StorageLocationEntity
import cl.hogar.superapp.data.local.SyncState
import cl.hogar.superapp.data.local.UserAccountEntity
import cl.hogar.superapp.data.local.VisibilityMode
import cl.hogar.superapp.data.local.formatStockQuantity
import cl.hogar.superapp.data.ocr_and_sync.AppSessionPrefs
import cl.hogar.superapp.data.ocr_and_sync.AppVersionInfo
import cl.hogar.superapp.data.ocr_and_sync.AuthRequiredException
import cl.hogar.superapp.data.ocr_and_sync.FullBiDirectionalSyncManager
import cl.hogar.superapp.data.ocr_and_sync.HogarNotificationHelper
import cl.hogar.superapp.data.ocr_and_sync.HourlyUpdateAndSyncJobService
import cl.hogar.superapp.data.ocr_and_sync.LiderReceiptOcrParser
import cl.hogar.superapp.data.ocr_and_sync.LiderShelfTagOcrParser
import cl.hogar.superapp.data.ocr_and_sync.PriceCalculationUtils
import cl.hogar.superapp.data.ocr_and_sync.ReceiptDateUtils
import cl.hogar.superapp.data.ocr_and_sync.SelfHostedApkUpdater
import cl.hogar.superapp.data.ocr_and_sync.ServerAuthClient
import cl.hogar.superapp.ui.auth.ServerUserSwitcherDialog
import cl.hogar.superapp.ui.calendar.CalendarAndChoresScreen
import cl.hogar.superapp.ui.components.FixedLiveCameraScanner
import cl.hogar.superapp.ui.components.PdfReceiptImportAndReviewPanel
import cl.hogar.superapp.ui.components.SafeClickableApartment3DCanvas
import cl.hogar.superapp.widget.TodayCalendarWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {
    private var requestedTabFromIntent by mutableIntStateOf(-1)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedTabFromIntent = intent?.getIntExtra("open_tab", -1) ?: -1

        val database = AppDatabase.getInstance(applicationContext)
        val dao = database.hogarDao()
        val sessionPrefs = AppSessionPrefs(applicationContext)
        val syncManager = FullBiDirectionalSyncManager(dao, applicationContext)
        val apkUpdater = SelfHostedApkUpdater(applicationContext)

        HogarNotificationHelper.ensureChannels(applicationContext)
        HourlyUpdateAndSyncJobService.scheduleHourly(applicationContext)

        setContent {
            MaterialTheme {
                HogarSuperAppV2(
                    dao = dao,
                    sessionPrefs = sessionPrefs,
                    syncManager = syncManager,
                    apkUpdater = apkUpdater,
                    requestedTabFromNotification = requestedTabFromIntent
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val tab = intent.getIntExtra("open_tab", -1)
        if (tab in 0..5) {
            requestedTabFromIntent = tab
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

@Composable
fun MinimizableSectionCard(
    title: String,
    subtitle: String? = null,
    minimized: Boolean,
    onToggleMinimized: () -> Unit,
    containerColor: Color? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val cardColors = if (containerColor != null) {
        CardDefaults.cardColors(containerColor = containerColor)
    } else {
        CardDefaults.cardColors()
    }
    Card(modifier = Modifier.fillMaxWidth(), colors = cardColors) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = title, fontWeight = FontWeight.Bold)
                    if (!subtitle.isNullOrBlank()) {
                        Text(text = subtitle, style = MaterialTheme.typography.bodySmall)
                    }
                }
                TextButton(onClick = onToggleMinimized) {
                    Icon(
                        imageVector = if (minimized) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (minimized) "Mostrar" else "Minimizar")
                }
            }
            if (!minimized) {
                content()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HogarSuperAppV2(
    dao: HogarDao,
    sessionPrefs: AppSessionPrefs,
    syncManager: FullBiDirectionalSyncManager,
    apkUpdater: SelfHostedApkUpdater,
    requestedTabFromNotification: Int = -1
) {
    val context = LocalContext.current
    val initialSession = remember { sessionPrefs.load() }
    var selectedTab by remember {
        mutableIntStateOf(if (requestedTabFromNotification in 0..5) requestedTabFromNotification else 0)
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(requestedTabFromNotification) {
        if (requestedTabFromNotification in 0..5) {
            selectedTab = requestedTabFromNotification
        }
    }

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
    val priceRecordsWithProduct by dao.observePriceRecordsWithProductForHome(activeHomeId).collectAsState(initial = emptyList())
    val cartItems by dao.observeCartForHome(activeHomeId).collectAsState(initial = emptyList())
    val sectorsWithLocations by dao.observeSectorsForHome(activeHomeId).collectAsState(initial = emptyList())
    val inventoryItems by dao.observeInventoryForHome(activeHomeId).collectAsState(initial = emptyList())
    val purchaseRequests by dao.observeRequestsForHome(activeHomeId).collectAsState(initial = emptyList())
    val calendarActivities by dao.observeCalendarActivitiesForHome(activeHomeId).collectAsState(initial = emptyList())
    val calendarDaysOff by dao.observeCalendarDaysOffForHome(activeHomeId).collectAsState(initial = emptyList())
    val calendarTasks by dao.observeCalendarTasksForHome(activeHomeId).collectAsState(initial = emptyList())
    val householdChores by dao.observeHouseholdChoresForHome(activeHomeId).collectAsState(initial = emptyList())

    fun triggerReauth(msg: String? = null) {
        activeApiToken = ""
        sessionPrefs.clearApiToken()
        showUserSwitcherDialog = true
        if (!msg.isNullOrBlank()) {
            scope.launch { snackbarHostState.showSnackbar(msg) }
        }
    }

    LaunchedEffect(Unit) {
        scope.launch(Dispatchers.IO) {
            dao.upsertUser(UserAccountEntity("user_admin", "Administrador del Hogar", ""))
            dao.upsertUser(UserAccountEntity("user_2", "Integrante Familiar", ""))
            dao.upsertUser(UserAccountEntity(activeUserId, activeDisplayName, activeApiToken))
            dao.upsertHome(HomeEntity(homeId = activeHomeId, name = "Departamento Principal"))
            dao.upsertMembership(HomeMembershipEntity(userId = activeUserId, homeId = activeHomeId, role = "MEMBER"))
            if (activeApiToken.isBlank()) {
                withContext(Dispatchers.Main) {
                    showUserSwitcherDialog = true
                }
            } else {
                authClient.refreshAllowedHomes(manualServerUrl, activeUserId, activeApiToken)
                val syncRes = syncManager.syncFullHome(manualServerUrl, activeHomeId, activeUserId, activeApiToken)
                if (syncRes.exceptionOrNull() is AuthRequiredException) {
                    withContext(Dispatchers.Main) {
                        triggerReauth(syncRes.exceptionOrNull()?.message)
                    }
                }
            }
            val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            val currentCode = PackageInfoCompat.getLongVersionCode(pInfo).toInt()
            apkUpdater.checkForUpdate(manualServerUrl, currentCode, activeApiToken).onSuccess { info ->
                if (info != null) HogarNotificationHelper.notifyUpdateAvailable(context, info)
            }
        }
    }

    // Sincronización periódica cada 30s (para avisos rápidos de nuevas solicitudes) y chequeo OTA cada 1h en primer plano
    LaunchedEffect(manualServerUrl, activeHomeId, activeUserId, activeApiToken) {
        while (true) {
            delay(30_000L)
            withContext(Dispatchers.IO) {
                runCatching {
                    val now = System.currentTimeMillis()
                    if (now - sessionPrefs.getLastOtaCheckMillis() >= TimeUnit.HOURS.toMillis(1)) {
                        val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
                        val currentCode = PackageInfoCompat.getLongVersionCode(pInfo).toInt()
                        apkUpdater.checkForUpdate(manualServerUrl, currentCode, activeApiToken).onSuccess { info ->
                            sessionPrefs.setLastOtaCheckMillis(now)
                            if (info != null) HogarNotificationHelper.notifyUpdateAvailable(context, info)
                        }
                    }
                    if (activeApiToken.isNotBlank()) {
                        val syncRes = syncManager.syncFullHome(manualServerUrl, activeHomeId, activeUserId, activeApiToken)
                        if (syncRes.exceptionOrNull() is AuthRequiredException) {
                            withContext(Dispatchers.Main) {
                                triggerReauth(syncRes.exceptionOrNull()?.message)
                            }
                        }
                    }
                }
            }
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
                                1 -> "Lista, Precios y OCR"
                                2 -> "Hogar 3D y Stock"
                                3 -> "Solicitudes y Miembros"
                                4 -> "Sincronización Cloud"
                                else -> "Calendario y Quehaceres"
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
                        label = { Text(if (activeApiToken.isBlank()) "🔒 Iniciar Sesión" else "Cambiar Usuario") }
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
                    label = { Text("Pedidos") }
                )
                NavigationBarItem(
                    selected = selectedTab == 4,
                    onClick = { selectedTab = 4 },
                    icon = { Icon(Icons.Default.CloudSync, contentDescription = null) },
                    label = { Text("Servidor") }
                )
                NavigationBarItem(
                    selected = selectedTab == 5,
                    onClick = { selectedTab = 5 },
                    icon = { Icon(Icons.Default.CalendarMonth, contentDescription = null) },
                    label = { Text("Agenda") }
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
                    pastReceipts = pastReceipts,
                    cartItems = cartItems,
                    onOpenShoppingList = { selectedTab = 1 }
                )
                1 -> OcrPricesAndReceiptsScreen(
                    activeUserId = activeUserId,
                    activeHomeId = activeHomeId,
                    manualServerUrl = manualServerUrl,
                    activeApiToken = activeApiToken,
                    priceRecordsWithProduct = priceRecordsWithProduct,
                    cartItems = cartItems,
                    dao = dao,
                    syncManager = syncManager,
                    onAuthRequired = { triggerReauth() },
                    onShowMessage = { msg ->
                        scope.launch { snackbarHostState.showSnackbar(msg) }
                    }
                )
                2 -> Apartment3DAndStockScreen(
                    activeUserId = activeUserId,
                    activeHomeId = activeHomeId,
                    manualServerUrl = manualServerUrl,
                    activeApiToken = activeApiToken,
                    sectorsWithLocations = sectorsWithLocations,
                    inventoryItems = inventoryItems,
                    dao = dao,
                    syncManager = syncManager,
                    onAuthRequired = { triggerReauth() },
                    onShowMessage = { msg ->
                        scope.launch { snackbarHostState.showSnackbar(msg) }
                    },
                    onSeed3DApartment = {
                        scope.launch(Dispatchers.IO) {
                            MiDepartamento3DSeeder.seedRealApartment3D(dao, activeHomeId)
                            val syncRes = syncManager.syncFullHome(manualServerUrl, activeHomeId, activeUserId, activeApiToken)
                            withContext(Dispatchers.Main) {
                                if (syncRes.exceptionOrNull() is AuthRequiredException) {
                                    triggerReauth(syncRes.exceptionOrNull()?.message)
                                } else {
                                    snackbarHostState.showSnackbar(
                                        syncRes.getOrElse { "Maqueta 3D cargada localmente." }
                                    )
                                }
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
                    onAuthRequired = { triggerReauth() },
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
                        TodayCalendarWidgetProvider.refreshAllWidgets(context)
                        scope.launch(Dispatchers.IO) {
                            val syncRes = syncManager.syncFullHome(manualServerUrl, homeId, activeUserId, activeApiToken)
                            if (syncRes.exceptionOrNull() is AuthRequiredException) {
                                withContext(Dispatchers.Main) {
                                    triggerReauth(syncRes.exceptionOrNull()?.message)
                                }
                            }
                        }
                    },
                    onAuthRequired = { triggerReauth() },
                    onShowMessage = { msg ->
                        scope.launch { snackbarHostState.showSnackbar(msg) }
                    }
                )
                5 -> CalendarAndChoresScreen(
                    activeUserId = activeUserId,
                    activeDisplayName = activeDisplayName,
                    activeHomeId = activeHomeId,
                    manualServerUrl = manualServerUrl,
                    activeApiToken = activeApiToken,
                    users = users,
                    activities = calendarActivities,
                    daysOff = calendarDaysOff,
                    tasks = calendarTasks,
                    chores = householdChores,
                    dao = dao,
                    syncManager = syncManager,
                    sessionPrefs = sessionPrefs,
                    onAuthRequired = { triggerReauth() },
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
    pastReceipts: List<ReceiptWithItems>,
    cartItems: List<ShoppingCartItemEntity>,
    onOpenShoppingList: () -> Unit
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
    val cartTotal = remember(cartItems) {
        cartItems.sumOf {
            PriceCalculationUtils.calculateLineTotalClp(it.quantity, it.unitPriceClp, it.promoMinQty, it.promoBundlePriceClp)
        }
    }
    var isSummaryMinimized by remember { mutableStateOf(false) }
    val collapsedReceiptIds = remember { mutableStateMapOf<Long, Boolean>() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "gastos_summary") {
            MinimizableSectionCard(
                title = "Resumen de Gastos (Últimas 4 Semanas)",
                subtitle = "Total: ${formatClp(visiblePastSpentTotal)} · Lista actual: ${formatClp(cartTotal)}",
                minimized = isSummaryMinimized,
                onToggleMinimized = { isSummaryMinimized = !isSummaryMinimized },
                containerColor = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = "Gasto Total (Últimas 4 Semanas): ${formatClp(visiblePastSpentTotal)}",
                    fontWeight = FontWeight.SemiBold
                )
                if (excludedCount > 0) {
                    val undatedNote = if (undatedCount > 0) {
                        " ($undatedCount sin fecha: agrégalas en /admin)"
                    } else ""
                    Text(
                        text = "Mostrando ${recentReceipts.size} de ${pastReceipts.size} boletas · $excludedCount anteriores o sin fecha ocultas$undatedNote.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                OutlinedButton(
                    onClick = onOpenShoppingList,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.ShoppingCart, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Abrir Lista / Calculadora (${cartItems.sumOf { it.quantity }} un. · ${formatClp(cartTotal)})")
                }
            }
        }

        item(key = "gastos_title") {
            Text("Boletas de las Últimas 4 Semanas (${recentReceipts.size})", fontWeight = FontWeight.Bold)
        }

        if (recentReceipts.isEmpty()) {
            item(key = "gastos_empty") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "No hay boletas registradas con fecha dentro de las últimas 4 semanas. Si tienes boletas sin fecha, edítalas en el Dashboard Admin (/admin).",
                        modifier = Modifier.padding(14.dp),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        } else {
            items(recentReceipts, key = { it.receipt.receiptId }) { receiptWithItems ->
                val r = receiptWithItems.receipt
                val isCollapsed = collapsedReceiptIds[r.receiptId] == true
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${r.storeName} (Folio #${r.folioOrNumber})",
                                    fontWeight = FontWeight.Bold
                                )
                                val branchSuffix = r.branchName.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""
                                Text(
                                    text = "Fecha: ${r.purchaseDateText}$branchSuffix",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = formatClp(receiptWithItems.apparentTotalFor(activeUserId)),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                TextButton(onClick = { collapsedReceiptIds[r.receiptId] = !isCollapsed }) {
                                    Text(if (isCollapsed) "Ver ítems (${receiptWithItems.items.size})" else "Minimizar")
                                }
                            }
                        }
                        if (!isCollapsed) {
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
        item(key = "gastos_spacer") { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

// =========================================================================
// 2. PANTALLA DE LISTA DE COMPRAS, HISTORIAL DE PRECIOS Y BOLETAS OCR / PDF
// =========================================================================

@Composable
fun OcrPricesAndReceiptsScreen(
    activeUserId: String,
    activeHomeId: String,
    manualServerUrl: String,
    activeApiToken: String,
    priceRecordsWithProduct: List<PriceRecordWithProduct>,
    cartItems: List<ShoppingCartItemEntity>,
    dao: HogarDao,
    syncManager: FullBiDirectionalSyncManager,
    onAuthRequired: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var mode by remember { mutableIntStateOf(0) } // 0 = Lista/Calc, 1 = Precios/Historial, 2 = Boleta PDF, 3 = Manual
    var cameraTargetMode by remember { mutableIntStateOf(0) }
    var showCameraView by remember { mutableStateOf(false) }

    // Estado compartido de captura / escaneo de precio (Soporta ofertas X por $Y, si no $Z unitario)
    var scannedProductName by remember { mutableStateOf("") }
    var scannedStoreName by remember { mutableStateOf("Lider") }
    var scannedPriceClp by remember { mutableStateOf("") }
    var scannedNormalPriceClp by remember { mutableStateOf("") }
    var hasConditionalPromo by remember { mutableStateOf(false) }
    var promoMinQtyText by remember { mutableStateOf("") }
    var promoBundlePriceText by remember { mutableStateOf("") }
    var scannedBarcodeEan by remember { mutableStateOf<String?>(null) }
    var scannedUnitMeasureText by remember { mutableStateOf<String?>(null) }
    var scannedOfferValidityText by remember { mutableStateOf<String?>(null) }
    var draftCartQty by remember { mutableIntStateOf(1) }
    var lastPhotoUriString by remember { mutableStateOf<String?>(null) }

    // Minimización de formularios y búsqueda de historial
    var isCartCalcMinimized by remember { mutableStateOf(false) }
    var isCartAddMinimized by remember { mutableStateOf(false) }
    var isPriceCaptureMinimized by remember { mutableStateOf(false) }
    var isManualMetaMinimized by remember { mutableStateOf(false) }
    var isManualItemFormMinimized by remember { mutableStateOf(false) }
    var priceSearchQuery by remember { mutableStateOf("") }
    val expandedHistoryGroups = remember { mutableStateMapOf<String, Boolean>() }

    // Estado Boleta Manual
    var receiptStore by remember { mutableStateOf("Lider") }
    var receiptFolio by remember { mutableStateOf("984120") }
    var receiptDateText by remember { mutableStateOf(ReceiptDateUtils.todayDdMmYyyy()) }
    var itemRealName by remember { mutableStateOf("") }
    var itemRealPrice by remember { mutableStateOf("") }
    var itemVisibility by remember { mutableStateOf(VisibilityMode.PUBLIC) }
    var itemApparentName by remember { mutableStateOf("") }
    var itemApparentPrice by remember { mutableStateOf("") }
    val draftItems = remember { mutableStateListOf<ReceiptItemDraft>() }

    suspend fun persistPriceHistoryRecord(
        prodName: String,
        storeName: String,
        unitPrice: Int,
        normalPrice: Int?,
        promoQty: Int?,
        promoBundle: Int?,
        barcodeEan: String?,
        unitMeasureText: String?,
        offerValidityText: String?,
        photoUri: String?
    ) {
        val now = System.currentTimeMillis()
        val isOffer = (promoQty != null && promoBundle != null) || (normalPrice != null && normalPrice > unitPrice)
        val savings = when {
            promoQty != null && promoBundle != null -> (unitPrice * promoQty - promoBundle).coerceAtLeast(0)
            normalPrice != null && normalPrice > unitPrice -> normalPrice - unitPrice
            else -> 0
        }
        val prodId = dao.upsertProduct(
            ProductEntity(
                name = prodName,
                barcodeEan = barcodeEan,
                lastKnownPrice = unitPrice,
                regularPrice = normalPrice ?: unitPrice,
                unitMeasurePriceText = unitMeasureText,
                isOnOffer = isOffer,
                offerValidityText = offerValidityText
            )
        )
        dao.insertPriceRecord(
            PriceRecordEntity(
                recordId = now,
                homeId = activeHomeId,
                productId = prodId,
                productName = prodName,
                barcodeEan = barcodeEan,
                storeName = storeName.ifBlank { "Lider" },
                capturedPriceClp = unitPrice,
                normalPriceClp = normalPrice,
                promoMinQty = promoQty,
                promoBundlePriceClp = promoBundle,
                savingsClp = savings,
                unitMeasurePriceText = unitMeasureText,
                isOffer = isOffer,
                offerValidityText = offerValidityText,
                photoUri = photoUri,
                capturedByUserId = activeUserId,
                recordedDateText = ReceiptDateUtils.todayDdMmYyyy(),
                recordedAtMillis = now,
                syncStatus = SyncState.PENDING_UPLOAD
            )
        )
        val syncRes = syncManager.syncFullHome(manualServerUrl, activeHomeId, activeUserId, activeApiToken)
        if (syncRes.exceptionOrNull() is AuthRequiredException) {
            withContext(Dispatchers.Main) {
                onAuthRequired()
                onShowMessage(syncRes.exceptionOrNull()?.message ?: "Inicia sesión con tu PIN.")
            }
        }
    }

    fun clearPriceCaptureInputs() {
        scannedProductName = ""
        scannedPriceClp = ""
        scannedNormalPriceClp = ""
        hasConditionalPromo = false
        promoMinQtyText = ""
        promoBundlePriceText = ""
        scannedBarcodeEan = null
        scannedUnitMeasureText = null
        scannedOfferValidityText = null
        draftCartQty = 1
        lastPhotoUriString = null
    }

    if (showCameraView) {
        Column(modifier = Modifier.fillMaxSize()) {
            Button(onClick = { showCameraView = false }, modifier = Modifier.padding(8.dp)) {
                Text("Volver")
            }
            FixedLiveCameraScanner(
                initialScanMode = if (cameraTargetMode == 3) "BOLETA" else "PRECIO",
                onScanResultText = { scanMode, rawText, uri ->
                    lastPhotoUriString = uri.toString()
                    showCameraView = false
                    if (scanMode == "PRECIO") {
                        val parsedTag = LiderShelfTagOcrParser.parse(rawText)
                        scannedProductName = parsedTag.productName
                        scannedPriceClp = if (parsedTag.currentPriceClp > 0) parsedTag.currentPriceClp.toString() else ""
                        scannedNormalPriceClp = parsedTag.normalPriceClp?.toString().orEmpty()
                        scannedBarcodeEan = parsedTag.barcodeOrSku
                        scannedUnitMeasureText = parsedTag.unitMeasurePriceText
                        scannedOfferValidityText = parsedTag.offerValidityText
                        if (parsedTag.promoMinQty != null && parsedTag.promoBundlePriceClp != null) {
                            hasConditionalPromo = true
                            promoMinQtyText = parsedTag.promoMinQty.toString()
                            promoBundlePriceText = parsedTag.promoBundlePriceClp.toString()
                            draftCartQty = parsedTag.promoMinQty
                            onShowMessage(
                                "Promo detectada: ${parsedTag.productName} (${parsedTag.promoMinQty}x${formatClp(parsedTag.promoBundlePriceClp)}, suelto ${formatClp(parsedTag.currentPriceClp)})"
                            )
                        } else {
                            hasConditionalPromo = false
                            promoMinQtyText = ""
                            promoBundlePriceText = ""
                            draftCartQty = 1
                            onShowMessage("Precio escaneado: ${parsedTag.productName} (${formatClp(parsedTag.currentPriceClp)})")
                        }
                        if (cameraTargetMode == 0) isCartAddMinimized = false else isPriceCaptureMinimized = false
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
                        mode = 3
                        onShowMessage("Boleta escaneada: ${parsedReceipt.items.size} ítems detectados.")
                    }
                }
            )
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = mode == 0,
                onClick = { mode = 0 },
                label = { Text("🛒 Lista (${cartItems.sumOf { it.quantity }})") }
            )
            FilterChip(
                selected = mode == 1,
                onClick = { mode = 1 },
                label = { Text("🏷️ Precios (${priceRecordsWithProduct.size})") }
            )
            FilterChip(
                selected = mode == 2,
                onClick = { mode = 2 },
                label = { Text("📄 Boleta PDF") }
            )
            FilterChip(
                selected = mode == 3,
                onClick = { mode = 3 },
                label = { Text("✍️ Manual") }
            )
        }

        when (mode) {
            // MODO 0: LISTA DE COMPRAS EN VIVO + CALCULADORA + AUTO-REGISTRO DE PRECIOS
            0 -> {
                val cartTotalClp = remember(cartItems) {
                    cartItems.sumOf {
                        PriceCalculationUtils.calculateLineTotalClp(it.quantity, it.unitPriceClp, it.promoMinQty, it.promoBundlePriceClp)
                    }
                }
                val cartSavingsClp = remember(cartItems) {
                    cartItems.sumOf {
                        PriceCalculationUtils.calculateLineSavingsClp(
                            it.quantity,
                            it.unitPriceClp,
                            it.normalUnitPriceClp,
                            it.promoMinQty,
                            it.promoBundlePriceClp
                        )
                    }
                }
                val cartTotalUnits = cartItems.sumOf { it.quantity }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item(key = "cart_calc_summary") {
                        MinimizableSectionCard(
                            title = "Calculadora de Compras",
                            subtitle = "Total: ${formatClp(cartTotalClp)} · $cartTotalUnits unidades",
                            minimized = isCartCalcMinimized,
                            onToggleMinimized = { isCartCalcMinimized = !isCartCalcMinimized },
                            containerColor = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "Total Estimado: ${formatClp(cartTotalClp)}",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${cartItems.size} productos ($cartTotalUnits un.)" +
                                    if (cartSavingsClp > 0) " · Ahorro en ofertas: ${formatClp(cartSavingsClp)}" else "",
                                style = MaterialTheme.typography.bodySmall
                            )
                            if (cartItems.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = {
                                        scope.launch(Dispatchers.IO) { dao.clearCartForHome(activeHomeId) }
                                        onShowMessage("Lista de compras vaciada.")
                                    }
                                ) {
                                    Text("Vaciar Lista")
                                }
                            }
                        }
                    }

                    item(key = "cart_add_card") {
                        MinimizableSectionCard(
                            title = "Agregar Producto / Escanear Precio",
                            subtitle = "Cada precio escaneado se guarda automáticamente en el historial",
                            minimized = isCartAddMinimized,
                            onToggleMinimized = { isCartAddMinimized = !isCartAddMinimized }
                        ) {
                            Button(
                                onClick = {
                                    cameraTargetMode = 0
                                    showCameraView = true
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.CameraAlt, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Escanear Precio en Góndola (Lista + Historial)")
                            }
                            OutlinedTextField(
                                value = scannedProductName,
                                onValueChange = { scannedProductName = it },
                                label = { Text("Producto") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = scannedPriceClp,
                                    onValueChange = { scannedPriceClp = it.filter { c -> c.isDigit() } },
                                    label = { Text("Precio Unit. (\$Z)") },
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = scannedStoreName,
                                    onValueChange = { scannedStoreName = it },
                                    label = { Text("Tienda") },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Cantidad:", fontWeight = FontWeight.Medium)
                                IconButton(onClick = { if (draftCartQty > 1) draftCartQty-- }) {
                                    Icon(Icons.Default.Remove, contentDescription = "Menos")
                                }
                                Text("$draftCartQty", fontWeight = FontWeight.Bold)
                                IconButton(onClick = { draftCartQty++ }) {
                                    Icon(Icons.Default.Add, contentDescription = "Más")
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = hasConditionalPromo,
                                    onCheckedChange = { hasConditionalPromo = it }
                                )
                                Text("Oferta condicional (X unidades por \$Y)", style = MaterialTheme.typography.bodySmall)
                            }
                            if (hasConditionalPromo) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = promoMinQtyText,
                                        onValueChange = { promoMinQtyText = it.filter { c -> c.isDigit() } },
                                        label = { Text("Cant. Promo (X)") },
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = promoBundlePriceText,
                                        onValueChange = { promoBundlePriceText = it.filter { c -> c.isDigit() } },
                                        label = { Text("Total Pack (\$Y)") },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            val previewUnit = scannedPriceClp.toIntOrNull() ?: 0
                            val previewPromoQ = if (hasConditionalPromo) promoMinQtyText.toIntOrNull()?.takeIf { it > 1 } else null
                            val previewPromoTotal = if (hasConditionalPromo) promoBundlePriceText.toIntOrNull()?.takeIf { it > 0 } else null
                            if (previewUnit > 0 || (previewPromoQ != null && previewPromoTotal != null)) {
                                val effectiveUnit = if (previewUnit > 0) previewUnit else {
                                    ((previewPromoTotal ?: 0) + (previewPromoQ ?: 1) - 1) / (previewPromoQ ?: 1)
                                }
                                val previewLineTotal = PriceCalculationUtils.calculateLineTotalClp(
                                    draftCartQty,
                                    effectiveUnit,
                                    previewPromoQ,
                                    previewPromoTotal
                                )
                                Text(
                                    text = "Subtotal estimado ($draftCartQty un.): ${formatClp(previewLineTotal)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }

                            Button(
                                onClick = {
                                    val prodName = scannedProductName.trim()
                                    if (prodName.isBlank()) {
                                        onShowMessage("Ingresa o escanea el nombre del producto.")
                                        return@Button
                                    }
                                    val promoQ = if (hasConditionalPromo) promoMinQtyText.toIntOrNull()?.takeIf { it > 1 } else null
                                    val promoTotal = if (hasConditionalPromo) promoBundlePriceText.toIntOrNull()?.takeIf { it > 0 } else null
                                    val rawUnit = scannedPriceClp.toIntOrNull() ?: 0
                                    val unitPrice = if (rawUnit > 0) rawUnit else if (promoQ != null && promoTotal != null) {
                                        (promoTotal + promoQ - 1) / promoQ
                                    } else 0
                                    val normalPrice = scannedNormalPriceClp.toIntOrNull() ?: if (promoQ != null) unitPrice else null
                                    val store = scannedStoreName.trim().ifBlank { "Lider" }
                                    val qtyToAdd = draftCartQty.coerceAtLeast(1)
                                    val barcodeCopy = scannedBarcodeEan
                                    val unitMeasureCopy = scannedUnitMeasureText
                                    val validityCopy = scannedOfferValidityText
                                    val photoCopy = lastPhotoUriString
                                    val now = System.currentTimeMillis()

                                    scope.launch(Dispatchers.IO) {
                                        dao.insertCartItem(
                                            ShoppingCartItemEntity(
                                                cartItemId = now,
                                                homeId = activeHomeId,
                                                productName = prodName,
                                                storeName = store,
                                                quantity = qtyToAdd,
                                                unitPriceClp = unitPrice,
                                                normalUnitPriceClp = normalPrice,
                                                promoMinQty = promoQ,
                                                promoBundlePriceClp = promoTotal,
                                                barcodeEan = barcodeCopy,
                                                addedAtMillis = now
                                            )
                                        )
                                        if (unitPrice > 0) {
                                            persistPriceHistoryRecord(
                                                prodName = prodName,
                                                storeName = store,
                                                unitPrice = unitPrice,
                                                normalPrice = normalPrice,
                                                promoQty = promoQ,
                                                promoBundle = promoTotal,
                                                barcodeEan = barcodeCopy,
                                                unitMeasureText = unitMeasureCopy,
                                                offerValidityText = validityCopy,
                                                photoUri = photoCopy
                                            )
                                        }
                                    }
                                    clearPriceCaptureInputs()
                                    onShowMessage("Agregado a la lista y registrado en historial de precios.")
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Agregar a Lista (y Guardar Precio)")
                            }
                        }
                    }

                    item(key = "cart_items_header") {
                        Text("Productos en Lista (${cartItems.size})", fontWeight = FontWeight.Bold)
                    }

                    if (cartItems.isEmpty()) {
                        item(key = "cart_empty") {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "Tu lista de compras está vacía. Escanea un precio en góndola o agrega productos desde el historial de precios.",
                                    modifier = Modifier.padding(14.dp),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    } else {
                        items(cartItems, key = { it.cartItemId }) { cartItem ->
                            val lineTotal = PriceCalculationUtils.calculateLineTotalClp(
                                cartItem.quantity,
                                cartItem.unitPriceClp,
                                cartItem.promoMinQty,
                                cartItem.promoBundlePriceClp
                            )
                            val promoBadge = PriceCalculationUtils.formatOfferBadge(
                                cartItem.unitPriceClp,
                                cartItem.normalUnitPriceClp,
                                cartItem.promoMinQty,
                                cartItem.promoBundlePriceClp,
                                ::formatClp
                            )
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Checkbox(
                                        checked = cartItem.isChecked,
                                        onCheckedChange = { checked ->
                                            scope.launch(Dispatchers.IO) {
                                                dao.updateCartItem(cartItem.copy(isChecked = checked))
                                            }
                                        }
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = cartItem.productName,
                                            fontWeight = FontWeight.Bold,
                                            textDecoration = if (cartItem.isChecked) TextDecoration.LineThrough else null
                                        )
                                        Text(
                                            text = promoBadge ?: "${cartItem.storeName} · Unit: ${formatClp(cartItem.unitPriceClp)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                        val promoQ = cartItem.promoMinQty
                                        if (promoQ != null && promoQ > 1 && cartItem.promoBundlePriceClp != null) {
                                            val missingForPromo = (promoQ - (cartItem.quantity % promoQ)) % promoQ
                                            if (missingForPromo in 1 until promoQ) {
                                                Text(
                                                    text = "Agrega $missingForPromo más para completar pack ${promoQ}x",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(
                                                onClick = {
                                                    scope.launch(Dispatchers.IO) {
                                                        if (cartItem.quantity > 1) {
                                                            dao.updateCartItem(cartItem.copy(quantity = cartItem.quantity - 1))
                                                        } else {
                                                            dao.deleteCartItem(cartItem.cartItemId)
                                                        }
                                                    }
                                                }
                                            ) {
                                                Icon(Icons.Default.Remove, contentDescription = "Disminuir")
                                            }
                                            Text("${cartItem.quantity}", fontWeight = FontWeight.Bold)
                                            IconButton(
                                                onClick = {
                                                    scope.launch(Dispatchers.IO) {
                                                        dao.updateCartItem(cartItem.copy(quantity = cartItem.quantity + 1))
                                                    }
                                                }
                                            ) {
                                                Icon(Icons.Default.Add, contentDescription = "Aumentar")
                                            }
                                        }
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = formatClp(lineTotal),
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        IconButton(
                                            onClick = {
                                                scope.launch(Dispatchers.IO) {
                                                    dao.deleteCartItem(cartItem.cartItemId)
                                                }
                                            }
                                        ) {
                                            Icon(Icons.Default.Delete, contentDescription = "Quitar")
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item(key = "cart_spacer") { Spacer(modifier = Modifier.height(16.dp)) }
                }
            }

            // MODO 1: CAPTURA DE PRECIOS MINIMIZABLE + HISTORIAL AGRUPADO POR PRODUCTO CON FECHAS
            1 -> {
                val filteredRecords = remember(priceRecordsWithProduct, priceSearchQuery) {
                    val q = priceSearchQuery.trim().lowercase()
                    if (q.isBlank()) priceRecordsWithProduct
                    else priceRecordsWithProduct.filter {
                        it.resolvedProductName().lowercase().contains(q) ||
                            it.record.storeName.lowercase().contains(q) ||
                            it.record.barcodeEan.orEmpty().contains(q)
                    }
                }
                val groupedByProduct = remember(filteredRecords) {
                    filteredRecords
                        .groupBy { recWithProd ->
                            val ean = recWithProd.record.barcodeEan?.trim()
                            if (!ean.isNullOrBlank()) {
                                "ean:$ean"
                            } else {
                                "name:${recWithProd.resolvedProductName().trim().lowercase()}"
                            }
                        }
                        .entries
                        .sortedByDescending { entry -> entry.value.maxOfOrNull { it.record.recordedAtMillis } ?: 0L }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item(key = "price_capture_card") {
                        MinimizableSectionCard(
                            title = "Capturar / Registrar Precio (ML Kit)",
                            subtitle = "Soporta ofertas condicionales (ej: 4x\$2.390, si no \$690 c/u)",
                            minimized = isPriceCaptureMinimized,
                            onToggleMinimized = { isPriceCaptureMinimized = !isPriceCaptureMinimized }
                        ) {
                            Button(
                                onClick = {
                                    cameraTargetMode = 1
                                    showCameraView = true
                                },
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
                                    label = { Text("Precio Unit. (\$Z)") },
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = scannedNormalPriceClp,
                                    onValueChange = { scannedNormalPriceClp = it.filter { c -> c.isDigit() } },
                                    label = { Text("Precio Normal (\$)") },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            OutlinedTextField(
                                value = scannedStoreName,
                                onValueChange = { scannedStoreName = it },
                                label = { Text("Supermercado / Tienda") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = hasConditionalPromo,
                                    onCheckedChange = { hasConditionalPromo = it }
                                )
                                Text("Oferta condicional (X unidades por \$Y)", style = MaterialTheme.typography.bodySmall)
                            }
                            if (hasConditionalPromo) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = promoMinQtyText,
                                        onValueChange = { promoMinQtyText = it.filter { c -> c.isDigit() } },
                                        label = { Text("Cant. Promo (X)") },
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = promoBundlePriceText,
                                        onValueChange = { promoBundlePriceText = it.filter { c -> c.isDigit() } },
                                        label = { Text("Total Pack (\$Y)") },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = {
                                        val prodName = scannedProductName.trim()
                                        if (prodName.isBlank()) {
                                            onShowMessage("Ingresa el nombre del producto.")
                                            return@Button
                                        }
                                        val promoQ = if (hasConditionalPromo) promoMinQtyText.toIntOrNull()?.takeIf { it > 1 } else null
                                        val promoTotal = if (hasConditionalPromo) promoBundlePriceText.toIntOrNull()?.takeIf { it > 0 } else null
                                        val rawPrice = scannedPriceClp.toIntOrNull() ?: 0
                                        val price = if (rawPrice > 0) rawPrice else if (promoQ != null && promoTotal != null) {
                                            (promoTotal + promoQ - 1) / promoQ
                                        } else 0
                                        if (price <= 0) {
                                            onShowMessage("Ingresa un precio válido.")
                                            return@Button
                                        }
                                        val normal = scannedNormalPriceClp.toIntOrNull() ?: if (promoQ != null) price else null
                                        val store = scannedStoreName.trim().ifBlank { "Lider" }
                                        val barcodeCopy = scannedBarcodeEan
                                        val unitMeasureCopy = scannedUnitMeasureText
                                        val validityCopy = scannedOfferValidityText
                                        val photoCopy = lastPhotoUriString
                                        scope.launch(Dispatchers.IO) {
                                            persistPriceHistoryRecord(
                                                prodName = prodName,
                                                storeName = store,
                                                unitPrice = price,
                                                normalPrice = normal,
                                                promoQty = promoQ,
                                                promoBundle = promoTotal,
                                                barcodeEan = barcodeCopy,
                                                unitMeasureText = unitMeasureCopy,
                                                offerValidityText = validityCopy,
                                                photoUri = photoCopy
                                            )
                                        }
                                        clearPriceCaptureInputs()
                                        onShowMessage("Precio guardado con fecha en Room.")
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Guardar Precio")
                                }

                                OutlinedButton(
                                    onClick = {
                                        val prodName = scannedProductName.trim()
                                        if (prodName.isBlank()) {
                                            onShowMessage("Ingresa el nombre del producto.")
                                            return@OutlinedButton
                                        }
                                        val promoQ = if (hasConditionalPromo) promoMinQtyText.toIntOrNull()?.takeIf { it > 1 } else null
                                        val promoTotal = if (hasConditionalPromo) promoBundlePriceText.toIntOrNull()?.takeIf { it > 0 } else null
                                        val rawPrice = scannedPriceClp.toIntOrNull() ?: 0
                                        val price = if (rawPrice > 0) rawPrice else if (promoQ != null && promoTotal != null) {
                                            (promoTotal + promoQ - 1) / promoQ
                                        } else 0
                                        if (price <= 0) {
                                            onShowMessage("Ingresa un precio válido.")
                                            return@OutlinedButton
                                        }
                                        val normal = scannedNormalPriceClp.toIntOrNull() ?: if (promoQ != null) price else null
                                        val store = scannedStoreName.trim().ifBlank { "Lider" }
                                        val barcodeCopy = scannedBarcodeEan
                                        val unitMeasureCopy = scannedUnitMeasureText
                                        val validityCopy = scannedOfferValidityText
                                        val photoCopy = lastPhotoUriString
                                        val now = System.currentTimeMillis()
                                        scope.launch(Dispatchers.IO) {
                                            dao.insertCartItem(
                                                ShoppingCartItemEntity(
                                                    cartItemId = now,
                                                    homeId = activeHomeId,
                                                    productName = prodName,
                                                    storeName = store,
                                                    quantity = promoQ ?: 1,
                                                    unitPriceClp = price,
                                                    normalUnitPriceClp = normal,
                                                    promoMinQty = promoQ,
                                                    promoBundlePriceClp = promoTotal,
                                                    barcodeEan = barcodeCopy,
                                                    addedAtMillis = now
                                                )
                                            )
                                            persistPriceHistoryRecord(
                                                prodName = prodName,
                                                storeName = store,
                                                unitPrice = price,
                                                normalPrice = normal,
                                                promoQty = promoQ,
                                                promoBundle = promoTotal,
                                                barcodeEan = barcodeCopy,
                                                unitMeasureText = unitMeasureCopy,
                                                offerValidityText = validityCopy,
                                                photoUri = photoCopy
                                            )
                                        }
                                        clearPriceCaptureInputs()
                                        onShowMessage("Guardado en historial y agregado a tu Lista.")
                                    }
                                ) {
                                    Text("+ Lista")
                                }
                            }
                        }
                    }

                    item(key = "prices_search") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Precios Registrados (${groupedByProduct.size} productos)", fontWeight = FontWeight.Bold)
                            OutlinedTextField(
                                value = priceSearchQuery,
                                onValueChange = { priceSearchQuery = it },
                                label = { Text("Buscar por producto o tienda") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    if (groupedByProduct.isEmpty()) {
                        item(key = "prices_empty") {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "No hay precios registrados aún. Escanea un fleje o guarda un precio arriba para seguir su historial en el tiempo.",
                                    modifier = Modifier.padding(14.dp),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    } else {
                        items(groupedByProduct, key = { it.key }) { (groupKey, entries) ->
                            val latest = entries.maxByOrNull { it.record.recordedAtMillis } ?: entries.first()
                            val displayName = latest.resolvedProductName()
                            val latestRec = latest.record
                            val latestDate = latestRec.recordedDateText.ifBlank {
                                ReceiptDateUtils.formatEpochMillis(latestRec.recordedAtMillis)
                            }
                            val offerBadge = PriceCalculationUtils.formatOfferBadge(
                                latestRec.capturedPriceClp,
                                latestRec.normalPriceClp,
                                latestRec.promoMinQty,
                                latestRec.promoBundlePriceClp,
                                ::formatClp
                            )
                            val isHistoryOpen = expandedHistoryGroups[groupKey] == true

                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(displayName, fontWeight = FontWeight.Bold)
                                            Text(
                                                text = "${latestRec.storeName} · $latestDate",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.secondary
                                            )
                                            if (offerBadge != null) {
                                                Text(
                                                    text = offerBadge,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = formatClp(latestRec.capturedPriceClp),
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                TextButton(
                                                    onClick = {
                                                        val now = System.currentTimeMillis()
                                                        scope.launch(Dispatchers.IO) {
                                                            dao.insertCartItem(
                                                                ShoppingCartItemEntity(
                                                                    cartItemId = now,
                                                                    homeId = activeHomeId,
                                                                    productName = displayName,
                                                                    storeName = latestRec.storeName,
                                                                    quantity = latestRec.promoMinQty ?: 1,
                                                                    unitPriceClp = latestRec.capturedPriceClp,
                                                                    normalUnitPriceClp = latestRec.normalPriceClp,
                                                                    promoMinQty = latestRec.promoMinQty,
                                                                    promoBundlePriceClp = latestRec.promoBundlePriceClp,
                                                                    barcodeEan = latestRec.barcodeEan,
                                                                    addedAtMillis = now
                                                                )
                                                            )
                                                        }
                                                        onShowMessage("$displayName agregado a tu Lista.")
                                                    }
                                                ) {
                                                    Text("+ Lista")
                                                }
                                                TextButton(
                                                    onClick = { expandedHistoryGroups[groupKey] = !isHistoryOpen }
                                                ) {
                                                    Text(if (isHistoryOpen) "Ocultar" else "Historial (${entries.size})")
                                                }
                                            }
                                        }
                                    }

                                    if (isHistoryOpen) {
                                        HorizontalDivider()
                                        entries.sortedByDescending { it.record.recordedAtMillis }.forEach { hist ->
                                            val hr = hist.record
                                            val hDate = hr.recordedDateText.ifBlank {
                                                ReceiptDateUtils.formatEpochMillis(hr.recordedAtMillis)
                                            }
                                            val promoText = when {
                                                hr.promoMinQty != null && hr.promoBundlePriceClp != null ->
                                                    " (Oferta ${hr.promoMinQty}x${formatClp(hr.promoBundlePriceClp)}, suelto ${formatClp(hr.capturedPriceClp)})"
                                                hr.isOffer && hr.normalPriceClp != null && hr.normalPriceClp > hr.capturedPriceClp ->
                                                    " (Oferta · normal ${formatClp(hr.normalPriceClp)})"
                                                else -> ""
                                            }
                                            Text(
                                                text = "• $hDate · ${hr.storeName}: ${formatClp(hr.capturedPriceClp)}$promoText",
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item(key = "prices_spacer") { Spacer(modifier = Modifier.height(16.dp)) }
                }
            }

            // MODO 2: IMPORTAR BOLETA PDF (PANTALLA COMPLETA DESPLAZABLE)
            2 -> {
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

                            // Registrar automáticamente cada producto y su oferta en el Historial de Precios
                            val cleanStore = store.ifBlank { "Lider" }
                            val historyDateText = normalizedDate.ifBlank { ReceiptDateUtils.todayDdMmYyyy() }
                            val historyEpochBase = if (dateMillis > 0L) dateMillis else now
                            val seenPriceKeys = mutableSetOf<String>()
                            var recordedPriceCount = 0
                            items.forEachIndexed { idx, it ->
                                val cleanName = it.description.trim()
                                if (cleanName.isBlank() || it.visibilityMode != VisibilityMode.PUBLIC) return@forEachIndexed
                                val spec = PriceCalculationUtils.derivePriceHistoryFromReceiptItem(
                                    quantity = it.quantity,
                                    unitPriceClp = it.unitPriceClp,
                                    discountClp = it.discountClp,
                                    discountLabel = it.discountLabel
                                ) ?: return@forEachIndexed

                                val dedupeKey = "${it.barcodeEan ?: cleanName.lowercase()}|${spec.capturedPriceClp}|${spec.normalPriceClp}|${spec.promoMinQty}|${spec.promoBundlePriceClp}"
                                if (!seenPriceKeys.add(dedupeKey)) return@forEachIndexed

                                val prodId = dao.upsertProduct(
                                    ProductEntity(
                                        name = cleanName,
                                        barcodeEan = it.barcodeEan,
                                        lastKnownPrice = spec.capturedPriceClp,
                                        regularPrice = spec.normalPriceClp ?: spec.capturedPriceClp,
                                        isOnOffer = spec.isOffer,
                                        offerValidityText = if (spec.isOffer) "Boleta $historyDateText" else null,
                                        syncStatus = SyncState.PENDING_UPLOAD
                                    )
                                )
                                dao.insertPriceRecord(
                                    PriceRecordEntity(
                                        recordId = now + 10_000L + idx,
                                        homeId = activeHomeId,
                                        productId = prodId,
                                        productName = cleanName,
                                        barcodeEan = it.barcodeEan,
                                        storeName = cleanStore,
                                        capturedPriceClp = spec.capturedPriceClp,
                                        normalPriceClp = spec.normalPriceClp,
                                        promoMinQty = spec.promoMinQty,
                                        promoBundlePriceClp = spec.promoBundlePriceClp,
                                        savingsClp = spec.savingsClp,
                                        isOffer = spec.isOffer,
                                        offerValidityText = if (spec.isOffer) "Boleta $historyDateText" else null,
                                        capturedByUserId = activeUserId,
                                        recordedDateText = historyDateText,
                                        recordedAtMillis = historyEpochBase + idx,
                                        syncStatus = SyncState.PENDING_UPLOAD
                                    )
                                )
                                recordedPriceCount++
                            }

                            val syncRes = syncManager.syncFullHome(manualServerUrl, activeHomeId, activeUserId, activeApiToken)
                            if (syncRes.exceptionOrNull() is AuthRequiredException) {
                                withContext(Dispatchers.Main) {
                                    onAuthRequired()
                                    onShowMessage(
                                        syncRes.exceptionOrNull()?.message
                                            ?: "Boleta PDF y $recordedPriceCount precios guardados localmente; inicia sesión con tu PIN para subir."
                                    )
                                }
                            } else {
                                onShowMessage(
                                    syncRes.getOrElse { "Boleta PDF y $recordedPriceCount precios guardados localmente (${items.size} ítems)." }
                                )
                            }
                        }
                    }
                )
            }

            // MODO 3: BOLETA MANUAL DESPLAZABLE Y MINIMIZABLE
            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MinimizableSectionCard(
                        title = "Datos de Boleta Manual",
                        subtitle = "$receiptStore · Folio #$receiptFolio · $receiptDateText",
                        minimized = isManualMetaMinimized,
                        onToggleMinimized = { isManualMetaMinimized = !isManualMetaMinimized }
                    ) {
                        Button(
                            onClick = {
                                cameraTargetMode = 3
                                showCameraView = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.CameraAlt, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Escanear Boleta con Cámara OCR")
                        }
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
                    }

                    MinimizableSectionCard(
                        title = "Agregar Línea Manual (${draftItems.size} líneas)",
                        minimized = isManualItemFormMinimized,
                        onToggleMinimized = { isManualItemFormMinimized = !isManualItemFormMinimized }
                    ) {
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

                        OutlinedButton(
                            onClick = {
                                val p = itemRealPrice.toIntOrNull() ?: return@OutlinedButton
                                if (itemRealName.isNotBlank()) {
                                    draftItems.add(
                                        ReceiptItemDraft(
                                            realItemName = itemRealName.trim(),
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
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("+ Agregar Línea (${draftItems.size})")
                        }
                    }

                    draftItems.forEachIndexed { idx, d ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${d.quantity}x ${d.realItemName}", fontWeight = FontWeight.SemiBold)
                                    Text("${formatClp(d.realUnitPriceClp)} · ${d.visibilityMode}", style = MaterialTheme.typography.bodySmall)
                                }
                                TextButton(onClick = { draftItems.removeAt(idx) }) {
                                    Text("Quitar")
                                }
                            }
                        }
                    }

                    Button(
                        enabled = draftItems.isNotEmpty(),
                        onClick = {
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
                                val syncRes = syncManager.syncFullHome(manualServerUrl, activeHomeId, activeUserId, activeApiToken)
                                if (syncRes.exceptionOrNull() is AuthRequiredException) {
                                    withContext(Dispatchers.Main) {
                                        onAuthRequired()
                                        onShowMessage(syncRes.exceptionOrNull()?.message ?: "Boleta guardada localmente; inicia sesión con tu PIN para subir.")
                                    }
                                    return@launch
                                }
                            }
                            draftItems.clear()
                            onShowMessage("Boleta guardada con éxito.")
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Guardar Boleta (${draftItems.size} ítems)")
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}

// =========================================================================
// 3. PANTALLA DE HOGAR 3D Y STOCK (CON VISOR SEGURO Y EDICIÓN COMPLETA DE STOCK)
// =========================================================================

@Composable
fun Apartment3DAndStockScreen(
    activeUserId: String,
    activeHomeId: String,
    manualServerUrl: String,
    activeApiToken: String,
    sectorsWithLocations: List<SectorWithLocations>,
    inventoryItems: List<InventoryDetailView>,
    dao: HogarDao,
    syncManager: FullBiDirectionalSyncManager,
    onAuthRequired: () -> Unit,
    onShowMessage: (String) -> Unit,
    onSeed3DApartment: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var zoomScale by remember { mutableFloatStateOf(38f) }
    var is3DMinimized by remember { mutableStateOf(false) }
    var stockSearchQuery by remember { mutableStateOf("") }
    var showStockEditor by remember { mutableStateOf(false) }
    var editingStockItem by remember { mutableStateOf<InventoryDetailView?>(null) }
    var preselectedLocationId by remember { mutableStateOf<Long?>(null) }
    var pendingDeleteItem by remember { mutableStateOf<InventoryDetailView?>(null) }

    val sectorById = remember(sectorsWithLocations) {
        sectorsWithLocations.associate { it.sector.sectorId to it.sector }
    }
    val visibleInventory = remember(inventoryItems, activeUserId) {
        inventoryItems.filter { it.isVisibleTo(activeUserId) }
    }
    val filteredInventory = remember(visibleInventory, stockSearchQuery, sectorById) {
        val q = stockSearchQuery.trim()
        if (q.isBlank()) {
            visibleInventory
        } else {
            visibleInventory.filter { iv ->
                val itemName = iv.displayNameFor(activeUserId)
                val secName = sectorById[iv.location.sectorId]?.name.orEmpty()
                itemName.contains(q, ignoreCase = true) ||
                    iv.location.name.contains(q, ignoreCase = true) ||
                    secName.contains(q, ignoreCase = true)
            }
        }
    }

    fun syncAfterStockMutation(localFeedback: String) {
        scope.launch(Dispatchers.IO) {
            val res = syncManager.syncFullHome(manualServerUrl, activeHomeId, activeUserId, activeApiToken)
            withContext(Dispatchers.Main) {
                if (res.exceptionOrNull() is AuthRequiredException) {
                    onAuthRequired()
                    onShowMessage(res.exceptionOrNull()?.message ?: localFeedback)
                } else {
                    onShowMessage(res.getOrElse { localFeedback })
                }
            }
        }
    }

    fun quickAdjustQuantity(itemView: InventoryDetailView, newQty: Double) {
        val cleanQty = newQty.coerceAtLeast(0.0)
        scope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            dao.upsertInventoryItem(
                itemView.inventory.copy(
                    currentQuantity = cleanQty,
                    updatedAtMillis = now,
                    syncStatus = SyncState.PENDING_UPLOAD
                )
            )
            val syncRes = syncManager.syncFullHome(manualServerUrl, activeHomeId, activeUserId, activeApiToken)
            withContext(Dispatchers.Main) {
                val msg = if (syncRes.exceptionOrNull() is AuthRequiredException) {
                    onAuthRequired()
                    syncRes.exceptionOrNull()?.message ?: "Cantidad actualizada localmente."
                } else if (syncRes.isSuccess) {
                    "Cantidad de '${itemView.displayNameFor(activeUserId)}' -> ${formatStockQuantity(cleanQty)}."
                } else {
                    "Cantidad guardada localmente (${formatStockQuantity(cleanQty)})."
                }
                onShowMessage(msg)
            }
        }
    }

    if (showStockEditor) {
        StockItemEditorDialog(
            activeUserId = activeUserId,
            activeHomeId = activeHomeId,
            sectorsWithLocations = sectorsWithLocations,
            editingItem = editingStockItem,
            preselectedLocationId = preselectedLocationId,
            onDismiss = {
                showStockEditor = false
                editingStockItem = null
                preselectedLocationId = null
            },
            onSave = { name, locationId, quantity, minThreshold, unitPriceClp, visibilityMode, apparentName, apparentPriceClp ->
                val currentEditing = editingStockItem
                showStockEditor = false
                editingStockItem = null
                preselectedLocationId = null
                scope.launch(Dispatchers.IO) {
                    val now = System.currentTimeMillis()
                    val resolvedLocationId = if (locationId > 0L) {
                        locationId
                    } else {
                        dao.ensureDefaultLocationForHome(activeHomeId)
                    }
                    val canEditIdentity = currentEditing == null ||
                        currentEditing.inventory.ownerUserId == activeUserId ||
                        currentEditing.inventory.visibilityMode == VisibilityMode.PUBLIC

                    val targetProductId: Long
                    if (canEditIdentity) {
                        val existingProd = dao.findProductByName(name)
                        targetProductId = if (existingProd != null) {
                            dao.updateProductRow(
                                existingProd.copy(
                                    name = name,
                                    lastKnownPrice = if (unitPriceClp > 0) unitPriceClp else existingProd.lastKnownPrice,
                                    syncStatus = SyncState.PENDING_UPLOAD
                                )
                            )
                            existingProd.productId
                        } else {
                            dao.upsertProduct(
                                ProductEntity(
                                    productId = 0L,
                                    name = name,
                                    lastKnownPrice = unitPriceClp,
                                    syncStatus = SyncState.PENDING_UPLOAD
                                )
                            )
                        }
                    } else {
                        targetProductId = currentEditing!!.product.productId
                    }

                    val targetInventoryId = currentEditing?.inventory?.inventoryId ?: now
                    val itemEntity = if (currentEditing != null && !canEditIdentity) {
                        currentEditing.inventory.copy(
                            locationId = resolvedLocationId,
                            currentQuantity = quantity,
                            minThreshold = minThreshold,
                            isDeleted = false,
                            updatedAtMillis = now,
                            syncStatus = SyncState.PENDING_UPLOAD
                        )
                    } else {
                        InventoryItemEntity(
                            inventoryId = targetInventoryId,
                            homeId = activeHomeId,
                            productId = targetProductId,
                            locationId = resolvedLocationId,
                            ownerUserId = currentEditing?.inventory?.ownerUserId ?: activeUserId,
                            currentQuantity = quantity,
                            minThreshold = minThreshold,
                            shelfHeightRatio = currentEditing?.inventory?.shelfHeightRatio ?: 0.5f,
                            visibilityMode = visibilityMode,
                            apparentItemName = apparentName,
                            apparentValueClp = apparentPriceClp,
                            isDeleted = false,
                            updatedAtMillis = now,
                            syncStatus = SyncState.PENDING_UPLOAD
                        )
                    }
                    dao.upsertInventoryItem(itemEntity)
                    val feedback = if (currentEditing != null) {
                        "Stock '$name' actualizado localmente."
                    } else {
                        "Stock '$name' agregado localmente."
                    }
                    val syncRes = syncManager.syncFullHome(manualServerUrl, activeHomeId, activeUserId, activeApiToken)
                    withContext(Dispatchers.Main) {
                        if (syncRes.exceptionOrNull() is AuthRequiredException) {
                            onAuthRequired()
                            onShowMessage(syncRes.exceptionOrNull()?.message ?: feedback)
                        } else {
                            onShowMessage(syncRes.getOrElse { feedback })
                        }
                    }
                }
            }
        )
    }

    pendingDeleteItem?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteItem = null },
            title = { Text("Eliminar del Stock") },
            text = { Text("¿Eliminar '${target.displayNameFor(activeUserId)}' (${formatStockQuantity(target.inventory.currentQuantity)} u.) de ${target.location.name}?") },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDeleteItem = null
                        scope.launch(Dispatchers.IO) {
                            dao.upsertInventoryItem(
                                target.inventory.copy(
                                    isDeleted = true,
                                    updatedAtMillis = System.currentTimeMillis(),
                                    syncStatus = SyncState.PENDING_UPLOAD
                                )
                            )
                            val syncRes = syncManager.syncFullHome(manualServerUrl, activeHomeId, activeUserId, activeApiToken)
                            withContext(Dispatchers.Main) {
                                if (syncRes.exceptionOrNull() is AuthRequiredException) {
                                    onAuthRequired()
                                    onShowMessage(syncRes.exceptionOrNull()?.message ?: "Objeto eliminado localmente.")
                                } else {
                                    onShowMessage(syncRes.getOrElse { "Objeto eliminado localmente." })
                                }
                            }
                        }
                    }
                ) {
                    Text("Eliminar")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteItem = null }) {
                    Text("Cancelar")
                }
            }
        )
    }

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
                            text = "Toca cualquier cuadro amarillo para ver, ajustar o agregar stock en ese mueble.",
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
                    canvasHeight = 235.dp,
                    onQuickAdjustQuantity = { itemView, newQty ->
                        quickAdjustQuantity(itemView, newQty)
                    },
                    onEditStockItem = { itemView ->
                        editingStockItem = itemView
                        preselectedLocationId = itemView.location.locationId
                        showStockEditor = true
                    },
                    onAddStockAtLocation = { loc ->
                        editingStockItem = null
                        preselectedLocationId = loc.locationId
                        showStockEditor = true
                    }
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Stock Visible (${filteredInventory.size})",
                    fontWeight = FontWeight.Bold
                )
                Button(
                    onClick = {
                        editingStockItem = null
                        preselectedLocationId = sectorsWithLocations.firstOrNull()?.locations?.firstOrNull()?.locationId
                        showStockEditor = true
                    }
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Agregar Stock")
                }
            }
        }

        if (visibleInventory.isNotEmpty() || stockSearchQuery.isNotBlank()) {
            item(key = "stock_search") {
                OutlinedTextField(
                    value = stockSearchQuery,
                    onValueChange = { stockSearchQuery = it },
                    label = { Text("Buscar por producto, mueble o habitación") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (filteredInventory.isEmpty()) {
            item(key = "stock_empty") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (visibleInventory.isEmpty()) {
                            "No hay objetos en stock. Toca 'Agregar Stock' o toca un cuadro amarillo en el mapa 3D."
                        } else {
                            "Ningún objeto coincide con '$stockSearchQuery'."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        } else {
            items(filteredInventory, key = { it.inventory.inventoryId }) { itemView ->
                val visibleName = itemView.displayNameFor(activeUserId)
                val secName = sectorById[itemView.location.sectorId]?.name
                val locLabel = if (!secName.isNullOrBlank()) "$secName · ${itemView.location.name}" else itemView.location.name
                val isLowStock = itemView.inventory.currentQuantity <= itemView.inventory.minThreshold
                val price = itemView.displayUnitPriceFor(activeUserId)
                val ownerPrivacyNote = if (
                    itemView.inventory.ownerUserId == activeUserId &&
                    itemView.inventory.visibilityMode != VisibilityMode.PUBLIC
                ) {
                    if (itemView.inventory.visibilityMode == VisibilityMode.HIDDEN) {
                        "🔒 Oculto para otros usuarios"
                    } else {
                        "🎭 Camuflado -> '${itemView.inventory.apparentItemName ?: "Artículo de Hogar"}' (${formatClp(itemView.inventory.apparentValueClp ?: price)})"
                    }
                } else null

                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(visibleName, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "$locLabel · Cant: ${formatStockQuantity(itemView.inventory.currentQuantity)}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                if (isLowStock) {
                                    Text(
                                        text = "⚠️ Bajo stock (mín: ${formatStockQuantity(itemView.inventory.minThreshold)})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                                if (ownerPrivacyNote != null) {
                                    Text(
                                        text = ownerPrivacyNote,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                            }
                            if (price > 0) {
                                Text(
                                    text = formatClp(price),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    quickAdjustQuantity(itemView, (itemView.inventory.currentQuantity - 1.0).coerceAtLeast(0.0))
                                }
                            ) {
                                Icon(Icons.Default.Remove, contentDescription = "Restar 1")
                            }
                            OutlinedButton(
                                onClick = {
                                    quickAdjustQuantity(itemView, itemView.inventory.currentQuantity + 1.0)
                                }
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Sumar 1")
                            }
                            OutlinedButton(
                                onClick = {
                                    editingStockItem = itemView
                                    preselectedLocationId = itemView.location.locationId
                                    showStockEditor = true
                                }
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Editar")
                            }
                            OutlinedButton(
                                onClick = { pendingDeleteItem = itemView }
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Eliminar")
                            }
                        }
                    }
                }
            }
        }
        item(key = "stock_bottom_spacer") { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun StockItemEditorDialog(
    activeUserId: String,
    activeHomeId: String,
    sectorsWithLocations: List<SectorWithLocations>,
    editingItem: InventoryDetailView?,
    preselectedLocationId: Long?,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        locationId: Long,
        quantity: Double,
        minThreshold: Double,
        unitPriceClp: Int,
        visibilityMode: String,
        apparentName: String?,
        apparentPriceClp: Int?
    ) -> Unit
) {
    val canEditIdentityAndPrivacy = editingItem == null ||
        editingItem.inventory.ownerUserId == activeUserId ||
        editingItem.inventory.visibilityMode == VisibilityMode.PUBLIC

    val locationOptions = remember(sectorsWithLocations) {
        sectorsWithLocations.flatMap { swl ->
            swl.locations.map { loc -> swl.sector to loc }
        }
    }

    var productName by remember(editingItem) {
        mutableStateOf(
            when {
                editingItem == null -> ""
                canEditIdentityAndPrivacy -> editingItem.product.name
                else -> editingItem.displayNameFor(activeUserId)
            }
        )
    }
    var selectedLocationId by remember(editingItem, preselectedLocationId, locationOptions) {
        mutableStateOf(
            editingItem?.location?.locationId
                ?: preselectedLocationId
                ?: locationOptions.firstOrNull()?.second?.locationId
                ?: 0L
        )
    }
    var locationFilter by remember { mutableStateOf("") }
    var isLocationPickerExpanded by remember { mutableStateOf(editingItem == null) }

    var qtyText by remember(editingItem) {
        mutableStateOf(formatStockQuantity(editingItem?.inventory?.currentQuantity ?: 1.0))
    }
    var minThresholdText by remember(editingItem) {
        mutableStateOf(formatStockQuantity(editingItem?.inventory?.minThreshold ?: 1.0))
    }
    var unitPriceText by remember(editingItem) {
        val existingPrice = editingItem?.product?.lastKnownPrice ?: 0
        mutableStateOf(if (existingPrice > 0) existingPrice.toString() else "")
    }
    var visibilityMode by remember(editingItem) {
        mutableStateOf(editingItem?.inventory?.visibilityMode ?: VisibilityMode.PUBLIC)
    }
    var apparentName by remember(editingItem) {
        mutableStateOf(editingItem?.inventory?.apparentItemName ?: "")
    }
    var apparentPriceText by remember(editingItem) {
        mutableStateOf(editingItem?.inventory?.apparentValueClp?.toString() ?: "")
    }
    var validationError by remember { mutableStateOf<String?>(null) }

    val selectedOptionLabel = remember(selectedLocationId, locationOptions) {
        val match = locationOptions.firstOrNull { it.second.locationId == selectedLocationId }
        if (match != null) "${match.first.name} · ${match.second.name}" else "General · Sin asignar (se creará automáticamente)"
    }
    val filteredLocations = remember(locationOptions, locationFilter) {
        val q = locationFilter.trim()
        if (q.isBlank()) locationOptions
        else locationOptions.filter { (sec, loc) ->
            sec.name.contains(q, ignoreCase = true) || loc.name.contains(q, ignoreCase = true)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editingItem == null) "Agregar Objeto al Stock" else "Editar Objeto en Stock") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (canEditIdentityAndPrivacy) {
                    OutlinedTextField(
                        value = productName,
                        onValueChange = { productName = it; validationError = null },
                        label = { Text("Nombre del producto / objeto") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Text(
                        text = "Artículo: $productName (camuflado por otro miembro; solo puedes ajustar cantidad/ubicación)",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                // Selector de habitación y mueble
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { isLocationPickerExpanded = !isLocationPickerExpanded },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Ubicación (Habitación · Mueble)", style = MaterialTheme.typography.labelMedium)
                                Text(selectedOptionLabel, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            }
                            TextButton(onClick = { isLocationPickerExpanded = !isLocationPickerExpanded }) {
                                Text(if (isLocationPickerExpanded) "Ocultar" else "Cambiar")
                            }
                        }
                        if (isLocationPickerExpanded && locationOptions.isNotEmpty()) {
                            OutlinedTextField(
                                value = locationFilter,
                                onValueChange = { locationFilter = it },
                                label = { Text("Filtrar mueble o habitación") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 160.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                filteredLocations.forEach { (sec, loc) ->
                                    val isSel = loc.locationId == selectedLocationId
                                    FilterChip(
                                        selected = isSel,
                                        onClick = {
                                            selectedLocationId = loc.locationId
                                            isLocationPickerExpanded = false
                                        },
                                        label = { Text("${sec.name} · ${loc.name}") }
                                    )
                                }
                            }
                        }
                    }
                }

                // Cantidad actual y mínimo de alerta
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = {
                        val cur = qtyText.replace(',', '.').toDoubleOrNull() ?: 0.0
                        qtyText = formatStockQuantity((cur - 1.0).coerceAtLeast(0.0))
                    }) { Text("-1") }

                    OutlinedTextField(
                        value = qtyText,
                        onValueChange = { qtyText = it; validationError = null },
                        label = { Text("Cantidad") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )

                    OutlinedButton(onClick = {
                        val cur = qtyText.replace(',', '.').toDoubleOrNull() ?: 0.0
                        qtyText = formatStockQuantity(cur + 1.0)
                    }) { Text("+1") }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = minThresholdText,
                        onValueChange = { minThresholdText = it },
                        label = { Text("Mín. alerta") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    if (canEditIdentityAndPrivacy) {
                        OutlinedTextField(
                            value = unitPriceText,
                            onValueChange = { unitPriceText = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Precio ref. ($)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (canEditIdentityAndPrivacy && (editingItem == null || editingItem.inventory.ownerUserId == activeUserId)) {
                    Text("Privacidad en este hogar ($activeHomeId):", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = visibilityMode == VisibilityMode.PUBLIC,
                            onClick = { visibilityMode = VisibilityMode.PUBLIC },
                            label = { Text("Público") }
                        )
                        FilterChip(
                            selected = visibilityMode == VisibilityMode.HIDDEN,
                            onClick = { visibilityMode = VisibilityMode.HIDDEN },
                            label = { Text("Oculto") }
                        )
                        FilterChip(
                            selected = visibilityMode == VisibilityMode.CAMOUFLAGED,
                            onClick = { visibilityMode = VisibilityMode.CAMOUFLAGED },
                            label = { Text("Camuflado") }
                        )
                    }
                    if (visibilityMode == VisibilityMode.CAMOUFLAGED) {
                        OutlinedTextField(
                            value = apparentName,
                            onValueChange = { apparentName = it },
                            label = { Text("Nombre aparente para otros") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = apparentPriceText,
                            onValueChange = { apparentPriceText = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Precio aparente ($)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (!validationError.isNullOrBlank()) {
                    Text(
                        text = validationError!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanName = productName.trim()
                    val parsedQty = qtyText.trim().replace(',', '.').toDoubleOrNull()
                    val parsedMin = minThresholdText.trim().replace(',', '.').toDoubleOrNull() ?: 1.0
                    val parsedPrice = unitPriceText.trim().toIntOrNull() ?: 0
                    if (canEditIdentityAndPrivacy && cleanName.isBlank()) {
                        validationError = "Ingresa el nombre del objeto."
                        return@Button
                    }
                    if (parsedQty == null || parsedQty < 0.0) {
                        validationError = "Ingresa una cantidad numérica válida (>= 0)."
                        return@Button
                    }
                    onSave(
                        cleanName,
                        selectedLocationId,
                        parsedQty,
                        parsedMin.coerceAtLeast(0.0),
                        parsedPrice.coerceAtLeast(0),
                        visibilityMode,
                        if (visibilityMode == VisibilityMode.CAMOUFLAGED) apparentName.trim().ifBlank { null } else null,
                        if (visibilityMode == VisibilityMode.CAMOUFLAGED) apparentPriceText.trim().toIntOrNull() else null
                    )
                }
            ) {
                Text("Guardar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}

// =========================================================================
// 4. PANTALLA DE SOLICITUDES DE COMPRA MULTI-USUARIO (MULTI-ÍTEM + EDITABLE + COMPRADA)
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
    onAuthRequired: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var reqItemName by remember { mutableStateOf("") }
    var reqItemQty by remember { mutableIntStateOf(1) }
    var targetScope by remember { mutableStateOf(RequestScope.EVERYONE) }
    val draftRequestItems = remember { mutableStateListOf<RequestedShoppingItem>() }
    var editingRequestId by remember { mutableStateOf<Long?>(null) }
    var isFormMinimized by remember { mutableStateOf(false) }

    val now = System.currentTimeMillis()
    val visibleRequests = remember(requests, activeUserId, now) {
        requests.filter { req ->
            !req.isExpired(now) &&
                (req.requesterUserId == activeUserId || req.resolvedScope() != RequestScope.SELF)
        }.sortedWith(
            compareBy<PurchaseRequestEntity> { if (it.isBought()) 1 else 0 }
                .thenByDescending { it.updatedAtMillis }
        )
    }

    fun resetEditor() {
        editingRequestId = null
        reqItemName = ""
        reqItemQty = 1
        targetScope = RequestScope.EVERYONE
        draftRequestItems.clear()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "req_form_card") {
            MinimizableSectionCard(
                title = if (editingRequestId != null) {
                    "Editando Solicitud #$editingRequestId"
                } else {
                    "Solicitar Compra como '$activeDisplayName'"
                },
                subtitle = "Sin precio ni visibilidad compleja: Para todos o Solo yo (se oculta 7 días tras comprarse)",
                minimized = isFormMinimized,
                onToggleMinimized = { isFormMinimized = !isFormMinimized }
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = targetScope == RequestScope.EVERYONE,
                        onClick = { targetScope = RequestScope.EVERYONE },
                        label = { Text("Para todos") }
                    )
                    FilterChip(
                        selected = targetScope == RequestScope.SELF,
                        onClick = { targetScope = RequestScope.SELF },
                        label = { Text("Solo yo (Recordatorio)") }
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = reqItemName,
                        onValueChange = { reqItemName = it },
                        label = { Text("Producto a pedir") },
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { if (reqItemQty > 1) reqItemQty-- }) {
                        Icon(Icons.Default.Remove, contentDescription = "Menos")
                    }
                    Text("$reqItemQty", fontWeight = FontWeight.Bold)
                    IconButton(onClick = { reqItemQty++ }) {
                        Icon(Icons.Default.Add, contentDescription = "Más")
                    }
                    OutlinedButton(
                        onClick = {
                            val clean = reqItemName.trim()
                            if (clean.isNotBlank()) {
                                draftRequestItems.add(RequestedShoppingItem(clean, reqItemQty.coerceAtLeast(1)))
                                reqItemName = ""
                                reqItemQty = 1
                            }
                        }
                    ) {
                        Text("+")
                    }
                }

                if (draftRequestItems.isNotEmpty()) {
                    HorizontalDivider()
                    draftRequestItems.forEachIndexed { idx, item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("• ${item.quantity}x ${item.name}", modifier = Modifier.weight(1f))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = {
                                    if (item.quantity > 1) {
                                        draftRequestItems[idx] = item.copy(quantity = item.quantity - 1)
                                    } else {
                                        draftRequestItems.removeAt(idx)
                                    }
                                }) {
                                    Icon(Icons.Default.Remove, contentDescription = "Menos")
                                }
                                IconButton(onClick = {
                                    draftRequestItems[idx] = item.copy(quantity = item.quantity + 1)
                                }) {
                                    Icon(Icons.Default.Add, contentDescription = "Más")
                                }
                                IconButton(onClick = { draftRequestItems.removeAt(idx) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Quitar")
                                }
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    if (editingRequestId != null) {
                        OutlinedButton(onClick = { resetEditor() }) {
                            Text("Cancelar")
                        }
                    }
                    Button(
                        onClick = {
                            val finalItems = draftRequestItems.toMutableList()
                            val pendingTyped = reqItemName.trim()
                            if (pendingTyped.isNotBlank()) {
                                finalItems.add(RequestedShoppingItem(pendingTyped, reqItemQty.coerceAtLeast(1)))
                            }
                            if (finalItems.isEmpty()) {
                                onShowMessage("Agrega al menos un producto a la solicitud.")
                                return@Button
                            }
                            val ts = System.currentTimeMillis()
                            val existingBeingEdited = editingRequestId?.let { eid ->
                                requests.firstOrNull { it.requestId == eid }
                            }
                            val reqId = existingBeingEdited?.requestId ?: ts
                            val summaryText = finalItems.joinToString(", ") { "${it.quantity}x ${it.name}" }
                            val encodedJson = RequestItemsCodec.encode(finalItems)
                            val legacyVisibility = if (targetScope == RequestScope.SELF) {
                                VisibilityMode.HIDDEN
                            } else {
                                VisibilityMode.PUBLIC
                            }

                            scope.launch(Dispatchers.IO) {
                                dao.insertPurchaseRequest(
                                    PurchaseRequestEntity(
                                        requestId = reqId,
                                        homeId = activeHomeId,
                                        requesterUserId = existingBeingEdited?.requesterUserId ?: activeUserId,
                                        requesterName = existingBeingEdited?.requesterName ?: activeDisplayName,
                                        requestedItemName = summaryText,
                                        quantity = finalItems.sumOf { it.quantity },
                                        estimatedPriceClp = 0,
                                        visibilityMode = legacyVisibility,
                                        apparentItemName = null,
                                        apparentPriceClp = null,
                                        status = RequestStatus.PENDIENTE,
                                        targetScope = targetScope,
                                        itemsJson = encodedJson,
                                        boughtAtMillis = null,
                                        boughtByUserId = null,
                                        boughtByName = null,
                                        isDeleted = false,
                                        updatedAtMillis = ts,
                                        syncStatus = SyncState.PENDING_UPLOAD
                                    )
                                )
                                val syncRes = syncManager.syncFullHome(manualServerUrl, activeHomeId, activeUserId, activeApiToken)
                                if (syncRes.exceptionOrNull() is AuthRequiredException) {
                                    withContext(Dispatchers.Main) {
                                        onAuthRequired()
                                        onShowMessage(syncRes.exceptionOrNull()?.message ?: "Inicia sesión con tu PIN para sincronizar.")
                                    }
                                } else {
                                    onShowMessage(
                                        syncRes.getOrElse {
                                            if (existingBeingEdited != null) "Solicitud actualizada localmente." else "Solicitud guardada localmente."
                                        }
                                    )
                                }
                            }
                            resetEditor()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (editingRequestId != null) "Guardar Cambios" else "Enviar Solicitud")
                    }
                }
            }
        }

        item(key = "req_list_title") {
            Text("Solicitudes Activas (${visibleRequests.size})", fontWeight = FontWeight.Bold)
        }

        if (visibleRequests.isEmpty()) {
            item(key = "req_empty") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "No hay solicitudes activas en este hogar.",
                        modifier = Modifier.padding(14.dp),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        } else {
            items(visibleRequests, key = { it.requestId }) { req ->
                val reqItems = req.parsedItems()
                val bought = req.isBought()
                val scopeLabel = if (req.resolvedScope() == RequestScope.SELF) "📌 Solo yo" else "🏠 Para todos"
                val daysRemainingText = if (bought) {
                    val elapsed = (System.currentTimeMillis() - (req.boughtAtMillis ?: req.updatedAtMillis)).coerceAtLeast(0L)
                    val leftDays = (7L - TimeUnit.MILLISECONDS.toDays(elapsed)).coerceAtLeast(0L)
                    " · Se oculta en ${leftDays}d"
                } else ""

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = if (bought) {
                        CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                    } else {
                        CardDefaults.cardColors()
                    }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "$scopeLabel · Por ${req.requesterName}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (bought) {
                                    "✅ Comprado${req.boughtByName?.takeIf { it.isNotBlank() }?.let { " por $it" } ?: ""}$daysRemainingText"
                                } else {
                                    "⏳ Pendiente"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (bought) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
                            )
                        }

                        reqItems.forEach { item ->
                            Text(
                                text = "• ${item.quantity}x ${item.name}",
                                fontWeight = FontWeight.Medium,
                                textDecoration = if (bought) TextDecoration.LineThrough else null
                            )
                        }

                        if (!bought) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Button(
                                    onClick = {
                                        val ts = System.currentTimeMillis()
                                        scope.launch(Dispatchers.IO) {
                                            dao.updatePurchaseRequest(
                                                req.copy(
                                                    status = RequestStatus.COMPRADA,
                                                    boughtAtMillis = ts,
                                                    boughtByUserId = activeUserId,
                                                    boughtByName = activeDisplayName,
                                                    updatedAtMillis = ts,
                                                    syncStatus = SyncState.PENDING_UPLOAD
                                                )
                                            )
                                            syncManager.syncFullHome(manualServerUrl, activeHomeId, activeUserId, activeApiToken)
                                        }
                                        onShowMessage("Solicitud marcada como Comprada.")
                                    }
                                ) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Marcar Comprado")
                                }

                                OutlinedButton(
                                    onClick = {
                                        editingRequestId = req.requestId
                                        targetScope = req.resolvedScope()
                                        draftRequestItems.clear()
                                        draftRequestItems.addAll(reqItems)
                                        reqItemName = ""
                                        reqItemQty = 1
                                        isFormMinimized = false
                                    }
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = null)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Editar")
                                }

                                OutlinedButton(
                                    onClick = {
                                        val baseTs = System.currentTimeMillis()
                                        scope.launch(Dispatchers.IO) {
                                            reqItems.forEachIndexed { idx, it ->
                                                dao.insertCartItem(
                                                    ShoppingCartItemEntity(
                                                        cartItemId = baseTs + idx + 1L,
                                                        homeId = activeHomeId,
                                                        productName = it.name,
                                                        storeName = "Lider",
                                                        quantity = it.quantity,
                                                        unitPriceClp = 0,
                                                        addedAtMillis = baseTs + idx
                                                    )
                                                )
                                            }
                                        }
                                        onShowMessage("${reqItems.size} ítem(s) agregados a tu Lista de Compras.")
                                    }
                                ) {
                                    Icon(Icons.Default.ShoppingCart, contentDescription = null)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("+ Lista")
                                }

                                OutlinedButton(
                                    onClick = {
                                        val ts = System.currentTimeMillis()
                                        scope.launch(Dispatchers.IO) {
                                            dao.updatePurchaseRequest(
                                                req.copy(
                                                    isDeleted = true,
                                                    updatedAtMillis = ts,
                                                    syncStatus = SyncState.PENDING_UPLOAD
                                                )
                                            )
                                            syncManager.syncFullHome(manualServerUrl, activeHomeId, activeUserId, activeApiToken)
                                        }
                                        if (editingRequestId == req.requestId) resetEditor()
                                        onShowMessage("Solicitud eliminada.")
                                    }
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = null)
                                }
                            }
                        }
                    }
                }
            }
        }
        item(key = "req_spacer") { Spacer(modifier = Modifier.height(16.dp)) }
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
    onAuthRequired: () -> Unit,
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

    var isSyncCardMinimized by remember { mutableStateOf(false) }
    var isOtaCardMinimized by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (activeApiToken.isBlank()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Sesión requerida para sincronizar", fontWeight = FontWeight.Bold)
                    Text(
                        "Tu sesión aún no tiene un token autenticado o expiró. Inicia sesión con tu usuario y PIN de 4 dígitos para sincronizar con el servidor.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Button(onClick = onAuthRequired, modifier = Modifier.fillMaxWidth()) {
                        Text("🔒 Iniciar Sesión con PIN")
                    }
                }
            }
        }

        MinimizableSectionCard(
            title = "Sincronización Offline-First con Servidor Cloud",
            subtitle = "Hogar activo: $activeHomeId",
            minimized = isSyncCardMinimized,
            onToggleMinimized = { isSyncCardMinimized = !isSyncCardMinimized }
        ) {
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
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
                        if (res.exceptionOrNull() is AuthRequiredException) {
                            onAuthRequired()
                        }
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

        MinimizableSectionCard(
            title = "Actualización OTA desde HogarCoreServer",
            subtitle = "Instalada: v$currentVersionName (código $currentVersionCode) · Chequeo cada 1h",
            minimized = isOtaCardMinimized,
            onToggleMinimized = { isOtaCardMinimized = !isOtaCardMinimized }
        ) {
            OutlinedButton(
                enabled = !isOtaBusy,
                onClick = {
                    isOtaBusy = true
                    otaStatusText = "Buscando nueva versión en $manualServerUrl..."
                    scope.launch {
                        val res = apkUpdater.checkForUpdate(manualServerUrl, currentVersionCode, activeApiToken)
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
                            val res = apkUpdater.downloadAndInstallApk(manualServerUrl, info.apkPath, info.versionCode, activeApiToken)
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
        Spacer(modifier = Modifier.height(16.dp))
    }
}

private fun formatClp(amount: Int): String {
    val format = NumberFormat.getCurrencyInstance(Locale("es", "CL"))
    format.maximumFractionDigits = 0
    return format.format(amount)
}
