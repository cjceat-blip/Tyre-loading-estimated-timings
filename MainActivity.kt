package com.phoenix.tyreloading

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.phoenix.tyreloading.databinding.ActivityMainBinding
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    private data class VehicleSpec(
        val label: String,
        val defaultTyres: Int,
        val loadSecPerTyre: Int
    )

    private val vehicles = mapOf(
        R.id.btnMxl to VehicleSpec("32 ft MXL", 220, 35),
        R.id.btnSxl to VehicleSpec("32 ft SXL", 135, 25),
        R.id.btn20ft to VehicleSpec("20 ft Container", 100, 25)
    )

    private var lastSummaryText: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupListeners()
        recalculate()
    }

    private fun setupListeners() {
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                recalculate()
            }
            override fun afterTextChanged(s: Editable?) {}
        }

        binding.etTyres.addTextChangedListener(watcher)
        binding.etTeams.addTextChangedListener(watcher)
        binding.etBreakMins.addTextChangedListener(watcher)
        binding.etStartTime.addTextChangedListener(watcher)

        binding.toggleChannel.addOnButtonCheckedListener { _, _, isChecked ->
            if (isChecked) recalculate()
        }

        binding.toggleMode.addOnButtonCheckedListener { _, _, isChecked ->
            if (isChecked) recalculate()
        }

        binding.toggleVehicle.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isChecked) {
                vehicles[checkedId]?.let { spec ->
                    binding.etTyres.setText(spec.defaultTyres.toString())
                }
                recalculate()
            }
        }

        binding.btnNow.setOnClickListener {
            val now = Calendar.getInstance()
            val formatted = String.format(
                Locale.getDefault(),
                "%02d:%02d",
                now.get(Calendar.HOUR_OF_DAY),
                now.get(Calendar.MINUTE)
            )
            binding.etStartTime.setText(formatted)
            recalculate()
        }

        binding.btnCopySummary.setOnClickListener {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Dispatch Summary", lastSummaryText))
            Toast.makeText(this, "Dispatch summary copied", Toast.LENGTH_SHORT).show()
        }
    }

    private fun recalculate() {
        val checkedVehicleId = binding.toggleVehicle.checkedButtonId
        val vehicle = vehicles[checkedVehicleId] ?: vehicles.getValue(R.id.btnMxl)

        val isOe = binding.toggleChannel.checkedButtonId == R.id.btnOe
        val stageSecPerTyre = if (isOe) 20 else 10
        val channelName = if (isOe) "OE (20s/tyre)" else "Replacement (10s/tyre)"

        val isPreStaged = binding.toggleMode.checkedButtonId == R.id.btnPreStaged
        val modeName = if (isPreStaged) "Pre-Staged (Load Only)" else "Sequential (Stage + Load)"

        val tyres = binding.etTyres.text.toString().toIntOrNull()?.coerceAtLeast(0) ?: 0
        val teams = binding.etTeams.text.toString().toIntOrNull()?.coerceAtLeast(1) ?: 1
        val breakMins = binding.etBreakMins.text.toString().toIntOrNull()?.coerceAtLeast(0) ?: 0

        val rawStageSec = if (isPreStaged) 0.0 else (tyres.toDouble() * stageSecPerTyre) / teams
        val rawLoadSec = (tyres.toDouble() * vehicle.loadSecPerTyre) / teams
        val breakSec = breakMins.toDouble() * 60.0

        val stageTotalSec = Math.round(rawStageSec)
        val loadTotalSec = Math.round(rawLoadSec)
        val elapsedTotalSec = stageTotalSec + loadTotalSec + Math.round(breakSec)

        val startCal = parseStartTime(binding.etStartTime.text.toString().trim())
        val startDate = startCal.time

        val finishCal = startCal.clone() as Calendar
        finishCal.add(Calendar.SECOND, elapsedTotalSec.toInt())

        val dayRollover = finishCal.get(Calendar.DAY_OF_YEAR) != startCal.get(Calendar.DAY_OF_YEAR) ||
            finishCal.get(Calendar.YEAR) != startCal.get(Calendar.YEAR)

        val timeFmt = SimpleDateFormat("hh:mm:ss a", Locale.getDefault())
        val finishText = timeFmt.format(finishCal.time) + if (dayRollover) " (+1 Day)" else ""

        binding.tvFinishTime.text = finishText
        binding.tvTotalElapsed.text = "Total Elapsed: ${formatDuration(elapsedTotalSec.toInt())}"
        binding.tvBreakdown.text =
            "Staging: ${formatDuration(stageTotalSec.toInt())} • Loading: ${formatDuration(loadTotalSec.toInt())} • Break: ${breakMins}m"

        lastSummaryText = """
            Tyre Loading & Staging Summary
            Channel: $channelName
            Workflow: $modeName
            Vehicle: ${vehicle.label} (${vehicle.loadSecPerTyre}s/tyre)
            Tyres: $tyres | Teams: $teams (${teams * 5} persons)
            Start Time: ${timeFmt.format(startDate)}
            Staging Time: ${formatDuration(stageTotalSec.toInt())}
            Loading Time: ${formatDuration(loadTotalSec.toInt())}
            Break Time: ${breakMins} min
            Total Elapsed: ${formatDuration(elapsedTotalSec.toInt())}
            Expected Finish: $finishText
        """.trimIndent()
    }

    private fun parseStartTime(input: String): Calendar {
        val cal = Calendar.getInstance()
        val parts = input.split(":")
        if (parts.size == 2) {
            val hour = parts[0].toIntOrNull()
            val minute = parts[1].toIntOrNull()
            if (hour != null && minute != null && hour in 0..23 && minute in 0..59) {
                cal.set(Calendar.HOUR_OF_DAY, hour)
                cal.set(Calendar.MINUTE, minute)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                return cal
            }
        }
        cal.set(Calendar.HOUR_OF_DAY, 8)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal
    }

    private fun formatDuration(totalSeconds: Int): String {
        val safeSec = totalSeconds.coerceAtLeast(0)
        val hours = safeSec / 3600
        val minutes = (safeSec % 3600) / 60
        val seconds = safeSec % 60
        return String.format(Locale.getDefault(), "%02d:%02d:%02d", hours, minutes, seconds)
    }
}
