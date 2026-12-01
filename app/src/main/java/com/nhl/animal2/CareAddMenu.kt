package com.nhl.animal2

import android.content.Context
import androidx.appcompat.app.AlertDialog

object CareAddMenu {
    fun show(
        context: Context,
        onAddCareTask: () -> Unit,
        onAddCareRecord: () -> Unit
    ) {
        AlertDialog.Builder(context)
            .setTitle("추가")
            .setItems(arrayOf("케어 항목 추가", "완료한 케어 기록 추가")) { _, which ->
                when (which) {
                    0 -> onAddCareTask()
                    1 -> onAddCareRecord()
                }
            }
            .show()
    }
}
