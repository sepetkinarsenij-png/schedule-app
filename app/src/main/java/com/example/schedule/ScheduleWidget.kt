package com.example.schedule

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import java.util.Calendar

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

class ScheduleWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) manager.updateAppWidget(id, build(context))
    }

    companion object {
        fun updateAll(ctx: Context) {
            val manager = AppWidgetManager.getInstance(ctx)
            val ids = manager.getAppWidgetIds(ComponentName(ctx, ScheduleWidget::class.java))
            for (id in ids) manager.updateAppWidget(id, build(ctx))
        }

        // Возвращает миллисекунды для момента minute (минуты от полуночи) через dayOffset дней
        private fun atMillis(minute: Int, dayOffset: Int): Long {
            val c = Calendar.getInstance()
            c.add(Calendar.DAY_OF_YEAR, dayOffset)
            c.set(Calendar.HOUR_OF_DAY, minute / 60)
            c.set(Calendar.MINUTE, minute % 60)
            c.set(Calendar.SECOND, 0)
            c.set(Calendar.MILLISECOND, 0)
            return c.timeInMillis
        }

        private fun showLesson(
            views: RemoteViews,
            label: String,
            lesson: WLesson,
            timerTarget: Long?
        ) {
            views.setTextViewText(R.id.label, label)
            views.setTextViewText(R.id.subject, lesson.subject)

            val startText = String.format("%02d:%02d", lesson.start / 60, lesson.start % 60)
            val roomText = if (lesson.room.isNotEmpty()) "Кабинет ${lesson.room} · " else ""
            views.setTextViewText(R.id.room, roomText + "начало $startText")

            if (timerTarget == null) {
                views.setViewVisibility(R.id.timer, View.GONE)
            } else {
                views.setViewVisibility(R.id.timer, View.VISIBLE)
                views.setChronometerCountDown(R.id.timer, true)
                views.setChronometer(
                    R.id.timer,
                    SystemClock.elapsedRealtime() + (timerTarget - System.currentTimeMillis()),
                    null,
                    true
                )
            }
        }

        fun build(ctx: Context): RemoteViews {
            val views = RemoteViews(ctx.packageName, R.layout.widget_schedule)
            val prefs = ctx.getSharedPreferences("schedule", Context.MODE_PRIVATE)
            val slots = Parser.slots(prefs.getString("times", "") ?: "")
            val days = Parser.days(prefs.getString("days", "") ?: "", slots)

            val now = Calendar.getInstance()
            val dow = (now.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1 // Пн=1 ... Вс=7
            val mins = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)

            // 1. Урок идёт прямо сейчас: отсчёт до его конца
            val today = days[dow].orEmpty()
            val current = today.firstOrNull { mins >= it.start && mins < it.end }
            if (current != null) {
                showLesson(
                    views,
                    "Идёт, до конца",
                    current,
                    atMillis(current.end, 0)
                )
                return views
            }

            // 2. Ищем ближайший урок: сегодня позже сейчас, потом следующие дни
            for (off in 0..7) {
                val d = (dow - 1 + off) % 7 + 1
                val list = days[d].orEmpty()
                val found = if (off == 0) list.firstOrNull { it.start > mins } else list.firstOrNull()
                if (found != null) {
                    if (off == 0) {
                        showLesson(
                            views,
                            "Следующий урок, до начала",
                            found,
                            atMillis(found.start, 0)
                        )
                    } else {
                        // Дальше сегодня: отсчёта нет, просто время начала
                        val label = if (off == 1) "Завтра" else "Ближайший урок"
                        showLesson(views, label, found, null)
                    }
                    return views
                }
            }

            // 3. Уроков нет вообще
            views.setTextViewText(R.id.label, "Расписание")
            views.setTextViewText(R.id.subject, "Уроков нет")
            views.setTextViewText(R.id.room, "")
            views.setViewVisibility(R.id.timer, View.GONE)
            return views
        }
    }
}