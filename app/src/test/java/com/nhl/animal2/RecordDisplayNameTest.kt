package com.nhl.animal2

import org.junit.Assert.assertEquals
import org.junit.Test

class RecordDisplayNameTest {
    @Test
    fun usesCurrentGroupNicknameForRecordedCompleter() {
        val record = Record(completedByUid = "member-1", completedByName = "abc")
        val members = listOf(
            GroupMember(uid = "member-1", email = "abc@example.com", displayName = "민지")
        )

        assertEquals("민지", record.completedByDisplayName(members))
    }

    @Test
    fun resolvesLegacyRecordsFromEmailLocalPart() {
        val record = Record(completedByName = "abc")
        val members = listOf(
            GroupMember(uid = "member-1", email = "abc@example.com", displayName = "민지")
        )

        assertEquals("민지", record.completedByDisplayName(members))
    }

    @Test
    fun resolvesLegacyAssignedNameWhenCompleterIsMissing() {
        val record = Record(assignedToName = "abc")
        val members = listOf(
            GroupMember(uid = "member-1", email = "abc@example.com", displayName = "민지")
        )

        assertEquals("민지", record.completedByDisplayName(members))
    }

    @Test
    fun usesCurrentNicknameForTaskAssignee() {
        val task = CareTask(assignedToUid = "member-1", assignedToName = "Old name")
        val members = listOf(
            GroupMember(uid = "member-1", email = "abc@example.com", displayName = "민지")
        )

        assertEquals("민지", task.assigneeDisplayName(members))
    }
}
