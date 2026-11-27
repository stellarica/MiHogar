package cl.hogar.superapp.data.calendar

import cl.hogar.superapp.data.local.CalendarActivityEntity
import cl.hogar.superapp.data.local.CalendarDayOffEntity
import cl.hogar.superapp.data.local.CalendarTaskEntity
import cl.hogar.superapp.data.local.HouseholdChoreEntity
import cl.hogar.superapp.data.local.RequestScope
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

object CalendarActivityType {
    const val CLASS = "CLASS"
    const val WORK = "WORK"
    const val EVENT = "EVENT"
}

object DayOffTargetType {
    const val ALL = "ALL"
    const val WORK = "WORK"
    const val CLASS = "CLASS"
    const val EVENT = "EVENT"
    const val SPECIFIC = "SPECIFIC"
}

object ChoreScheduleMode {
    const val EVERY_N_DAYS = "EVERY_N_DAYS"
    const val WEEKLY_DAYS = "WEEKLY_DAYS"
    const val ONCE = "ONCE"
}

object TaskPriority {
    const val LOW = "LOW"
    const val NORMAL = "NORMAL"
    const val HIGH = "HIGH"
}

@Serializable
data class ScheduleBlockSlot(
    val dayOfWeek: Int, // 1 = Lun .. 7 = Dom
    val blockLabel: String = "",
    val startTime: String, // "HH:mm"
    val endTime: String,   // "HH:mm"
    val location: String = ""
)

@Serializable
data class DayLunchBreak(
    val dayOfWeek: Int, // 1 = Lun .. 7 = Dom
    val startTime: String, // "HH:mm"
    val endTime: String    // "HH:mm"
)

@Serializable
data class ChoreCompletionEntry(
    val doneByUserId: String,
    val doneByName: String,
    val doneAtMillis: Long,
    val doneDateText: String
)

object CalendarJsonCodec {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encodeBlocks(blocks: List<ScheduleBlockSlot>): String = json.encodeToString(blocks)
    fun decodeBlocks(raw: String): List<ScheduleBlockSlot> = runCatching {
        if (raw.isBlank() || raw == "[]") emptyList()
        else json.decodeFromString<List<ScheduleBlockSlot>>(raw)
    }.getOrDefault(emptyList())

    fun encodeLunchBreaks(breaks: List<DayLunchBreak>): String = json.encodeToString(breaks)
    fun decodeLunchBreaks(raw: String): List<DayLunchBreak> = runCatching {
        if (raw.isBlank() || raw == "[]") emptyList()
        else json.decodeFromString<List<DayLunchBreak>>(raw)
    }.getOrDefault(emptyList())

    fun encodeChoreHistory(entries: List<ChoreCompletionEntry>): String = json.encodeToString(entries)
    fun decodeChoreHistory(raw: String): List<ChoreCompletionEntry> = runCatching {
        if (raw.isBlank() || raw == "[]") emptyList()
        else json.decodeFromString<List<ChoreCompletionEntry>>(raw)
    }.getOrDefault(emptyList())
}

data class DayTimelineBlock(
    val sourceActivityId: Long,
    val title: String,
    val activityType: String,
    val ownerUserId: String,
    val ownerName: String,
    val visibilityScope: String,
    val colorHex: Long,
    val location: String,
    val blockLabel: String,
    val isAllDay: Boolean,
    val isLunchBreak: Boolean,
    val startMinutes: Int,
    val endMinutes: Int,
    val startTimeText: String,
    val endTimeText: String,
    val notes: String
)

data class ChoreDayOccurrence(
    val chore: HouseholdChoreEntity,
    val dueDateIso: String,
    val isCompletedOnThisDate: Boolean,
    val completionOnThisDate: ChoreCompletionEntry?
)

data class DayTimelineSnapshot(
    val date: LocalDate,
    val activeDaysOff: List<CalendarDayOffEntity>,
    val timelineBlocks: List<DayTimelineBlock>,
    val suspendedTitles: List<String>,
    val tasksForDay: List<CalendarTaskEntity>,
    val choresForDay: List<ChoreDayOccurrence>
)

object CalendarScheduleEngine {
    private val isoFormatter: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    fun parseIsoDate(raw: String?): LocalDate? {
        val clean = raw?.trim().orEmpty()
        if (clean.isBlank()) return null
        return runCatching { LocalDate.parse(clean, isoFormatter) }.getOrNull()
    }

    fun formatIsoDate(date: LocalDate): String = date.format(isoFormatter)

    fun parseTimeMinutes(raw: String?): Int? {
        val clean = raw?.trim().orEmpty()
        val match = Regex("""^(\d{1,2}):(\d{2})$""").matchEntire(clean) ?: return null
        val h = match.groupValues[1].toIntOrNull() ?: return null
        val m = match.groupValues[2].toIntOrNull() ?: return null
        if (h !in 0..24 || m !in 0..59) return null
        if (h == 24 && m > 0) return null
        return h * 60 + m
    }

    fun formatTimeMinutes(totalMinutes: Int): String {
        val clamped = totalMinutes.coerceIn(0, 24 * 60)
        val h = clamped / 60
        val m = clamped % 60
        return "%02d:%02d".format(h, m)
    }

    fun subtractInterval(start: Int, end: Int, cutStart: Int, cutEnd: Int): List<Pair<Int, Int>> {
        if (start >= end) return emptyList()
        if (cutEnd <= start || cutStart >= end) return listOf(start to end)
        val out = mutableListOf<Pair<Int, Int>>()
        if (cutStart > start) out.add(start to cutStart.coerceAtMost(end))
        if (cutEnd < end) out.add(cutEnd.coerceAtLeast(start) to end)
        return out.filter { it.first < it.second }
    }

    private fun dayOffAppliesToActivity(off: CalendarDayOffEntity, act: CalendarActivityEntity): Boolean {
        if (off.ownerUserId.isNotBlank() && act.ownerUserId.isNotBlank() && off.ownerUserId != act.ownerUserId) {
            return false
        }
        return when (off.targetActivityType) {
            DayOffTargetType.ALL -> true
            DayOffTargetType.WORK -> act.activityType == CalendarActivityType.WORK
            DayOffTargetType.CLASS -> act.activityType == CalendarActivityType.CLASS
            DayOffTargetType.EVENT -> act.activityType == CalendarActivityType.EVENT
            DayOffTargetType.SPECIFIC -> off.targetActivityId != null && off.targetActivityId == act.activityId
            else -> true
        }
    }

    private fun isDateInRange(date: LocalDate, startIso: String, endIso: String): Boolean {
        val s = parseIsoDate(startIso) ?: return false
        val e = parseIsoDate(endIso.ifBlank { startIso }) ?: s
        val minD = if (s.isAfter(e)) e else s
        val maxD = if (s.isAfter(e)) s else e
        return !date.isBefore(minD) && !date.isAfter(maxD)
    }

    fun canUserCompleteChore(chore: HouseholdChoreEntity, viewerUserId: String): Boolean {
        val assigned = chore.assignedUserId?.trim().orEmpty()
        return assigned.isBlank() || assigned == viewerUserId
    }

    fun computeNextChoreDueDate(chore: HouseholdChoreEntity, completedOnDate: LocalDate): LocalDate {
        return when (chore.scheduleMode) {
            ChoreScheduleMode.EVERY_N_DAYS -> {
                val interval = chore.repeatEveryDays.coerceAtLeast(1).toLong()
                completedOnDate.plusDays(interval)
            }
            ChoreScheduleMode.WEEKLY_DAYS -> {
                val weekdays = chore.daysOfWeekCsv.split(",")
                    .mapNotNull { it.trim().toIntOrNull() }
                    .filter { it in 1..7 }
                    .toSet()
                if (weekdays.isEmpty()) {
                    completedOnDate.plusDays(7)
                } else {
                    val currentDue = parseIsoDate(chore.nextDueDateIso) ?: completedOnDate
                    val baseDate = if (completedOnDate.isBefore(currentDue)) currentDue else completedOnDate
                    var candidate = baseDate.plusDays(1)
                    for (i in 0..14) {
                        if (weekdays.contains(candidate.dayOfWeek.value)) {
                            return candidate
                        }
                        candidate = candidate.plusDays(1)
                    }
                    baseDate.plusDays(7)
                }
            }
            else -> completedOnDate
        }
    }

    fun doesChoreOccurOnDate(chore: HouseholdChoreEntity, targetDate: LocalDate): Boolean {
        val due = parseIsoDate(chore.nextDueDateIso) ?: return false
        if (targetDate == due) return true
        if (targetDate.isBefore(due)) return false
        return when (chore.scheduleMode) {
            ChoreScheduleMode.EVERY_N_DAYS -> {
                val step = chore.repeatEveryDays.coerceAtLeast(1).toLong()
                val diff = ChronoUnit.DAYS.between(due, targetDate)
                diff >= 0L && diff % step == 0L
            }
            ChoreScheduleMode.WEEKLY_DAYS -> {
                val weekdays = chore.daysOfWeekCsv.split(",")
                    .mapNotNull { it.trim().toIntOrNull() }
                    .filter { it in 1..7 }
                    .toSet()
                weekdays.contains(targetDate.dayOfWeek.value)
            }
            else -> false
        }
    }

    fun buildDayTimeline(
        date: LocalDate,
        viewerUserId: String,
        personFilterUserId: String? = null,
        activities: List<CalendarActivityEntity>,
        daysOff: List<CalendarDayOffEntity>,
        tasks: List<CalendarTaskEntity>,
        chores: List<HouseholdChoreEntity>,
        today: LocalDate = LocalDate.now()
    ): DayTimelineSnapshot {
        val filterId = personFilterUserId?.takeIf { it.isNotBlank() }

        val visibleDaysOff = daysOff.filter { off ->
            !off.isDeleted &&
                (off.visibilityScope != RequestScope.SELF || off.ownerUserId == viewerUserId) &&
                (filterId == null || off.ownerUserId == filterId) &&
                isDateInRange(date, off.startDateIso, off.endDateIso)
        }

        val visibleActivities = activities.filter { act ->
            !act.isDeleted &&
                (act.visibilityScope != RequestScope.SELF || act.ownerUserId == viewerUserId) &&
                (filterId == null || act.ownerUserId == filterId)
        }

        val timelineBlocks = mutableListOf<DayTimelineBlock>()
        val suspendedTitles = linkedSetOf<String>()

        for (act in visibleActivities) {
            val matchingOffs = visibleDaysOff.filter { dayOffAppliesToActivity(it, act) }
            val hasFullDayOff = matchingOffs.any { it.isFullDay }

            data class RawSlot(val startMin: Int, val endMin: Int, val loc: String, val label: String, val allDay: Boolean)
            val rawSlots = mutableListOf<RawSlot>()

            if (act.isRecurringWeekly) {
                val startBound = parseIsoDate(act.startDateIso)
                val endBound = parseIsoDate(act.endDateIso)
                val inBounds = (startBound == null || !date.isBefore(startBound)) &&
                    (endBound == null || !date.isAfter(endBound))
                if (!inBounds) continue

                val blocks = CalendarJsonCodec.decodeBlocks(act.blocksJson)
                    .filter { it.dayOfWeek == date.dayOfWeek.value }
                if (blocks.isNotEmpty()) {
                    blocks.forEach { slot ->
                        val s = parseTimeMinutes(slot.startTime) ?: 0
                        val e = parseTimeMinutes(slot.endTime) ?: (s + 60)
                        if (e > s) {
                            rawSlots.add(
                                RawSlot(
                                    startMin = s,
                                    endMin = e,
                                    loc = slot.location.ifBlank { act.location },
                                    label = slot.blockLabel,
                                    allDay = false
                                )
                            )
                        }
                    }
                } else {
                    // Fallback si usó hora general sin bloques específicos
                    val s = parseTimeMinutes(act.startTimeText) ?: (8 * 60)
                    val e = parseTimeMinutes(act.endTimeText) ?: (17 * 60)
                    if (e > s) {
                        rawSlots.add(RawSlot(s, e, act.location, "", act.isAllDay))
                    }
                }
            } else if (isDateInRange(date, act.startDateIso, act.endDateIso)) {
                if (act.isAllDay) {
                    rawSlots.add(RawSlot(0, 24 * 60, act.location, "", true))
                } else {
                    val s = parseTimeMinutes(act.startTimeText) ?: 0
                    val e = parseTimeMinutes(act.endTimeText) ?: (s + 60)
                    if (e > s) {
                        rawSlots.add(RawSlot(s, e, act.location, "", false))
                    }
                }
            }

            if (rawSlots.isEmpty()) continue
            if (hasFullDayOff) {
                suspendedTitles.add(act.title)
                continue
            }

            val partialOffCuts = matchingOffs.mapNotNull { off ->
                val os = parseTimeMinutes(off.startTimeText)
                val oe = parseTimeMinutes(off.endTimeText) ?: (24 * 60)
                if (os != null && oe > os) os to oe else null
            }

            val dayLunch = if (act.activityType == CalendarActivityType.WORK || act.activityType == CalendarActivityType.CLASS) {
                CalendarJsonCodec.decodeLunchBreaks(act.lunchBreaksJson)
                    .firstOrNull { it.dayOfWeek == date.dayOfWeek.value }
                    ?.let { lb ->
                        val ls = parseTimeMinutes(lb.startTime)
                        val le = parseTimeMinutes(lb.endTime)
                        if (ls != null && le != null && le > ls) ls to le else null
                    }
            } else null

            for (slot in rawSlots) {
                var remainingIntervals = listOf(slot.startMin to slot.endMin)
                for ((cutS, cutE) in partialOffCuts) {
                    remainingIntervals = remainingIntervals.flatMap { (rs, re) ->
                        subtractInterval(rs, re, cutS, cutE)
                    }
                }
                if (remainingIntervals.isEmpty()) {
                    suspendedTitles.add(act.title)
                    continue
                }
                if (partialOffCuts.any { (cs, ce) -> cs < slot.endMin && ce > slot.startMin } &&
                    remainingIntervals.sumOf { it.second - it.first } < (slot.endMin - slot.startMin)
                ) {
                    suspendedTitles.add("${act.title} (parcial)")
                }

                // Evaluar almuerzo si aplica y no choca con un día libre parcial
                var emitLunchInterval: Pair<Int, Int>? = null
                if (dayLunch != null && !slot.allDay) {
                    val (ls, le) = dayLunch
                    val overlapsSlot = remainingIntervals.any { (rs, re) -> ls < re && le > rs }
                    if (overlapsSlot) {
                        var lunchParts = listOf(ls to le)
                        for ((cutS, cutE) in partialOffCuts) {
                            lunchParts = lunchParts.flatMap { (a, b) -> subtractInterval(a, b, cutS, cutE) }
                        }
                        emitLunchInterval = lunchParts.firstOrNull()
                        remainingIntervals = remainingIntervals.flatMap { (rs, re) ->
                            subtractInterval(rs, re, ls, le)
                        }
                    }
                }

                remainingIntervals.forEach { (rs, re) ->
                    timelineBlocks.add(
                        DayTimelineBlock(
                            sourceActivityId = act.activityId,
                            title = act.title,
                            activityType = act.activityType,
                            ownerUserId = act.ownerUserId,
                            ownerName = act.ownerName,
                            visibilityScope = act.visibilityScope,
                            colorHex = act.colorHex,
                            location = slot.loc,
                            blockLabel = slot.label,
                            isAllDay = slot.allDay,
                            isLunchBreak = false,
                            startMinutes = rs,
                            endMinutes = re,
                            startTimeText = if (slot.allDay) "Todo el día" else formatTimeMinutes(rs),
                            endTimeText = if (slot.allDay) "" else formatTimeMinutes(re),
                            notes = act.notes
                        )
                    )
                }

                if (emitLunchInterval != null) {
                    timelineBlocks.add(
                        DayTimelineBlock(
                            sourceActivityId = act.activityId,
                            title = "Almuerzo · ${act.title}",
                            activityType = act.activityType,
                            ownerUserId = act.ownerUserId,
                            ownerName = act.ownerName,
                            visibilityScope = act.visibilityScope,
                            colorHex = 0xFF10B981,
                            location = "",
                            blockLabel = "Colación / Almuerzo",
                            isAllDay = false,
                            isLunchBreak = true,
                            startMinutes = emitLunchInterval.first,
                            endMinutes = emitLunchInterval.second,
                            startTimeText = formatTimeMinutes(emitLunchInterval.first),
                            endTimeText = formatTimeMinutes(emitLunchInterval.second),
                            notes = ""
                        )
                    )
                }
            }
        }

        val sortedTimeline = timelineBlocks.sortedWith(
            compareByDescending<DayTimelineBlock> { it.isAllDay }
                .thenBy { it.startMinutes }
                .thenBy { it.title }
        )

        val dateIso = formatIsoDate(date)
        val tasksForDay = tasks.filter { task ->
            !task.isDeleted &&
                (task.visibilityScope != RequestScope.SELF || task.ownerUserId == viewerUserId) &&
                (filterId == null || task.ownerUserId == filterId) &&
                run {
                    val due = parseIsoDate(task.dueDateIso)
                    due == date || (!task.isCompleted && date == today && due != null && due.isBefore(today))
                }
        }.sortedWith(compareBy<CalendarTaskEntity> { it.isCompleted }.thenBy { it.dueTimeText.ifBlank { "99:99" } })

        val choresForDay = chores.mapNotNull { chore ->
            if (chore.isDeleted) return@mapNotNull null
            if (chore.visibilityScope == RequestScope.SELF && chore.createdByUserId != viewerUserId && chore.assignedUserId != viewerUserId) {
                return@mapNotNull null
            }
            if (filterId != null && !chore.assignedUserId.isNullOrBlank() && chore.assignedUserId != filterId) {
                return@mapNotNull null
            }

            val history = CalendarJsonCodec.decodeChoreHistory(chore.completionHistoryJson)
            val completionOnDate = history.firstOrNull { entry ->
                val entryIso = java.time.Instant.ofEpochMilli(entry.doneAtMillis)
                    .atZone(java.time.ZoneId.systemDefault())
                    .toLocalDate()
                    .let(::formatIsoDate)
                entryIso == dateIso
            }
            val dueOnDate = doesChoreOccurOnDate(chore, date)
            val dueDateParsed = parseIsoDate(chore.nextDueDateIso)
            val isOverdueToday = date == today && dueDateParsed != null && dueDateParsed.isBefore(today) &&
                chore.scheduleMode != ChoreScheduleMode.ONCE ||
                (date == today && chore.scheduleMode == ChoreScheduleMode.ONCE && dueDateParsed != null && !dueDateParsed.isAfter(today) && chore.lastDoneAtMillis == null)

            if (dueOnDate || completionOnDate != null || isOverdueToday) {
                ChoreDayOccurrence(
                    chore = chore,
                    dueDateIso = if (dueOnDate) dateIso else chore.nextDueDateIso,
                    isCompletedOnThisDate = completionOnDate != null || (chore.scheduleMode == ChoreScheduleMode.ONCE && chore.lastDoneAtMillis != null),
                    completionOnThisDate = completionOnDate
                )
            } else {
                null
            }
        }.sortedWith(
            compareBy<ChoreDayOccurrence> { it.isCompletedOnThisDate }
                .thenBy { it.chore.scheduledTimeText.ifBlank { "99:99" } }
                .thenBy { it.chore.title }
        )

        return DayTimelineSnapshot(
            date = date,
            activeDaysOff = visibleDaysOff,
            timelineBlocks = sortedTimeline,
            suspendedTitles = suspendedTitles.toList(),
            tasksForDay = tasksForDay,
            choresForDay = choresForDay
        )
    }
}
