package com.nhl.animal2

data class RealtimeCareItem(
    val id: String = "",
    val icon: String = "",
    val title: String = "",
    val scheduledTime: String = "",
    val description: String = "",

    // 담당 가족 구성원
    val assignedToUid: String = "",
    val assignedToName: String = "",

    // 완료 여부
    val completed: Boolean = false,

    // 실제 완료한 사람
    val completedByUid: String = "",
    val completedByName: String = "",

    // 완료 시간
    val completedAt: String = "",
    val petId: String = "",
    val taskId: String = ""
) {
    companion object {
        val defaults = listOf(
            RealtimeCareItem("meal", "🍚", "식사", "08:00", "80g"),
            RealtimeCareItem("med", "💊", "아침 영양제", "09:00", "1알"),
            RealtimeCareItem("walk", "🐶", "저녁 산책", "18:30", "30분"),
            RealtimeCareItem("snack", "🦴", "저녁 간식", "20:00", "덴탈껌")
        )
    }
}
