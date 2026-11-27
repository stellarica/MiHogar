package cl.hogar.superapp.data.calendar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import cl.hogar.superapp.data.ocr_and_sync.OcrTextSegment
import cl.hogar.superapp.data.ocr_and_sync.ReceiptVisionTextReconstructor
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.roundToInt

data class ParsedScheduleCourse(
    val code: String,
    val coord: String,
    val courseName: String,
    val scheduleCode: String,
    val colorHex: Long,
    val blocks: List<ScheduleBlockSlot>
)

data class ParsedUniversitySchedule(
    val semesterTitle: String,
    val studentName: String,
    val courses: List<ParsedScheduleCourse>,
    val suggestedLunchStart: String = "12:45",
    val suggestedLunchEnd: String = "13:45"
)

object UsachBlockCatalog {
    val defaultBlockTimes: Map<Int, Pair<String, String>> = mapOf(
        1 to ("08:15" to "09:35"),
        2 to ("09:50" to "11:10"),
        3 to ("11:25" to "12:45"),
        4 to ("13:45" to "15:05"),
        5 to ("15:20" to "16:40"),
        6 to ("16:55" to "18:15"),
        7 to ("18:45" to "20:05"),
        8 to ("20:05" to "21:25"),
        9 to ("21:25" to "22:45")
    )

    val dayLetterToDayOfWeek: Map<Char, Int> = mapOf(
        'L' to 1,
        'M' to 2,
        'W' to 3,
        'J' to 4,
        'V' to 5,
        'S' to 6,
        'D' to 7
    )

    val dayOfWeekShortLabel: Map<Int, String> = mapOf(
        1 to "L",
        2 to "M",
        3 to "W",
        4 to "J",
        5 to "V",
        6 to "S",
        7 to "D"
    )

    val dayOfWeekNames: Map<Int, String> = mapOf(
        1 to "Lunes",
        2 to "Martes",
        3 to "Miércoles",
        4 to "Jueves",
        5 to "Viernes",
        6 to "Sábado",
        7 to "Domingo"
    )

    val courseColors: List<Long> = listOf(
        0xFF38BDF8,
        0xFFA78BFA,
        0xFF34D399,
        0xFFFBBF24,
        0xFFF472B6,
        0xFFFB7185,
        0xFF60A5FA
    )
}

object UniversitySchedulePdfParser {

    private val semesterRegex = Regex("""HORARIO\s+DE\s+CLASES\s+(\d+/\d{4})""", RegexOption.IGNORE_CASE)
    private val courseTableRowRegex = Regex(
        """^\s*(?:\d+\s+)?(\d{4,6}-\d)\s+(.+?)\s+([A-Z]-\d+)\s+[TL]\s+\d+\s+([LMWJVSD]\d+(?:[LMWJVSD]\d+)*)\b""",
        RegexOption.IGNORE_CASE
    )
    private val courseFallbackLineRegex = Regex(
        """\b(\d{4,6}-\d)\s+(.+?)\s+([A-Z]-\d)\b.*?\b([LMWJVSD]\d(?:[LMWJVSD]\d)*)\b""",
        RegexOption.IGNORE_CASE
    )
    private val horarioPairRegex = Regex("""([LMWJVSD])(\d+)""", RegexOption.IGNORE_CASE)
    private val gridCourseCodeRegex = Regex("""\b(\d{4,6}-\d)(?:-([A-Z]-\d))?\b""", RegexOption.IGNORE_CASE)
    private val salaRegex = Regex("""Sala\s*[:;.]?\s*([A-Z0-9-]{2,15})""", RegexOption.IGNORE_CASE)
    private val timeRangeRegex = Regex("""\b(\d{2}:\d{2})\s*[-–]\s*(\d{2}:\d{2})\b""")

    private val dayHeaderTokens: List<Pair<Regex, Int>> = listOf(
        Regex("""^LUNES$""", RegexOption.IGNORE_CASE) to 1,
        Regex("""^MARTES$""", RegexOption.IGNORE_CASE) to 2,
        Regex("""^MI[EÉ]RCOLES$""", RegexOption.IGNORE_CASE) to 3,
        Regex("""^JUEVES$""", RegexOption.IGNORE_CASE) to 4,
        Regex("""^VIERNES$""", RegexOption.IGNORE_CASE) to 5,
        Regex("""^S[AÁ]BADO$""", RegexOption.IGNORE_CASE) to 6
    )

    fun parse(
        segments: List<OcrTextSegment>,
        rawReconstructedText: String
    ): ParsedUniversitySchedule {
        val semester = semesterRegex.find(rawReconstructedText)?.groupValues?.get(1) ?: "Semestre Actual"
        val studentName = Regex("""del\s+estudiante\s+([A-ZÁÉÍÓÚÑ\s]{4,50})\s+para""", RegexOption.IGNORE_CASE)
            .find(rawReconstructedText)?.groupValues?.get(1)?.trim().orEmpty()

        val blockTimes = UsachBlockCatalog.defaultBlockTimes.toMutableMap()
        val roomByCourseDayBlock = mutableMapOf<Triple<String, Int, Int>, String>()

        if (segments.isNotEmpty()) {
            val dayColumns = mutableMapOf<Int, Float>()
            for (seg in segments) {
                val clean = seg.text.trim()
                for ((rx, dow) in dayHeaderTokens) {
                    if (rx.matches(clean) && !dayColumns.containsKey(dow)) {
                        dayColumns[dow] = seg.cx
                    }
                }
            }

            // Detectar filas de horas en la grilla y mapearlas a sus bloques
            val timeRows = mutableListOf<Pair<Float, Int>>()
            for (seg in segments) {
                val m = timeRangeRegex.find(seg.text) ?: continue
                val startT = m.groupValues[1]
                val endT = m.groupValues[2]
                val matchedBlock = UsachBlockCatalog.defaultBlockTimes.entries.firstOrNull {
                    it.value.first == startT
                }?.key
                if (matchedBlock != null) {
                    blockTimes[matchedBlock] = startT to endT
                    timeRows.add(seg.cy to matchedBlock)
                }
            }

            // Estimar columnas de días faltantes si algún encabezado salió pegado en una sola línea
            val lunesX = dayColumns[1]
            val sabadoX = dayColumns[6]
            if (dayColumns.size in 2..5 && lunesX != null && sabadoX != null && sabadoX > lunesX) {
                val step = (sabadoX - lunesX) / 5f
                for (dow in 1..6) {
                    dayColumns.putIfAbsent(dow, lunesX + (dow - 1) * step)
                }
            }

            if (dayColumns.isNotEmpty() && timeRows.isNotEmpty()) {
                val cellCodeSegments = segments.filter { gridCourseCodeRegex.containsMatchIn(it.text) }
                    .filter { seg ->
                        val minTimeY = timeRows.minOfOrNull { it.first } ?: Float.MAX_VALUE
                        seg.cy >= minTimeY - 40f
                    }
                val salaSegments = segments.filter { salaRegex.containsMatchIn(it.text) }

                for (codeSeg in cellCodeSegments) {
                    val codeMatch = gridCourseCodeRegex.find(codeSeg.text) ?: continue
                    val baseCode = codeMatch.groupValues[1]
                    val nearestDay = dayColumns.minByOrNull { abs(it.value - codeSeg.cx) }?.key ?: continue
                    val nearestBlock = timeRows.minByOrNull { abs(it.first - codeSeg.cy) }?.second ?: continue

                    val inlineSala = salaRegex.find(codeSeg.text)?.groupValues?.get(1)?.trim()
                    val nearbySala = if (!inlineSala.isNullOrBlank()) {
                        inlineSala
                    } else {
                        salaSegments
                            .filter { s -> abs(s.cx - codeSeg.cx) < 85f && s.cy >= codeSeg.cy - 20f && s.cy <= codeSeg.cy + 65f }
                            .minByOrNull { s -> abs(s.cy - codeSeg.cy) + abs(s.cx - codeSeg.cx) }
                            ?.let { salaRegex.find(it.text)?.groupValues?.get(1)?.trim() }
                    }
                    if (!nearbySala.isNullOrBlank()) {
                        roomByCourseDayBlock[Triple(baseCode, nearestDay, nearestBlock)] = "Sala: $nearbySala"
                    }
                }
            }
        }

        // Extraer asignaturas de la tabla superior ("Nº CODIGO NOMBRE ASIGNATURA COORD TIPO TEL HORARIO")
        data class RawCourse(val code: String, val name: String, val coord: String, val horario: String)
        val rawCourses = mutableListOf<RawCourse>()
        val seenCodes = mutableSetOf<String>()

        for (line in rawReconstructedText.lines()) {
            val cleanLine = line.trim().replace(Regex("""\s+"""), " ")
            val m = courseTableRowRegex.find(cleanLine) ?: courseFallbackLineRegex.find(cleanLine) ?: continue
            val code = m.groupValues[1].trim()
            val name = m.groupValues[2].trim()
            val coord = m.groupValues[3].trim().uppercase()
            val horario = m.groupValues[4].trim().uppercase()
            if (seenCodes.add("$code|$coord")) {
                rawCourses.add(RawCourse(code, name, coord, horario))
            }
        }

        // Fallback por si el OCR separó los pares de columnas o la tabla superior no apareció
        if (rawCourses.isEmpty()) {
            val allCodesInGrid = gridCourseCodeRegex.findAll(rawReconstructedText)
                .map { it.groupValues[1] }
                .distinct()
                .toList()
            for ((idx, code) in allCodesInGrid.withIndex()) {
                val pairs = roomByCourseDayBlock.keys.filter { it.first == code }
                if (pairs.isNotEmpty()) {
                    val horario = pairs.sortedWith(compareBy({ it.second }, { it.third }))
                        .joinToString("") { (c, dow, blk) ->
                            val dChar = UsachBlockCatalog.dayOfWeekShortLabel[dow] ?: "L"
                            "$dChar$blk"
                        }
                    rawCourses.add(RawCourse(code, "Asignatura $code", "A-${idx + 1}", horario))
                }
            }
        }

        val parsedCourses = rawCourses.mapIndexed { idx, rc ->
            val slots = horarioPairRegex.findAll(rc.horario).mapNotNull { pm ->
                val dayChar = pm.groupValues[1].uppercase().firstOrNull() ?: return@mapNotNull null
                val dayOfWeek = UsachBlockCatalog.dayLetterToDayOfWeek[dayChar] ?: return@mapNotNull null
                val blockNum = pm.groupValues[2].toIntOrNull() ?: return@mapNotNull null
                val (startTime, endTime) = blockTimes[blockNum] ?: ("08:00" to "09:30")
                val room = roomByCourseDayBlock[Triple(rc.code, dayOfWeek, blockNum)].orEmpty()
                ScheduleBlockSlot(
                    dayOfWeek = dayOfWeek,
                    blockLabel = "Bloque $blockNum (${dayChar}$blockNum)",
                    startTime = startTime,
                    endTime = endTime,
                    location = room
                )
            }.sortedWith(compareBy({ it.dayOfWeek }, { it.startTime })).toList()

            ParsedScheduleCourse(
                code = rc.code,
                coord = rc.coord,
                courseName = rc.name,
                scheduleCode = rc.horario,
                colorHex = UsachBlockCatalog.courseColors[idx % UsachBlockCatalog.courseColors.size],
                blocks = slots
            )
        }

        return ParsedUniversitySchedule(
            semesterTitle = semester,
            studentName = studentName,
            courses = parsedCourses
        )
    }
}

class SchedulePdfOcrImporter(private val context: Context) {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    suspend fun extractScheduleFromPdfUri(pdfUri: Uri): Result<ParsedUniversitySchedule> = withContext(Dispatchers.IO) {
        try {
            val pfd = context.contentResolver.openFileDescriptor(pdfUri, "r")
                ?: return@withContext Result.failure(IllegalArgumentException("No se pudo abrir el archivo PDF."))

            val allSegments = mutableListOf<OcrTextSegment>()
            val textBuilder = StringBuilder()

            pfd.use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    var yOffset = 0f
                    for (pageIndex in 0 until renderer.pageCount) {
                        renderer.openPage(pageIndex).use { page ->
                            val pageW = page.width.coerceAtLeast(1)
                            val pageH = page.height.coerceAtLeast(1)
                            val targetScale = maxOf(2.5f, 1800f / pageW)
                                .coerceAtMost(3200f / maxOf(pageW, pageH))
                            val bmpW = (pageW * targetScale).roundToInt().coerceAtLeast(1)
                            val bmpH = (pageH * targetScale).roundToInt().coerceAtLeast(1)

                            val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(android.graphics.Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)

                            val vision = recognizeVisionText(bitmap)
                            if (vision != null) {
                                val pageSegs = ReceiptVisionTextReconstructor.toSegments(vision)
                                    .map { it.copy(cy = it.cy + yOffset) }
                                allSegments.addAll(pageSegs)
                                textBuilder.appendLine(ReceiptVisionTextReconstructor.reconstructLines(vision))
                            }
                            yOffset += bmpH + 100f
                            bitmap.recycle()
                        }
                    }
                }
            }

            val parsed = UniversitySchedulePdfParser.parse(allSegments, textBuilder.toString())
            Result.success(parsed)
        } catch (e: Exception) {
            Result.failure(RuntimeException("Error leyendo horario PDF: ${e.localizedMessage}"))
        }
    }

    private suspend fun recognizeVisionText(bitmap: Bitmap): Text? = suspendCancellableCoroutine { cont ->
        val image = InputImage.fromBitmap(bitmap, 0)
        recognizer.process(image)
            .addOnSuccessListener { visionText -> cont.resume(visionText) }
            .addOnFailureListener { cont.resume(null) }
    }
}
