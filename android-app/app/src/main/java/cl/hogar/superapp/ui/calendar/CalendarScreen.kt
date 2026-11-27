package cl.hogar.superapp.ui.calendar

import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BeachAccess
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.material3.Switch
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cl.hogar.superapp.data.calendar.CalendarActivityType
import cl.hogar.superapp.data.calendar.CalendarJsonCodec
import cl.hogar.superapp.data.calendar.CalendarScheduleEngine
import cl.hogar.superapp.data.calendar.ChoreCompletionEntry
import cl.hogar.superapp.data.calendar.ChoreDayOccurrence
import cl.hogar.superapp.data.calendar.ChoreScheduleMode
import cl.hogar.superapp.data.calendar.DayLunchBreak
import cl.hogar.superapp.data.calendar.DayOffTargetType
import cl.hogar.superapp.data.calendar.DayTimelineSnapshot
import cl.hogar.superapp.data.calendar.DeviceGoogleCalendarInfo
import cl.hogar.superapp.data.calendar.GoogleCalendarSyncManager
import cl.hogar.superapp.data.calendar.ParsedUniversitySchedule
import cl.hogar.superapp.data.calendar.ScheduleBlockSlot
import cl.hogar.superapp.data.calendar.SchedulePdfOcrImporter
import cl.hogar.superapp.data.calendar.TaskPriority
import cl.hogar.superapp.data.calendar.UsachBlockCatalog
import cl.hogar.superapp.data.local.CalendarActivityEntity
import cl.hogar.superapp.data.local.CalendarDayOffEntity
import cl.hogar.superapp.data.local.CalendarTaskEntity
import cl.hogar.superapp.data.local.HogarDao
import cl.hogar.superapp.data.local.HouseholdChoreEntity
import cl.hogar.superapp.data.local.RequestScope
import cl.hogar.superapp.data.local.SyncState
import cl.hogar.superapp.data.local.UserAccountEntity
import cl.hogar.superapp.data.ocr_and_sync.AppSessionPrefs
import cl.hogar.superapp.data.ocr_and_sync.AuthRequiredException
import cl.hogar.superapp.data.ocr_and_sync.FullBiDirectionalSyncManager
import cl.hogar.superapp.data.ocr_and_sync.ReceiptDateUtils
import cl.hogar.superapp.widget.TodayCalendarWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val AGENDA_COLOR_SWATCHES = listOf(
    0xFF38BDF8L, // Sky
    0xFFA78BFAL, // Purple
    0xFF34D399L, // Emerald
    0xFFFBBF24L, // Amber
    0xFFF472B6L, // Pink
    0xFFFB7185L, // Rose
    0xFF60A5FAL  // Blue
)

@Composable
fun CalendarAndChoresScreen(
    activeUserId: String,
    activeDisplayName: String,
    activeHomeId: String,
    manualServerUrl: String,
    activeApiToken: String,
    users: List<UserAccountEntity>,
    activities: List<CalendarActivityEntity>,
    daysOff: List<CalendarDayOffEntity>,
    tasks: List<CalendarTaskEntity>,
    chores: List<HouseholdChoreEntity>,
    dao: HogarDao,
    syncManager: FullBiDirectionalSyncManager,
    sessionPrefs: AppSessionPrefs,
    onAuthRequired: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val today = remember { LocalDate.now() }

    var viewMode by remember { mutableIntStateOf(0) } // 0=Día, 1=Semana, 2=Mes, 3=Quehaceres, 4=Tareas
    var selectedDate by remember { mutableStateOf(today) }
    var visibleMonth by remember { mutableStateOf(YearMonth.from(today)) }
    var personFilterUserId by remember { mutableStateOf<String?>(null) }

    var editingActivity by remember { mutableStateOf<CalendarActivityEntity?>(null) }
    var showActivityDialog by remember { mutableStateOf(false) }

    var editingDayOff by remember { mutableStateOf<CalendarDayOffEntity?>(null) }
    var showDayOffDialog by remember { mutableStateOf(false) }

    var editingChore by remember { mutableStateOf<HouseholdChoreEntity?>(null) }
    var showChoreDialog by remember { mutableStateOf(false) }
    var markDoneChoreTarget by remember { mutableStateOf<HouseholdChoreEntity?>(null) }

    var editingTask by remember { mutableStateOf<CalendarTaskEntity?>(null) }
    var showTaskDialog by remember { mutableStateOf(false) }

    var showPdfImportDialog by remember { mutableStateOf(false) }
    var showGoogleCalDialog by remember { mutableStateOf(false) }

    val memberList = remember(users, activeUserId, activeDisplayName) {
        if (users.any { it.userId == activeUserId }) users
        else listOf(UserAccountEntity(activeUserId, activeDisplayName)) + users
    }

    fun syncAndRefreshWidget(localFeedback: String) {
        TodayCalendarWidgetProvider.refreshAllWidgets(context)
        scope.launch(Dispatchers.IO) {
            val res = syncManager.syncFullHome(manualServerUrl, activeHomeId, activeUserId, activeApiToken)
            withContext(Dispatchers.Main) {
                TodayCalendarWidgetProvider.refreshAllWidgets(context)
                if (res.exceptionOrNull() is AuthRequiredException) {
                    onAuthRequired()
                    onShowMessage(res.exceptionOrNull()?.message ?: localFeedback)
                } else {
                    onShowMessage(if (res.isSuccess) localFeedback else "$localFeedback (guardado local)")
                }
            }
        }
    }

    val daySnapshot = remember(selectedDate, activeUserId, personFilterUserId, activities, daysOff, tasks, chores) {
        CalendarScheduleEngine.buildDayTimeline(
            date = selectedDate,
            viewerUserId = activeUserId,
            personFilterUserId = personFilterUserId,
            activities = activities,
            daysOff = daysOff,
            tasks = tasks,
            chores = chores,
            today = today
        )
    }

    val visibleChores = remember(chores, activeUserId, personFilterUserId) {
        chores.filter { ch ->
            !ch.isDeleted &&
                (ch.visibilityScope != RequestScope.SELF || ch.createdByUserId == activeUserId || ch.assignedUserId == activeUserId) &&
                (personFilterUserId == null || ch.assignedUserId.isNullOrBlank() || ch.assignedUserId == personFilterUserId)
        }.sortedWith(compareBy<HouseholdChoreEntity> { it.nextDueDateIso }.thenBy { it.scheduledTimeText.ifBlank { "99:99" } })
    }

    val visibleTasks = remember(tasks, activeUserId, personFilterUserId) {
        tasks.filter { t ->
            !t.isDeleted &&
                (t.visibilityScope != RequestScope.SELF || t.ownerUserId == activeUserId) &&
                (personFilterUserId == null || t.ownerUserId == personFilterUserId)
        }.sortedWith(compareBy<CalendarTaskEntity> { it.isCompleted }.thenBy { it.dueDateIso }.thenBy { it.dueTimeText.ifBlank { "99:99" } })
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. Modos estilo Business Calendar 2 / Google Calendar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("Día", "Semana", "Mes", "Quehaceres", "Tareas").forEachIndexed { idx, label ->
                FilterChip(
                    selected = viewMode == idx,
                    onClick = { viewMode = idx },
                    label = { Text(label) }
                )
            }
        }

        // 2. Acciones rápidas
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Button(onClick = { editingActivity = null; showActivityDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Actividad")
            }
            OutlinedButton(onClick = { showPdfImportDialog = true }) {
                Icon(Icons.Default.PictureAsPdf, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Importar PDF")
            }
            OutlinedButton(onClick = { editingDayOff = null; showDayOffDialog = true }) {
                Icon(Icons.Default.BeachAccess, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Día Libre")
            }
            OutlinedButton(onClick = { editingChore = null; showChoreDialog = true }) {
                Text("+ Quehacer")
            }
            OutlinedButton(onClick = { editingTask = null; showTaskDialog = true }) {
                Text("+ Tarea")
            }
            OutlinedButton(onClick = { showGoogleCalDialog = true }) {
                Icon(Icons.Default.Sync, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Google Cal")
            }
        }

        // 3. Filtro por persona del hogar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = personFilterUserId == null,
                onClick = { personFilterUserId = null },
                label = { Text("Todo el hogar") }
            )
            memberList.forEach { u ->
                FilterChip(
                    selected = personFilterUserId == u.userId,
                    onClick = { personFilterUserId = u.userId },
                    label = { Text(u.displayName.split(" ").firstOrNull().orEmpty().ifBlank { u.userId }) }
                )
            }
        }

        // 4. Contenido de la vista activa
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (viewMode) {
                0 -> DayAgendaView(
                    selectedDate = selectedDate,
                    today = today,
                    snapshot = daySnapshot,
                    activeUserId = activeUserId,
                    allActivities = activities,
                    onChangeDate = { newDate ->
                        selectedDate = newDate
                        visibleMonth = YearMonth.from(newDate)
                    },
                    onEditActivity = { act -> editingActivity = act; showActivityDialog = true },
                    onDeleteActivity = { act ->
                        scope.launch(Dispatchers.IO) {
                            dao.upsertCalendarActivity(
                                act.copy(
                                    isDeleted = true,
                                    updatedAtMillis = System.currentTimeMillis(),
                                    syncStatus = SyncState.PENDING_UPLOAD
                                )
                            )
                            syncAndRefreshWidget("Actividad '${act.title}' eliminada.")
                        }
                    },
                    onDeleteDayOff = { off ->
                        scope.launch(Dispatchers.IO) {
                            dao.upsertCalendarDayOff(
                                off.copy(
                                    isDeleted = true,
                                    updatedAtMillis = System.currentTimeMillis(),
                                    syncStatus = SyncState.PENDING_UPLOAD
                                )
                            )
                            syncAndRefreshWidget("Día libre '${off.title}' eliminado.")
                        }
                    },
                    onMarkChoreDone = { chore ->
                        if (CalendarScheduleEngine.canUserCompleteChore(chore, activeUserId)) {
                            markDoneChoreTarget = chore
                        } else {
                            onShowMessage("Solo ${chore.assignedUserName ?: chore.assignedUserId} puede marcar este quehacer como hecho.")
                        }
                    },
                    onToggleTaskComplete = { task ->
                        val now = System.currentTimeMillis()
                        scope.launch(Dispatchers.IO) {
                            dao.upsertCalendarTask(
                                task.copy(
                                    isCompleted = !task.isCompleted,
                                    completedAtMillis = if (!task.isCompleted) now else null,
                                    updatedAtMillis = now,
                                    syncStatus = SyncState.PENDING_UPLOAD
                                )
                            )
                            syncAndRefreshWidget(if (!task.isCompleted) "Tarea completada." else "Tarea reabierta.")
                        }
                    }
                )

                1 -> WeekScheduleView(
                    selectedDate = selectedDate,
                    today = today,
                    activeUserId = activeUserId,
                    personFilterUserId = personFilterUserId,
                    activities = activities,
                    daysOff = daysOff,
                    tasks = tasks,
                    chores = chores,
                    onSelectDay = { d ->
                        selectedDate = d
                        visibleMonth = YearMonth.from(d)
                    },
                    onOpenDayDetail = { d ->
                        selectedDate = d
                        viewMode = 0
                    },
                    onMarkChoreDone = { chore ->
                        if (CalendarScheduleEngine.canUserCompleteChore(chore, activeUserId)) {
                            markDoneChoreTarget = chore
                        } else {
                            onShowMessage("Solo ${chore.assignedUserName ?: chore.assignedUserId} puede completar este quehacer.")
                        }
                    }
                )

                2 -> MonthCalendarView(
                    visibleMonth = visibleMonth,
                    selectedDate = selectedDate,
                    today = today,
                    daySnapshot = daySnapshot,
                    activeUserId = activeUserId,
                    personFilterUserId = personFilterUserId,
                    activities = activities,
                    daysOff = daysOff,
                    tasks = tasks,
                    chores = chores,
                    onChangeMonth = { visibleMonth = it },
                    onSelectDate = { selectedDate = it },
                    onOpenDayView = { selectedDate = it; viewMode = 0 },
                    onMarkChoreDone = { chore ->
                        if (CalendarScheduleEngine.canUserCompleteChore(chore, activeUserId)) {
                            markDoneChoreTarget = chore
                        } else {
                            onShowMessage("Asignado exclusivamente a ${chore.assignedUserName ?: chore.assignedUserId}.")
                        }
                    }
                )

                3 -> ChoresManagementView(
                    chores = visibleChores,
                    activeUserId = activeUserId,
                    onCreateChore = { editingChore = null; showChoreDialog = true },
                    onEditChore = { ch -> editingChore = ch; showChoreDialog = true },
                    onDeleteChore = { ch ->
                        scope.launch(Dispatchers.IO) {
                            dao.upsertHouseholdChore(
                                ch.copy(
                                    isDeleted = true,
                                    updatedAtMillis = System.currentTimeMillis(),
                                    syncStatus = SyncState.PENDING_UPLOAD
                                )
                            )
                            syncAndRefreshWidget("Quehacer '${ch.title}' eliminado.")
                        }
                    },
                    onMarkDone = { ch ->
                        if (CalendarScheduleEngine.canUserCompleteChore(ch, activeUserId)) {
                            markDoneChoreTarget = ch
                        } else {
                            onShowMessage("Solo ${ch.assignedUserName ?: ch.assignedUserId} puede marcar '${ch.title}' como hecho.")
                        }
                    }
                )

                else -> TasksManagementView(
                    tasks = visibleTasks,
                    activeUserId = activeUserId,
                    onCreateTask = { editingTask = null; showTaskDialog = true },
                    onEditTask = { t -> editingTask = t; showTaskDialog = true },
                    onToggleTask = { t ->
                        val now = System.currentTimeMillis()
                        scope.launch(Dispatchers.IO) {
                            dao.upsertCalendarTask(
                                t.copy(
                                    isCompleted = !t.isCompleted,
                                    completedAtMillis = if (!t.isCompleted) now else null,
                                    updatedAtMillis = now,
                                    syncStatus = SyncState.PENDING_UPLOAD
                                )
                            )
                            syncAndRefreshWidget(if (!t.isCompleted) "Tarea completada." else "Tarea pendiente.")
                        }
                    },
                    onDeleteTask = { t ->
                        scope.launch(Dispatchers.IO) {
                            dao.upsertCalendarTask(
                                t.copy(
                                    isDeleted = true,
                                    updatedAtMillis = System.currentTimeMillis(),
                                    syncStatus = SyncState.PENDING_UPLOAD
                                )
                            )
                            syncAndRefreshWidget("Tarea eliminada.")
                        }
                    }
                )
            }
        }
    }

    // --- DIÁLOGOS ---
    if (showActivityDialog) {
        ActivityEditorDialog(
            editing = editingActivity,
            defaultDateIso = CalendarScheduleEngine.formatIsoDate(selectedDate),
            activeHomeId = activeHomeId,
            activeUserId = activeUserId,
            activeDisplayName = activeDisplayName,
            members = memberList,
            onDismiss = { showActivityDialog = false; editingActivity = null },
            onSave = { saved ->
                showActivityDialog = false
                editingActivity = null
                scope.launch(Dispatchers.IO) {
                    dao.upsertCalendarActivity(saved)
                    syncAndRefreshWidget("Actividad '${saved.title}' guardada.")
                }
            }
        )
    }

    if (showDayOffDialog) {
        DayOffEditorDialog(
            editing = editingDayOff,
            defaultDateIso = CalendarScheduleEngine.formatIsoDate(selectedDate),
            activeHomeId = activeHomeId,
            activeUserId = activeUserId,
            activeDisplayName = activeDisplayName,
            members = memberList,
            activities = activities.filter { !it.isDeleted },
            onDismiss = { showDayOffDialog = false; editingDayOff = null },
            onSave = { saved ->
                showDayOffDialog = false
                editingDayOff = null
                scope.launch(Dispatchers.IO) {
                    dao.upsertCalendarDayOff(saved)
                    syncAndRefreshWidget("Día libre '${saved.title}' guardado.")
                }
            }
        )
    }

    if (showChoreDialog) {
        ChoreEditorDialog(
            editing = editingChore,
            defaultDateIso = CalendarScheduleEngine.formatIsoDate(selectedDate),
            activeHomeId = activeHomeId,
            activeUserId = activeUserId,
            members = memberList,
            onDismiss = { showChoreDialog = false; editingChore = null },
            onSave = { saved ->
                showChoreDialog = false
                editingChore = null
                scope.launch(Dispatchers.IO) {
                    dao.upsertHouseholdChore(saved)
                    syncAndRefreshWidget("Quehacer '${saved.title}' guardado.")
                }
            }
        )
    }

    markDoneChoreTarget?.let { targetChore ->
        MarkChoreDoneDialog(
            chore = targetChore,
            doneByUserId = activeUserId,
            doneByName = activeDisplayName,
            onDismiss = { markDoneChoreTarget = null },
            onConfirm = { completedAtMillis, completedLocalDate, formattedStamp ->
                markDoneChoreTarget = null
                val nextDue = CalendarScheduleEngine.computeNextChoreDueDate(targetChore, completedLocalDate)
                val nextIso = CalendarScheduleEngine.formatIsoDate(nextDue)
                val history = CalendarJsonCodec.decodeChoreHistory(targetChore.completionHistoryJson).toMutableList()
                history.add(
                    0,
                    ChoreCompletionEntry(
                        doneByUserId = activeUserId,
                        doneByName = activeDisplayName,
                        doneAtMillis = completedAtMillis,
                        doneDateText = formattedStamp
                    )
                )
                val trimmedHistory = history.take(20)
                scope.launch(Dispatchers.IO) {
                    dao.upsertHouseholdChore(
                        targetChore.copy(
                            nextDueDateIso = nextIso,
                            lastDoneByUserId = activeUserId,
                            lastDoneByName = activeDisplayName,
                            lastDoneAtMillis = completedAtMillis,
                            lastDoneDateText = formattedStamp,
                            completionHistoryJson = CalendarJsonCodec.encodeChoreHistory(trimmedHistory),
                            updatedAtMillis = System.currentTimeMillis(),
                            syncStatus = SyncState.PENDING_UPLOAD
                        )
                    )
                    val feedback = if (targetChore.scheduleMode == ChoreScheduleMode.ONCE) {
                        "Quehacer '${targetChore.title}' completado."
                    } else {
                        "Hecho por $activeDisplayName ($formattedStamp). Próximo: ${formatReadableDate(nextDue)}."
                    }
                    syncAndRefreshWidget(feedback)
                }
            }
        )
    }

    if (showTaskDialog) {
        TaskEditorDialog(
            editing = editingTask,
            defaultDateIso = CalendarScheduleEngine.formatIsoDate(selectedDate),
            activeHomeId = activeHomeId,
            activeUserId = activeUserId,
            activeDisplayName = activeDisplayName,
            members = memberList,
            onDismiss = { showTaskDialog = false; editingTask = null },
            onSave = { saved ->
                showTaskDialog = false
                editingTask = null
                scope.launch(Dispatchers.IO) {
                    dao.upsertCalendarTask(saved)
                    syncAndRefreshWidget("Tarea '${saved.title}' guardada.")
                }
            }
        )
    }

    if (showPdfImportDialog) {
        SchedulePdfImportDialog(
            activeHomeId = activeHomeId,
            activeUserId = activeUserId,
            activeDisplayName = activeDisplayName,
            members = memberList,
            onDismiss = { showPdfImportDialog = false },
            onImportCourses = { entities ->
                showPdfImportDialog = false
                scope.launch(Dispatchers.IO) {
                    entities.forEach { dao.upsertCalendarActivity(it) }
                    syncAndRefreshWidget("${entities.size} ramos/horarios importados del PDF.")
                }
            }
        )
    }

    if (showGoogleCalDialog) {
        GoogleCalendarSyncDialog(
            homeId = activeHomeId,
            activeUserId = activeUserId,
            activeDisplayName = activeDisplayName,
            dao = dao,
            sessionPrefs = sessionPrefs,
            onDismiss = { showGoogleCalDialog = false },
            onSyncComplete = { msg ->
                showGoogleCalDialog = false
                syncAndRefreshWidget(msg)
            }
        )
    }
}

private fun formatReadableDate(date: LocalDate): String {
    val fmt = DateTimeFormatter.ofPattern("EEE dd/MM/yyyy", Locale("es", "CL"))
    return date.format(fmt).replaceFirstChar { it.uppercase() }
}

private fun scopeBadgeText(scope: String): String =
    if (scope == RequestScope.SELF) "🔒 Solo yo" else "🏠 Todos"

private fun typeBadgeText(type: String): String = when (type) {
    CalendarActivityType.CLASS -> "🎓 Clase"
    CalendarActivityType.WORK -> "💼 Trabajo"
    else -> "📅 Evento"
}

@Composable
private fun DayAgendaView(
    selectedDate: LocalDate,
    today: LocalDate,
    snapshot: DayTimelineSnapshot,
    activeUserId: String,
    allActivities: List<CalendarActivityEntity>,
    onChangeDate: (LocalDate) -> Unit,
    onEditActivity: (CalendarActivityEntity) -> Unit,
    onDeleteActivity: (CalendarActivityEntity) -> Unit,
    onDeleteDayOff: (CalendarDayOffEntity) -> Unit,
    onMarkChoreDone: (HouseholdChoreEntity) -> Unit,
    onToggleTaskComplete: (CalendarTaskEntity) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "day_nav") {
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { onChangeDate(selectedDate.minusDays(1)) }) {
                        Icon(Icons.Default.ChevronLeft, contentDescription = "Día anterior")
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(formatReadableDate(selectedDate), fontWeight = FontWeight.Bold)
                        if (selectedDate == today) {
                            Text("Hoy", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (selectedDate != today) {
                            TextButton(onClick = { onChangeDate(today) }) { Text("Hoy") }
                        }
                        IconButton(onClick = { onChangeDate(selectedDate.plusDays(1)) }) {
                            Icon(Icons.Default.ChevronRight, contentDescription = "Día siguiente")
                        }
                    }
                }
            }
        }

        if (snapshot.activeDaysOff.isNotEmpty()) {
            items(snapshot.activeDaysOff, key = { "off_${it.dayOffId}" }) { off ->
                val accent = Color(off.colorHex)
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = accent.copy(alpha = 0.18f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("🏖️ Día Libre: ${off.title}", fontWeight = FontWeight.Bold)
                            val rangeText = if (off.isFullDay) "Todo el día" else "${off.startTimeText} – ${off.endTimeText}"
                            Text(
                                text = "$rangeText · ${off.ownerName.ifBlank { off.ownerUserId }} · Afecta: ${off.targetActivityType}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (off.ownerUserId == activeUserId || off.visibilityScope != RequestScope.SELF) {
                            IconButton(onClick = { onDeleteDayOff(off) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Eliminar día libre")
                            }
                        }
                    }
                }
            }
        }

        if (snapshot.suspendedTitles.isNotEmpty()) {
            item(key = "suspended_info") {
                Text(
                    text = "Suspendido/modificado por día libre: ${snapshot.suspendedTitles.joinToString(", ")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary
                )
            }
        }

        if (snapshot.timelineBlocks.isEmpty()) {
            item(key = "empty_blocks") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Sin bloques ni eventos horarios para este día.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        } else {
            items(
                snapshot.timelineBlocks,
                key = { "blk_${it.sourceActivityId}_${it.startMinutes}_${it.isLunchBreak}" }
            ) { blk ->
                val barColor = Color(blk.colorHex)
                val sourceEntity = allActivities.firstOrNull { it.activityId == blk.sourceActivityId }
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(5.dp)
                                .height(46.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(barColor)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (blk.isLunchBreak) {
                                    Icon(Icons.Default.Restaurant, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                                Text(blk.title, fontWeight = FontWeight.Bold)
                            }
                            val timeLabel = if (blk.isAllDay) "Todo el día" else "${blk.startTimeText} – ${blk.endTimeText}"
                            val locSuffix = if (blk.location.isNotBlank()) " · 📍 ${blk.location}" else ""
                            Text(
                                text = "$timeLabel$locSuffix",
                                style = MaterialTheme.typography.bodySmall
                            )
                            if (!blk.isLunchBreak) {
                                Text(
                                    text = "${typeBadgeText(blk.activityType)} · ${blk.ownerName.ifBlank { blk.ownerUserId }} · ${scopeBadgeText(blk.visibilityScope)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                        if (!blk.isLunchBreak && sourceEntity != null) {
                            IconButton(onClick = { onEditActivity(sourceEntity) }) {
                                Icon(Icons.Default.Edit, contentDescription = "Editar")
                            }
                            IconButton(onClick = { onDeleteActivity(sourceEntity) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Eliminar")
                            }
                        }
                    }
                }
            }
        }

        if (snapshot.choresForDay.isNotEmpty()) {
            item(key = "day_chores_title") {
                Text("Quehaceres del Día (${snapshot.choresForDay.size})", fontWeight = FontWeight.Bold)
            }
            items(snapshot.choresForDay, key = { "day_ch_${it.chore.choreId}" }) { occ ->
                ChoreOccurrenceCard(
                    occ = occ,
                    activeUserId = activeUserId,
                    onMarkDone = { onMarkChoreDone(occ.chore) }
                )
            }
        }

        if (snapshot.tasksForDay.isNotEmpty()) {
            item(key = "day_tasks_title") {
                Text("Tareas (${snapshot.tasksForDay.size})", fontWeight = FontWeight.Bold)
            }
            items(snapshot.tasksForDay, key = { "day_task_${it.taskId}" }) { t ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = t.isCompleted, onCheckedChange = { onToggleTaskComplete(t) })
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = t.title,
                                fontWeight = FontWeight.SemiBold,
                                textDecoration = if (t.isCompleted) TextDecoration.LineThrough else null
                            )
                            Text(
                                text = "${t.dueTimeText.ifBlank { "Sin hora" }} · ${t.ownerName.ifBlank { t.ownerUserId }} · ${scopeBadgeText(t.visibilityScope)}",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        }
        item(key = "day_spacer") { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun ChoreOccurrenceCard(
    occ: ChoreDayOccurrence,
    activeUserId: String,
    onMarkDone: () -> Unit
) {
    val chore = occ.chore
    val allowed = CalendarScheduleEngine.canUserCompleteChore(chore, activeUserId)
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = if (occ.isCompletedOnThisDate) {
            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
        } else {
            CardDefaults.cardColors()
        }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = chore.title,
                    fontWeight = FontWeight.Bold,
                    textDecoration = if (occ.isCompletedOnThisDate) TextDecoration.LineThrough else null
                )
                val timePart = chore.scheduledTimeText.ifBlank { "Cualquier hora" }
                val assignPart = chore.assignedUserName?.takeIf { it.isNotBlank() }?.let { " · Asignado: $it" } ?: " · Cualquiera del hogar"
                Text("$timePart$assignPart", style = MaterialTheme.typography.bodySmall)
                val doneEntry = occ.completionOnThisDate
                if (doneEntry != null) {
                    Text(
                        text = "✅ Hecho por ${doneEntry.doneByName} (${doneEntry.doneDateText})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            if (!occ.isCompletedOnThisDate) {
                Button(
                    enabled = allowed,
                    onClick = onMarkDone
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text(if (allowed) "Hecho" else "Asignado")
                }
            }
        }
    }
}

@Composable
private fun WeekScheduleView(
    selectedDate: LocalDate,
    today: LocalDate,
    activeUserId: String,
    personFilterUserId: String?,
    activities: List<CalendarActivityEntity>,
    daysOff: List<CalendarDayOffEntity>,
    tasks: List<CalendarTaskEntity>,
    chores: List<HouseholdChoreEntity>,
    onSelectDay: (LocalDate) -> Unit,
    onOpenDayDetail: (LocalDate) -> Unit,
    onMarkChoreDone: (HouseholdChoreEntity) -> Unit
) {
    val monday = remember(selectedDate) {
        selectedDate.minusDays((selectedDate.dayOfWeek.value - 1).toLong())
    }
    val weekDays = remember(monday) {
        (0..6).map { monday.plusDays(it.toLong()) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "week_nav") {
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { onSelectDay(monday.minusWeeks(1)) }) {
                        Icon(Icons.Default.ChevronLeft, contentDescription = "Semana anterior")
                    }
                    Text(
                        text = "Semana ${monday.format(DateTimeFormatter.ofPattern("dd/MM"))} – ${monday.plusDays(6).format(DateTimeFormatter.ofPattern("dd/MM"))}",
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = { onSelectDay(monday.plusWeeks(1)) }) {
                        Icon(Icons.Default.ChevronRight, contentDescription = "Semana siguiente")
                    }
                }
            }
        }

        items(weekDays, key = { it.toString() }) { day ->
            val snap = CalendarScheduleEngine.buildDayTimeline(
                date = day,
                viewerUserId = activeUserId,
                personFilterUserId = personFilterUserId,
                activities = activities,
                daysOff = daysOff,
                tasks = tasks,
                chores = chores,
                today = today
            )
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenDayDetail(day) },
                colors = when {
                    snap.activeDaysOff.any { it.isFullDay } ->
                        CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f))
                    day == today ->
                        CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f))
                    else -> CardDefaults.cardColors()
                }
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(formatReadableDate(day), fontWeight = FontWeight.Bold)
                        Text(
                            text = "${snap.timelineBlocks.size} bloques · ${snap.choresForDay.size} queh.",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    snap.activeDaysOff.forEach { off ->
                        val tag = if (off.isFullDay) "Todo el día" else "${off.startTimeText}-${off.endTimeText}"
                        Text(
                            text = "🏖️ ${off.title} ($tag)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                    snap.timelineBlocks.forEach { blk ->
                        val loc = if (blk.location.isNotBlank()) " · ${blk.location}" else ""
                        val tRange = if (blk.isAllDay) "Todo el día" else "${blk.startTimeText}-${blk.endTimeText}"
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(Color(blk.colorHex)))
                            Text("$tRange · ${blk.title}$loc", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    snap.choresForDay.forEach { occ ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (occ.isCompletedOnThisDate) "✅ ${occ.chore.title}" else "🧹 ${occ.chore.title}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            if (!occ.isCompletedOnThisDate && CalendarScheduleEngine.canUserCompleteChore(occ.chore, activeUserId)) {
                                TextButton(onClick = { onMarkChoreDone(occ.chore) }) { Text("Hecho") }
                            }
                        }
                    }
                    snap.tasksForDay.forEach { t ->
                        Text(
                            text = if (t.isCompleted) "☑️ ${t.title}" else "📌 ${t.title}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
        item(key = "week_spacer") { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun MonthCalendarView(
    visibleMonth: YearMonth,
    selectedDate: LocalDate,
    today: LocalDate,
    daySnapshot: DayTimelineSnapshot,
    activeUserId: String,
    personFilterUserId: String?,
    activities: List<CalendarActivityEntity>,
    daysOff: List<CalendarDayOffEntity>,
    tasks: List<CalendarTaskEntity>,
    chores: List<HouseholdChoreEntity>,
    onChangeMonth: (YearMonth) -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onOpenDayView: (LocalDate) -> Unit,
    onMarkChoreDone: (HouseholdChoreEntity) -> Unit
) {
    val firstOfMonth = visibleMonth.atDay(1)
    val leadingEmpty = firstOfMonth.dayOfWeek.value - 1
    val daysInMonth = visibleMonth.lengthOfMonth()
    val cells = remember(visibleMonth) {
        List(leadingEmpty) { null } + (1..daysInMonth).map { visibleMonth.atDay(it) }
    }
    val weeks = remember(cells) { cells.chunked(7) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "month_header") {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { onChangeMonth(visibleMonth.minusMonths(1)) }) {
                            Icon(Icons.Default.ChevronLeft, contentDescription = "Mes anterior")
                        }
                        Text(
                            text = visibleMonth.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale("es", "CL")))
                                .replaceFirstChar { it.uppercase() },
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(onClick = { onChangeMonth(visibleMonth.plusMonths(1)) }) {
                            Icon(Icons.Default.ChevronRight, contentDescription = "Mes siguiente")
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth()) {
                        listOf("L", "M", "W", "J", "V", "S", "D").forEach { d ->
                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                Text(d, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    weeks.forEach { week ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            for (i in 0 until 7) {
                                val d = week.getOrNull(i)
                                if (d == null) {
                                    Box(modifier = Modifier.weight(1f).height(46.dp))
                                } else {
                                    val snap = CalendarScheduleEngine.buildDayTimeline(
                                        date = d,
                                        viewerUserId = activeUserId,
                                        personFilterUserId = personFilterUserId,
                                        activities = activities,
                                        daysOff = daysOff,
                                        tasks = tasks,
                                        chores = chores,
                                        today = today
                                    )
                                    val hasOff = snap.activeDaysOff.isNotEmpty()
                                    val isSel = d == selectedDate
                                    val bgColor = when {
                                        isSel -> MaterialTheme.colorScheme.primaryContainer
                                        hasOff -> Color(snap.activeDaysOff.first().colorHex).copy(alpha = 0.25f)
                                        else -> Color.Transparent
                                    }
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(46.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(bgColor)
                                            .border(
                                                width = if (d == today) 1.5.dp else 0.dp,
                                                color = if (d == today) MaterialTheme.colorScheme.primary else Color.Transparent,
                                                shape = RoundedCornerShape(8.dp)
                                            )
                                            .clickable { onSelectDate(d) }
                                            .padding(2.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Text(
                                            text = d.dayOfMonth.toString(),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (isSel || d == today) FontWeight.Bold else FontWeight.Normal
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                            snap.timelineBlocks.take(3).forEach { blk ->
                                                Box(
                                                    modifier = Modifier
                                                        .size(5.dp)
                                                        .clip(CircleShape)
                                                        .background(Color(blk.colorHex))
                                                )
                                            }
                                            if (snap.choresForDay.isNotEmpty()) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(5.dp)
                                                        .clip(CircleShape)
                                                        .background(Color(0xFF10B981))
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "selected_summary") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(formatReadableDate(selectedDate), fontWeight = FontWeight.Bold)
                TextButton(onClick = { onOpenDayView(selectedDate) }) {
                    Text("Abrir Vista Día")
                }
            }
        }

        items(daySnapshot.activeDaysOff, key = { "m_off_${it.dayOffId}" }) { off ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color(off.colorHex).copy(alpha = 0.2f))
            ) {
                Text(
                    text = "🏖️ ${off.title} (${if (off.isFullDay) "Todo el día" else "${off.startTimeText}-${off.endTimeText}"})",
                    modifier = Modifier.padding(10.dp),
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        items(daySnapshot.timelineBlocks, key = { "m_blk_${it.sourceActivityId}_${it.startMinutes}_${it.isLunchBreak}" }) { blk ->
            Card(modifier = Modifier.fillMaxWidth()) {
                val tText = if (blk.isAllDay) "Todo el día" else "${blk.startTimeText}-${blk.endTimeText}"
                val locText = if (blk.location.isNotBlank()) " · 📍 ${blk.location}" else ""
                Text(
                    text = "$tText · ${blk.title}$locText",
                    modifier = Modifier.padding(10.dp),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        items(daySnapshot.choresForDay, key = { "m_ch_${it.chore.choreId}" }) { occ ->
            ChoreOccurrenceCard(
                occ = occ,
                activeUserId = activeUserId,
                onMarkDone = { onMarkChoreDone(occ.chore) }
            )
        }
        item(key = "month_spacer") { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun ChoresManagementView(
    chores: List<HouseholdChoreEntity>,
    activeUserId: String,
    onCreateChore: () -> Unit,
    onEditChore: (HouseholdChoreEntity) -> Unit,
    onDeleteChore: (HouseholdChoreEntity) -> Unit,
    onMarkDone: (HouseholdChoreEntity) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "chores_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Quehaceres del Hogar (${chores.size})", fontWeight = FontWeight.Bold)
                Button(onClick = onCreateChore) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Nuevo")
                }
            }
        }

        if (chores.isEmpty()) {
            item(key = "chores_empty") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "No hay quehaceres registrados. Crea tareas recurrentes (ej. 'Sacar basura cada 3 días') con o sin hora fija.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        } else {
            items(chores, key = { it.choreId }) { ch ->
                val allowed = CalendarScheduleEngine.canUserCompleteChore(ch, activeUserId)
                val freqText = when (ch.scheduleMode) {
                    ChoreScheduleMode.EVERY_N_DAYS -> "Cada ${ch.repeatEveryDays} día(s)"
                    ChoreScheduleMode.WEEKLY_DAYS -> {
                        val labels = ch.daysOfWeekCsv.split(",")
                            .mapNotNull { it.trim().toIntOrNull() }
                            .mapNotNull { UsachBlockCatalog.dayOfWeekNames[it]?.take(3) }
                        "Días: ${labels.joinToString(", ")}"
                    }
                    else -> "Una vez"
                }
                val nextParsed = CalendarScheduleEngine.parseIsoDate(ch.nextDueDateIso)
                val nextText = nextParsed?.let(::formatReadableDate) ?: ch.nextDueDateIso

                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(ch.title, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "$freqText · ${ch.scheduledTimeText.ifBlank { "Sin hora fija" }} · ${scopeBadgeText(ch.visibilityScope)}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    text = "Próxima vez: $nextText",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (!ch.assignedUserName.isNullOrBlank()) {
                                    Text(
                                        text = "Asignado solo a: ${ch.assignedUserName}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.tertiary
                                    )
                                }
                                if (!ch.lastDoneByName.isNullOrBlank() && !ch.lastDoneDateText.isNullOrBlank()) {
                                    Text(
                                        text = "Último: hecho por ${ch.lastDoneByName} el ${ch.lastDoneDateText}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Button(enabled = allowed, onClick = { onMarkDone(ch) }) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text(if (allowed) "Marcar Hecho" else "Solo ${ch.assignedUserName ?: "asignado"}")
                            }
                            OutlinedButton(onClick = { onEditChore(ch) }) {
                                Icon(Icons.Default.Edit, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Editar")
                            }
                            OutlinedButton(onClick = { onDeleteChore(ch) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Eliminar")
                            }
                        }
                    }
                }
            }
        }
        item(key = "chores_spacer") { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun TasksManagementView(
    tasks: List<CalendarTaskEntity>,
    activeUserId: String,
    onCreateTask: () -> Unit,
    onEditTask: (CalendarTaskEntity) -> Unit,
    onToggleTask: (CalendarTaskEntity) -> Unit,
    onDeleteTask: (CalendarTaskEntity) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "tasks_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Tareas del Calendario (${tasks.size})", fontWeight = FontWeight.Bold)
                Button(onClick = onCreateTask) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Nueva")
                }
            }
        }

        if (tasks.isEmpty()) {
            item(key = "tasks_empty") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text("No hay tareas registradas.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                }
            }
        } else {
            items(tasks, key = { it.taskId }) { t ->
                val dateLabel = CalendarScheduleEngine.parseIsoDate(t.dueDateIso)?.let(::formatReadableDate) ?: t.dueDateIso
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = t.isCompleted, onCheckedChange = { onToggleTask(t) })
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = t.title,
                                fontWeight = FontWeight.Bold,
                                textDecoration = if (t.isCompleted) TextDecoration.LineThrough else null
                            )
                            Text(
                                text = "$dateLabel ${t.dueTimeText} · ${t.priority} · ${t.ownerName.ifBlank { t.ownerUserId }} · ${scopeBadgeText(t.visibilityScope)}",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        if (t.ownerUserId == activeUserId || t.visibilityScope != RequestScope.SELF) {
                            IconButton(onClick = { onEditTask(t) }) { Icon(Icons.Default.Edit, contentDescription = "Editar") }
                            IconButton(onClick = { onDeleteTask(t) }) { Icon(Icons.Default.Delete, contentDescription = "Eliminar") }
                        }
                    }
                }
            }
        }
        item(key = "tasks_spacer") { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun ActivityEditorDialog(
    editing: CalendarActivityEntity?,
    defaultDateIso: String,
    activeHomeId: String,
    activeUserId: String,
    activeDisplayName: String,
    members: List<UserAccountEntity>,
    onDismiss: () -> Unit,
    onSave: (CalendarActivityEntity) -> Unit
) {
    var title by remember(editing) { mutableStateOf(editing?.title ?: "") }
    var activityType by remember(editing) { mutableStateOf(editing?.activityType ?: CalendarActivityType.EVENT) }
    var ownerId by remember(editing) { mutableStateOf(editing?.ownerUserId ?: activeUserId) }
    var visibilityScope by remember(editing) { mutableStateOf(editing?.visibilityScope ?: RequestScope.EVERYONE) }
    var colorHex by remember(editing) { mutableLongStateOf(editing?.colorHex ?: AGENDA_COLOR_SWATCHES[0]) }
    var location by remember(editing) { mutableStateOf(editing?.location ?: "") }
    var notes by remember(editing) { mutableStateOf(editing?.notes ?: "") }
    var isRecurringWeekly by remember(editing) { mutableStateOf(editing?.isRecurringWeekly ?: false) }
    var startDateIso by remember(editing) { mutableStateOf(editing?.startDateIso ?: defaultDateIso) }
    var endDateIso by remember(editing) { mutableStateOf(editing?.endDateIso ?: "") }
    var isAllDay by remember(editing) { mutableStateOf(editing?.isAllDay ?: false) }
    var startTimeText by remember(editing) { mutableStateOf(editing?.startTimeText?.ifBlank { "09:00" } ?: "09:00") }
    var endTimeText by remember(editing) { mutableStateOf(editing?.endTimeText?.ifBlank { "18:00" } ?: "18:00") }

    val blocksList = remember(editing) {
        mutableStateListOf<ScheduleBlockSlot>().apply {
            editing?.blocksJson?.let { addAll(CalendarJsonCodec.decodeBlocks(it)) }
        }
    }
    var newBlockDay by remember { mutableIntStateOf(1) }
    var newBlockStart by remember { mutableStateOf("08:15") }
    var newBlockEnd by remember { mutableStateOf("09:35") }
    var newBlockLoc by remember { mutableStateOf("") }

    val existingLunch = remember(editing) {
        editing?.lunchBreaksJson?.let { CalendarJsonCodec.decodeLunchBreaks(it) }.orEmpty().associateBy { it.dayOfWeek }
    }
    val lunchEnabledMap = remember(editing) {
        mutableListOf(1, 2, 3, 4, 5, 6, 7).associateWith { dow ->
            mutableStateOf(existingLunch.containsKey(dow))
        }
    }
    val lunchStartMap = remember(editing) {
        mutableListOf(1, 2, 3, 4, 5, 6, 7).associateWith { dow ->
            mutableStateOf(existingLunch[dow]?.startTime ?: "13:00")
        }
    }
    val lunchEndMap = remember(editing) {
        mutableListOf(1, 2, 3, 4, 5, 6, 7).associateWith { dow ->
            mutableStateOf(existingLunch[dow]?.endTime ?: "14:00")
        }
    }
    var showLunchConfig by remember { mutableStateOf(false) }
    var errMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editing == null) "Nueva Actividad / Horario" else "Editar Actividad") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it; errMsg = null },
                    label = { Text("Título (ej: Turno Trabajo, Cálculo, Médico)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Tipo de actividad:", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = activityType == CalendarActivityType.EVENT, onClick = { activityType = CalendarActivityType.EVENT }, label = { Text("Evento") })
                    FilterChip(
                        selected = activityType == CalendarActivityType.CLASS,
                        onClick = { activityType = CalendarActivityType.CLASS; isRecurringWeekly = true },
                        label = { Text("Clase") }
                    )
                    FilterChip(
                        selected = activityType == CalendarActivityType.WORK,
                        onClick = { activityType = CalendarActivityType.WORK; isRecurringWeekly = true },
                        label = { Text("Trabajo") }
                    )
                }

                Text("Persona responsable:", style = MaterialTheme.typography.labelMedium)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    members.forEach { m ->
                        FilterChip(
                            selected = ownerId == m.userId,
                            onClick = { ownerId = m.userId },
                            label = { Text(m.displayName.split(" ").firstOrNull().orEmpty().ifBlank { m.userId }) }
                        )
                    }
                }

                Text("Visibilidad:", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = visibilityScope == RequestScope.EVERYONE,
                        onClick = { visibilityScope = RequestScope.EVERYONE },
                        label = { Text("🏠 Para todos") }
                    )
                    FilterChip(
                        selected = visibilityScope == RequestScope.SELF,
                        onClick = { visibilityScope = RequestScope.SELF },
                        label = { Text("🔒 Solo yo") }
                    )
                }

                Text("Color:", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AGENDA_COLOR_SWATCHES.forEach { hex ->
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .border(
                                    width = if (colorHex == hex) 3.dp else 1.dp,
                                    color = if (colorHex == hex) Color.White else Color.Gray,
                                    shape = CircleShape
                                )
                                .clickable { colorHex = hex }
                        )
                    }
                }

                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it },
                    label = { Text("Ubicación / Sala general (opcional)") },
                    leadingIcon = { Icon(Icons.Default.LocationOn, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Horario semanal por bloques", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = isRecurringWeekly, onCheckedChange = { isRecurringWeekly = it })
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = startDateIso,
                        onValueChange = { startDateIso = it },
                        label = { Text(if (isRecurringWeekly) "Desde (AAAA-MM-DD)" else "Fecha (AAAA-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = endDateIso,
                        onValueChange = { endDateIso = it },
                        label = { Text("Hasta (opc.)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (!isRecurringWeekly) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = isAllDay, onCheckedChange = { isAllDay = it })
                        Text("Todo el día")
                    }
                    if (!isAllDay) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = startTimeText,
                                onValueChange = { startTimeText = it },
                                label = { Text("Inicio (HH:mm)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = endTimeText,
                                onValueChange = { endTimeText = it },
                                label = { Text("Fin (HH:mm)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                } else {
                    Text("Bloques semanales (${blocksList.size}):", fontWeight = FontWeight.SemiBold)
                    blocksList.forEachIndexed { idx, slot ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val dayName = UsachBlockCatalog.dayOfWeekNames[slot.dayOfWeek]?.take(3) ?: "D${slot.dayOfWeek}"
                            val locStr = if (slot.location.isNotBlank()) " · ${slot.location}" else ""
                            Text("$dayName ${slot.startTime}-${slot.endTime}$locStr", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            TextButton(onClick = { blocksList.removeAt(idx) }) { Text("Quitar") }
                        }
                    }

                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        (1..7).forEach { dow ->
                            FilterChip(
                                selected = newBlockDay == dow,
                                onClick = { newBlockDay = dow },
                                label = { Text(UsachBlockCatalog.dayOfWeekNames[dow]?.take(3) ?: "") }
                            )
                        }
                    }
                    Text("Bloques rápidos:", style = MaterialTheme.typography.labelSmall)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        UsachBlockCatalog.defaultBlockTimes.forEach { (num, pair) ->
                            OutlinedButton(onClick = {
                                newBlockStart = pair.first
                                newBlockEnd = pair.second
                            }) { Text("B$num") }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(value = newBlockStart, onValueChange = { newBlockStart = it }, label = { Text("Inicio") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = newBlockEnd, onValueChange = { newBlockEnd = it }, label = { Text("Fin") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newBlockLoc,
                            onValueChange = { newBlockLoc = it },
                            label = { Text("Sala / Ubicación del bloque") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(onClick = {
                            if (CalendarScheduleEngine.parseTimeMinutes(newBlockStart) != null &&
                                CalendarScheduleEngine.parseTimeMinutes(newBlockEnd) != null
                            ) {
                                blocksList.add(ScheduleBlockSlot(newBlockDay, "", newBlockStart.trim(), newBlockEnd.trim(), newBlockLoc.trim()))
                                newBlockLoc = ""
                            }
                        }) { Text("+ Bloque") }
                    }
                }

                if (activityType == CalendarActivityType.WORK || activityType == CalendarActivityType.CLASS) {
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { showLunchConfig = !showLunchConfig },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("🍽️ Horarios de almuerzo por día", fontWeight = FontWeight.SemiBold)
                        TextButton(onClick = { showLunchConfig = !showLunchConfig }) {
                            Text(if (showLunchConfig) "Ocultar" else "Configurar")
                        }
                    }
                    if (showLunchConfig) {
                        OutlinedButton(
                            onClick = {
                                val refStart = lunchStartMap[1]!!.value
                                val refEnd = lunchEndMap[1]!!.value
                                (1..5).forEach { dow ->
                                    lunchEnabledMap[dow]!!.value = true
                                    lunchStartMap[dow]!!.value = refStart
                                    lunchEndMap[dow]!!.value = refEnd
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Copiar horario del Lunes a Lun–Vie")
                        }
                        (1..7).forEach { dow ->
                            val enabledState = lunchEnabledMap[dow]!!
                            val sState = lunchStartMap[dow]!!
                            val eState = lunchEndMap[dow]!!
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = enabledState.value, onCheckedChange = { enabledState.value = it })
                                    Text(UsachBlockCatalog.dayOfWeekNames[dow] ?: "", modifier = Modifier.width(88.dp))
                                    if (enabledState.value) {
                                        OutlinedTextField(value = sState.value, onValueChange = { sState.value = it }, label = { Text("Ini") }, singleLine = true, modifier = Modifier.weight(1f))
                                        Spacer(Modifier.width(4.dp))
                                        OutlinedTextField(value = eState.value, onValueChange = { eState.value = it }, label = { Text("Fin") }, singleLine = true, modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notas (opcional)") },
                    modifier = Modifier.fillMaxWidth()
                )

                if (!errMsg.isNullOrBlank()) {
                    Text(errMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanTitle = title.trim()
                    if (cleanTitle.isBlank()) { errMsg = "Ingresa el título."; return@Button }
                    val sDate = startDateIso.trim().ifBlank { defaultDateIso }
                    if (CalendarScheduleEngine.parseIsoDate(sDate) == null) {
                        errMsg = "Fecha inválida (usa AAAA-MM-DD)."; return@Button
                    }
                    val ownerName = members.firstOrNull { it.userId == ownerId }?.displayName ?: activeDisplayName
                    val lunchList = if (activityType == CalendarActivityType.WORK || activityType == CalendarActivityType.CLASS) {
                        (1..7).mapNotNull { dow ->
                            if (lunchEnabledMap[dow]!!.value) {
                                DayLunchBreak(dow, lunchStartMap[dow]!!.value.trim(), lunchEndMap[dow]!!.value.trim())
                            } else null
                        }
                    } else emptyList()

                    onSave(
                        CalendarActivityEntity(
                            activityId = editing?.activityId ?: System.currentTimeMillis(),
                            homeId = activeHomeId,
                            ownerUserId = ownerId,
                            ownerName = ownerName,
                            title = cleanTitle,
                            activityType = activityType,
                            visibilityScope = visibilityScope,
                            colorHex = colorHex,
                            location = location.trim(),
                            notes = notes.trim(),
                            isRecurringWeekly = isRecurringWeekly,
                            startDateIso = sDate,
                            endDateIso = endDateIso.trim(),
                            isAllDay = if (isRecurringWeekly) false else isAllDay,
                            startTimeText = if (isRecurringWeekly) "" else startTimeText.trim(),
                            endTimeText = if (isRecurringWeekly) "" else endTimeText.trim(),
                            blocksJson = CalendarJsonCodec.encodeBlocks(blocksList.toList()),
                            lunchBreaksJson = CalendarJsonCodec.encodeLunchBreaks(lunchList),
                            googleCalendarId = editing?.googleCalendarId,
                            googleEventId = editing?.googleEventId,
                            isDeleted = false,
                            updatedAtMillis = System.currentTimeMillis(),
                            syncStatus = SyncState.PENDING_UPLOAD
                        )
                    )
                }
            ) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun DayOffEditorDialog(
    editing: CalendarDayOffEntity?,
    defaultDateIso: String,
    activeHomeId: String,
    activeUserId: String,
    activeDisplayName: String,
    members: List<UserAccountEntity>,
    activities: List<CalendarActivityEntity>,
    onDismiss: () -> Unit,
    onSave: (CalendarDayOffEntity) -> Unit
) {
    var title by remember(editing) { mutableStateOf(editing?.title ?: "Día Libre") }
    var ownerId by remember(editing) { mutableStateOf(editing?.ownerUserId ?: activeUserId) }
    var startDateIso by remember(editing) { mutableStateOf(editing?.startDateIso ?: defaultDateIso) }
    var endDateIso by remember(editing) { mutableStateOf(editing?.endDateIso ?: defaultDateIso) }
    var isFullDay by remember(editing) { mutableStateOf(editing?.isFullDay ?: true) }
    var startTimeText by remember(editing) { mutableStateOf(editing?.startTimeText?.ifBlank { "12:00" } ?: "12:00") }
    var endTimeText by remember(editing) { mutableStateOf(editing?.endTimeText?.ifBlank { "23:59" } ?: "23:59") }
    var targetType by remember(editing) { mutableStateOf(editing?.targetActivityType ?: DayOffTargetType.ALL) }
    var targetActivityId by remember(editing) { mutableStateOf(editing?.targetActivityId) }
    var visibilityScope by remember(editing) { mutableStateOf(editing?.visibilityScope ?: RequestScope.EVERYONE) }
    var colorHex by remember(editing) { mutableLongStateOf(editing?.colorHex ?: 0xFFF59E0BL) }
    var errMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pedir Día / Rango / Franja Libre") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Motivo (ej: Día Administrativo, Salida a las 12:00)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Persona:", style = MaterialTheme.typography.labelMedium)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    members.forEach { m ->
                        FilterChip(
                            selected = ownerId == m.userId,
                            onClick = { ownerId = m.userId },
                            label = { Text(m.displayName.split(" ").firstOrNull().orEmpty().ifBlank { m.userId }) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = startDateIso, onValueChange = { startDateIso = it }, label = { Text("Desde (AAAA-MM-DD)") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = endDateIso, onValueChange = { endDateIso = it }, label = { Text("Hasta (AAAA-MM-DD)") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Día(s) completo(s)", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = isFullDay, onCheckedChange = { isFullDay = it })
                }
                if (!isFullDay) {
                    OutlinedButton(
                        onClick = { startTimeText = "12:00"; endTimeText = "23:59" },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Desde las 12:00 hasta fin de la jornada") }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(value = startTimeText, onValueChange = { startTimeText = it }, label = { Text("Desde (HH:mm)") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = endTimeText, onValueChange = { endTimeText = it }, label = { Text("Hasta (HH:mm)") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                }

                Text("Suspende actividades de:", style = MaterialTheme.typography.labelMedium)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = targetType == DayOffTargetType.ALL, onClick = { targetType = DayOffTargetType.ALL }, label = { Text("Todo") })
                    FilterChip(selected = targetType == DayOffTargetType.WORK, onClick = { targetType = DayOffTargetType.WORK }, label = { Text("Trabajo") })
                    FilterChip(selected = targetType == DayOffTargetType.CLASS, onClick = { targetType = DayOffTargetType.CLASS }, label = { Text("Clases") })
                    FilterChip(selected = targetType == DayOffTargetType.SPECIFIC, onClick = { targetType = DayOffTargetType.SPECIFIC }, label = { Text("Una actividad") })
                }
                if (targetType == DayOffTargetType.SPECIFIC) {
                    val ownerActs = activities.filter { it.ownerUserId == ownerId }
                    ownerActs.forEach { act ->
                        FilterChip(
                            selected = targetActivityId == act.activityId,
                            onClick = { targetActivityId = act.activityId },
                            label = { Text(act.title) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = visibilityScope == RequestScope.EVERYONE, onClick = { visibilityScope = RequestScope.EVERYONE }, label = { Text("🏠 Todos") })
                    FilterChip(selected = visibilityScope == RequestScope.SELF, onClick = { visibilityScope = RequestScope.SELF }, label = { Text("🔒 Solo yo") })
                }
                if (!errMsg.isNullOrBlank()) {
                    Text(errMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val sD = CalendarScheduleEngine.parseIsoDate(startDateIso)
                    val eD = CalendarScheduleEngine.parseIsoDate(endDateIso.ifBlank { startDateIso })
                    if (sD == null || eD == null) { errMsg = "Fechas inválidas (usa AAAA-MM-DD)."; return@Button }
                    val ownerName = members.firstOrNull { it.userId == ownerId }?.displayName ?: activeDisplayName
                    onSave(
                        CalendarDayOffEntity(
                            dayOffId = editing?.dayOffId ?: System.currentTimeMillis(),
                            homeId = activeHomeId,
                            ownerUserId = ownerId,
                            ownerName = ownerName,
                            title = title.trim().ifBlank { "Día Libre" },
                            startDateIso = CalendarScheduleEngine.formatIsoDate(sD),
                            endDateIso = CalendarScheduleEngine.formatIsoDate(eD),
                            isFullDay = isFullDay,
                            startTimeText = if (isFullDay) "" else startTimeText.trim(),
                            endTimeText = if (isFullDay) "" else endTimeText.trim(),
                            targetActivityType = targetType,
                            targetActivityId = if (targetType == DayOffTargetType.SPECIFIC) targetActivityId else null,
                            colorHex = colorHex,
                            visibilityScope = visibilityScope,
                            isDeleted = false,
                            updatedAtMillis = System.currentTimeMillis(),
                            syncStatus = SyncState.PENDING_UPLOAD
                        )
                    )
                }
            ) { Text("Guardar Día Libre") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun ChoreEditorDialog(
    editing: HouseholdChoreEntity?,
    defaultDateIso: String,
    activeHomeId: String,
    activeUserId: String,
    members: List<UserAccountEntity>,
    onDismiss: () -> Unit,
    onSave: (HouseholdChoreEntity) -> Unit
) {
    var title by remember(editing) { mutableStateOf(editing?.title ?: "") }
    var notes by remember(editing) { mutableStateOf(editing?.notes ?: "") }
    var scheduleMode by remember(editing) { mutableStateOf(editing?.scheduleMode ?: ChoreScheduleMode.EVERY_N_DAYS) }
    var repeatDaysText by remember(editing) { mutableStateOf((editing?.repeatEveryDays ?: 3).toString()) }
    val selectedWeekdays = remember(editing) {
        mutableStateListOf<Int>().apply {
            val init = editing?.daysOfWeekCsv?.split(",")?.mapNotNull { it.trim().toIntOrNull() }.orEmpty()
            addAll(if (init.isNotEmpty()) init else listOf(2, 5))
        }
    }
    var scheduledTimeText by remember(editing) { mutableStateOf(editing?.scheduledTimeText ?: "") }
    var nextDueDateIso by remember(editing) { mutableStateOf(editing?.nextDueDateIso ?: defaultDateIso) }
    var assignedUserId by remember(editing) { mutableStateOf(editing?.assignedUserId) }
    var visibilityScope by remember(editing) { mutableStateOf(editing?.visibilityScope ?: RequestScope.EVERYONE) }
    var errMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editing == null) "Nuevo Quehacer del Hogar" else "Editar Quehacer") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it; errMsg = null },
                    label = { Text("Quehacer (ej: Sacar basura, Lavar platos)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Frecuencia:", style = MaterialTheme.typography.labelMedium)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = scheduleMode == ChoreScheduleMode.EVERY_N_DAYS, onClick = { scheduleMode = ChoreScheduleMode.EVERY_N_DAYS }, label = { Text("Cada X días") })
                    FilterChip(selected = scheduleMode == ChoreScheduleMode.WEEKLY_DAYS, onClick = { scheduleMode = ChoreScheduleMode.WEEKLY_DAYS }, label = { Text("Días fijos") })
                    FilterChip(selected = scheduleMode == ChoreScheduleMode.ONCE, onClick = { scheduleMode = ChoreScheduleMode.ONCE }, label = { Text("Una vez") })
                }
                if (scheduleMode == ChoreScheduleMode.EVERY_N_DAYS) {
                    OutlinedTextField(
                        value = repeatDaysText,
                        onValueChange = { repeatDaysText = it.filter { c -> c.isDigit() } },
                        label = { Text("Repetir cada cuántos días (tras completarse)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else if (scheduleMode == ChoreScheduleMode.WEEKLY_DAYS) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        (1..7).forEach { dow ->
                            val sel = selectedWeekdays.contains(dow)
                            FilterChip(
                                selected = sel,
                                onClick = { if (sel) selectedWeekdays.remove(dow) else selectedWeekdays.add(dow) },
                                label = { Text(UsachBlockCatalog.dayOfWeekNames[dow]?.take(3) ?: "") }
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = nextDueDateIso, onValueChange = { nextDueDateIso = it }, label = { Text("Próxima fecha (AAAA-MM-DD)") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = scheduledTimeText, onValueChange = { scheduledTimeText = it }, label = { Text("Hora (opc.)") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Text("Asignar a persona (solo esa persona podrá marcar Hecho):", style = MaterialTheme.typography.labelSmall)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = assignedUserId == null, onClick = { assignedUserId = null }, label = { Text("Cualquiera del hogar") })
                    members.forEach { m ->
                        FilterChip(
                            selected = assignedUserId == m.userId,
                            onClick = { assignedUserId = m.userId },
                            label = { Text(m.displayName.split(" ").firstOrNull().orEmpty().ifBlank { m.userId }) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = visibilityScope == RequestScope.EVERYONE, onClick = { visibilityScope = RequestScope.EVERYONE }, label = { Text("🏠 Todos") })
                    FilterChip(selected = visibilityScope == RequestScope.SELF, onClick = { visibilityScope = RequestScope.SELF }, label = { Text("🔒 Solo yo") })
                }
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notas (opcional)") }, modifier = Modifier.fillMaxWidth())
                if (!errMsg.isNullOrBlank()) {
                    Text(errMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanTitle = title.trim()
                    if (cleanTitle.isBlank()) { errMsg = "Ingresa el nombre del quehacer."; return@Button }
                    val parsedDue = CalendarScheduleEngine.parseIsoDate(nextDueDateIso)
                    if (parsedDue == null) { errMsg = "Fecha inválida (usa AAAA-MM-DD)."; return@Button }
                    val assignedName = assignedUserId?.let { uid -> members.firstOrNull { it.userId == uid }?.displayName ?: uid }
                    onSave(
                        HouseholdChoreEntity(
                            choreId = editing?.choreId ?: System.currentTimeMillis(),
                            homeId = activeHomeId,
                            title = cleanTitle,
                            notes = notes.trim(),
                            scheduleMode = scheduleMode,
                            repeatEveryDays = (repeatDaysText.toIntOrNull() ?: 3).coerceAtLeast(1),
                            daysOfWeekCsv = selectedWeekdays.sorted().joinToString(","),
                            scheduledTimeText = scheduledTimeText.trim(),
                            nextDueDateIso = CalendarScheduleEngine.formatIsoDate(parsedDue),
                            assignedUserId = assignedUserId,
                            assignedUserName = assignedName,
                            visibilityScope = visibilityScope,
                            createdByUserId = editing?.createdByUserId ?: activeUserId,
                            lastDoneByUserId = editing?.lastDoneByUserId,
                            lastDoneByName = editing?.lastDoneByName,
                            lastDoneAtMillis = editing?.lastDoneAtMillis,
                            lastDoneDateText = editing?.lastDoneDateText,
                            completionHistoryJson = editing?.completionHistoryJson ?: "[]",
                            isDeleted = false,
                            updatedAtMillis = System.currentTimeMillis(),
                            syncStatus = SyncState.PENDING_UPLOAD
                        )
                    )
                }
            ) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun MarkChoreDoneDialog(
    chore: HouseholdChoreEntity,
    doneByUserId: String,
    doneByName: String,
    onDismiss: () -> Unit,
    onConfirm: (completedAtMillis: Long, completedDate: LocalDate, formattedStamp: String) -> Unit
) {
    val nowTime = remember { LocalDateTime.now() }
    var dateText by remember { mutableStateOf(CalendarScheduleEngine.formatIsoDate(nowTime.toLocalDate())) }
    var timeText by remember { mutableStateOf(nowTime.format(DateTimeFormatter.ofPattern("HH:mm"))) }
    var errMsg by remember { mutableStateOf<String?>(null) }

    val previewDate = CalendarScheduleEngine.parseIsoDate(dateText)
    val previewNext = previewDate?.let { CalendarScheduleEngine.computeNextChoreDueDate(chore, it) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Marcar Hecho: ${chore.title}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Realizado por: $doneByName", fontWeight = FontWeight.SemiBold)
                OutlinedButton(
                    onClick = {
                        val freshNow = LocalDateTime.now()
                        dateText = CalendarScheduleEngine.formatIsoDate(freshNow.toLocalDate())
                        timeText = freshNow.format(DateTimeFormatter.ofPattern("HH:mm"))
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Usar fecha y hora actual (Ahora)") }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = dateText, onValueChange = { dateText = it; errMsg = null }, label = { Text("Fecha (AAAA-MM-DD)") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = timeText, onValueChange = { timeText = it; errMsg = null }, label = { Text("Hora (HH:mm)") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                if (previewNext != null && chore.scheduleMode != ChoreScheduleMode.ONCE) {
                    Text(
                        text = "Próxima programación automática: ${formatReadableDate(previewNext)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (!errMsg.isNullOrBlank()) {
                    Text(errMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val d = CalendarScheduleEngine.parseIsoDate(dateText)
                    val mins = CalendarScheduleEngine.parseTimeMinutes(timeText)
                    if (d == null || mins == null) {
                        errMsg = "Ingresa una fecha (AAAA-MM-DD) y hora (HH:mm) válidas."
                        return@Button
                    }
                    val ldt = LocalDateTime.of(d, LocalTime.of(mins / 60, mins % 60))
                    val epoch = ldt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    val stamp = "${ReceiptDateUtils.normalizeDateText(dateText)} ${CalendarScheduleEngine.formatTimeMinutes(mins)}"
                    onConfirm(epoch, d, stamp)
                }
            ) { Text("Confirmar Hecho") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun TaskEditorDialog(
    editing: CalendarTaskEntity?,
    defaultDateIso: String,
    activeHomeId: String,
    activeUserId: String,
    activeDisplayName: String,
    members: List<UserAccountEntity>,
    onDismiss: () -> Unit,
    onSave: (CalendarTaskEntity) -> Unit
) {
    var title by remember(editing) { mutableStateOf(editing?.title ?: "") }
    var notes by remember(editing) { mutableStateOf(editing?.notes ?: "") }
    var ownerId by remember(editing) { mutableStateOf(editing?.ownerUserId ?: activeUserId) }
    var dueDateIso by remember(editing) { mutableStateOf(editing?.dueDateIso ?: defaultDateIso) }
    var dueTimeText by remember(editing) { mutableStateOf(editing?.dueTimeText ?: "") }
    var priority by remember(editing) { mutableStateOf(editing?.priority ?: TaskPriority.NORMAL) }
    var visibilityScope by remember(editing) { mutableStateOf(editing?.visibilityScope ?: RequestScope.EVERYONE) }
    var errMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editing == null) "Nueva Tarea" else "Editar Tarea") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = title, onValueChange = { title = it; errMsg = null }, label = { Text("Título de la tarea") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = dueDateIso, onValueChange = { dueDateIso = it }, label = { Text("Fecha (AAAA-MM-DD)") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = dueTimeText, onValueChange = { dueTimeText = it }, label = { Text("Hora (opc.)") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Text("Prioridad:", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = priority == TaskPriority.LOW, onClick = { priority = TaskPriority.LOW }, label = { Text("Baja") })
                    FilterChip(selected = priority == TaskPriority.NORMAL, onClick = { priority = TaskPriority.NORMAL }, label = { Text("Normal") })
                    FilterChip(selected = priority == TaskPriority.HIGH, onClick = { priority = TaskPriority.HIGH }, label = { Text("Alta") })
                }
                Text("Persona:", style = MaterialTheme.typography.labelMedium)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    members.forEach { m ->
                        FilterChip(
                            selected = ownerId == m.userId,
                            onClick = { ownerId = m.userId },
                            label = { Text(m.displayName.split(" ").firstOrNull().orEmpty().ifBlank { m.userId }) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = visibilityScope == RequestScope.EVERYONE, onClick = { visibilityScope = RequestScope.EVERYONE }, label = { Text("🏠 Todos") })
                    FilterChip(selected = visibilityScope == RequestScope.SELF, onClick = { visibilityScope = RequestScope.SELF }, label = { Text("🔒 Solo yo") })
                }
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notas (opcional)") }, modifier = Modifier.fillMaxWidth())
                if (!errMsg.isNullOrBlank()) Text(errMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (title.trim().isBlank()) { errMsg = "Ingresa el título."; return@Button }
                    val d = CalendarScheduleEngine.parseIsoDate(dueDateIso)
                    if (d == null) { errMsg = "Fecha inválida (usa AAAA-MM-DD)."; return@Button }
                    val ownerName = members.firstOrNull { it.userId == ownerId }?.displayName ?: activeDisplayName
                    onSave(
                        CalendarTaskEntity(
                            taskId = editing?.taskId ?: System.currentTimeMillis(),
                            homeId = activeHomeId,
                            ownerUserId = ownerId,
                            ownerName = ownerName,
                            title = title.trim(),
                            notes = notes.trim(),
                            dueDateIso = CalendarScheduleEngine.formatIsoDate(d),
                            dueTimeText = dueTimeText.trim(),
                            priority = priority,
                            visibilityScope = visibilityScope,
                            isCompleted = editing?.isCompleted ?: false,
                            completedAtMillis = editing?.completedAtMillis,
                            isDeleted = false,
                            updatedAtMillis = System.currentTimeMillis(),
                            syncStatus = SyncState.PENDING_UPLOAD
                        )
                    )
                }
            ) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun SchedulePdfImportDialog(
    activeHomeId: String,
    activeUserId: String,
    activeDisplayName: String,
    members: List<UserAccountEntity>,
    onDismiss: () -> Unit,
    onImportCourses: (List<CalendarActivityEntity>) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val importer = remember { SchedulePdfOcrImporter(context) }

    var parsedSchedule by remember { mutableStateOf<ParsedUniversitySchedule?>(null) }
    var statusText by remember { mutableStateOf("Selecciona un PDF de horario universitario (ej. Registro Curricular USACH).") }
    var isBusy by remember { mutableStateOf(false) }

    val today = remember { LocalDate.now() }
    var startDateIso by remember { mutableStateOf(CalendarScheduleEngine.formatIsoDate(today)) }
    var endDateIso by remember { mutableStateOf(CalendarScheduleEngine.formatIsoDate(today.plusMonths(4))) }
    var ownerId by remember { mutableStateOf(activeUserId) }
    var visibilityScope by remember { mutableStateOf(RequestScope.EVERYONE) }
    var includeSuggestedLunch by remember { mutableStateOf(true) }
    var lunchStart by remember { mutableStateOf("12:45") }
    var lunchEnd by remember { mutableStateOf("13:45") }

    val selectedCourseIndices = remember { mutableStateListOf<Int>() }

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            isBusy = true
            statusText = "Analizando horario PDF con ML Kit OCR..."
            scope.launch {
                val res = importer.extractScheduleFromPdfUri(uri)
                isBusy = false
                res.onSuccess { sched ->
                    parsedSchedule = sched
                    lunchStart = sched.suggestedLunchStart
                    lunchEnd = sched.suggestedLunchEnd
                    selectedCourseIndices.clear()
                    selectedCourseIndices.addAll(sched.courses.indices)
                    statusText = if (sched.courses.isEmpty()) {
                        "No se detectaron asignaturas en el PDF."
                    } else {
                        "Detectadas ${sched.courses.size} asignaturas (${sched.semesterTitle}). Revisa las salas y bloques antes de importar."
                    }
                }.onFailure { err ->
                    statusText = err.message ?: "Error al leer el PDF."
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Importar Horario desde PDF") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(enabled = !isBusy, onClick = { pdfPicker.launch(arrayOf("application/pdf")) }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (isBusy) "Leyendo PDF..." else "Seleccionar Horario PDF")
                }
                Text(statusText, style = MaterialTheme.typography.bodySmall)

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = startDateIso, onValueChange = { startDateIso = it }, label = { Text("Inicio (AAAA-MM-DD)") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = endDateIso, onValueChange = { endDateIso = it }, label = { Text("Fin (AAAA-MM-DD)") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    members.forEach { m ->
                        FilterChip(selected = ownerId == m.userId, onClick = { ownerId = m.userId }, label = { Text(m.displayName.split(" ").firstOrNull().orEmpty().ifBlank { m.userId }) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = visibilityScope == RequestScope.EVERYONE, onClick = { visibilityScope = RequestScope.EVERYONE }, label = { Text("🏠 Todos") })
                    FilterChip(selected = visibilityScope == RequestScope.SELF, onClick = { visibilityScope = RequestScope.SELF }, label = { Text("🔒 Solo yo") })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = includeSuggestedLunch, onCheckedChange = { includeSuggestedLunch = it })
                    Text("Incluir ventana almuerzo ($lunchStart–$lunchEnd)", style = MaterialTheme.typography.bodySmall)
                }

                parsedSchedule?.courses?.forEachIndexed { idx, course ->
                    val checked = selectedCourseIndices.contains(idx)
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { on -> if (on) selectedCourseIndices.add(idx) else selectedCourseIndices.remove(idx) }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${course.courseName} (${course.code})", fontWeight = FontWeight.Bold)
                                    Text("Horario: ${course.scheduleCode} · ${course.blocks.size} bloques", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            course.blocks.forEach { b ->
                                val dName = UsachBlockCatalog.dayOfWeekNames[b.dayOfWeek]?.take(3) ?: "D${b.dayOfWeek}"
                                Text("• $dName ${b.startTime}–${b.endTime} · ${b.location.ifBlank { "Sala por confirmar" }}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = parsedSchedule != null && selectedCourseIndices.isNotEmpty(),
                onClick = {
                    val sched = parsedSchedule ?: return@Button
                    val baseNow = System.currentTimeMillis()
                    val ownerName = members.firstOrNull { it.userId == ownerId }?.displayName ?: activeDisplayName
                    val lunchList = if (includeSuggestedLunch) {
                        (1..5).map { dow -> DayLunchBreak(dow, lunchStart.trim(), lunchEnd.trim()) }
                    } else emptyList()
                    val entities = selectedCourseIndices.distinct().mapIndexedNotNull { idx, cIdx ->
                        val course = sched.courses.getOrNull(cIdx) ?: return@mapIndexedNotNull null
                        val distinctRooms = course.blocks.map { it.location }.filter { it.isNotBlank() }.distinct().joinToString(" / ")
                        CalendarActivityEntity(
                            activityId = baseNow + idx + 1L,
                            homeId = activeHomeId,
                            ownerUserId = ownerId,
                            ownerName = ownerName,
                            title = course.courseName,
                            activityType = CalendarActivityType.CLASS,
                            visibilityScope = visibilityScope,
                            colorHex = course.colorHex,
                            location = distinctRooms,
                            notes = "Código ${course.code} (${course.coord}) · ${course.scheduleCode} · ${sched.semesterTitle}",
                            isRecurringWeekly = true,
                            startDateIso = startDateIso.trim(),
                            endDateIso = endDateIso.trim(),
                            isAllDay = false,
                            blocksJson = CalendarJsonCodec.encodeBlocks(course.blocks),
                            lunchBreaksJson = CalendarJsonCodec.encodeLunchBreaks(lunchList),
                            isDeleted = false,
                            updatedAtMillis = baseNow + idx,
                            syncStatus = SyncState.PENDING_UPLOAD
                        )
                    }
                    onImportCourses(entities)
                }
            ) { Text("Importar Seleccionados") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun GoogleCalendarSyncDialog(
    homeId: String,
    activeUserId: String,
    activeDisplayName: String,
    dao: HogarDao,
    sessionPrefs: AppSessionPrefs,
    onDismiss: () -> Unit,
    onSyncComplete: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val manager = remember { GoogleCalendarSyncManager(context, dao) }

    var hasPerm by remember { mutableStateOf(manager.hasCalendarPermissions()) }
    var calendars by remember { mutableStateOf<List<DeviceGoogleCalendarInfo>>(emptyList()) }
    var selectedCalId by remember { mutableLongStateOf(sessionPrefs.getSelectedGoogleCalendarId()) }
    var importVis by remember { mutableStateOf(RequestScope.EVERYONE) }
    var statusText by remember { mutableStateOf("Conecta un calendario de Google de tu teléfono para sincronizar eventos en ambos sentidos.") }
    var isBusy by remember { mutableStateOf(false) }

    fun loadCalendars() {
        scope.launch {
            val found = manager.listWritableCalendars()
            calendars = found
            if (found.isNotEmpty() && found.none { it.calendarId == selectedCalId }) {
                selectedCalId = found.first().calendarId
            }
            if (found.isEmpty()) {
                statusText = "No se encontraron calendarios grabables en el dispositivo."
            }
        }
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        hasPerm = res[Manifest.permission.READ_CALENDAR] == true && res[Manifest.permission.WRITE_CALENDAR] == true
        if (hasPerm) loadCalendars()
    }

    androidx.compose.runtime.LaunchedEffect(hasPerm) {
        if (hasPerm) loadCalendars()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sincronizar con Google Calendar") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(statusText, style = MaterialTheme.typography.bodySmall)
                if (!hasPerm) {
                    Button(
                        onClick = {
                            permLauncher.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Conceder Permisos de Calendario") }
                } else {
                    Text("Visibilidad al importar eventos de Google:", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = importVis == RequestScope.EVERYONE, onClick = { importVis = RequestScope.EVERYONE }, label = { Text("🏠 Todos") })
                        FilterChip(selected = importVis == RequestScope.SELF, onClick = { importVis = RequestScope.SELF }, label = { Text("🔒 Solo yo") })
                    }
                    Text("Selecciona tu calendario:", style = MaterialTheme.typography.labelMedium)
                    calendars.forEach { cal ->
                        FilterChip(
                            selected = selectedCalId == cal.calendarId,
                            onClick = { selectedCalId = cal.calendarId },
                            label = {
                                Text(
                                    text = "${cal.displayName} (${cal.accountName.ifBlank { cal.accountType }})",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isBusy && hasPerm && selectedCalId > 0L,
                onClick = {
                    val chosen = calendars.firstOrNull { it.calendarId == selectedCalId }
                    if (chosen != null) {
                        sessionPrefs.saveSelectedGoogleCalendar(chosen.calendarId, chosen.displayName)
                    }
                    isBusy = true
                    statusText = "Sincronizando horarios y eventos con Google Calendar..."
                    scope.launch {
                        val res = manager.syncTwoWay(homeId, activeUserId, activeDisplayName, selectedCalId, importVis)
                        isBusy = false
                        res.onSuccess { sum ->
                            onSyncComplete("Google Calendar: ${sum.pushedSlots} bloques enviados, ${sum.importedEvents} eventos importados.")
                        }.onFailure { err ->
                            statusText = err.message ?: "Error al sincronizar con Google Calendar."
                        }
                    }
                }
            ) { Text(if (isBusy) "Sincronizando..." else "Sincronizar Ahora") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } }
    )
}
