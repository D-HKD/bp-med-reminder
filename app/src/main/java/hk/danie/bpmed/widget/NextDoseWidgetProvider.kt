package hk.danie.bpmed.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import hk.danie.bpmed.R
import hk.danie.bpmed.core.NextDoseWidgetLogic
import hk.danie.bpmed.core.NextDoseWidgetState
import hk.danie.bpmed.core.TimeUtils
import hk.danie.bpmed.data.ReminderStore
import hk.danie.bpmed.reminder.ReminderEngine
import hk.danie.bpmed.ui.MainActivity
import java.time.ZoneId

class NextDoseWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { appWidgetId ->
            updateWidget(context.applicationContext, appWidgetManager, appWidgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_WIDGET_TAKEN) {
            handleTaken(context, intent)
            return
        }
        super.onReceive(context, intent)
    }

    private fun handleTaken(context: Context, intent: Intent) {
        val medId = intent.getStringExtra(EXTRA_MED_ID) ?: return
        val time = intent.getStringExtra(EXTRA_TIME) ?: return
        val scheduledAt = intent.getLongExtra(EXTRA_SCHEDULED_AT, 0L)
        if (scheduledAt <= 0L) return

        val now = System.currentTimeMillis()
        // The widget only records a dose while it is in the same two-hour
        // alert window that the in-app reminder uses.
        if (now < scheduledAt || now > scheduledAt + TimeUtils.ALERT_WINDOW_MS) {
            updateAll(context)
            return
        }
        val store = ReminderStore(context)
        val med = store.findMedication(medId)
        if (med == null || !med.enabled || time !in med.times ||
            store.takenEntry(medId, scheduledAt) != null
        ) {
            updateAll(context)
            return
        }
        val recorded = ReminderEngine.markTaken(context, medId, time, scheduledAt)
        if (!recorded) updateAll(context)
    }

    companion object {
        const val ACTION_WIDGET_TAKEN = "hk.danie.bpmed.action.WIDGET_TAKEN"

        private const val EXTRA_MED_ID = "widget_med_id"
        private const val EXTRA_TIME = "widget_time"
        private const val EXTRA_SCHEDULED_AT = "widget_scheduled_at"
        private const val PI_FLAGS =
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        fun updateAll(context: Context) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext)
            val ids = manager.getAppWidgetIds(
                ComponentName(appContext, NextDoseWidgetProvider::class.java)
            )
            ids.forEach { appWidgetId ->
                updateWidget(appContext, manager, appWidgetId)
            }
        }

        private fun updateWidget(
            context: Context,
            manager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val store = ReminderStore(context)
            val state = NextDoseWidgetLogic.snapshot(
                store.medications(),
                store.history(),
                System.currentTimeMillis(),
                ZoneId.systemDefault()
            )
            val views = RemoteViews(context.packageName, R.layout.widget_next_dose)
            views.setTextViewText(R.id.widgetHeadline, state.headline)
            views.setTextViewText(R.id.widgetTime, state.timeText)
            views.setTextViewText(R.id.widgetMed, state.medText)
            views.setViewVisibility(
                R.id.widgetTime,
                if (state.timeText.isEmpty()) View.GONE else View.VISIBLE
            )
            views.setViewVisibility(
                R.id.widgetTaken,
                if (state.mode == NextDoseWidgetState.Mode.NONE) View.GONE else View.VISIBLE
            )
            views.setTextViewText(
                R.id.widgetTaken,
                if (state.canTake) {
                    context.getString(R.string.widget_taken)
                } else {
                    context.getString(R.string.widget_wait)
                }
            )
            views.setBoolean(R.id.widgetTaken, "setEnabled", state.canTake)
            views.setFloat(R.id.widgetTaken, "setAlpha", if (state.canTake) 1f else 0.45f)

            views.setOnClickPendingIntent(
                R.id.widgetRoot,
                PendingIntent.getActivity(
                    context,
                    appWidgetId,
                    Intent(context, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    },
                    PI_FLAGS
                )
            )

            if (state.medId != null && state.doseTime != null && state.scheduledAt != null) {
                val actionIntent = Intent(context, NextDoseWidgetProvider::class.java).apply {
                    action = ACTION_WIDGET_TAKEN
                    putExtra(EXTRA_MED_ID, state.medId)
                    putExtra(EXTRA_TIME, state.doseTime)
                    putExtra(EXTRA_SCHEDULED_AT, state.scheduledAt)
                }
                views.setOnClickPendingIntent(
                    R.id.widgetTaken,
                    PendingIntent.getBroadcast(
                        context,
                        appWidgetId * 31 + 7,
                        actionIntent,
                        PI_FLAGS
                    )
                )
            }
            manager.updateAppWidget(appWidgetId, views)
        }
    }
}
