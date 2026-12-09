package com.example.schedule

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val prefs = getSharedPreferences("schedule", MODE_PRIVATE)
        val times = findViewById<EditText>(R.id.times)
        val days = findViewById<EditText>(R.id.days)

        times.setText(prefs.getString("times", DEFAULT_TIMES))
        days.setText(prefs.getString("days", ""))

        findViewById<Button>(R.id.save).setOnClickListener {
            prefs.edit()
                .putString("times", times.text.toString())
                .putString("days", days.text.toString())
                .apply()
            ScheduleWidget.updateAll(this)
            Toast.makeText(this, "Сохранено", Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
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