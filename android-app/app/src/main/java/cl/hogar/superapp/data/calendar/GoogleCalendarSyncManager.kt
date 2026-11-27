package cl.hogar.superapp.data.calendar

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import cl.hogar.superapp.data.local.CalendarActivityEntity
import cl.hogar.superapp.data.local.HogarDao
import cl.hogar.superapp.data.local.SyncState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class DeviceGoogleCalendarInfo(
    val calendarId: Long,
    val displayName: String,
    val accountName: String,
    val accountType: String,
    val isPrimary: Boolean
)

data class GoogleSyncSummary(
    val pushedSlots: Int,
    val importedEvents: Int
)

class GoogleCalendarSyncManager(
    private val context: Context,
    private val dao: HogarDao
) {
    private val markerPrefix = "[MiHogar-ID:"

    fun hasCalendarPermissions(): Boolean {
        val readOk = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED
        val writeOk = ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED
        return readOk && writeOk
    }

    suspend fun listWritableCalendars(): List<DeviceGoogleCalendarInfo> = withContext(Dispatchers.IO) {
        if (!hasCalendarPermissions()) return@withContext emptyList()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.ACCOUNT_TYPE,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
            CalendarContract.Calendars.IS_PRIMARY
        )
        val selection = "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ?"
        val selectionArgs = arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString())
        val list = mutableListOf<DeviceGoogleCalendarInfo>()

        runCatching {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${CalendarContract.Calendars.IS_PRIMARY} DESC"
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    val disp = cursor.getString(1) ?: "Calendario $id"
                    val accName = cursor.getString(2) ?: ""
                    val accType = cursor.getString(3) ?: ""
                    val isPrim = cursor.getInt(5) == 1
                    list.add(DeviceGoogleCalendarInfo(id, disp, accName, accType, isPrim))
                }
            }
        }
        list.sortedByDescending { (if (it.accountType == "com.google") 2 else 0) + (if (it.isPrimary) 1 else 0) }
    }

    suspend fun syncTwoWay(
        homeId: String,
        viewerUserId: String,
        viewerDisplayName: String,
        calendarId: Long,
        defaultImportVisibility: String = "EVERYONE"
    ): Result<GoogleSyncSummary> = withContext(Dispatchers.IO) {
        if (!hasCalendarPermissions()) {
            return@withContext Result.failure(
                SecurityException("Concede permisos de lectura y escritura de Calendario para sincronizar con Google Calendar.")
            )
        }
        try {
            val today = LocalDate.now()
            val rangeStart = today.minusDays(7)
            val rangeEnd = today.plusDays(42)
            val zone = ZoneId.systemDefault()
            val timeFmt = DateTimeFormatter.ofPattern("HH:mm")

            val activities = dao.getCalendarActivitiesForHomeOnce(homeId)
            val daysOff = dao.getCalendarDaysOffForHomeOnce(homeId)
            val tasks = dao.getCalendarTasksForHomeOnce(homeId)
            val chores = dao.getHouseholdChoresForHomeOnce(homeId)

            // 1. Limpiar eventos previos en la ventana creados por MiHogar para reflejar horarios y Días Libres actualizados
            val windowStartMillis = rangeStart.atStartOfDay(zone).toInstant().toEpochMilli()
            val windowEndMillis = rangeEnd.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val existingTagged = mutableMapOf<String, Long>()
            val queryProj = arrayOf(CalendarContract.Events._ID, CalendarContract.Events.DESCRIPTION)
            val querySel = "${CalendarContract.Events.CALENDAR_ID} = ? AND ${CalendarContract.Events.DELETED} = 0 AND " +
                "${CalendarContract.Events.DTSTART} >= ? AND ${CalendarContract.Events.DTSTART} <= ?"
            val queryArgs = arrayOf(calendarId.toString(), windowStartMillis.toString(), windowEndMillis.toString())

            context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                queryProj,
                querySel,
                queryArgs,
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val evId = cursor.getLong(0)
                    val desc = cursor.getString(1).orEmpty()
                    val m = Regex("""\[MiHogar-ID:([^\]]+)\]""").find(desc)
                    if (m != null) {
                        existingTagged[m.groupValues[1]] = evId
                    }
                }
            }

            // 2. Subir bloques visibles (incluyendo almuerzos y descontando días libres) al calendario de Google
            val seenTags = mutableSetOf<String>()
            var pushedCount = 0
            var d = rangeStart
            while (!d.isAfter(rangeEnd)) {
                val snap = CalendarScheduleEngine.buildDayTimeline(
                    date = d,
                    viewerUserId = viewerUserId,
                    personFilterUserId = null,
                    activities = activities,
                    daysOff = daysOff,
                    tasks = tasks,
                    chores = chores,
                    today = today
                )
                for (blk in snap.timelineBlocks) {
                    if (blk.isLunchBreak) continue
                    val iso = CalendarScheduleEngine.formatIsoDate(d)
                    val tag = "${blk.sourceActivityId}|$iso|${blk.startMinutes}"
                    seenTags.add(tag)

                    val startMillis = if (blk.isAllDay) {
                        d.atStartOfDay(zone).toInstant().toEpochMilli()
                    } else {
                        LocalDateTime.of(d, LocalTime.of(blk.startMinutes / 60, blk.startMinutes % 60))
                            .atZone(zone).toInstant().toEpochMilli()
                    }
                    val endMillis = if (blk.isAllDay) {
                        d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                    } else {
                        val safeEndMin = blk.endMinutes.coerceAtLeast(blk.startMinutes + 15)
                        val endLocal = if (safeEndMin >= 24 * 60) {
                            d.plusDays(1).atStartOfDay()
                        } else {
                            LocalDateTime.of(d, LocalTime.of(safeEndMin / 60, safeEndMin % 60))
                        }
                        endLocal.atZone(zone).toInstant().toEpochMilli()
                    }

                    val description = buildString {
                        if (blk.ownerName.isNotBlank()) append("Responsable: ${blk.ownerName}\n")
                        if (blk.notes.isNotBlank()) append("${blk.notes}\n")
                        append("$markerPrefix$tag]")
                    }

                    val values = ContentValues().apply {
                        put(CalendarContract.Events.CALENDAR_ID, calendarId)
                        put(CalendarContract.Events.TITLE, blk.title)
                        put(CalendarContract.Events.EVENT_LOCATION, blk.location)
                        put(CalendarContract.Events.DESCRIPTION, description)
                        put(CalendarContract.Events.DTSTART, startMillis)
                        put(CalendarContract.Events.DTEND, endMillis)
                        put(CalendarContract.Events.ALL_DAY, if (blk.isAllDay) 1 else 0)
                        put(CalendarContract.Events.EVENT_TIMEZONE, zone.id)
                    }

                    val existingId = existingTagged[tag]
                    if (existingId != null) {
                        val updUri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, existingId)
                        context.contentResolver.update(updUri, values, null, null)
                    } else {
                        context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
                    }
                    pushedCount++
                }
                d = d.plusDays(1)
            }

            // Eliminar bloques en Google Calendar que fueron suspendidos por un Día Libre o borrados en MiHogar
            for ((tag, evId) in existingTagged) {
                if (!seenTags.contains(tag)) {
                    val delUri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, evId)
                    runCatching { context.contentResolver.delete(delUri, null, null) }
                }
            }

            // 3. Importar eventos creados directamente en Google Calendar dentro de la ventana [-7d, +42d]
            val instProj = arrayOf(
                CalendarContract.Instances.EVENT_ID,
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.DESCRIPTION,
                CalendarContract.Instances.EVENT_LOCATION,
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END,
                CalendarContract.Instances.ALL_DAY
            )
            val instBuilder = CalendarContract.Instances.CONTENT_URI.buildUpon()
            ContentUris.appendId(instBuilder, windowStartMillis)
            ContentUris.appendId(instBuilder, windowEndMillis)

            val existingByGoogleKey = activities
                .filter { !it.googleEventId.isNullOrBlank() && !it.isDeleted }
                .associateBy { it.googleEventId!! }

            var importedCount = 0
            context.contentResolver.query(
                instBuilder.build(),
                instProj,
                "${CalendarContract.Instances.CALENDAR_ID} = ?",
                arrayOf(calendarId.toString()),
                "${CalendarContract.Instances.BEGIN} ASC"
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val gEventId = cursor.getLong(0)
                    val title = cursor.getString(1)?.trim().orEmpty()
                    val desc = cursor.getString(2).orEmpty()
                    if (title.isBlank() || desc.contains(markerPrefix)) continue

                    val loc = cursor.getString(3).orEmpty()
                    val beginMs = cursor.getLong(4)
                    val endMs = cursor.getLong(5)
                    val allDay = cursor.getInt(6) == 1

                    val startLdt = Instant.ofEpochMilli(beginMs).atZone(zone).toLocalDateTime()
                    val endLdt = Instant.ofEpochMilli(endMs.coerceAtLeast(beginMs + 1800_000L)).atZone(zone).toLocalDateTime()
                    val dateIso = CalendarScheduleEngine.formatIsoDate(startLdt.toLocalDate())
                    val endIso = if (allDay && endLdt.toLocalDate().isAfter(startLdt.toLocalDate())) {
                        CalendarScheduleEngine.formatIsoDate(endLdt.toLocalDate().minusDays(1))
                    } else {
                        CalendarScheduleEngine.formatIsoDate(endLdt.toLocalDate())
                    }

                    val googleKey = "gcal_${calendarId}_${gEventId}_$dateIso"
                    val prev = existingByGoogleKey[googleKey]
                    val activityId = prev?.activityId ?: (8_000_000_000_000L + (gEventId % 100_000_000L) * 1000L + (beginMs % 1000L))
                    dao.upsertCalendarActivity(
                        CalendarActivityEntity(
                            activityId = activityId,
                            homeId = homeId,
                            ownerUserId = prev?.ownerUserId ?: viewerUserId,
                            ownerName = prev?.ownerName ?: viewerDisplayName,
                            title = title,
                            activityType = prev?.activityType ?: CalendarActivityType.EVENT,
                            visibilityScope = prev?.visibilityScope ?: defaultImportVisibility,
                            colorHex = prev?.colorHex ?: 0xFF4285F4,
                            location = loc,
                            notes = desc.trim(),
                            isRecurringWeekly = false,
                            startDateIso = dateIso,
                            endDateIso = endIso,
                            isAllDay = allDay,
                            startTimeText = if (allDay) "" else startLdt.toLocalTime().format(timeFmt),
                            endTimeText = if (allDay) "" else endLdt.toLocalTime().format(timeFmt),
                            blocksJson = prev?.blocksJson ?: "[]",
                            lunchBreaksJson = prev?.lunchBreaksJson ?: "[]",
                            googleCalendarId = calendarId.toString(),
                            googleEventId = googleKey,
                            isDeleted = false,
                            updatedAtMillis = System.currentTimeMillis(),
                            syncStatus = SyncState.PENDING_UPLOAD
                        )
                    )
                    importedCount++
                }
            }

            Result.success(GoogleSyncSummary(pushedSlots = pushedCount, importedEvents = importedCount))
        } catch (e: Exception) {
            Result.failure(RuntimeException("Error sincronizando con Google Calendar: ${e.localizedMessage}"))
        }
    }
}
