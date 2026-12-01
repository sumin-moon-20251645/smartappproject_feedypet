package com.nhl.animal2

import android.app.AlertDialog
import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.NumberPicker
import java.time.LocalDate
import java.time.LocalTime

object DateTimeWheelPicker {
    internal fun daysInMonth(year: Int, month: Int): Int =
        LocalDate.of(year, month, 1).lengthOfMonth()

    fun showDate(
        context: Context,
        initialValue: String,
        allowClear: Boolean,
        onSelected: (String?) -> Unit
    ) {
        val initialDate = runCatching { LocalDate.parse(initialValue) }.getOrNull()
            ?: LocalDate.now()
        val year = numberPicker(context, 1900, 2100, initialDate.year)
        val month = numberPicker(context, 1, 12, initialDate.monthValue)
        val day = numberPicker(context, 1, initialDate.lengthOfMonth(), initialDate.dayOfMonth)
        fun updateDayRange() {
            val newMaximum = daysInMonth(year.value, month.value)
            day.maxValue = newMaximum
            if (day.value > newMaximum) day.value = newMaximum
        }
        month.setOnValueChangedListener { _, _, _ -> updateDayRange() }
        year.setOnValueChangedListener { _, _, _ -> updateDayRange() }
        val content = pickerRow(context, year, month, day)
        val dialog = AlertDialog.Builder(context)
            .setTitle("날짜 선택")
            .setView(content)
            .setPositiveButton("선택") { _, _ ->
                onSelected(
                    LocalDate.of(year.value, month.value, day.value).toString()
                )
            }
            .setNegativeButton("취소", null)
            .create()
        if (allowClear) {
            dialog.setButton(AlertDialog.BUTTON_NEUTRAL, "날짜 없음") { _, _ ->
                onSelected(null)
            }
        }
        dialog.show()
    }

    fun showTime(
        context: Context,
        initialValue: String,
        onSelected: (String) -> Unit
    ) {
        val initialTime = runCatching { LocalTime.parse(initialValue) }.getOrNull()
            ?: LocalTime.now()
        val hour = numberPicker(context, 0, 23, initialTime.hour).apply {
            displayedValues = (0..23).map { "%02d".format(it) }.toTypedArray()
        }
        val minute = numberPicker(context, 0, 59, initialTime.minute).apply {
            displayedValues = (0..59).map { "%02d".format(it) }.toTypedArray()
        }
        AlertDialog.Builder(context)
            .setTitle("시간 선택")
            .setView(pickerRow(context, hour, minute))
            .setPositiveButton("선택") { _, _ ->
                onSelected("%02d:%02d".format(hour.value, minute.value))
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun numberPicker(
        context: Context,
        min: Int,
        max: Int,
        value: Int
    ) = NumberPicker(context).apply {
        minValue = min
        maxValue = max
        this.value = value.coerceIn(min, max)
        wrapSelectorWheel = true
        descendantFocusability = NumberPicker.FOCUS_BLOCK_DESCENDANTS
        layoutParams = LinearLayout.LayoutParams(0, dp(context, 150), 1f)
    }

    private fun pickerRow(context: Context, vararg pickers: NumberPicker) =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(context, 12), dp(context, 8), dp(context, 12), dp(context, 8))
            pickers.forEach(::addView)
        }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
