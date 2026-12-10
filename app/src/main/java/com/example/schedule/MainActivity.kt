package com.example.schedule

import android.app.TimePickerDialog
import android.content.SharedPreferences
import android.os.Bundle
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

data class Slot(val num: String, val start: String, val end: String)
data class Lesson(val slot: String, val subject: String, val room: String)

class MainActivity : AppCompatActivity() {

    private val slots = mutableListOf<Slot>()
    private val days = Array(7) { mutableListOf<Lesson>() } // 0 = Пн ... 6 = Вс
    private var selectedDay = 0

    private lateinit var prefs: SharedPreferences
    private lateinit var slotsBox: LinearLayout
    private lateinit var dayRow: LinearLayout
    private lateinit var lessonsBox: LinearLayout
    private val dayButtons = mutableListOf<Button>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = getSharedPreferences("schedule", MODE_PRIVATE)
        slotsBox = findViewById(R.id.slotsBox)
        dayRow = findViewById(R.id.dayRow)
        lessonsBox = findViewById(R.id.lessonsBox)

        loadData()
        buildDayButtons()

        findViewById<Button>(R.id.addSlot).setOnClickListener { slotDialog(null) }
        findViewById<Button>(R.id.addLesson).setOnClickListener { lessonDialog(null) }
        findViewById<Button>(R.id.save).setOnClickListener { saveData() }

        renderSlots()
        renderDays()
    }

    private fun loadData() {
        slots.clear()
        days.forEach { it.clear() }

        val timesText = prefs.getString("times", DEFAULT_TIMES) ?: DEFAULT_TIMES
        timesText.lines().forEach { line ->
            val p = line.split(";").map { it.trim() }
            if (p.size >= 3 && p[0].isNotEmpty()) slots.add(Slot(p[0], p[1], p[2]))
        }

        val daysText = prefs.getString("days", "") ?: ""
        daysText.lines().forEach { line ->
            val p = line.split(";").map { it.trim() }
            val idx = DAY_KEYS.indexOf(p[0].lowercase().take(2))
            if (idx < 0) return@forEach
            p.drop(1).forEach { item ->
                val f = item.split("|").map { it.trim() }
                if (f.size >= 2 && f[1].isNotEmpty()) {
                    val slotNum = f[0]
                    val slotData = slots.firstOrNull { it.num == slotNum }
                    if (slotData != null) {
                        val startMin = toMin(slotData.start)
                        val endMin = toMin(slotData.end)
                        days[idx].add(Lesson(startMin, endMin, f[1], f.getOrElse(2) { "" }))
                    }
                }
            }
        }
    }

    private fun saveData() {
        val times = slots.sortedBy { toMin(it.start) }
            .joinToString("\n") { "${it.num};${it.start};${it.end}" }

        val daysText = days.indices
            .filter { days[it].isNotEmpty() }
            .joinToString("\n") { i ->
                DAY_KEYS[i] + ";" + days[i].joinToString(";") { lesson ->
                    val slotNum = slots.firstOrNull { toMin(it.start) == lesson.start }?.num ?: "?"
                    "$slotNum|${lesson.subject}|${lesson.room}"
                }
            }

        prefs.edit()
            .putString("times", times)
            .putString("days", daysText)
            .apply()
        ScheduleWidget.updateAll(this)
        toast("Сохранено")
    }

    private fun buildDayButtons() {
        dayRow.removeAllViews()
        dayButtons.clear()
        DAY_NAMES.forEachIndexed { i, name ->
            val b = Button(this).apply {
                text = name
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    selectedDay = i
                    renderDays()
                }
            }
            dayButtons.add(b)
            dayRow.addView(b)
        }
    }

    private fun renderDays() {
        dayButtons.forEachIndexed { i, b -> b.alpha = if (i == selectedDay) 1f else 0.5f }
        renderLessons()
    }

    private fun renderLessons() {
        lessonsBox.removeAllViews()
        val list = days[selectedDay].sortedBy { it.start }

        if (list.isEmpty()) {
            lessonsBox.addView(TextView(this).apply { text = "В этот день уроков нет" })
            return
        }
        list.forEach { l ->
            val room = if (l.room.isNotEmpty()) "  · каб. ${l.room}" else ""
            val slotName = slots.firstOrNull { toMin(it.start) == l.start }?.num ?: ""
            lessonsBox.addView(TextView(this).apply {
                text = "$slotName   ${l.subject}$room"
                textSize = 16f
                setPadding(0, 20, 0, 20)
                setOnClickListener { lessonDialog(l) }
            })
        }
    }

    private fun renderSlots() {
        slotsBox.removeAllViews()
        if (slots.isEmpty()) {
            slotsBox.addView(TextView(this).apply { text = "Звонков нет. Нажми «+ Звонок»" })
        }
        slots.sortedBy { toMin(it.start) }.forEach { s ->
            slotsBox.addView(TextView(this).apply {
                text = "${s.num}   ${s.start} – ${s.end}"
                textSize = 16f
                setPadding(0, 20, 0, 20)
                setOnClickListener { slotDialog(s) }
            })
        }
    }

    private fun slotDialog(existing: Slot?) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 0)
        }
        val numEdit = EditText(this).apply {
            hint = "Номер или название, например 1 или Англ"
            setText(existing?.num ?: "")
        }
        var start = existing?.start ?: "08:30"
        var end = existing?.end ?: "09:10"
        val startBtn = Button(this).apply { text = "Начало: $start" }
        val endBtn = Button(this).apply { text = "Конец: $end" }

        startBtn.setOnClickListener {
            pickTime(start) { t ->
                start = t
                startBtn.text = "Начало: $t"
            }
        }
        endBtn.setOnClickListener {
            pickTime(end) { t ->
                end = t
                endBtn.text = "Конец: $t"
            }
        }

        box.addView(numEdit)
        box.addView(startBtn)
        box.addView(endBtn)

        val builder = AlertDialog.Builder(this)
            .setTitle(if (existing == null) "Новый звонок" else "Звонок")
            .setView(box)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Сохранить") { _, _ ->
                val n = numEdit.text.toString().trim()
                if (n.isEmpty() || isBad(n)) {
                    toast("Номер не пустой, без знаков ; и |")
                    return@setPositiveButton
                }
                if (existing != null) {
                    if (existing.num != n) renameSlot(existing.num, n)
                    slots.remove(existing)
                }
                slots.add(Slot(n, start, end))
                renderSlots()
                renderLessons()
            }

        if (existing != null) {
            builder.setNeutralButton("Удалить") { _, _ ->
                slots.remove(existing)
                renderSlots()
                renderLessons()
            }
        }
        builder.show()
    }

    private fun renameSlot(old: String, new: String) {
        // При переименовании просто пересобираем уроки
        renderLessons()
    }

    private fun lessonDialog(existing: Lesson?) {
        if (slots.isEmpty()) {
            toast("Сначала добавь звонки")
            return
        }
        val sorted = slots.sortedBy { toMin(it.start) }

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 0)
        }
        val spinner = Spinner(this)
        spinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            sorted.map { "${it.num}   ${it.start}" }
        )
        if (existing != null) {
            val i = sorted.indexOfFirst { toMin(it.start) == existing.start }
            if (i >= 0) spinner.setSelection(i)
        }
        val subjEdit = EditText(this).apply {
            hint = "Предмет"
            setText(existing?.subject ?: "")
        }
        val roomEdit = EditText(this).apply {
            hint = "Кабинет"
            setText(existing?.room ?: "")
        }
        box.addView(spinner)
        box.addView(subjEdit)
        box.addView(roomEdit)

        val builder = AlertDialog.Builder(this)
            .setTitle("Урок, ${DAY_NAMES[selectedDay]}")
            .setView(box)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Сохранить") { _, _ ->
                val subj = subjEdit.text.toString().trim()
                val room = roomEdit.text.toString().trim()
                if (subj.isEmpty() || isBad(subj) || isBad(room)) {
                    toast("Впиши предмет, без знаков ; и |")
                    return@setPositiveButton
                }
                val selectedSlot = sorted[spinner.selectedItemPosition]
                if (existing != null) days[selectedDay].remove(existing)
                days[selectedDay].add(Lesson(toMin(selectedSlot.start), toMin(selectedSlot.end), subj, room))
                renderLessons()
            }

        if (existing != null) {
            builder.setNeutralButton("Удалить") { _, _ ->
                days[selectedDay].remove(existing)
                renderLessons()
            }
        }
        builder.show()
    }

    private fun pickTime(current: String, onPick: (String) -> Unit) {
        val p = current.split(":")
        val h = p.getOrNull(0)?.toIntOrNull() ?: 8
        val m = p.getOrNull(1)?.toIntOrNull() ?: 0
        TimePickerDialog(this, { _, hh, mm ->
            onPick(String.format("%02d:%02d", hh, mm))
        }, h, m, true).show()
    }

    private fun isBad(s: String) = s.contains(';') || s.contains('|')

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    companion object {
        val DAY_KEYS = listOf("пн", "вт", "ср", "чт", "пт", "сб", "вс")
        val DAY_NAMES = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")

        val DEFAULT_TIMES = listOf(
            "1;08:30;09:10",
            "2;09:25;10:05",
            "3;10:20;11:00",
            "4;11:10;11:50",
            "5;12:00;12:40",
            "6;12:50;13:30",
            "7;13:40;14:20",
            "Англ;16:00;18:00",
            "Гитара;20:00;20:45"
        ).joinToString("\n")
    }
}

private fun toMin(t: String): Int {
    val p = t.split(":")
    return (p.getOrNull(0)?.toIntOrNull() ?: 0) * 60 + (p.getOrNull(1)?.toIntOrNull() ?: 0)
}