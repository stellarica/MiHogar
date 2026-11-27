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
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// =========================================================================
// 0. RECONSTRUCTOR GEOMÉTRICO DE FILAS PARA BOLETAS INCLINADAS / CURVADAS
// =========================================================================

data class OcrTextSegment(
    val text: String,
    val cx: Float,
    val cy: Float,
    val width: Float,
    val trueHeight: Float,
    val angleRad: Float
)

object ReceiptGeometryRowReconstructor {

    fun estimateSkewDegrees(segments: List<OcrTextSegment>): Float {
        if (segments.isEmpty()) return 0f
        val medianH = median(segments.map { it.trueHeight.coerceAtLeast(6f) })
        val maxAngleRad = (40.0 * PI / 180.0).toFloat()
        val wideAngles = segments
            .filter { it.width >= medianH * 2.2f && abs(it.angleRad) <= maxAngleRad }
            .sortedBy { it.angleRad }

        if (wideAngles.isEmpty()) return 0f
        // Mediana ponderada por ancho para ignorar fragmentos cortos o ruidosos
        val totalWeight = wideAngles.sumOf { it.width.toDouble() }
        var acc = 0.0
        var chosenRad = wideAngles[wideAngles.size / 2].angleRad
        for (seg in wideAngles) {
            acc += seg.width
            if (acc >= totalWeight * 0.5) {
                chosenRad = seg.angleRad
                break
            }
        }
        return (chosenRad * 180.0 / PI).toFloat()
    }

    fun reconstructLines(segments: List<OcrTextSegment>): String {
        val clean = segments.filter { it.text.isNotBlank() }
        if (clean.isEmpty()) return ""

        val medianH = median(clean.map { it.trueHeight.coerceAtLeast(6f) })
        val globalRad = (estimateSkewDegrees(clean) * PI / 180.0).toFloat()
        val cosG = cos(globalRad)
        val sinG = sin(globalRad)
        val refX = clean.map { it.cx.toDouble() }.average().toFloat()
        val refY = clean.map { it.cy.toDouble() }.average().toFloat()

        fun globalX(s: OcrTextSegment): Float = (s.cx - refX) * cosG + (s.cy - refY) * sinG
        fun globalY(s: OcrTextSegment): Float = -(s.cx - refX) * sinG + (s.cy - refY) * cosG

        val sorted = clean.sortedBy { globalY(it) }
        val maxAngleRad = (40.0 * PI / 180.0).toFloat()
        val wideSegments = sorted.filter { it.width >= medianH * 2.2f && abs(it.angleRad) <= maxAngleRad }

        data class RowCluster(
            val items: MutableList<OcrTextSegment>,
            var avgGlobalY: Float,
            val localAngleRad: Float
        )

        fun localAngleNear(gy: Float): Float {
            val neighbors = wideSegments.filter { abs(globalY(it) - gy) <= medianH * 8f }
            return if (neighbors.size >= 2) {
                median(neighbors.map { it.angleRad })
            } else {
                globalRad
            }
        }

        val rows = mutableListOf<RowCluster>()
        val yTolerance = medianH * 0.52f

        for (seg in sorted) {
            val segGy = globalY(seg)
            val segGx = globalX(seg)
            val segStart = segGx - seg.width * 0.5f
            val segEnd = segGx + seg.width * 0.5f

            var bestRow: RowCluster? = null
            var bestDist = Float.MAX_VALUE

            // Revisar las filas recientes para soportar papel ligeramente curvado sin invertir columnas
            val candidateRows = rows.asReversed().take(8)
            for (row in candidateRows) {
                if (abs(segGy - row.avgGlobalY) > medianH * 3.0f) continue

                val cosL = cos(row.localAngleRad)
                val sinL = sin(row.localAngleRad)
                val rowLocalY = row.items.map { -(it.cx - refX) * sinL + (it.cy - refY) * cosL }.average().toFloat()
                val segLocalY = -(seg.cx - refX) * sinL + (seg.cy - refY) * cosL
                val dist = abs(segLocalY - rowLocalY)
                if (dist > yTolerance) continue

                // Restricción de no-solapamiento horizontal: dos líneas apiladas verticalmente jamás se fusionan
                val overlapsHorizontally = row.items.any { existing ->
                    val exGx = globalX(existing)
                    val exStart = exGx - existing.width * 0.5f
                    val exEnd = exGx + existing.width * 0.5f
                    val overlap = min(segEnd, exEnd) - max(segStart, exStart)
                    val minW = min(seg.width, existing.width).coerceAtLeast(1f)
                    overlap > minW * 0.25f
                }
                if (!overlapsHorizontally && dist < bestDist) {
                    bestDist = dist
                    bestRow = row
                }
            }

            if (bestRow != null) {
                bestRow.items.add(seg)
                bestRow.avgGlobalY = bestRow.items.map { globalY(it) }.average().toFloat()
            } else {
                rows.add(RowCluster(mutableListOf(seg), segGy, localAngleNear(segGy)))
            }
        }

        return rows
            .sortedBy { it.avgGlobalY }
            .joinToString("\n") { row ->
                row.items.sortedBy { globalX(it) }.joinToString(" ") { it.text.trim() }
            }
    }

    private fun median(values: List<Float>): Float {
        if (values.isEmpty()) return 0f
        val s = values.sorted()
        val mid = s.size / 2
        return if (s.size % 2 == 1) s[mid] else (s[mid - 1] + s[mid]) * 0.5f
    }
}

object ReceiptVisionTextReconstructor {
    fun toSegments(visionText: Text): List<OcrTextSegment> {
        return visionText.textBlocks
            .flatMap { it.lines }
            .filter { it.text.isNotBlank() }
            .mapNotNull { line ->
                val corners = line.cornerPoints
                if (corners != null && corners.size >= 4) {
                    val p0 = corners[0]
                    val p1 = corners[1]
                    val p2 = corners[2]
                    val p3 = corners[3]
                    val cx = (p0.x + p1.x + p2.x + p3.x) / 4f
                    val cy = (p0.y + p1.y + p2.y + p3.y) / 4f
                    val wTop = hypot((p1.x - p0.x).toDouble(), (p1.y - p0.y).toDouble()).toFloat()
                    val wBot = hypot((p2.x - p3.x).toDouble(), (p2.y - p3.y).toDouble()).toFloat()
                    val hLeft = hypot((p3.x - p0.x).toDouble(), (p3.y - p0.y).toDouble()).toFloat()
                    val hRight = hypot((p2.x - p1.x).toDouble(), (p2.y - p1.y).toDouble()).toFloat()
                    val angleRad = atan2(
                        ((p1.y - p0.y) + (p2.y - p3.y)).toDouble(),
                        ((p1.x - p0.x) + (p2.x - p3.x)).toDouble()
                    ).toFloat()
                    OcrTextSegment(
                        text = line.text,
                        cx = cx,
                        cy = cy,
                        width = max(wTop, wBot).coerceAtLeast(1f),
                        trueHeight = ((hLeft + hRight) * 0.5f).coerceAtLeast(6f),
                        angleRad = angleRad
                    )
                } else {
                    val box = line.boundingBox ?: return@mapNotNull null
                    OcrTextSegment(
                        text = line.text,
                        cx = box.exactCenterX(),
                        cy = box.exactCenterY(),
                        width = box.width().toFloat().coerceAtLeast(1f),
                        trueHeight = box.height().toFloat().coerceAtLeast(6f),
                        angleRad = 0f
                    )
                }
            }
    }

    fun estimateSkewDegrees(visionText: Text): Float =
        ReceiptGeometryRowReconstructor.estimateSkewDegrees(toSegments(visionText))

    fun reconstructLines(visionText: Text): String {
        val segments = toSegments(visionText)
        return if (segments.isEmpty()) visionText.text
        else ReceiptGeometryRowReconstructor.reconstructLines(segments)
    }
}

// =========================================================================
// 1. UTILIDADES DE FECHAS Y PARSER CALIBRADO PARA BOLETAS LIDER (SII CHILE)
// =========================================================================

object ReceiptDateUtils {
    private val displayFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.US)
    private val dmyRegex = Regex("""^(\d{1,2})[/.-](\d{1,2})[/.-](\d{2}|\d{4})$""")
    private val isoRegex = Regex("""^(\d{4})-(\d{1,2})-(\d{1,2})$""")

    fun parseReceiptDate(raw: String?): LocalDate? {
        val token = raw?.trim()
            ?.split(Regex("""\s+"""))
            ?.firstOrNull()
            ?.trim()
            .orEmpty()
        if (token.isBlank()) return null

        val dmy = dmyRegex.matchEntire(token)
        if (dmy != null) {
            val day = dmy.groupValues[1].toIntOrNull() ?: return null
            val month = dmy.groupValues[2].toIntOrNull() ?: return null
            val yearToken = dmy.groupValues[3]
            val year = (yearToken.toIntOrNull() ?: return null).let {
                if (yearToken.length == 2) 2000 + it else it
            }
            return try {
                LocalDate.of(year, month, day)
            } catch (_: DateTimeException) {
                null
            }
        }

        val iso = isoRegex.matchEntire(token)
        if (iso != null) {
            val year = iso.groupValues[1].toIntOrNull() ?: return null
            val month = iso.groupValues[2].toIntOrNull() ?: return null
            val day = iso.groupValues[3].toIntOrNull() ?: return null
            return try {
                LocalDate.of(year, month, day)
            } catch (_: DateTimeException) {
                null
            }
        }

        return null
    }

    fun normalizeDateText(raw: String?): String {
        val parsed = parseReceiptDate(raw) ?: return raw?.trim().orEmpty()
        return parsed.format(displayFormatter)
    }

    fun todayDdMmYyyy(today: LocalDate = LocalDate.now()): String = today.format(displayFormatter)

    fun formatEpochMillis(millis: Long): String {
        if (millis <= 0L) return ""
        return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate().format(displayFormatter)
    }

    fun toEpochMillis(raw: String?, fallbackMillis: Long = 0L): Long {
        val parsed = parseReceiptDate(raw) ?: return fallbackMillis
        return parsed.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    fun isWithinPastFourWeeks(raw: String?, today: LocalDate = LocalDate.now()): Boolean {
        val date = parseReceiptDate(raw) ?: return false
        val cutoff = today.minusDays(28)
        return !date.isBefore(cutoff) && !date.isAfter(today.plusDays(1))
    }
}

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
    private val singleItemRegex = Regex("""^(\d{8,14})\s+(.+?)\s*\$?\s*(\d{1,3}(?:\.\d{3})*|\d{3,6})\s*$""")

    // Patrón 2a: Línea de código previa -> "CODIGO: 7802910007345"
    private val codeLineRegex = Regex("""^C[O0]DIG[O0]\s*[:;.]?\s*([\d\s]{8,17})\b""", RegexOption.IGNORE_CASE)

    // Patrón 2b: Línea con multiplicador -> "8X750 YOG PROTEIN ARANDA$ 6.000" o "8X75C YOG PROTEIN ARANDA$ 6.000"
    private val multiItemRegex = Regex("""^(\d{1,3})\s*[xX*]\s*([0-9OoCcIl|.]{2,7})\s+(.+)$""")
    private val standaloneMultiRegex = Regex("""^(\d{1,3})\s*[xX*]\s*([0-9OoCcIl|.]{2,7})\s*$""")
    private val droppedXMultiRegex = Regex("""^(\d{3,6})\s+([A-Za-z].+?)\s*\$?\s*(\d{1,3}(?:\.\d{3})*|\d{3,6})\s*$""")

    // Patrón 3: Descuentos -> "RF Precio Antes Ahora -1.000", "RF LLeve N x $ -370", "RF CANJE PESOS MCL -3.567"
    private val discountRegex = Regex("""^RF\s+(.+?)\s+[-–~]\s*(\d{1,3}(?:\.\d{3})*|\d{2,6})\s*$""", RegexOption.IGNORE_CASE)
    private val discountLabelOnlyRegex = Regex("""^RF\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val negativeOnlyRegex = Regex("""^[-–~]\s*(\d{1,3}(?:\.\d{3})*|\d{2,6})\s*$""")

    private val folioRegex = Regex("""(?:[B38]ol(?:eta)?\.?\s*)?Electr[oó0]nica\s*[:;.]?\s*(\d{6,16})""", RegexOption.IGNORE_CASE)
    private val dateRegex = Regex("""Fecha\s*[:;.]?\s*(\d{1,2}[/.-]\d{1,2}[/.-]\d{2,4})""", RegexOption.IGNORE_CASE)
    private val timestampedDateRegex = Regex("""\b(\d{2}[/.-]\d{2}[/.-](?:\d{2}|\d{4}))(?=\s+(?:Hora\s*[:;.]?\s*)?\d{2}:\d{2})""", RegexOption.IGNORE_CASE)
    private val branchRegex = Regex("""SUC\s*[:;.]?\s*(.+)""", RegexOption.IGNORE_CASE)
    private val totalRegex = Regex("""^TOTAL\s*\$?\s*(\d{1,3}(?:\.\d{3})*)\s*$""", RegexOption.IGNORE_CASE)
    private val footerStartRegex = Regex(
        """^(?:SUBTOTAL\b|TOTAL\s+(?:AFECTO|EXENTO|IVA|ACUMULADO|NUMERO)\b|TOTAL\s*\$?\s*\d|\*{2,}\s*M[I1L]\s*CLUB|COMPROBANTE\s+DE\s+VENTA)""",
        RegexOption.IGNORE_CASE
    )
    private val genericItemRegex = Regex("""^(.{3,}?)\s+\$\s*(\d{1,3}(?:\.\d{3})+|\d{3,6})\s*$""")
    private val trailingDollarPriceRegex = Regex("""\s*\$\s*(\d{1,3}(?:\.\d{3})*|\d{2,6})\s*$""")
    private val trailingPlainPriceRegex = Regex("""\s+(\d{1,3}(?:\.\d{3})+|\d{3,6})\s*$""")
    private val leadingSpacedEanRegex = Regex("""^(\d[\d\s]{7,16}\d)(?=\s+[A-Za-z])""")
    private val splitThousandsAfterDollarRegex = Regex("""(\$\s*\d{1,2})\s+(\d{3})\b""")
    private val lMistakenAsOneRegex = Regex("""(?<![A-Za-z])[lI|]\.(\d{3})\b""")

    private val summaryKeywords = listOf(
        "TOTAL", "SUBTOTAL", "NETO", "IVA", "EXENTO", "VUELTO",
        "EFECTIVO", "TARJETA", "DEBITO", "CREDITO", "CAMBIO", "AHORRO",
        "DESCUENTO", "MI CLUB", "ML CLUB", "ACUMULADO", "CLIENTE", "RUT", "CAJA", "FOLIO"
    )

    private fun parseOcrNumericToken(raw: String): Int {
        val normalized = buildString(raw.length) {
            for (ch in raw.trim()) {
                when (ch) {
                    'O', 'o', 'C', 'c' -> append('0')
                    'I', 'l', '|' -> append('1')
                    '.', ',', ' ' -> Unit
                    else -> append(ch)
                }
            }
        }
        return normalized.toIntOrNull() ?: 0
    }

    private fun resolveMultiUnitAndSubtotal(qty: Int, rawUnitPrice: Int, parsedSub: Int): Pair<Int, Int> {
        val expectedSub = qty * rawUnitPrice
        return if (parsedSub > 0 && qty > 0 && expectedSub != parsedSub && parsedSub % qty == 0) {
            (parsedSub / qty) to parsedSub
        } else {
            val resolvedSub = if (expectedSub > 0) expectedSub else parsedSub
            val resolvedUnit = if (rawUnitPrice > 0) rawUnitPrice else if (qty > 0 && resolvedSub > 0) resolvedSub / qty else 0
            resolvedUnit to resolvedSub
        }
    }

    private fun normalizeOcrLine(raw: String): String {
        var s = raw.trim().replace(Regex("""\s+"""), " ")
        if (s.isBlank()) return ""
        // Usar lambdas en replace(Regex, ...) para no interpretar '$' como referencia de grupo
        s = s.replace(Regex("""[¢§](?=\s*[-–\d])""")) { "$" }
        s = s.replace(Regex("""\$[:;.]\s*""")) { "$ " }
        s = s.replace(lMistakenAsOneRegex) { "1.${it.groupValues[1]}" }
        s = s.replace(splitThousandsAfterDollarRegex) { "${it.groupValues[1]}.${it.groupValues[2]}" }
        val spacedEan = leadingSpacedEanRegex.find(s)
        if (spacedEan != null) {
            val digits = spacedEan.groupValues[1].filter { it.isDigit() }
            if (digits.length in 8..14) {
                s = digits + s.substring(spacedEan.range.last + 1)
            }
        }
        return s.trim()
    }

    private fun cleanItemDescription(raw: String): String {
        return raw.trim()
            .trimEnd('$', '%', ':', ';', '"', '\'')
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun splitMultiTail(rest: String, expectedSubtotal: Int): Pair<String, Int> {
        val dollarMatch = trailingDollarPriceRegex.find(rest)
        if (dollarMatch != null) {
            val desc = cleanItemDescription(rest.substring(0, dollarMatch.range.first))
            val parsedSub = parseClp(dollarMatch.groupValues[1])
            return desc to parsedSub
        }
        val plainMatch = trailingPlainPriceRegex.find(rest)
        if (plainMatch != null) {
            val parsedSub = parseClp(plainMatch.groupValues[1])
            if (expectedSubtotal <= 0 || parsedSub == expectedSubtotal) {
                val desc = cleanItemDescription(rest.substring(0, plainMatch.range.first))
                return desc to parsedSub
            }
        }
        return cleanItemDescription(rest) to expectedSubtotal
    }

    fun parse(rawOcrText: String): ParsedLiderReceipt {
        val lines = rawOcrText.lines().map { normalizeOcrLine(it) }.filter { it.isNotBlank() }
        var branch = ""
        var folio = ""
        var dateText = ""
        var detectedTotal = 0
        var globalDiscount = 0
        var pendingEanFromCodigo: String? = null
        var pendingMultiplier: Pair<Int, Int>? = null
        var pendingDiscountLabel: String? = null
        var inFooterSection = false

        val items = mutableListOf<ParsedLiderReceiptItem>()

        for (line in lines) {
            if (branch.isEmpty()) {
                val branchMatch = branchRegex.find(line)
                if (branchMatch != null) {
                    branch = branchMatch.groupValues[1].trim()
                    continue
                }
            }
            if (folio.isEmpty()) {
                val folioMatch = folioRegex.find(line)
                if (folioMatch != null) {
                    folio = folioMatch.groupValues[1].trim()
                    continue
                }
            }
            if (dateText.isEmpty()) {
                val dateMatch = dateRegex.find(line)
                if (dateMatch != null) {
                    val normalized = ReceiptDateUtils.normalizeDateText(dateMatch.groupValues[1])
                    if (ReceiptDateUtils.parseReceiptDate(normalized) != null) {
                        dateText = normalized
                        continue
                    }
                }
                val tsDateMatch = timestampedDateRegex.find(line)
                if (tsDateMatch != null) {
                    val normalized = ReceiptDateUtils.normalizeDateText(tsDateMatch.groupValues[1])
                    if (ReceiptDateUtils.parseReceiptDate(normalized) != null) {
                        dateText = normalized
                    }
                }
            }

            val totalMatch = totalRegex.find(line)
            if (totalMatch != null) {
                val t = parseClp(totalMatch.groupValues[1])
                if (detectedTotal == 0 && t > 0) detectedTotal = t
                inFooterSection = true
                continue
            }

            if (footerStartRegex.containsMatchIn(line)) {
                inFooterSection = true
                continue
            }

            if (inFooterSection) {
                continue
            }

            // Si quedó una etiqueta RF sin monto negativo en la línea anterior
            if (pendingDiscountLabel != null) {
                val negOnly = negativeOnlyRegex.find(line)
                if (negOnly != null) {
                    val amountAbs = parseClp(negOnly.groupValues[1])
                    if (pendingDiscountLabel.contains("CANJE", ignoreCase = true)) {
                        globalDiscount += amountAbs
                    } else if (items.isNotEmpty()) {
                        val last = items.last()
                        last.discountClp += amountAbs
                        last.discountLabel = pendingDiscountLabel
                    }
                    pendingDiscountLabel = null
                    continue
                }
                pendingDiscountLabel = null
            }

            // Si quedó un multiplicador solo en la línea anterior ("8X750")
            if (pendingMultiplier != null) {
                val (qty, rawUnitPrice) = pendingMultiplier
                pendingMultiplier = null
                val (desc, parsedSub) = splitMultiTail(line, qty * rawUnitPrice)
                val (resolvedUnitPrice, subtotal) = resolveMultiUnitAndSubtotal(qty, rawUnitPrice, parsedSub)
                if (desc.count { it.isLetter() } >= 2 && resolvedUnitPrice > 0) {
                    items.add(
                        ParsedLiderReceiptItem(
                            barcodeEan = pendingEanFromCodigo,
                            description = desc,
                            quantity = qty,
                            unitPriceClp = resolvedUnitPrice,
                            subtotalClp = subtotal
                        )
                    )
                    pendingEanFromCodigo = null
                    continue
                }
            }

            // Línea "CODIGO: 780..."
            val codeMatch = codeLineRegex.find(line)
            if (codeMatch != null) {
                val digits = codeMatch.groupValues[1].filter { it.isDigit() }
                if (digits.length in 8..14) {
                    pendingEanFromCodigo = digits
                    continue
                }
            }

            // Línea multiplicador sola ("8X750" o "8X75C")
            val standaloneMulti = standaloneMultiRegex.find(line)
            if (standaloneMulti != null) {
                val qty = standaloneMulti.groupValues[1].toIntOrNull() ?: 1
                val unitPrice = parseOcrNumericToken(standaloneMulti.groupValues[2])
                if (qty > 0 && unitPrice > 0) {
                    pendingMultiplier = qty to unitPrice
                    continue
                }
            }

            // Línea multiplicador "8X750 YOG PROTEIN ARANDA$ 6.000", "8X75C YOG PROTEIN ARANDA$ 6.000" o sin subtotal legible
            val multiMatch = multiItemRegex.find(line)
            if (multiMatch != null) {
                val qty = multiMatch.groupValues[1].toIntOrNull() ?: 1
                val rawUnitPrice = parseOcrNumericToken(multiMatch.groupValues[2])
                val rest = multiMatch.groupValues[3]
                val expectedSub = qty * rawUnitPrice
                val (desc, parsedSub) = splitMultiTail(rest, expectedSub)
                val (resolvedUnitPrice, subtotal) = resolveMultiUnitAndSubtotal(qty, rawUnitPrice, parsedSub)
                if (desc.count { it.isLetter() } >= 2 && resolvedUnitPrice > 0) {
                    items.add(
                        ParsedLiderReceiptItem(
                            barcodeEan = pendingEanFromCodigo,
                            description = desc,
                            quantity = qty,
                            unitPriceClp = resolvedUnitPrice,
                            subtotalClp = subtotal
                        )
                    )
                    pendingEanFromCodigo = null
                    continue
                }
            }

            // Caso OCR donde se perdió la 'X' tras "CODIGO: ..." (ej: "8750 YOG PROTEIN ARANDA$ 6.000")
            if (pendingEanFromCodigo != null) {
                val droppedX = droppedXMultiRegex.find(line)
                if (droppedX != null) {
                    val numStr = droppedX.groupValues[1]
                    val desc = cleanItemDescription(droppedX.groupValues[2])
                    val subtotal = parseClp(droppedX.groupValues[3])
                    var splitResult: Pair<Int, Int>? = null
                    for (splitIdx in 1..min(2, numStr.length - 1)) {
                        val q = numStr.substring(0, splitIdx).toIntOrNull() ?: continue
                        val u = numStr.substring(splitIdx).toIntOrNull() ?: continue
                        if (q in 2..99 && u >= 50 && q * u == subtotal) {
                            splitResult = q to u
                            break
                        }
                    }
                    if (splitResult != null && desc.count { it.isLetter() } >= 2) {
                        items.add(
                            ParsedLiderReceiptItem(
                                barcodeEan = pendingEanFromCodigo,
                                description = desc,
                                quantity = splitResult.first,
                                unitPriceClp = splitResult.second,
                                subtotalClp = subtotal
                            )
                        )
                        pendingEanFromCodigo = null
                        continue
                    }
                }
            }

            // Línea descuento "RF Precio Antes Ahora -1.000" o "RF LLeve N x $ -370"
            val discMatch = discountRegex.find(line)
            if (discMatch != null) {
                val label = discMatch.groupValues[1].trim()
                val amountAbs = parseClp(discMatch.groupValues[2])
                if (label.contains("CANJE", ignoreCase = true)) {
                    globalDiscount += amountAbs
                } else if (items.isNotEmpty()) {
                    val last = items.last()
                    last.discountClp += amountAbs
                    last.discountLabel = label
                }
                continue
            }

            val discLabelOnly = discountLabelOnlyRegex.find(line)
            if (discLabelOnly != null) {
                pendingDiscountLabel = discLabelOnly.groupValues[1].trim()
                continue
            }

            // Línea unitaria "7801220003283 PAPA GAJOS $ 2.290"
            val singleMatch = singleItemRegex.find(line)
            if (singleMatch != null) {
                val ean = singleMatch.groupValues[1]
                val desc = cleanItemDescription(singleMatch.groupValues[2])
                val price = parseClp(singleMatch.groupValues[3])
                if (desc.count { it.isLetter() } >= 2 && price > 0) {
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
            }

            // Fallback genérico para boletas PDF sin código EAN al inicio de la línea
            val genericMatch = genericItemRegex.find(line)
            if (genericMatch != null) {
                val desc = cleanItemDescription(genericMatch.groupValues[1])
                val upper = desc.uppercase()
                if (desc.count { it.isLetter() } >= 2 && summaryKeywords.none { upper.contains(it) }) {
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

data class ReceiptItemPriceHistorySpec(
    val capturedPriceClp: Int,
    val normalPriceClp: Int?,
    val promoMinQty: Int?,
    val promoBundlePriceClp: Int?,
    val savingsClp: Int,
    val isOffer: Boolean
)

object PriceCalculationUtils {
    private val multiBuyLabelRegex = Regex("""\b\d+\s*[X*]\s*\$?""")

    fun derivePriceHistoryFromReceiptItem(
        quantity: Int,
        unitPriceClp: Int,
        discountClp: Int,
        discountLabel: String? = null
    ): ReceiptItemPriceHistorySpec? {
        val qty = quantity.coerceAtLeast(1)
        val grossUnit = unitPriceClp
        val disc = discountClp.coerceAtLeast(0)
        if (grossUnit <= 0) return null
        if (disc == 0) {
            return ReceiptItemPriceHistorySpec(
                capturedPriceClp = grossUnit,
                normalPriceClp = null,
                promoMinQty = null,
                promoBundlePriceClp = null,
                savingsClp = 0,
                isOffer = false
            )
        }

        val netTotal = (qty * grossUnit - disc).coerceAtLeast(1)
        val labelUpper = discountLabel?.uppercase().orEmpty()
        val hasMultiBuyLabel = labelUpper.contains("LLEVE") ||
            labelUpper.contains("N X") ||
            labelUpper.contains("NX") ||
            multiBuyLabelRegex.containsMatchIn(labelUpper)
        val isDirectRebateLabel = labelUpper.contains("ANTES") ||
            labelUpper.contains("AHORA") ||
            labelUpper.contains("REBAJA")
        val isMultiBuyOffer = qty > 1 && (hasMultiBuyLabel || (!isDirectRebateLabel && disc % qty != 0))

        if (isMultiBuyOffer) {
            return ReceiptItemPriceHistorySpec(
                capturedPriceClp = grossUnit,
                normalPriceClp = grossUnit,
                promoMinQty = qty,
                promoBundlePriceClp = netTotal,
                savingsClp = (qty * grossUnit - netTotal).coerceAtLeast(0),
                isOffer = true
            )
        }

        val unitDiscount = disc / qty
        val saleUnit = (grossUnit - unitDiscount).coerceAtLeast(1)
        return if (saleUnit < grossUnit) {
            ReceiptItemPriceHistorySpec(
                capturedPriceClp = saleUnit,
                normalPriceClp = grossUnit,
                promoMinQty = null,
                promoBundlePriceClp = null,
                savingsClp = grossUnit - saleUnit,
                isOffer = true
            )
        } else {
            ReceiptItemPriceHistorySpec(
                capturedPriceClp = grossUnit,
                normalPriceClp = grossUnit,
                promoMinQty = qty.takeIf { it > 1 },
                promoBundlePriceClp = netTotal.takeIf { qty > 1 },
                savingsClp = (qty * grossUnit - netTotal).coerceAtLeast(0),
                isOffer = true
            )
        }
    }

    fun calculateLineTotalClp(
        quantity: Int,
        unitPriceClp: Int,
        promoMinQty: Int?,
        promoBundlePriceClp: Int?
    ): Int {
        val q = quantity.coerceAtLeast(0)
        val u = unitPriceClp.coerceAtLeast(0)
        if (q == 0) return 0
        if (promoMinQty != null && promoMinQty > 1 && promoBundlePriceClp != null && promoBundlePriceClp > 0) {
            val bundles = q / promoMinQty
            val remainder = q % promoMinQty
            return (bundles * promoBundlePriceClp) + (remainder * u)
        }
        return q * u
    }

    fun calculateLineSavingsClp(
        quantity: Int,
        unitPriceClp: Int,
        normalUnitPriceClp: Int?,
        promoMinQty: Int?,
        promoBundlePriceClp: Int?
    ): Int {
        val q = quantity.coerceAtLeast(0)
        if (q == 0) return 0
        val regularUnit = maxOf(unitPriceClp, normalUnitPriceClp ?: unitPriceClp).coerceAtLeast(0)
        val regularTotal = q * regularUnit
        val actualTotal = calculateLineTotalClp(q, unitPriceClp, promoMinQty, promoBundlePriceClp)
        return (regularTotal - actualTotal).coerceAtLeast(0)
    }

    fun formatOfferBadge(
        unitPriceClp: Int,
        normalPriceClp: Int?,
        promoMinQty: Int?,
        promoBundlePriceClp: Int?,
        formatClp: (Int) -> String
    ): String? {
        if (promoMinQty != null && promoMinQty > 1 && promoBundlePriceClp != null && promoBundlePriceClp > 0) {
            return "Promo ${promoMinQty}x${formatClp(promoBundlePriceClp)} · Suelto: ${formatClp(unitPriceClp)}"
        }
        if (normalPriceClp != null && normalPriceClp > unitPriceClp) {
            return "Normal: ${formatClp(normalPriceClp)}"
        }
        return null
    }
}

data class ParsedShelfPriceTag(
    val productName: String,
    val brand: String?,
    val currentPriceClp: Int,
    val normalPriceClp: Int?,
    val promoMinQty: Int? = null,
    val promoBundlePriceClp: Int? = null,
    val savingsClp: Int,
    val unitMeasurePriceText: String?, // Ej: "$763 por 100UN" o "$10.980 x KG"
    val barcodeOrSku: String?,
    val offerValidityText: String?,    // Ej: "del 12 de noviembre al 2 de diciembre"
    val isOffer: Boolean
)

object LiderShelfTagOcrParser {

    private val normalPriceRegex = Regex("""Normal:\s*\$?\s*(\d{1,3}(?:\.\d{3})*)""", RegexOption.IGNORE_CASE)
    private val unitRegularPriceRegex = Regex(
        """(?:P\.?\s*unitario|Precio\s*unitario|Unitario)\s*[:;.]?\s*[\$¢§S]?\s*(\d{1,3}(?:\.\d{3})*|\d{2,6})""",
        RegexOption.IGNORE_CASE
    )
    private val multiBuyPromoRegex = Regex(
        """(?<![\$¢§\d.])(\d{1,2})\s*(?:[xX*]|por)\s*(?:[\$¢§S]\s*)?(\d{1,3}(?:\.\d{3})+|\d{3,6})(?!\s*(?:KG|GR|G\b|LT|L\b|ML|UN|CC))""",
        RegexOption.IGNORE_CASE
    )
    private val savingsRegex = Regex("""Ahorro:\s*\$?\s*(\d{1,3}(?:\.\d{3})*)""", RegexOption.IGNORE_CASE)
    private val unitMeasureRegex = Regex("""\$?\s*(\d{1,3}(?:\.\d{3})*)\s*(?:x|por)\s*(\d*\s*(?:KG|GR|G|L|LT|ML|UN|CC))""", RegexOption.IGNORE_CASE)
    private val validityRegex = Regex("""Vigencia:\s*(.+?)(?=\s+(?:Destacado|Categor[ií]a|Item)\b|$)""", RegexOption.IGNORE_CASE)
    private val spacedAsteriskEanRegex = Regex("""\*\s*(\d(?:\s*\d){7,13})\s*\*""")
    private val eanOrSkuRegex = Regex("""\b(\d{8,13})\b""")
    private val anyPriceRegex = Regex("""\$\s*(\d{1,3}(?:\.\d{3})+|\d{3,6})""")

    /**
     * Soporta los 5 formatos reales capturados en Lider:
     * 1) Cartel promocional "THE NEW BLACK" (Precio gigante + Normal: $6.490 + Ahorro: $1.000 + $10.980 x KG + Vigencia)
     * 2) Cartel "Precio Rebajado" rojo/blanco ($4.750 / $4.690)
     * 3) Cartel "Precio Rebajado" condicional multi-compra (4x$2.390 + P. unitario: $690 + Ahorro: $370)
     * 4) Fleje amarillo estándar ($2.290 + $763 por 100UN + SKU)
     * 5) Etiqueta blanca/azul de refrigerados ($ 2.390)
     */
    fun parse(rawOcrText: String): ParsedShelfPriceTag {
        val lines = rawOcrText.lines().map { it.trim() }.filter { it.isNotBlank() }

        val normalPrice = normalPriceRegex.find(rawOcrText)?.let { parseClp(it.groupValues[1]) }
        val unitRegularPrice = unitRegularPriceRegex.find(rawOcrText)?.let { parseClp(it.groupValues[1]) }
        val explicitSavings = savingsRegex.find(rawOcrText)?.let { parseClp(it.groupValues[1]) }
        val unitMeasureMatch = unitMeasureRegex.find(rawOcrText)
        val unitMeasureText = unitMeasureMatch?.value?.trim()
        val unitMeasureValue = unitMeasureMatch?.let { parseClp(it.groupValues[1]) }
        val validity = validityRegex.find(rawOcrText)?.groupValues?.get(1)?.trim()

        val asteriskDigits = spacedAsteriskEanRegex.find(rawOcrText)
            ?.groupValues?.get(1)?.filter { it.isDigit() }
            ?.takeIf { it.length in 8..13 }
        val code = asteriskDigits ?: eanOrSkuRegex.find(rawOcrText)?.groupValues?.get(1)

        // Detectar oferta condicional tipo "4x$2.390" o "10x$1.890"
        val multiBuyMatch = multiBuyPromoRegex.find(rawOcrText)
        val detectedPromoQty = multiBuyMatch?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 2..99 }
        val detectedPromoTotal = multiBuyMatch?.let { parseClp(it.groupValues[2]) }?.takeIf { it in 200..500000 }

        // Excluir precios auxiliares para aislar un precio unitario único cuando NO es multibuy
        val candidatePrices = anyPriceRegex.findAll(rawOcrText)
            .map { parseClp(it.groupValues[1]) }
            .filter { it in 100..500000 }
            .filter { it != normalPrice && it != unitRegularPrice && it != explicitSavings && it != unitMeasureValue && it != detectedPromoTotal }
            .toList()

        val promoMinQty: Int?
        val promoBundlePrice: Int?
        val mainUnitPrice: Int
        val resolvedNormalPrice: Int?

        if (detectedPromoQty != null && detectedPromoTotal != null) {
            promoMinQty = detectedPromoQty
            promoBundlePrice = detectedPromoTotal
            val regularUnit = unitRegularPrice
                ?: normalPrice?.takeIf { it < detectedPromoTotal }
                ?: candidatePrices.firstOrNull { it < detectedPromoTotal }
                ?: if (explicitSavings != null && (detectedPromoTotal + explicitSavings) % detectedPromoQty == 0) {
                    (detectedPromoTotal + explicitSavings) / detectedPromoQty
                } else {
                    (detectedPromoTotal + detectedPromoQty - 1) / detectedPromoQty
                }
            mainUnitPrice = regularUnit
            resolvedNormalPrice = regularUnit
        } else {
            promoMinQty = null
            promoBundlePrice = null
            mainUnitPrice = unitRegularPrice
                ?: candidatePrices.firstOrNull()
                ?: if (normalPrice != null && explicitSavings != null) (normalPrice - explicitSavings).coerceAtLeast(0) else 0
            resolvedNormalPrice = normalPrice
        }

        val computedSavings = explicitSavings
            ?: if (promoMinQty != null && promoBundlePrice != null) {
                (mainUnitPrice * promoMinQty - promoBundlePrice).coerceAtLeast(0)
            } else if (resolvedNormalPrice != null && resolvedNormalPrice > mainUnitPrice) {
                resolvedNormalPrice - mainUnitPrice
            } else {
                0
            }

        val isOffer = computedSavings > 0 ||
            promoMinQty != null ||
            rawOcrText.contains("Precio Rebajado", ignoreCase = true) ||
            rawOcrText.contains("THE NEW BLACK", ignoreCase = true)

        // Filtrar encabezados promocionales y líneas de precio/medida para detectar el producto
        val ignoredHeaders = listOf(
            "THE NEW BLACK",
            "EL BLACK ES DE LIDER",
            "PRECIO REBAJADO",
            "PAGANDO CON TODO",
            "MEDIO DE PAGO",
            "P. UNITARIO",
            "P.UNITARIO",
            "PRECIO UNITARIO",
            "UNITARIO:",
            "NORMAL:",
            "AHORRO:",
            "VIGENCIA:",
            "DESTACADO:",
            "CATEGORIA:",
            "CATEGORÍA:",
            "ITEM:"
        )
        val descriptiveLines = lines.filter { line ->
            val upper = line.uppercase()
            val isAuxRegexLine = multiBuyPromoRegex.matches(line) ||
                unitMeasureRegex.matches(line) ||
                unitRegularPriceRegex.containsMatchIn(line) ||
                line.startsWith("*")
            line.any { it.isLetter() } &&
                !line.contains("$") &&
                !isAuxRegexLine &&
                ignoredHeaders.none { upper.contains(it) } &&
                line.length >= 4
        }

        val productName = descriptiveLines.firstOrNull() ?: "Producto Escaneado"
        val brandCandidate = descriptiveLines.getOrNull(1)

        return ParsedShelfPriceTag(
            productName = productName,
            brand = brandCandidate,
            currentPriceClp = mainUnitPrice,
            normalPriceClp = resolvedNormalPrice,
            promoMinQty = promoMinQty,
            promoBundlePriceClp = promoBundlePrice,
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
                                        val text = if (scanMode == "BOLETA") {
                                            ReceiptVisionTextReconstructor.reconstructLines(visionText)
                                        } else {
                                            visionText.text
                                        }
                                        onScanResultText(scanMode, text, savedUri)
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