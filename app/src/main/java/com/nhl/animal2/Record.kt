package com.nhl.animal2

data class Record(
    val recordId: String = "",
    val title: String = "",
    val petName: String = "",
    val date: String = "",
    val type: String = "",
    val completed: Boolean = false,
    val assignedToUid: String = "",
    val assignedToName: String = "",
    val recordTime: String = "",
    val memo: String = "",
    val sourceTaskId: String = "",
    val sourceTaskDate: String = "",
    val sourceOccurrenceId: String = "",
    val completedByUid: String = "",
    val completedByName: String = "",
    val reactions: Map<String, String> = emptyMap(),
    val petId: String = "",
    val groupId: String = ""
)

fun Record.selectionKey(): String = "$petId/$recordId"

fun GroupMember.nameForDisplay(): String =
    displayName.ifBlank { email.substringBefore("@").ifBlank { "그룹 구성원" } }

fun CareTask.assigneeDisplayName(members: List<GroupMember>): String =
    members.firstOrNull { it.uid == assignedToUid }?.nameForDisplay()
        ?: assignedToName.ifBlank { "미지정" }

fun RealtimeCareItem.completedByDisplayName(members: List<GroupMember>): String {
    val member = members.firstOrNull { it.uid == completedByUid }
        ?: members.firstOrNull { candidate ->
            val emailName = candidate.email.substringBefore("@")
            completedByName.equals(emailName, ignoreCase = true) ||
                completedByName.equals(candidate.displayName, ignoreCase = true)
        }
    return member?.nameForDisplay() ?: completedByName
}

fun Record.completedByDisplayName(members: List<GroupMember>): String {
    val legacyName = completedByName.ifBlank { assignedToName }
    val member = members.firstOrNull { it.uid == completedByUid }
        ?: members.firstOrNull { candidate ->
            val emailName = candidate.email.substringBefore("@")
            legacyName.equals(emailName, ignoreCase = true) ||
                legacyName.equals(candidate.displayName, ignoreCase = true)
        }
    return member?.nameForDisplay() ?: legacyName.ifBlank { "기록자 미상" }
}