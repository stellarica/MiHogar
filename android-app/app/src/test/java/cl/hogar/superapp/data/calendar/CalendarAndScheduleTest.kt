package cl.hogar.superapp.data.calendar

import cl.hogar.superapp.data.local.CalendarActivityEntity
import cl.hogar.superapp.data.local.CalendarDayOffEntity
import cl.hogar.superapp.data.local.CalendarTaskEntity
import cl.hogar.superapp.data.local.HouseholdChoreEntity
import cl.hogar.superapp.data.local.RequestScope
import cl.hogar.superapp.data.ocr_and_sync.OcrTextSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CalendarAndScheduleTest {

    @Test
    fun parsesUsachUniversitySchedulePdfAndAssignsPerBlockClassrooms() {
        val rawText = """
            HORARIO DE CLASES 2/2026 (*)
            1 10115-0 ANÁLISIS ESTADÍSTICO PARA INGENIERÍA E-1 T 4 L4W4V4
            2 10116-0 FUNDAMENTOS DE ECONOMÍA B-1 T 4 L2M2V2
            3 10127-0 ELECTRICIDAD Y MAGNETISMO PARA INGENIERÍA E-1 T 4 M4W5J4
            a. Horario de clases informativo del estudiante CINDER ARAYA SILVA para el Segundo Semestre 2026. Página 1 de 1
        """.trimIndent()

        val segments = listOf(
            // Cabeceras de días
            OcrTextSegment("LUNES", cx = 200f, cy = 300f, width = 60f, trueHeight = 14f, angleRad = 0f),
            OcrTextSegment("MARTES", cx = 320f, cy = 300f, width = 60f, trueHeight = 14f, angleRad = 0f),
            OcrTextSegment("MIÉRCOLES", cx = 440f, cy = 300f, width = 70f, trueHeight = 14f, angleRad = 0f),
            OcrTextSegment("JUEVES", cx = 560f, cy = 300f, width = 60f, trueHeight = 14f, angleRad = 0f),
            OcrTextSegment("VIERNES", cx = 680f, cy = 300f, width = 60f, trueHeight = 14f, angleRad = 0f),
            OcrTextSegment("SÁBADO", cx = 800f, cy = 300f, width = 60f, trueHeight = 14f, angleRad = 0f),
            // Filas de horas
            OcrTextSegment("08:15 - 09:35", cx = 90f, cy = 360f, width = 80f, trueHeight = 14f, angleRad = 0f),
            OcrTextSegment("09:50 - 11:10", cx = 90f, cy = 430f, width = 80f, trueHeight = 14f, angleRad = 0f),
            OcrTextSegment("13:45 - 15:05", cx = 90f, cy = 560f, width = 80f, trueHeight = 14f, angleRad = 0f),
            OcrTextSegment("15:20 - 16:40", cx = 90f, cy = 630f, width = 80f, trueHeight = 14f, angleRad = 0f),
            // Bloque 2: Lunes FIN674, Martes ED303, Viernes ED503
            OcrTextSegment("10116-0-B-1", cx = 202f, cy = 425f, width = 70f, trueHeight = 12f, angleRad = 0f),
            OcrTextSegment("Sala: FIN674", cx = 202f, cy = 442f, width = 70f, trueHeight = 12f, angleRad = 0f),
            OcrTextSegment("10116-0-B-1", cx = 320f, cy = 425f, width = 70f, trueHeight = 12f, angleRad = 0f),
            OcrTextSegment("Sala: ED303", cx = 320f, cy = 442f, width = 70f, trueHeight = 12f, angleRad = 0f),
            OcrTextSegment("10116-0-B-1", cx = 680f, cy = 425f, width = 70f, trueHeight = 12f, angleRad = 0f),
            OcrTextSegment("Sala: ED503", cx = 680f, cy = 442f, width = 70f, trueHeight = 12f, angleRad = 0f),
            // Bloque 4: Lunes/Miercoles/Viernes 10115 -> ED503, Martes/Jueves 10127 -> ED306
            OcrTextSegment("10115-0-E-1", cx = 200f, cy = 555f, width = 70f, trueHeight = 12f, angleRad = 0f),
            OcrTextSegment("Sala: ED503", cx = 200f, cy = 572f, width = 70f, trueHeight = 12f, angleRad = 0f),
            OcrTextSegment("10127-0-E-1", cx = 320f, cy = 555f, width = 70f, trueHeight = 12f, angleRad = 0f),
            OcrTextSegment("Sala: ED306", cx = 320f, cy = 572f, width = 70f, trueHeight = 12f, angleRad = 0f),
            OcrTextSegment("10115-0-E-1", cx = 440f, cy = 555f, width = 70f, trueHeight = 12f, angleRad = 0f),
            OcrTextSegment("Sala: ED503", cx = 440f, cy = 572f, width = 70f, trueHeight = 12f, angleRad = 0f),
            OcrTextSegment("10127-0-E-1", cx = 560f, cy = 555f, width = 70f, trueHeight = 12f, angleRad = 0f),
            OcrTextSegment("Sala: ED306", cx = 560f, cy = 572f, width = 70f, trueHeight = 12f, angleRad = 0f),
            OcrTextSegment("10115-0-E-1", cx = 680f, cy = 555f, width = 70f, trueHeight = 12f, angleRad = 0f),
            OcrTextSegment("Sala: ED503", cx = 680f, cy = 572f, width = 70f, trueHeight = 12f, angleRad = 0f),
            // Bloque 5 Miércoles: 10127 -> ED306
            OcrTextSegment("10127-0-E-1", cx = 440f, cy = 625f, width = 70f, trueHeight = 12f, angleRad = 0f),
            OcrTextSegment("Sala: ED306", cx = 440f, cy = 642f, width = 70f, trueHeight = 12f, angleRad = 0f)
        )

        val parsed = UniversitySchedulePdfParser.parse(segments, rawText)
        assertEquals("2/2026", parsed.semesterTitle)
        assertEquals("CINDER ARAYA SILVA", parsed.studentName)
        assertEquals(3, parsed.courses.size)

        val econ = parsed.courses.first { it.code == "10116-0" }
        assertEquals("FUNDAMENTOS DE ECONOMÍA", econ.courseName)
        assertEquals(3, econ.blocks.size)
        assertEquals("09:50", econ.blocks[0].startTime)
        assertEquals("11:10", econ.blocks[0].endTime)
        assertEquals("Sala: FIN674", econ.blocks.first { it.dayOfWeek == 1 }.location)
        assertEquals("Sala: ED303", econ.blocks.first { it.dayOfWeek == 2 }.location)
        assertEquals("Sala: ED503", econ.blocks.first { it.dayOfWeek == 5 }.location)

        val mag = parsed.courses.first { it.code == "10127-0" }
        assertEquals(3, mag.blocks.size)
        assertEquals("15:20", mag.blocks.first { it.dayOfWeek == 3 }.startTime)
        assertEquals("16:40", mag.blocks.first { it.dayOfWeek == 3 }.endTime)
        assertEquals("Sala: ED306", mag.blocks.first { it.dayOfWeek == 3 }.location)
    }

    @Test
    fun splitsWorkScheduleWithPerDayLunchAndAppliesFullAndPartialDaysOff() {
        val workShift = CalendarActivityEntity(
            activityId = 10L,
            ownerUserId = "user_admin",
            ownerName = "Cinder",
            title = "Turno Oficina",
            activityType = CalendarActivityType.WORK,
            visibilityScope = RequestScope.EVERYONE,
            isRecurringWeekly = true,
            startDateIso = "2026-11-01",
            endDateIso = "2026-12-31",
            blocksJson = CalendarJsonCodec.encodeBlocks(
                listOf(
                    ScheduleBlockSlot(1, "Turno Lunes", "09:00", "18:00", "Oficina Central"),
                    ScheduleBlockSlot(2, "Turno Martes", "09:00", "18:00", "Oficina Central"),
                    ScheduleBlockSlot(3, "Turno Miércoles", "09:00", "18:00", "Oficina Central")
                )
            ),
            lunchBreaksJson = CalendarJsonCodec.encodeLunchBreaks(
                listOf(
                    DayLunchBreak(1, "13:00", "14:00"),
                    DayLunchBreak(2, "12:30", "13:15"), // Martes distinto al Lunes
                    DayLunchBreak(3, "13:00", "14:00")
                )
            )
        )

        val tuesdayPartialOff = CalendarDayOffEntity(
            dayOffId = 20L,
            ownerUserId = "user_admin",
            ownerName = "Cinder",
            title = "Salir a las 12:00",
            startDateIso = "2026-11-24",
            endDateIso = "2026-11-24",
            isFullDay = false,
            startTimeText = "12:00",
            endTimeText = "23:59",
            targetActivityType = DayOffTargetType.WORK
        )

        val wednesdayFullOff = CalendarDayOffEntity(
            dayOffId = 21L,
            ownerUserId = "user_admin",
            ownerName = "Cinder",
            title = "Día Administrativo",
            startDateIso = "2026-11-25",
            endDateIso = "2026-11-25",
            isFullDay = true,
            targetActivityType = DayOffTargetType.WORK
        )

        // Lunes normal: 09:00-13:00, Almuerzo 13:00-14:00, 14:00-18:00
        val mondaySnap = CalendarScheduleEngine.buildDayTimeline(
            date = LocalDate.of(2026, 11, 23),
            viewerUserId = "user_admin",
            activities = listOf(workShift),
            daysOff = listOf(tuesdayPartialOff, wednesdayFullOff),
            tasks = emptyList(),
            chores = emptyList()
        )
        assertEquals(3, mondaySnap.timelineBlocks.size)
        assertEquals("09:00", mondaySnap.timelineBlocks[0].startTimeText)
        assertEquals("13:00", mondaySnap.timelineBlocks[0].endTimeText)
        assertTrue(mondaySnap.timelineBlocks[1].isLunchBreak)
        assertEquals("13:00", mondaySnap.timelineBlocks[1].startTimeText)
        assertEquals("14:00", mondaySnap.timelineBlocks[1].endTimeText)
        assertEquals("14:00", mondaySnap.timelineBlocks[2].startTimeText)
        assertEquals("18:00", mondaySnap.timelineBlocks[2].endTimeText)

        // Martes con permiso desde 12:00 hasta fin de jornada -> solo 09:00-12:00, almuerzo suspendido
        val tuesdaySnap = CalendarScheduleEngine.buildDayTimeline(
            date = LocalDate.of(2026, 11, 24),
            viewerUserId = "user_admin",
            activities = listOf(workShift),
            daysOff = listOf(tuesdayPartialOff, wednesdayFullOff),
            tasks = emptyList(),
            chores = emptyList()
        )
        assertEquals(1, tuesdaySnap.timelineBlocks.size)
        assertEquals("09:00", tuesdaySnap.timelineBlocks[0].startTimeText)
        assertEquals("12:00", tuesdaySnap.timelineBlocks[0].endTimeText)

        // Miércoles día libre completo -> trabajo suspendido por completo
        val wednesdaySnap = CalendarScheduleEngine.buildDayTimeline(
            date = LocalDate.of(2026, 11, 25),
            viewerUserId = "user_admin",
            activities = listOf(workShift),
            daysOff = listOf(tuesdayPartialOff, wednesdayFullOff),
            tasks = emptyList(),
            chores = emptyList()
        )
        assertTrue(wednesdaySnap.timelineBlocks.isEmpty())
        assertTrue(wednesdaySnap.suspendedTitles.contains("Turno Oficina"))
    }

    @Test
    fun earlyChoreCompletionShiftsNextDueDateAndRespectsAssignmentAndVisibility() {
        // Programado para Martes 2026-11-24 cada 3 días, pero hecho el Lunes 2026-11-23 -> próximo Jueves 2026-11-26
        val chore = HouseholdChoreEntity(
            choreId = 50L,
            title = "Sacar basura",
            scheduleMode = ChoreScheduleMode.EVERY_N_DAYS,
            repeatEveryDays = 3,
            nextDueDateIso = "2026-11-24",
            assignedUserId = "user_2",
            assignedUserName = "Familiar",
            visibilityScope = RequestScope.EVERYONE,
            createdByUserId = "user_admin"
        )
        assertFalse(CalendarScheduleEngine.canUserCompleteChore(chore, "user_admin"))
        assertTrue(CalendarScheduleEngine.canUserCompleteChore(chore, "user_2"))

        val mondayCompletion = LocalDate.of(2026, 11, 23)
        val recalculatedNext = CalendarScheduleEngine.computeNextChoreDueDate(chore, mondayCompletion)
        assertEquals(LocalDate.of(2026, 11, 26), recalculatedNext) // Jueves

        // Actividad privada SELF solo visible para su dueño
        val privateEvent = CalendarActivityEntity(
            activityId = 60L,
            ownerUserId = "user_admin",
            title = "Cita Privada",
            visibilityScope = RequestScope.SELF,
            startDateIso = "2026-11-23",
            startTimeText = "19:00",
            endTimeText = "20:00"
        )
        val ownerSnap = CalendarScheduleEngine.buildDayTimeline(
            date = LocalDate.of(2026, 11, 23),
            viewerUserId = "user_admin",
            activities = listOf(privateEvent),
            daysOff = emptyList(),
            tasks = emptyList(),
            chores = emptyList()
        )
        val otherSnap = CalendarScheduleEngine.buildDayTimeline(
            date = LocalDate.of(2026, 11, 23),
            viewerUserId = "user_2",
            activities = listOf(privateEvent),
            daysOff = emptyList(),
            tasks = emptyList(),
            chores = emptyList()
        )
        assertNotNull(ownerSnap.timelineBlocks.firstOrNull())
        assertTrue(otherSnap.timelineBlocks.isEmpty())
    }
}
