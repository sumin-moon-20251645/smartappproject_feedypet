package com.nhl.animal2

data class Pet(
    val petId: String = "",
    val name: String = "",         // 필수 (이름)
    val photoUrl: String = "",     // 선택 (사진 URL)
    val type: String = "",         // 필수 (종, 예: 강아지 · 골든 리트리버)
    val birthDate: String = "",    // 선택 (생년월일)
    val specialNote: String = "",  // 선택 (특이사항/알레르기)
    val createdAt: Long = System.currentTimeMillis(),
    val groupId: String = ""
)