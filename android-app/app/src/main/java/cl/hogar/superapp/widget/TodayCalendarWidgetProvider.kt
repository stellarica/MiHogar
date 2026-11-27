package cl.hogar.superapp.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import cl.hogar.superapp.MainActivity
import cl.hogar.superapp.R
import cl.hogar.superapp.data.calendar.CalendarScheduleEngine
import cl.hogar.superapp.data.local.AppDatabase
import cl.hogar.superapp.data.ocr_and_sync.AppSessionPrefs
import kotlinx.coroutines.runBlocking
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class TodayCalendarWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (appWidgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH || intent.action == Intent.ACTION_DATE_CHANGED) {
            refreshAllWidgets(context)
        }
    }

    companion object {
        const val ACTION_REFRESH = "cl.hogar.superapp.widget.ACTION_REFRESH_AGENDA"

        fun refreshAllWidgets(context: Context?) {
            if (context == null) return
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, TodayCalendarWidgetProvider::class.java))
            if (ids.isEmpty()) return
            for (id in ids) {
                updateWidget(context, manager, id)
            }
            @Suppress("DEPRECATION")
            manager.notifyAppWidgetViewDataChanged(ids, R.id.widget_list)
        }

        private fun updateWidget(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_today_calendar)
            val today = LocalDate.now()
            val fmt = DateTimeFormatter.ofPattern("EEE dd MMM", Locale("es", "CL"))
            views.setTextViewText(R.id.widget_title, "MiHogar · ${today.format(fmt)}")

            val prefs = AppSessionPrefs(context).load()
            views.setTextViewText(R.id.widget_subtitle, "${prefs.displayName} · Toca para abrir Agenda")

            val serviceIntent = Intent(context, TodayCalendarRemoteViewsService::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                data = Uri.parse(toUri(Intent.URI_INTENT_SCHEME))
            }
            @Suppress("DEPRECATION")
            views.setRemoteAdapter(R.id.widget_list, serviceIntent)
            views.setEmptyView(R.id.widget_list, R.id.widget_empty)

            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra("open_tab", 5)
            }
            val openPending = PendingIntent.getActivity(
                context,
                9100 + appWidgetId,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_header_row, openPending)
            views.setOnClickPendingIntent(R.id.widget_empty, openPending)
            views.setPendingIntentTemplate(R.id.widget_list, openPending)

            val refreshIntent = Intent(context, TodayCalendarWidgetProvider::class.java).apply {
                action = ACTION_REFRESH
            }
            val refreshPending = PendingIntent.getBroadcast(
                context,
                9200,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_btn_refresh, refreshPending)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}

class TodayCalendarRemoteViewsService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        TodayCalendarWidgetFactory(applicationContext)
}

private data class WidgetRowItem(
    val badge: String,
    val title: String,
    val detail: String
)

private class TodayCalendarWidgetFactory(
    private val context: Context
) : RemoteViewsService.RemoteViewsFactory {

    private var rows: List<WidgetRowItem> = emptyList()

    override fun onCreate() {}

    override fun onDataSetChanged() {
        val session = AppSessionPrefs(context).load()
        val dao = AppDatabase.getInstance(context).hogarDao()
        val today = LocalDate.now()

        val built = mutableListOf<WidgetRowItem>()
        runBlocking {
            val activities = dao.getCalendarActivitiesForHomeOnce(session.selectedHomeId)
            val daysOff = dao.getCalendarDaysOffForHomeOnce(session.selectedHomeId)
            val tasks = dao.getCalendarTasksForHomeOnce(session.selectedHomeId)
            val chores = dao.getHouseholdChoresForHomeOnce(session.selectedHomeId)

            val snap = CalendarScheduleEngine.buildDayTimeline(
                date = today,
                viewerUserId = session.userId,
                personFilterUserId = null,
                activities = activities,
                daysOff = daysOff,
                tasks = tasks,
                chores = chores,
                today = today
            )

            snap.activeDaysOff.forEach { off ->
                val range = if (off.isFullDay) "Día Libre" else "${off.startTimeText}-${off.endTimeText}"
                built.add(
                    WidgetRowItem(
                        badge = "🏖️",
                        title = off.title,
                        detail = "$range · ${off.ownerName.ifBlank { off.ownerUserId }}"
                    )
                )
            }

            snap.timelineBlocks.forEach { blk ->
                val badge = if (blk.isLunchBreak) "🍽️ ${blk.startTimeText}" else if (blk.isAllDay) "Todo el día" else blk.startTimeText
                val timePart = if (!blk.isAllDay && blk.endTimeText.isNotBlank()) "${blk.startTimeText}-${blk.endTimeText}" else ""
                val locPart = blk.location.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""
                val whoPart = blk.ownerName.takeIf { it.isNotBlank() && !blk.isLunchBreak }?.let { " · $it" } ?: ""
                built.add(
                    WidgetRowItem(
                        badge = badge,
                        title = blk.title,
                        detail = "$timePart$locPart$whoPart".trim().trimStart('·').trim()
                    )
                )
            }

            snap.choresForDay.forEach { ch ->
                val chore = ch.chore
                val badge = if (ch.isCompletedOnThisDate) "✅" else chore.scheduledTimeText.ifBlank { "🧹" }
                val who = when {
                    ch.isCompletedOnThisDate && ch.completionOnThisDate != null ->
                        "Hecho por ${ch.completionOnThisDate.doneByName}"
                    !chore.assignedUserName.isNullOrBlank() -> "Asignado: ${chore.assignedUserName}"
                    else -> "Quehacer del hogar"
                }
                built.add(
                    WidgetRowItem(
                        badge = badge,
                        title = chore.title,
                        detail = who
                    )
                )
            }

            snap.tasksForDay.forEach { task ->
                val badge = if (task.isCompleted) "☑️" else task.dueTimeText.ifBlank { "📌" }
                built.add(
                    WidgetRowItem(
                        badge = badge,
                        title = task.title,
                        detail = if (task.isCompleted) "Completada" else "Tarea (${task.priority})"
                    )
                )
            }
        }
        rows = built
    }

    override fun onDestroy() {
        rows = emptyList()
    }

    override fun getCount(): Int = rows.size

    override fun getViewAt(position: Int): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_today_calendar_item)
        val item = rows.getOrNull(position) ?: return rv
        rv.setTextViewText(R.id.widget_item_badge, item.badge)
        rv.setTextViewText(R.id.widget_item_title, item.title)
        rv.setTextViewText(R.id.widget_item_detail, item.detail.ifBlank { "MiHogar" })
        rv.setOnClickFillInIntent(R.id.widget_item_container, Intent())
        return rv
    }

    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount(): Int = 1
    override fun getItemId(position: Int): Long = position.toLong()
    override fun hasStableIds(): Boolean = false
}
