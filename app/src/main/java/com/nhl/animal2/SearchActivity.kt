package com.nhl.animal2

import android.graphics.Color
import android.os.Bundle
import android.widget.Button
import android.widget.CalendarView
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class SearchActivity : AppCompatActivity() {
    private lateinit var tvStartDate: TextView
    private lateinit var tvEndDate: TextView
    private lateinit var etSearch: EditText
    private var editingTarget = "START"
    private var selectedPetType = ""
    private var selectedCareType = ""
    private var isSingleDay = false
    private val dateFormatter = DateTimeFormatter.ofPattern("yyyy.MM.dd", Locale.US)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_search)

        tvStartDate = findViewById(R.id.tvStartDate)
        tvEndDate = findViewById(R.id.tvEndDate)
        etSearch = findViewById(R.id.etSearch)
        val today = LocalDate.now()
        tvStartDate.text = today.withDayOfMonth(1).format(dateFormatter)
        tvEndDate.text = today.format(dateFormatter)

        findViewById<ImageView>(R.id.btnBack).setOnClickListener { finish() }
        tvStartDate.setOnClickListener {
            editingTarget = "START"
            updateDateHighlight()
        }
        tvEndDate.setOnClickListener {
            editingTarget = "END"
            updateDateHighlight()
        }

        val calendar = findViewById<CalendarView>(R.id.calendarView)
        calendar.setOnDateChangeListener { _, year, month, day ->
            val selected = LocalDate.of(year, month + 1, day)
            if (isSingleDay) {
                tvStartDate.text = selected.format(dateFormatter)
                tvEndDate.text = selected.format(dateFormatter)
            } else if (editingTarget == "START") {
                val end = parse(tvEndDate.text.toString())
                if (end != null && selected.isAfter(end)) {
                    Toast.makeText(this, "시작 날짜는 종료 날짜보다 늦을 수 없습니다.", Toast.LENGTH_SHORT).show()
                } else {
                    tvStartDate.text = selected.format(dateFormatter)
                }
            } else {
                val start = parse(tvStartDate.text.toString())
                if (start != null && selected.isBefore(start)) {
                    Toast.makeText(this, "종료 날짜는 시작 날짜보다 빠를 수 없습니다.", Toast.LENGTH_SHORT).show()
                } else {
                    tvEndDate.text = selected.format(dateFormatter)
                }
            }
        }

        val petChips = listOf(
            findViewById<Button>(R.id.chipDog),
            findViewById<Button>(R.id.chipCat),
            findViewById<Button>(R.id.chipHamster),
            findViewById<Button>(R.id.chipAll)
        )
        petChips.forEach { chip ->
            chip.setOnClickListener {
                selectedPetType = if (chip.id == R.id.chipAll) "" else chip.text.toString()
                selectChip(petChips, chip)
            }
        }

        val careChips = listOf(
            findViewById<Button>(R.id.chipMeal),
            findViewById<Button>(R.id.chipWalk),
            findViewById<Button>(R.id.chipMed),
            findViewById<Button>(R.id.chipSnack)
        )
        careChips.forEach { chip ->
            chip.setOnClickListener {
                selectedCareType = if (selectedCareType == chip.text.toString()) {
                    ""
                } else {
                    chip.text.toString()
                }
                selectChip(careChips, if (selectedCareType.isEmpty()) null else chip)
            }
        }

        val periodToggle = findViewById<TextView>(R.id.tvTogglePeriod)
        val dayToggle = findViewById<TextView>(R.id.tvToggleDay)
        periodToggle.setOnClickListener {
            isSingleDay = false
            selectToggle(periodToggle, dayToggle)
        }
        dayToggle.setOnClickListener {
            isSingleDay = true
            tvEndDate.text = tvStartDate.text
            selectToggle(dayToggle, periodToggle)
        }
        periodToggle.performClick()

        findViewById<Button>(R.id.btnEdit).setOnClickListener {
            etSearch.setText("")
            selectedPetType = ""
            selectedCareType = ""
            selectChip(petChips, petChips.last())
            selectChip(careChips, null)
            isSingleDay = false
            tvStartDate.text = today.withDayOfMonth(1).format(dateFormatter)
            tvEndDate.text = today.format(dateFormatter)
            periodToggle.performClick()
            Toast.makeText(this, "검색 조건이 초기화되었습니다.", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnApply).setOnClickListener {
            val start = parse(tvStartDate.text.toString())
            val end = parse(tvEndDate.text.toString())
            if (start == null || end == null || end.isBefore(start)) {
                Toast.makeText(this, "검색 날짜를 확인해 주세요.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            setResult(
                RESULT_OK,
                intent.apply {
                    putExtra("SEARCH_TERM", etSearch.text.toString().trim())
                    putExtra("PET_TYPE", selectedPetType)
                    putExtra("SEARCH_TYPE", selectedCareType)
                    putExtra("START_DATE", start.toString())
                    putExtra("END_DATE", end.toString())
                }
            )
            finish()
        }
    }

    private fun parse(date: String): LocalDate? =
        runCatching { LocalDate.parse(date, dateFormatter) }.getOrNull()

    private fun updateDateHighlight() {
        tvStartDate.setTextColor(
            if (editingTarget == "START") getColor(R.color.strawberry) else Color.DKGRAY
        )
        tvEndDate.setTextColor(
            if (editingTarget == "END") getColor(R.color.strawberry) else Color.DKGRAY
        )
    }

    private fun selectChip(chips: List<Button>, selected: Button?) {
        chips.forEach { chip ->
            chip.setBackgroundColor(
                if (chip == selected) Color.parseColor("#FFECE8") else Color.parseColor("#6750A4")
            )
            chip.setTextColor(
                if (chip == selected) Color.parseColor("#222222") else Color.WHITE
            )
        }
    }

    private fun selectToggle(selected: TextView, unselected: TextView) {
        selected.setBackgroundColor(Color.parseColor("#6B4A8E"))
        selected.setTextColor(Color.WHITE)
        unselected.setBackgroundColor(Color.TRANSPARENT)
        unselected.setTextColor(getColor(R.color.text_secondary))
    }
}
