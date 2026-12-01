package com.nhl.animal2

data class GroupMember(
    val uid: String = "",
    val email: String = "",
    val displayName: String = "",
    val joinedAt: Long = System.currentTimeMillis(),
    val inviteCode: String = "",
    val avatarIcon: String = "🐾"
)
