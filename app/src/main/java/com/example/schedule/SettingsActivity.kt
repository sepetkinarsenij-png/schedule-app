package com.example.schedule

import android.content.SharedPreferences
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.Spinner
import androidx.appcompat.app.AppCompatActivity

class SettingsActivity : AppCompatActivity() {

    private val sizeKeys = listOf("1x2", "2x2", "3x3", "4x2", "5x3")
    private val alignKeys = listOf("left", "center", "right")

    private lateinit var prefs: SharedPreferences
    private lateinit var sizeSpinner: Spinner
    private lateinit var alignSpinner: Spinner
    private lateinit var checks: Map<String, CheckBox>
    private var current = "1x2"
    private var loading = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        prefs = getSharedPreferences("widget_settings", MODE_PRIVATE)
        sizeSpinner = findViewById(R.id.sizeSpinner)
        alignSpinner = findViewById(R.id.alignSpinner)
        checks = mapOf(
            "subject" to findViewById<CheckBox>(R.id.cbSubject),
            "room" to findViewById<CheckBox>(R.id.cbRoom),
            "start" to findViewById<CheckBox>(R.id.cbStart),
            "timer" to findViewById<CheckBox>(R.id.cbTimer),
            "clock" to findViewById<CheckBox>(R.id.cbClock),
            "date" to findViewById<CheckBox>(R.id.cbDate)
        )

        sizeSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            listOf("1×2", "2×2", "3×3", "4×2", "5×3")
        )
        alignSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            listOf("Слева", "По центру", "Справа")
        )

        sizeSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                current = sizeKeys[pos]
                loadCurrent()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        alignSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                saveCurrent()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        checks.values.forEach { cb ->
            cb.setOnCheckedChangeListener { _, _ -> saveCurrent() }
        }

        findViewById<Button>(R.id.done).setOnClickListener { finish() }
        loadCurrent()
    }

    private fun key(name: String) = "${current}_$name"

    private fun loadCurrent() {
        loading = true
        checks.forEach { (k, cb) ->
            val default = k != "clock" && k != "date"
            cb.isChecked = prefs.getBoolean(key(k), default)
        }
        val alignIdx = alignKeys.indexOf(prefs.getString(key("align"), "left")).coerceAtLeast(0)
        alignSpinner.setSelection(alignIdx)
        loading = false
    }

    private fun saveCurrent() {
        if (loading) return
        val editor = prefs.edit()
        checks.forEach { (k, cb) -> editor.putBoolean(key(k), cb.isChecked) }
        editor.putString(key("align"), alignKeys[alignSpinner.selectedItemPosition])
        editor.apply()
        ScheduleWidget.updateAll(this)
    }
}