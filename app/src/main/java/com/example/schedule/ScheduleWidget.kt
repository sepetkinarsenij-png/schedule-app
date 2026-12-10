package com.example.schedule

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.RemoteViews
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

data class WLesson(val start: Int, val end: Int, val subject: String, val room: String)

object Parser {
    private val dayNames = mapOf(
        "пн" to 1, "вт" to 2, "ср" to 3, "чт" to 4, "пт" to 5, "сб" to 6, "вс" to 7
    )

    fun toMin(t: String): Int? {
        val p = t.trim().split(":")
        if (p.size != 2) return null
        val h = p[0].toIntOrNull() ?: return null
        val m = p[1].toIntOrNull() ?: return null
        return h * 60 + m
    }

    fun slots(text: String): Map<String, Pair<Int, Int>> =
        text.lines().mapNotNull { line ->
            val p = line.split(";").map { it.trim() }
            if (p.size < 3) return@mapNotNull null
            val s = toMin(p[1]) ?: return@mapNotNull null
            val e = toMin(p[2]) ?: return@mapNotNull null
            p[0] to (s to e)
        }.toMap()

    fun days(text: String, slots: Map<String, Pair<Int, Int>>): Map<Int, List<WLesson>> {
        val result = mutableMapOf<Int, MutableList<WLesson>>()
        for (line in text.lines()) {
            val p = line.split(";").map { it.trim() }
            if (p.isEmpty()) continue
            val day = dayNames[p[0].lowercase().take(2)] ?: continue
            val list = result.getOrPut(day) { mutableListOf() }
            for (item in p.drop(1)) {
                val f = item.split("|").map { it.trim() }
                if (f.size < 2 || f[1].isEmpty()) continue
                val (s, e) = slots[f[0]] ?: continue
                list.add(WLesson(s, e, f[1], f.getOrElse(2) { "" }))
            }
        }
        return result.mapValues { entry -> entry.value.sortedBy { it.start } }
    }
}

object WidgetSettings {
    val SIZES = listOf(1 to 2, 2 to 2, 3 to 3, 4 to 2, 5 to 3)

    data class Look(
        val subject: Boolean,
        val room: Boolean,
        val start: Boolean,
        val timer: Boolean,
        val clock: Boolean,
        val date: Boolean,
        val align: String
    )

    fun cellsOf(opts: Bundle): Pair<Int, Int> {
        val w = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 110)
        val h = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110)
        return ((w + 30) / 70) to ((h + 30) / 70)
    }

    fun sizeFor(opts: Bundle): Pair<Int, Int> {
        val (cols, rows) = cellsOf(opts)
        return SIZES.minByOrNull { abs(it.first - cols) + abs(it.second - rows) } ?: (2 to 2)
    }

    fun look(p: SharedPreferences, size: Pair<Int, Int>): Look {
        val k = "${size.first}x${size.second}_"
        return Look(
            subject = p.getBoolean(k + "subject", true),
            room = p.getBoolean(k + "room", true),
            start = p.getBoolean(k + "start", true),
            timer = p.getBoolean(k + "timer", true),
            clock = p.getBoolean(k + "clock", false),
            date = p.getBoolean(k + "date", false),
            align = p.getString(k + "align", "left") ?: "left"
        )
    }
}

class ScheduleWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) {
            manager.updateAppWidget(id, build(context, manager.getAppWidgetOptions(id)))
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        manager.updateAppWidget(appWidgetId, build(context, newOptions))
    }

    companion object {

        fun updateAll(ctx: Context) {
            val m = AppWidgetManager.getInstance(ctx)
            val ids = m.getAppWidgetIds(ComponentName(ctx, ScheduleWidget::class.java))
            for (id in ids) m.updateAppWidget(id, build(ctx, m.getAppWidgetOptions(id)))
        }

        private class Info(val label: String, val lesson: WLesson?, val target: Long?)

        private fun atMillis(minute: Int, dayOffset: Int): Long {
            val c = Calendar.getInstance()
            c.add(Calendar.DAY_OF_YEAR, dayOffset)
            c.set(Calendar.HOUR_OF_DAY, minute / 60)
            c.set(Calendar.MINUTE, minute % 60)
            c.set(Calendar.SECOND, 0)
            c.set(Calendar.MILLISECOND, 0)
            return c.timeInMillis
        }

        private fun findLesson(days: Map<Int, List<WLesson>>, now: Calendar): Info {
            val dow = (now.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1
            val mins = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)

            val current = days[dow].orEmpty().firstOrNull { mins >= it.start && mins < it.end }
            if (current != null) {
                return Info("Идёт, до конца", current, atMillis(current.end, 0))
            }

            for (off in 0..7) {
                val d = (dow - 1 + off) % 7 + 1
                val list = days[d].orEmpty()
                val found = if (off == 0) list.firstOrNull { it.start > mins } else list.firstOrNull()
                if (found != null) {
                    return if (off == 0) {
                        Info("Следующий урок, до начала", found, atMillis(found.start, 0))
                    } else {
                        Info(if (off == 1) "Завтра" else "Ближайший урок", found, null)
                    }
                }
            }
            return Info("Расписание", null, null)
        }

        private fun fmt(minute: Int) = String.format("%02d:%02d", minute / 60, minute % 60)

        private fun setVisible(views: RemoteViews, id: Int, on: Boolean) {
            views.setViewVisibility(id, if (on) View.VISIBLE else View.GONE)
        }

        fun build(ctx: Context, opts: Bundle): RemoteViews {
            val views = RemoteViews(ctx.packageName, R.layout.widget_schedule)
            val schedule = ctx.getSharedPreferences("schedule", Context.MODE_PRIVATE)
            val settings = ctx.getSharedPreferences("widget_settings", Context.MODE_PRIVATE)

            val size = WidgetSettings.sizeFor(opts)
            val (cols, rows) = WidgetSettings.cellsOf(opts)
            val look = WidgetSettings.look(settings, size)
            val slots = Parser.slots(schedule.getString("times", "") ?: "")
            val days = Parser.days(schedule.getString("days", "") ?: "", slots)
            val info = findLesson(days, Calendar.getInstance())
            val l = info.lesson

            val subjSp = when { cols <= 1 -> 14f; cols <= 2 -> 16f; else -> 20f }
            val timerSp = when { cols <= 1 -> 18f; cols <= 2 -> 22f; else -> 28f }
            val smallSp = if (cols <= 1) 10f else 12f
            views.setTextViewTextSize(R.id.subject, TypedValue.COMPLEX_UNIT_SP, subjSp)
            views.setTextViewTextSize(R.id.timer, TypedValue.COMPLEX_UNIT_SP, timerSp)
            views.setTextViewTextSize(R.id.room, TypedValue.COMPLEX_UNIT_SP, smallSp + 1)
            views.setTextViewTextSize(R.id.start, TypedValue.COMPLEX_UNIT_SP, smallSp)
            views.setTextViewTextSize(R.id.date, TypedValue.COMPLEX_UNIT_SP, smallSp)

            val horizontal = when (look.align) {
                "center" -> Gravity.CENTER_HORIZONTAL
                "right" -> Gravity.END
                else -> Gravity.START
            }
            val vertical = if (rows >= 3) Gravity.CENTER_VERTICAL else Gravity.TOP
            views.setInt(R.id.root, "setGravity", horizontal or vertical)
            for (id in listOf(R.id.label, R.id.clock, R.id.subject, R.id.room,
                R.id.start, R.id.timer, R.id.date)) {
                views.setInt(id, "setGravity", horizontal)
            }

            views.setTextViewText(R.id.label, info.label)
            views.setTextViewText(R.id.subject, l?.subject ?: "Уроков нет")
            views.setTextViewText(
                R.id.room,
                if (l != null && l.room.isNotEmpty()) "Кабинет ${l.room}" else ""
            )
            views.setTextViewText(R.id.start, if (l != null) "начало ${fmt(l.start)}" else "")
            views.setTextViewText(
                R.id.date,
                SimpleDateFormat("EEE, d MMM", Locale("ru")).format(Calendar.getInstance().time)
            )

            setVisible(views, R.id.subject, look.subject)
            setVisible(views, R.id.room, look.room)
            setVisible(views, R.id.start, look.start && l != null)
            setVisible(views, R.id.clock, look.clock)
            setVisible(views, R.id.date, look.date)

            val target = info.target
            val timerOn = look.timer && target != null
            setVisible(views, R.id.timer, timerOn)
            if (target != null && timerOn) {
                views.setChronometerCountDown(R.id.timer, true)
                views.setChronometer(
                    R.id.timer,
                    SystemClock.elapsedRealtime() + (target - System.currentTimeMillis()),
                    null,
                    true
                )
            }
            return views
        }
    }
}