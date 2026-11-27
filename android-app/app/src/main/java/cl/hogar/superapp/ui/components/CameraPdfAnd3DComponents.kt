package cl.hogar.superapp.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import cl.hogar.superapp.data.local.InventoryDetailView
import cl.hogar.superapp.data.local.SectorWithLocations
import cl.hogar.superapp.data.local.StorageLocationEntity
import cl.hogar.superapp.data.local.VisibilityMode
import cl.hogar.superapp.data.local.formatStockQuantity
import cl.hogar.superapp.data.ocr_and_sync.ParsedLiderReceiptItem
import cl.hogar.superapp.data.ocr_and_sync.PdfReceiptOcrImporter
import cl.hogar.superapp.data.ocr_and_sync.PriceCalculationUtils
import cl.hogar.superapp.data.ocr_and_sync.ReceiptDateUtils
import cl.hogar.superapp.data.ocr_and_sync.ReceiptVisionTextReconstructor
import cl.hogar.superapp.displayNameFor
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

// =========================================================================
// 1. CÁMARA EN VIVO CORREGIDA (PERMISO EN TIEMPO DE EJECUCIÓN + COMPATIBLE)
// =========================================================================

@Composable
fun FixedLiveCameraScanner(
    initialScanMode: String = "PRECIO",
    onScanResultText: (scanMode: String, rawOcrText: String, photoUri: Uri) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted -> hasCameraPermission = granted }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    if (!hasCameraPermission) {
        Card(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Permiso de cámara requerido", fontWeight = FontWeight.Bold)
                Text("Para evitar la pantalla negra, concede permiso de cámara para escanear precios y boletas en el supermercado.")
                Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                    Text("Conceder Permiso de Cámara")
                }
            }
        }
        return
    }

    var scanMode by remember(initialScanMode) { mutableStateOf(initialScanMode) }
    var isCapturing by remember { mutableStateOf(false) }
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
    }
    val recognizer = remember { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = scanMode == "PRECIO", onClick = { scanMode = "PRECIO" }, label = { Text("Precio en Góndola") })
            FilterChip(selected = scanMode == "BOLETA", onClick = { scanMode = "BOLETA" }, label = { Text("Boleta Física") })
        }

        Box(modifier = Modifier.fillMaxWidth().height(340.dp)) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    PreviewView(ctx).apply {
                        // COMPATIBLE (TextureView) evita pantalla negra dentro de Compose en dispositivos Samsung
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                        val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                        cameraProviderFuture.addListener({
                            try {
                                val cameraProvider = cameraProviderFuture.get()
                                val preview = Preview.Builder().build().also {
                                    it.setSurfaceProvider(this.surfaceProvider)
                                }
                                cameraProvider.unbindAll()
                                cameraProvider.bindToLifecycle(
                                    lifecycleOwner,
                                    CameraSelector.DEFAULT_BACK_CAMERA,
                                    preview,
                                    imageCapture
                                )
                            } catch (e: Exception) {
                                Log.e("FixedCamera", "Error iniciando CameraX", e)
                            }
                        }, ContextCompat.getMainExecutor(ctx))
                    }
                }
            )

            Button(
                enabled = !isCapturing,
                onClick = {
                    isCapturing = true
                    val outFile = File(context.cacheDir, "scan_${System.currentTimeMillis()}.jpg")
                    val options = ImageCapture.OutputFileOptions.Builder(outFile).build()
                    imageCapture.takePicture(
                        options,
                        ContextCompat.getMainExecutor(context),
                        object : ImageCapture.OnImageSavedCallback {
                            override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                                val uri = Uri.fromFile(outFile)
                                val image = InputImage.fromFilePath(context, uri)
                                recognizer.process(image)
                                    .addOnSuccessListener { visionText ->
                                        isCapturing = false
                                        val text = ReceiptVisionTextReconstructor.reconstructLines(visionText)
                                        onScanResultText(scanMode, text, uri)
                                    }
                                    .addOnFailureListener { isCapturing = false }
                            }
                            override fun onError(exception: ImageCaptureException) {
                                isCapturing = false
                            }
                        }
                    )
                },
                modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp)
            ) {
                Text(if (isCapturing) "Procesando OCR..." else "Capturar y Leer OCR")
            }
        }
    }
}

// =========================================================================
// 2. IMPORTADOR DE BOLETAS PDF CON EDITOR ANTES DE GUARDAR Y SUBIR AL SERVIDOR
// =========================================================================

data class EditableReceiptItem(
    val description: String,
    val quantity: Int,
    val unitPriceClp: Int,
    val discountClp: Int = 0,
    val barcodeEan: String? = null,
    val visibilityMode: String = VisibilityMode.PUBLIC,
    val discountLabel: String? = null
)

@Composable
fun PdfReceiptImportAndReviewPanel(
    onConfirmAndSaveReceipt: (
        store: String,
        branch: String,
        folio: String,
        dateText: String,
        globalDiscountClp: Int,
        items: List<EditableReceiptItem>
    ) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pdfImporter = remember { PdfReceiptOcrImporter(context) }

    var storeName by remember { mutableStateOf("Lider") }
    var branchName by remember { mutableStateOf("") }
    var folioNumber by remember { mutableStateOf("") }
    var dateText by remember { mutableStateOf("") }
    var globalDiscountClp by remember { mutableStateOf(0) }
    var statusText by remember { mutableStateOf("Selecciona una boleta PDF para extraer sus productos automáticamente.") }
    val editableItems = remember { mutableStateListOf<EditableReceiptItem>() }

    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            statusText = "Leyendo páginas del PDF y aplicando OCR Lider..."
            scope.launch {
                val res = pdfImporter.extractReceiptFromPdfUri(uri)
                res.onSuccess { parsed ->
                    storeName = parsed.storeName
                    branchName = parsed.branchName
                    folioNumber = parsed.folioNumber
                    dateText = parsed.dateText
                    globalDiscountClp = parsed.globalDiscountClp
                    editableItems.clear()
                    parsed.items.forEach { item: ParsedLiderReceiptItem ->
                        editableItems.add(
                            EditableReceiptItem(
                                description = item.description,
                                quantity = item.quantity,
                                unitPriceClp = item.unitPriceClp,
                                discountClp = item.discountClp,
                                barcodeEan = item.barcodeEan,
                                discountLabel = item.discountLabel
                            )
                        )
                    }
                    statusText = if (editableItems.isEmpty()) {
                        "No se detectaron líneas automáticas en el PDF. Puedes agregar líneas manualmente abajo."
                    } else {
                        "Se detectaron ${editableItems.size} productos. Revisa o edita cualquier error de OCR antes de guardar."
                    }
                }.onFailure { err ->
                    statusText = err.message ?: "No se pudo leer el PDF."
                }
            }
        }
    }

    var isMetaMinimized by remember { mutableStateOf(false) }
    var isItemsMinimized by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Button(
            onClick = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Importar Boleta PDF (Extracción Automática OCR)")
        }
        Text(statusText, style = MaterialTheme.typography.bodySmall)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Datos de la Boleta (Tienda, Folio, Fecha)", fontWeight = FontWeight.SemiBold)
            TextButton(onClick = { isMetaMinimized = !isMetaMinimized }) {
                Text(if (isMetaMinimized) "Mostrar" else "Minimizar")
            }
        }
        if (!isMetaMinimized) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = storeName, onValueChange = { storeName = it }, label = { Text("Tienda") }, modifier = Modifier.weight(1f))
                OutlinedTextField(value = folioNumber, onValueChange = { folioNumber = it }, label = { Text("Folio") }, modifier = Modifier.weight(1f))
            }
            OutlinedTextField(
                value = dateText,
                onValueChange = { dateText = it },
                label = { Text("Fecha (DD/MM/AAAA)") },
                placeholder = { Text("Ej: 19/11/2026") },
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (editableItems.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Productos Detectados (${editableItems.size})", fontWeight = FontWeight.SemiBold)
                TextButton(onClick = { isItemsMinimized = !isItemsMinimized }) {
                    Text(if (isItemsMinimized) "Mostrar" else "Minimizar")
                }
            }
            if (!isItemsMinimized) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    editableItems.forEachIndexed { idx, item ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                OutlinedTextField(
                                    value = item.description,
                                    onValueChange = { newDesc -> editableItems[idx] = item.copy(description = newDesc) },
                                    label = { Text("Producto #${idx + 1}") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedTextField(
                                        value = item.quantity.toString(),
                                        onValueChange = { v -> editableItems[idx] = item.copy(quantity = v.filter { it.isDigit() }.toIntOrNull() ?: 1) },
                                        label = { Text("Cant.") },
                                        modifier = Modifier.weight(0.7f)
                                    )
                                    OutlinedTextField(
                                        value = item.unitPriceClp.toString(),
                                        onValueChange = { v -> editableItems[idx] = item.copy(unitPriceClp = v.filter { it.isDigit() }.toIntOrNull() ?: 0) },
                                        label = { Text("Precio ($)") },
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = if (item.discountClp > 0) item.discountClp.toString() else "",
                                        onValueChange = { v -> editableItems[idx] = item.copy(discountClp = v.filter { it.isDigit() }.toIntOrNull() ?: 0) },
                                        label = { Text("Desc. ($)") },
                                        modifier = Modifier.weight(0.9f)
                                    )
                                    TextButton(onClick = { editableItems.removeAt(idx) }) {
                                        Text("Quitar")
                                    }
                                }
                                if (item.discountClp > 0) {
                                    Text(
                                        text = "Descuento RF${item.discountLabel?.let { " ($it)" }.orEmpty()}: -\$${item.discountClp}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                val previewSpec = PriceCalculationUtils.derivePriceHistoryFromReceiptItem(
                                    quantity = item.quantity,
                                    unitPriceClp = item.unitPriceClp,
                                    discountClp = item.discountClp,
                                    discountLabel = item.discountLabel
                                )
                                if (previewSpec != null && item.description.isNotBlank()) {
                                    val previewMsg = when {
                                        previewSpec.promoMinQty != null && previewSpec.promoBundlePriceClp != null ->
                                            "🏷️ Historial: Oferta ${previewSpec.promoMinQty}x\$${previewSpec.promoBundlePriceClp} (unitario \$${previewSpec.capturedPriceClp})"
                                        previewSpec.isOffer && previewSpec.normalPriceClp != null ->
                                            "🏷️ Historial: Oferta \$${previewSpec.capturedPriceClp} (normal \$${previewSpec.normalPriceClp})"
                                        else ->
                                            "🏷️ Historial: \$${previewSpec.capturedPriceClp}"
                                    }
                                    Text(
                                        text = previewMsg,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = {
                editableItems.add(EditableReceiptItem("Nuevo Ítem", 1, 0))
            }) { Text("+ Agregar Línea") }

            if (editableItems.isNotEmpty()) {
                Button(
                    onClick = {
                        val normalizedDate = ReceiptDateUtils.normalizeDateText(dateText)
                        onConfirmAndSaveReceipt(
                            storeName,
                            branchName,
                            folioNumber,
                            normalizedDate,
                            globalDiscountClp,
                            editableItems.toList()
                        )
                        editableItems.clear()
                        branchName = ""
                        globalDiscountClp = 0
                        statusText = "Boleta guardada y enviada a sincronización con el servidor."
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Guardar y Subir al Servidor")
                }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}

// =========================================================================
// 3. VISOR 3D SEGURO (CLIC EN CUADROS AMARILLOS SIN CRASH)
// =========================================================================

@Composable
fun SafeClickableApartment3DCanvas(
    sectorsWithLocations: List<SectorWithLocations>,
    visibleInventory: List<InventoryDetailView>,
    viewerUserId: String = "",
    scale: Float = 38f,
    canvasHeight: Dp = 240.dp,
    onQuickAdjustQuantity: ((InventoryDetailView, Double) -> Unit)? = null,
    onEditStockItem: ((InventoryDetailView) -> Unit)? = null,
    onAddStockAtLocation: ((StorageLocationEntity) -> Unit)? = null
) {
    var yawDeg by remember { mutableFloatStateOf(38f) }
    var pitchDeg by remember { mutableFloatStateOf(26f) }

    // Lista mutable normal (no mutableStateListOf) para evitar mutar Snapshot State durante la fase de dibujo
    val projectedStorageCenters = remember { mutableListOf<Pair<StorageLocationEntity, Offset>>() }
    var selectedLocationDialog by remember { mutableStateOf<StorageLocationEntity?>(null) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(canvasHeight)
            .background(Color(0xFF101820))
            .pointerInput(sectorsWithLocations, scale) {
                detectTapGestures { tapOffset ->
                    val hit = projectedStorageCenters
                        .minByOrNull { (_, center) -> hypot(tapOffset.x - center.x, tapOffset.y - center.y) }
                    if (hit != null && hypot(tapOffset.x - hit.second.x, tapOffset.y - hit.second.y) <= 55f) {
                        selectedLocationDialog = hit.first
                    }
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    yawDeg = (yawDeg + dragAmount.x * 0.4f) % 360f
                    pitchDeg = (pitchDeg + dragAmount.y * 0.3f).coerceIn(10f, 75f)
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            projectedStorageCenters.clear()
            val cx = size.width / 2f
            val cy = size.height * 0.62f
            val yawRad = Math.toRadians(yawDeg.toDouble()).toFloat()
            val pitchRad = Math.toRadians(pitchDeg.toDouble()).toFloat()

            fun project(x: Float, y: Float, z: Float): Offset {
                val rx = x * cos(yawRad) - z * sin(yawRad)
                val rz = x * sin(yawRad) + z * cos(yawRad)
                return Offset(cx + rx * scale, cy - (y * cos(pitchRad) - rz * sin(pitchRad)) * scale)
            }

            fun drawBox(
                ox: Float,
                oy: Float,
                oz: Float,
                wx: Float,
                hy: Float,
                dz: Float,
                color: Color,
                stroke: Float,
                pivotX: Float = 0f,
                pivotZ: Float = 0f,
                rotRad: Float = 0f
            ) {
                val cosR = cos(rotRad)
                val sinR = sin(rotRad)
                fun projRotated(px: Float, py: Float, pz: Float): Offset {
                    if (rotRad == 0f) return project(px, py, pz)
                    val dx = px - pivotX
                    val dzOff = pz - pivotZ
                    val rx = pivotX + dx * cosR + dzOff * sinR
                    val rz = pivotZ - dx * sinR + dzOff * cosR
                    return project(rx, py, rz)
                }

                val v0 = projRotated(ox, oy, oz); val v1 = projRotated(ox + wx, oy, oz)
                val v2 = projRotated(ox + wx, oy, oz + dz); val v3 = projRotated(ox, oy, oz + dz)
                val v4 = projRotated(ox, oy + hy, oz); val v5 = projRotated(ox + wx, oy + hy, oz)
                val v6 = projRotated(ox + wx, oy + hy, oz + dz); val v7 = projRotated(ox, oy + hy, oz + dz)
                val path = Path().apply {
                    moveTo(v0.x, v0.y); lineTo(v1.x, v1.y); lineTo(v2.x, v2.y); lineTo(v3.x, v3.y); close()
                    moveTo(v4.x, v4.y); lineTo(v5.x, v5.y); lineTo(v6.x, v6.y); lineTo(v7.x, v7.y); close()
                    moveTo(v0.x, v0.y); lineTo(v4.x, v4.y); moveTo(v1.x, v1.y); lineTo(v5.x, v5.y)
                    moveTo(v2.x, v2.y); lineTo(v6.x, v6.y); moveTo(v3.x, v3.y); lineTo(v7.x, v7.y)
                }
                drawPath(path, color = color, style = Stroke(width = stroke))
            }

            sectorsWithLocations.forEach { group ->
                val s = group.sector
                val scx = s.posX + s.widthX / 2f
                val scz = s.posZ + s.depthZ / 2f
                val rotRad = Math.toRadians(s.rotYDeg.toDouble()).toFloat()
                val cosR = cos(rotRad)
                val sinR = sin(rotRad)

                drawBox(
                    s.posX, s.posY, s.posZ, s.widthX, s.heightY, s.depthZ,
                    Color(s.colorHex).copy(alpha = 0.7f), 2.5f,
                    pivotX = scx, pivotZ = scz, rotRad = rotRad
                )
                group.locations.forEach { loc ->
                    val lx = s.posX + loc.relX
                    val ly = s.posY + loc.relY
                    val lz = s.posZ + loc.relZ
                    drawBox(
                        lx, ly, lz, loc.boxWidth, loc.boxHeight, loc.boxDepth,
                        Color(0xFFFFD54F), 2.2f,
                        pivotX = scx, pivotZ = scz, rotRad = rotRad
                    )
                    val cxLocal = lx + loc.boxWidth / 2f
                    val cyLocal = ly + loc.boxHeight / 2f
                    val czLocal = lz + loc.boxDepth / 2f
                    val dx = cxLocal - scx
                    val dzOff = czLocal - scz
                    val center2D = project(
                        scx + dx * cosR + dzOff * sinR,
                        cyLocal,
                        scz - dx * sinR + dzOff * cosR
                    )
                    projectedStorageCenters.add(loc to center2D)

                    val itemsHere = visibleInventory.filter { it.location.locationId == loc.locationId }
                    if (itemsHere.isNotEmpty()) {
                        drawCircle(color = Color(0xFF00E676), radius = 6f, center = center2D)
                    }
                }
            }
        }

        Text(
            text = "Arrastra para rotar · Toca un cuadro amarillo para ver su stock (${visibleInventory.size} objetos)",
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.align(Alignment.BottomStart).padding(8.dp)
        )
    }

    selectedLocationDialog?.let { loc ->
        val itemsInside = visibleInventory.filter { it.location.locationId == loc.locationId }
        AlertDialog(
            onDismissRequest = { selectedLocationDialog = null },
            title = { Text(loc.name) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Compartimentos: ${loc.subCompartment.ifBlank { "General" }}", style = MaterialTheme.typography.bodySmall)
                    Text("Tipo: ${loc.storageType}", style = MaterialTheme.typography.labelSmall)
                    Spacer(modifier = Modifier.height(4.dp))
                    if (itemsInside.isEmpty()) {
                        Text("No hay objetos registrados en este almacenamiento.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        itemsInside.forEach { iv ->
                            val itemName = if (viewerUserId.isNotBlank()) iv.displayNameFor(viewerUserId) else iv.product.name
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "$itemName · Cant: ${formatStockQuantity(iv.inventory.currentQuantity)}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (onQuickAdjustQuantity != null || onEditStockItem != null) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            if (onQuickAdjustQuantity != null) {
                                                OutlinedButton(
                                                    onClick = {
                                                        onQuickAdjustQuantity(iv, (iv.inventory.currentQuantity - 1.0).coerceAtLeast(0.0))
                                                    }
                                                ) { Text("-1") }
                                                OutlinedButton(
                                                    onClick = {
                                                        onQuickAdjustQuantity(iv, iv.inventory.currentQuantity + 1.0)
                                                    }
                                                ) { Text("+1") }
                                            }
                                            if (onEditStockItem != null) {
                                                OutlinedButton(
                                                    onClick = {
                                                        selectedLocationDialog = null
                                                        onEditStockItem(iv)
                                                    }
                                                ) { Text("Editar") }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (onAddStockAtLocation != null) {
                    Button(
                        onClick = {
                            selectedLocationDialog = null
                            onAddStockAtLocation(loc)
                        }
                    ) {
                        Text("+ Agregar Aquí")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedLocationDialog = null }) { Text("Cerrar") }
            }
        )
    }
}
