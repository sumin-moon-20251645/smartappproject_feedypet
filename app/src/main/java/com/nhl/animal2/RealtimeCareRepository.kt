package com.nhl.animal2

import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.TaskCompletionSource
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.SetOptions
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class LegacyCareDay(
    val date: String,
    val items: List<DocumentSnapshot>
)

object RealtimeCareRepository {
    private val firestore = FirebaseFirestore.getInstance()

    fun listPets(uid: String): Task<List<Pet>> {
        val source = TaskCompletionSource<List<Pet>>()
        userDocument(uid).collection("groups").get()
            .addOnSuccessListener { groupSnapshot ->
                val groupEntries = groupSnapshot.documents.mapNotNull { document ->
                    val petId = document.getString("petId") ?: return@mapNotNull null
                    (document.toObject(Pet::class.java) ?: Pet(petId = petId))
                        .copy(petId = petId, groupId = document.id)
                }
                val petTasks = groupEntries.map { fallbackPet ->
                    groupDocument(fallbackPet.groupId).collection("pets").get()
                        .continueWith { petTask ->
                            if (!petTask.isSuccessful) {
                                throw petTask.exception ?: IllegalStateException("그룹 반려동물을 불러오지 못했습니다.")
                            }
                            val groupPets = petTask.result?.documents.orEmpty().mapNotNull { document ->
                                document.toObject(Pet::class.java)
                                    ?.copy(petId = document.id, groupId = fallbackPet.groupId)
                            }
                            groupPets.ifEmpty { listOf(fallbackPet) }
                        }
                }
                Tasks.whenAllSuccess<List<Pet>>(petTasks)
                    .addOnSuccessListener { groupedPets ->
                        userDocument(uid).collection("pets").get()
                            .addOnSuccessListener { legacySnapshot ->
                                val allPets = (groupedPets.flatten() +
                                    legacySnapshot.documents.mapNotNull { document ->
                                        document.toObject(Pet::class.java)
                                            ?.takeIf { it.groupId.isBlank() }
                                            ?.copy(petId = document.id)
                                    })
                                    .distinctBy { "${it.groupId}/${it.petId}" }
                                source.setResult(allPets)
                            }
                            .addOnFailureListener(source::setException)
                    }
                    .addOnFailureListener(source::setException)
            }
            .addOnFailureListener(source::setException)
        return source.task
    }

    fun listenGroupPets(
        groupId: String,
        onPetsChanged: (List<Pet>) -> Unit,
        onError: (Exception) -> Unit
    ): ListenerRegistration =
        groupDocument(groupId).collection("pets").addSnapshotListener { snapshot, error ->
            if (error != null) {
                onError(error)
            } else {
                onPetsChanged(snapshot?.documents?.mapNotNull { document ->
                    document.toObject(Pet::class.java)
                        ?.copy(petId = document.id, groupId = groupId)
                }.orEmpty().sortedBy { it.name })
            }
        }

    fun listenPetsForUser(
        uid: String,
        onPetsChanged: (List<Pet>) -> Unit,
        onError: (Exception) -> Unit
    ): ListenerRegistration {
        val groupListeners = mutableMapOf<String, ListenerRegistration>()
        val groupPets = mutableMapOf<String, List<Pet>>()
        val fallbackPets = mutableMapOf<String, Pet>()
        val migratingLegacyPetIds = mutableSetOf<String>()
        var legacyPets = emptyList<Pet>()
        var groupIds = emptySet<String>()

        fun publishPets() {
            val pets = groupIds.flatMap { groupId ->
                groupPets[groupId] ?: listOfNotNull(fallbackPets[groupId])
            } + legacyPets
            onPetsChanged(pets.distinctBy { "${it.groupId}/${it.petId}" }.sortedBy { it.name })
        }

        val legacyListener = userDocument(uid).collection("pets")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    onError(error)
                    return@addSnapshotListener
                }
                legacyPets = snapshot?.documents?.mapNotNull { document ->
                    document.toObject(Pet::class.java)
                        ?.takeIf { it.groupId.isBlank() }
                        ?.copy(petId = document.id)
                }.orEmpty()
                legacyPets.forEach { pet ->
                    if (!migratingLegacyPetIds.add(pet.petId)) return@forEach
                    ensureGroup(uid, pet)
                        .addOnSuccessListener {
                            migratingLegacyPetIds.remove(pet.petId)
                        }
                        .addOnFailureListener { error ->
                            migratingLegacyPetIds.remove(pet.petId)
                            onError(error)
                        }
                }
                legacyPets = emptyList()
                publishPets()
            }
        val groupsListener = userDocument(uid).collection("groups")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    onError(error)
                    return@addSnapshotListener
                }
                val entries = snapshot?.documents.orEmpty().mapNotNull { document ->
                    val petId = document.getString("petId") ?: return@mapNotNull null
                    val fallbackPet = (document.toObject(Pet::class.java) ?: Pet(petId = petId))
                        .copy(petId = petId, groupId = document.id)
                    document.id to fallbackPet
                }
                val updatedGroupIds = entries.map { it.first }.toSet()
                (groupListeners.keys - updatedGroupIds).forEach { groupId ->
                    groupListeners.remove(groupId)?.remove()
                    groupPets.remove(groupId)
                    fallbackPets.remove(groupId)
                }
                groupIds = updatedGroupIds
                entries.forEach { (groupId, fallbackPet) ->
                    fallbackPets[groupId] = fallbackPet
                    if (!groupListeners.containsKey(groupId)) {
                        groupListeners[groupId] = listenGroupPets(
                            groupId,
                            { pets ->
                                groupPets[groupId] = pets
                                publishPets()
                            },
                            onError
                        )
                    }
                }
                publishPets()
            }
        return object : ListenerRegistration {
            override fun remove() {
                groupsListener.remove()
                legacyListener.remove()
                groupListeners.values.forEach(ListenerRegistration::remove)
                groupListeners.clear()
            }
        }
    }

    fun ensureGroup(uid: String, pet: Pet): Task<Pet> {
        val groupId = pet.groupId.ifBlank { "${uid}_${pet.petId}" }
        val isOwnerGroup = groupId.startsWith("${uid}_")
        if (pet.groupId.isNotBlank() && !isOwnerGroup) {
            return groupDocument(groupId).collection("members").document(uid).get()
                .continueWithTask { memberTask ->
                    if (!memberTask.isSuccessful) {
                        throw memberTask.exception
                            ?: IllegalStateException("그룹 구성원 권한을 확인하지 못했습니다.")
                    }
                    if (memberTask.result?.exists() != true) {
                        throw IllegalStateException(
                            "이 동물의 그룹에 등록된 계정이 아닙니다. 그룹 초대 코드로 먼저 참여해 주세요."
                        )
                    }
                    Tasks.forResult(pet)
                }
        }
        val sharedPet = pet.copy(groupId = groupId)
        val group = firestore.collection("groups").document(groupId)
        val userGroup = userDocument(uid).collection("groups").document(groupId)
        return userGroup.get().continueWithTask { userGroupTask ->
            if (!userGroupTask.isSuccessful) {
                throw userGroupTask.exception ?: IllegalStateException("가족 그룹 상태를 불러오지 못했습니다.")
            }
            val existingUserGroup = userGroupTask.result?.exists() == true
            val migrationVersionTask = if (existingUserGroup) {
                group.get().continueWithTask { groupTask ->
                    if (!groupTask.isSuccessful) {
                        throw groupTask.exception ?: IllegalStateException("그룹 정보를 불러오지 못했습니다.")
                    }
                    val version = groupTask.result?.getLong("legacyMigrationVersion") ?: 0L
                    group.collection("members").document(uid).get().continueWith { memberTask ->
                        if (!memberTask.isSuccessful) {
                            throw memberTask.exception
                                ?: IllegalStateException("그룹 구성원 정보를 확인하지 못했습니다.")
                        }
                        version to (memberTask.result?.exists() == true)
                    }
                }
            } else {
                Tasks.forResult(0L to false)
            }
            migrationVersionTask.continueWithTask { versionTask ->
                if (!versionTask.isSuccessful) {
                    throw versionTask.exception ?: IllegalStateException("그룹 마이그레이션 상태를 확인하지 못했습니다.")
                }
                val migrationState = versionTask.result
                val migrateLegacyData = migrationState.first < 2L
                val existingGroup = existingUserGroup
                val saveGroupTask: (List<LegacyCareDay>, List<DocumentSnapshot>) -> Task<Pet> =
                    { careDays, recordDocs ->
                        val batch = firestore.batch()
                        val groupData = mutableMapOf<String, Any>(
                            "groupId" to groupId,
                            "ownerUid" to uid,
                            "petId" to pet.petId,
                            "petName" to pet.name,
                            "legacyMigrationVersion" to if (migrateLegacyData) 0L else 2L
                        )
                        if (!existingGroup) {
                            groupData["createdAt"] = System.currentTimeMillis()
                        }
                        batch.set(group, groupData, SetOptions.merge())

                        val user = FirebaseAuth.getInstance().currentUser
                        if (!migrationState.second) {
                            batch.set(
                                group.collection("members").document(uid),
                                mapOf(
                                    "uid" to uid,
                                    "email" to user?.email.orEmpty(),
                                    "displayName" to user?.email?.substringBefore("@").orEmpty(),
                                    "avatarIcon" to "🐾",
                                    "inviteCode" to ""
                                ),
                                SetOptions.merge()
                            )
                        }
                        batch.set(group.collection("pets").document(pet.petId), sharedPet, SetOptions.merge())
                        batch.set(userGroup, sharedPet)
                        batch.set(
                            userDocument(uid).collection("pets").document(pet.petId),
                            sharedPet,
                            SetOptions.merge()
                        )
                        batch.commit().continueWithTask { saveTask ->
                            if (!saveTask.isSuccessful) {
                                throw saveTask.exception ?: IllegalStateException("가족 그룹을 준비하지 못했습니다.")
                            }
                            if (!migrateLegacyData) {
                                return@continueWithTask Tasks.forResult(sharedPet)
                            }
                            val writes = mutableListOf<Pair<DocumentReference, Map<String, Any>>>()
                            careDays.forEach { careDay ->
                                careDay.items.forEach { document ->
                                    writes += careItems(groupId, pet.petId, careDay.date)
                                        .document(document.id) to document.data.orEmpty()
                                }
                            }
                            recordDocs.forEach { document ->
                                val data = document.data?.toMutableMap() ?: return@forEach
                                data["recordId"] = document.id
                                writes += records(groupId, pet.petId).document(document.id) to data
                            }
                            commitLegacyMigrationBatches(writes, 0).continueWithTask { migrationTask ->
                                if (!migrationTask.isSuccessful) {
                                    throw migrationTask.exception
                                        ?: IllegalStateException("기존 기록을 그룹에 옮기지 못했습니다.")
                                }
                                group.update("legacyMigrationVersion", 2L).continueWith { finishTask ->
                                    if (!finishTask.isSuccessful) {
                                        throw finishTask.exception
                                            ?: IllegalStateException("기존 기록 이전을 완료하지 못했습니다.")
                                    }
                                    sharedPet
                                }
                            }
                        }
                    }

                if (!migrateLegacyData) {
                    return@continueWithTask saveGroupTask(emptyList(), emptyList())
                }
                val oldPet = userDocument(uid).collection("pets").document(pet.petId)
                oldPet.collection("careDays").get().continueWithTask { daysTask ->
                    if (!daysTask.isSuccessful) {
                        throw daysTask.exception ?: IllegalStateException("기존 케어 날짜를 불러오지 못했습니다.")
                    }
                    val dayTasks: List<Task<LegacyCareDay>> = daysTask.result?.documents.orEmpty().map { day ->
                        day.reference.collection("items").get().continueWith { itemsTask ->
                            if (!itemsTask.isSuccessful) {
                                throw itemsTask.exception
                                    ?: IllegalStateException("기존 날짜의 케어 정보를 불러오지 못했습니다.")
                            }
                            LegacyCareDay(day.id, itemsTask.result?.documents.orEmpty())
                        }
                    }
                    Tasks.whenAllSuccess<LegacyCareDay>(dayTasks).continueWithTask { legacyDaysTask ->
                        if (!legacyDaysTask.isSuccessful) {
                            throw legacyDaysTask.exception
                                ?: IllegalStateException("기존 케어 이력을 불러오지 못했습니다.")
                        }
                        oldPet.collection("records").get().continueWithTask { recordsTask ->
                            if (!recordsTask.isSuccessful) {
                                throw recordsTask.exception ?: IllegalStateException("기존 기록을 불러오지 못했습니다.")
                            }
                            saveGroupTask(
                                legacyDaysTask.result.orEmpty(),
                                recordsTask.result?.documents.orEmpty()
                            )
                        }
                    }
                }
            }
        }
    }

    private fun commitLegacyMigrationBatches(
        writes: List<Pair<DocumentReference, Map<String, Any>>>,
        offset: Int
    ): Task<Void> {
        if (offset >= writes.size) return Tasks.forResult<Void>(null)
        val batch = firestore.batch()
        val chunk = writes.drop(offset).take(450)
        chunk.forEach { (reference, data) -> batch.set(reference, data, SetOptions.merge()) }
        return batch.commit().continueWithTask { task ->
            if (!task.isSuccessful) {
                throw task.exception ?: IllegalStateException("기존 케어 기록을 옮기지 못했습니다.")
            }
            commitLegacyMigrationBatches(writes, offset + chunk.size)
        }
    }

    fun createInvite(groupId: String, petId: String): Task<String> {
        val user = FirebaseAuth.getInstance().currentUser
            ?: return Tasks.forException(IllegalStateException("로그인 정보가 없습니다."))
        val code = buildString {
            val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
            repeat(8) { append(chars[SecureRandom().nextInt(chars.length)]) }
        }
        return petDocument(groupId, petId).get().continueWithTask { petTask ->
            if (!petTask.isSuccessful) {
                throw petTask.exception ?: IllegalStateException("반려동물 정보를 불러오지 못했습니다.")
            }
            val pet = petTask.result?.toObject(Pet::class.java)
                ?: throw IllegalStateException("반려동물 정보를 찾을 수 없습니다.")
            firestore.collection("invites").document(code).set(
                mapOf(
                    "groupId" to groupId,
                    "petId" to petId,
                    "petName" to pet.name,
                    "petType" to pet.type,
                    "createdBy" to user.uid,
                    "expiresAt" to System.currentTimeMillis() + 24 * 60 * 60 * 1000L
                )
            ).continueWith { saveTask ->
                if (!saveTask.isSuccessful) {
                    throw saveTask.exception ?: IllegalStateException("초대 코드를 만들지 못했습니다.")
                }
                code
            }
        }
    }

    fun joinGroup(code: String): Task<Pet> {
        val user = FirebaseAuth.getInstance().currentUser
            ?: return Tasks.forException(IllegalStateException("로그인 정보가 없습니다."))
        val normalizedCode = code.trim().uppercase(Locale.US)
        val source = TaskCompletionSource<Pet>()
        firestore.collection("invites").document(normalizedCode).get()
            .addOnSuccessListener { invite ->
                val expiry = invite.getLong("expiresAt") ?: 0L
                if (!invite.exists() || expiry < System.currentTimeMillis()) {
                    source.setException(IllegalArgumentException("초대 코드가 없거나 만료되었습니다."))
                    return@addOnSuccessListener
                }
                val groupId = invite.getString("groupId").orEmpty()
                val petId = invite.getString("petId").orEmpty()
                if (groupId.isBlank() || petId.isBlank()) {
                    source.setException(IllegalArgumentException("초대 코드 정보가 올바르지 않습니다."))
                    return@addOnSuccessListener
                }
                val pet = Pet(
                    petId = petId,
                    name = invite.getString("petName").orEmpty(),
                    type = invite.getString("petType").orEmpty(),
                    groupId = groupId
                )
                getUserProfile(user.uid)
                    .addOnSuccessListener { profile ->
                        val displayName = profile["displayName"] as? String
                            ?: user.email?.substringBefore("@").orEmpty()
                        val avatarIcon = profile["avatarIcon"] as? String ?: "🐾"
                        val batch = firestore.batch()
                        batch.set(
                            groupDocument(groupId).collection("members").document(user.uid),
                            GroupMember(
                                uid = user.uid,
                                email = user.email.orEmpty(),
                                displayName = displayName,
                                inviteCode = normalizedCode,
                                avatarIcon = avatarIcon
                            )
                        )
                        batch.set(userDocument(user.uid).collection("groups").document(groupId), pet)
                        batch.commit()
                            .addOnSuccessListener { source.setResult(pet) }
                            .addOnFailureListener(source::setException)
                    }
                    .addOnFailureListener(source::setException)
            }
            .addOnFailureListener(source::setException)
        return source.task
    }

    fun listenMembers(
        groupId: String,
        onMembersChanged: (List<GroupMember>) -> Unit,
        onError: (Exception) -> Unit
    ): ListenerRegistration =
        groupDocument(groupId).collection("members")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    onError(error)
                } else {
                    onMembersChanged(snapshot?.documents?.mapNotNull { document ->
                        document.toObject(GroupMember::class.java)?.copy(uid = document.id)
                    }.orEmpty())
                }
            }

    fun getMembers(groupId: String): Task<List<GroupMember>> =
            groupDocument(groupId).collection("members").get().continueWith { task ->
                if (!task.isSuccessful) {
                    throw task.exception ?: IllegalStateException("그룹 구성원을 불러오지 못했습니다.")
                }
                task.result?.documents?.mapNotNull { document ->
                    document.toObject(GroupMember::class.java)?.copy(uid = document.id)
                }.orEmpty()
            }

    fun getUserProfile(uid: String) =
        userDocument(uid).collection("profile").document("public").get()
            .continueWith { task ->
                if (!task.isSuccessful) {
                    throw task.exception ?: IllegalStateException("프로필 정보를 불러오지 못했습니다.")
                }
                task.result?.data.orEmpty()
            }

    fun saveMemberProfile(
        uid: String,
        groupId: String,
        displayName: String,
        avatarIcon: String
    ): Task<Void> {
        val user = FirebaseAuth.getInstance().currentUser
            ?: return Tasks.forException(IllegalStateException("로그인 정보가 없습니다."))
        val member = GroupMember(
            uid = uid,
            email = user.email.orEmpty(),
            displayName = displayName,
            avatarIcon = avatarIcon
        )
        val batch = firestore.batch()
        batch.set(
            userDocument(uid).collection("profile").document("public"),
            mapOf(
                "displayName" to displayName,
                "avatarIcon" to avatarIcon,
                "updatedAt" to System.currentTimeMillis()
            ),
            SetOptions.merge()
        )
        batch.set(
            groupDocument(groupId).collection("members").document(uid),
            mapOf(
                "uid" to member.uid,
                "email" to member.email,
                "displayName" to member.displayName,
                "avatarIcon" to member.avatarIcon
            ),
            SetOptions.merge()
        )
        return batch.commit()
    }

    fun savePet(uid: String, pet: Pet): Task<DocumentReference> {
        val petRef = userDocument(uid).collection("pets").document()
        return petRef.set(pet.copy(petId = petRef.id)).continueWith {
            if (!it.isSuccessful) throw it.exception ?: IllegalStateException("반려동물을 저장하지 못했습니다.")
            petRef
        }
    }

    fun savePetToGroup(uid: String, groupId: String, pet: Pet): Task<Pet> {
        val petRef = userDocument(uid).collection("pets").document()
        val sharedPet = pet.copy(petId = petRef.id, groupId = groupId)
        val batch = firestore.batch()
        batch.set(petRef, sharedPet)
        batch.set(groupDocument(groupId).collection("pets").document(sharedPet.petId), sharedPet)
        return batch.commit().continueWith { task ->
            if (!task.isSuccessful) {
                throw task.exception ?: IllegalStateException("그룹에 반려동물을 추가하지 못했습니다.")
            }
            sharedPet
        }
    }

    fun listenPet(
        groupId: String,
        petId: String,
        onPetChanged: (Pet?) -> Unit,
        onError: (Exception) -> Unit
    ): ListenerRegistration =
        petDocument(groupId, petId).addSnapshotListener { snapshot, error ->
            if (error != null) onError(error)
            else onPetChanged(snapshot?.toObject(Pet::class.java))
        }

    fun listenCareItems(
        groupId: String,
        petId: String,
        date: String,
        onItemsChanged: (List<RealtimeCareItem>) -> Unit,
        onError: (Exception) -> Unit
    ): ListenerRegistration =
        careItems(groupId, petId, date).addSnapshotListener { snapshot, error ->
            if (error != null) onError(error)
            else onItemsChanged(snapshot?.documents?.mapNotNull { document ->
                document.toObject(RealtimeCareItem::class.java)
                    ?.copy(id = document.id, petId = petId)
            }.orEmpty())
        }

    fun initializeCareTasks(groupId: String, petId: String): Task<Void> {
        val pet = petDocument(groupId, petId)
        val settings = pet.collection("careTaskSettings").document("initialized")
        val assignments = careAssignments(groupId, petId)
        val legacyAssignmentRefs = CareTask.defaults.map { assignments.document(it.id) }
        return firestore.runTransaction { transaction ->
            val settingsSnapshot = transaction.get(settings)
            if (settingsSnapshot.exists()) {
                if (settingsSnapshot.getLong("mealScheduleVersion") != 2L) {
                    val mealRef = careTasks(groupId, petId).document("meal")
                    val meal = transaction.get(mealRef).toObject(CareTask::class.java)
                    if (meal?.title == "아침 식사" && meal.scheduledTime == "08:00" &&
                        meal.description == "80g" && meal.recurrence == "daily"
                    ) {
                        transaction.update(
                            mealRef,
                            mapOf("title" to "식사", "scheduledTimes" to listOf("08:00", "12:00", "18:00"))
                        )
                    }
                    transaction.set(settings, mapOf("mealScheduleVersion" to 2), SetOptions.merge())
                }
                return@runTransaction null
            }
            val legacyAssignments = legacyAssignmentRefs.map { transaction.get(it) }
            CareTask.defaults.forEachIndexed { index, task ->
                val assignment = legacyAssignments[index]
                transaction.set(
                    careTasks(groupId, petId).document(task.id),
                    task.copy(
                        assignedToUid = assignment.getString("assignedToUid").orEmpty(),
                        assignedToName = assignment.getString("assignedToName").orEmpty()
                    )
                )
            }
            transaction.set(settings, mapOf("initialized" to true, "mealScheduleVersion" to 2))
            null
        }
    }

    fun listenCareTasks(
        groupId: String,
        petId: String,
        onTasksChanged: (List<CareTask>) -> Unit,
        onError: (Exception) -> Unit
    ): ListenerRegistration =
        careTasks(groupId, petId).addSnapshotListener { snapshot, error ->
            if (error != null) onError(error)
            else onTasksChanged(snapshot?.documents?.mapNotNull { document ->
                document.toObject(CareTask::class.java)?.copy(id = document.id, petId = petId)
            }?.sortedBy { it.scheduledTime }.orEmpty())
        }

    fun saveCareTask(groupId: String, petId: String, task: CareTask): Task<Void> {
        val collection = careTasks(groupId, petId)
        val ref = if (task.id.isBlank()) collection.document() else collection.document(task.id)
        return ref.set(task.copy(id = ref.id))
    }

    fun deleteCareTask(groupId: String, petId: String, taskId: String): Task<Void> =
        careTasks(groupId, petId).document(taskId).delete()

    fun listenCareAssignments(
        groupId: String,
        petId: String,
        onAssignmentsChanged: (Map<String, RealtimeCareItem>) -> Unit,
        onError: (Exception) -> Unit
    ): ListenerRegistration =
        careAssignments(groupId, petId).addSnapshotListener { snapshot, error ->
            if (error != null) onError(error)
            else onAssignmentsChanged(snapshot?.documents?.mapNotNull { document ->
                document.toObject(RealtimeCareItem::class.java)?.copy(id = document.id)
            }?.associateBy { it.id }.orEmpty())
        }

    fun saveCareAssignment(
        groupId: String,
        petId: String,
        item: RealtimeCareItem
    ): Task<Void> =
        careAssignments(groupId, petId).document(item.id).set(
            mapOf(
                "id" to item.id,
                "assignedToUid" to item.assignedToUid,
                "assignedToName" to item.assignedToName
            ),
            SetOptions.merge()
        )

    fun saveCareItem(
        groupId: String,
        petId: String,
        date: String,
        item: RealtimeCareItem,
        completed: Boolean,
        completedByName: String,
        petName: String = ""
    ): Task<Void> {
        val completionRef = careItems(groupId, petId, date).document(item.id)
        val recordRef = records(groupId, petId).document("care_${date}_${item.id}")
        val sourceTaskId = item.taskId.ifBlank { item.id }
        val uid = FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
        val completedAt = if (completed) {
            SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        } else {
            ""
        }
        val memberRef = if (uid.isNotBlank()) {
            groupDocument(groupId).collection("members").document(uid)
        } else {
            null
        }
        return firestore.runTransaction { transaction ->
            val member = if (completed && memberRef != null) transaction.get(memberRef) else null
            val existingRecord = transaction.get(recordRef)
            val resolvedName = member?.getString("displayName")
                ?.takeIf { it.isNotBlank() }
                ?: completedByName
            val updatedItem = item.copy(
                completed = completed,
                completedByUid = if (completed) uid else "",
                completedByName = if (completed) resolvedName else "",
                completedAt = completedAt
            )
            transaction.set(completionRef, updatedItem, SetOptions.merge())
            if (completed && existingRecord.exists()) {
                transaction.update(
                    recordRef,
                    mapOf(
                        "title" to item.title,
                        "petName" to petName,
                        "date" to date,
                        "type" to item.title,
                        "completed" to true,
                        "assignedToUid" to item.assignedToUid,
                        "assignedToName" to item.assignedToName,
                        "recordTime" to completedAt,
                        "sourceTaskId" to sourceTaskId,
                        "sourceTaskDate" to date,
                        "sourceOccurrenceId" to item.id,
                        "completedByUid" to uid,
                        "completedByName" to resolvedName
                    )
                )
            } else if (completed) {
                transaction.set(
                    recordRef,
                    Record(
                        recordId = recordRef.id,
                        title = item.title,
                        petName = petName,
                        date = date,
                        type = item.title,
                        completed = true,
                        assignedToUid = item.assignedToUid,
                        assignedToName = item.assignedToName,
                        recordTime = completedAt,
                        sourceTaskId = sourceTaskId,
                        sourceTaskDate = date,
                        sourceOccurrenceId = item.id,
                        completedByUid = uid,
                        completedByName = resolvedName
                    )
                )
            } else if (existingRecord.getString("sourceOccurrenceId") == item.id ||
                existingRecord.getString("sourceTaskId") == item.id
            ) {
                transaction.delete(recordRef)
            }
            null
        }
    }

    fun ensureCareHistory(
        groupId: String,
        petId: String,
        date: String,
        petName: String,
        completedItems: List<RealtimeCareItem>
    ): Task<Void> {
        val archiveTasks = completedItems.filter { it.completed }.map { item ->
            val recordRef = records(groupId, petId).document("care_${date}_${item.id}")
            firestore.runTransaction { transaction ->
                val completion = transaction.get(careItems(groupId, petId, date).document(item.id))
                val existingRecord = transaction.get(recordRef)
                if (completion.getBoolean("completed") == true && !existingRecord.exists()) {
                    transaction.set(
                        recordRef,
                        Record(
                            recordId = recordRef.id,
                            title = item.title,
                            petName = petName,
                            date = date,
                            type = item.title,
                            completed = true,
                            assignedToUid = "",
                            assignedToName = item.completedByName,
                            recordTime = item.completedAt,
                            sourceTaskId = item.taskId.ifBlank { item.id },
                            sourceTaskDate = date,
                            sourceOccurrenceId = item.id,
                            completedByUid = item.completedByUid,
                            completedByName = item.completedByName
                        )
                    )
                }
                null
            }
        }
        return Tasks.whenAll(archiveTasks)
    }

    fun setRecordReaction(
        groupId: String,
        petId: String,
        recordId: String,
        uid: String,
        emoji: String
    ): Task<Void> {
        if (uid.isBlank() || emoji !in RecordReactions.choices) {
            return Tasks.forException(IllegalArgumentException("올바른 이모티콘 반응을 선택해 주세요."))
        }
        val recordRef = records(groupId, petId).document(recordId)
        return firestore.runTransaction { transaction ->
            val snapshot = transaction.get(recordRef)
            if (!snapshot.exists()) {
                throw IllegalStateException("기록을 찾을 수 없습니다.")
            }
            val reactions = (snapshot.get("reactions") as? Map<*, *>)
                .orEmpty()
                .mapNotNull { (memberUid, value) ->
                    val key = memberUid as? String ?: return@mapNotNull null
                    val reaction = value as? String ?: return@mapNotNull null
                    key to reaction
                }
                .toMap()
            transaction.update(
                recordRef,
                "reactions",
                RecordReactions.toggle(reactions, uid, emoji)
            )
            null
        }
    }

    fun listenRecords(
        groupId: String,
        petId: String,
        onRecordsChanged: (List<Record>) -> Unit,
        onError: (Exception) -> Unit
    ): ListenerRegistration =
        records(groupId, petId).addSnapshotListener { snapshot, error ->
            if (error != null) onError(error)
            else onRecordsChanged(snapshot?.documents?.mapNotNull { document ->
                document.toObject(Record::class.java)
                    ?.copy(recordId = document.id, petId = petId, groupId = groupId)
            }?.sortedWith(
                compareByDescending<Record> { it.date }.thenByDescending { it.recordTime }
            ).orEmpty())
        }

    fun getRecords(groupId: String, petId: String): Task<QuerySnapshot> =
        records(groupId, petId).get()

    fun importRecords(groupId: String, petId: String, importedRecords: List<Record>): Task<Void> {
        val batch = firestore.batch()
        importedRecords.forEach { record ->
            val ref = records(groupId, petId).document()
            batch.set(ref, record.copy(recordId = ref.id))
        }
        return batch.commit()
    }

    fun listenRecordsForDate(
        groupId: String,
        petId: String,
        date: String,
        onRecordsChanged: (List<Record>) -> Unit,
        onError: (Exception) -> Unit
    ): ListenerRegistration =
        records(groupId, petId).whereEqualTo("date", date)
            .addSnapshotListener { snapshot, error ->
                if (error != null) onError(error)
                else onRecordsChanged(snapshot?.documents?.mapNotNull { document ->
                    document.toObject(Record::class.java)
                        ?.copy(recordId = document.id, petId = petId, groupId = groupId)
                }.orEmpty())
            }

    fun saveRecord(groupId: String, petId: String, record: Record): Task<Void> {
        val collection = records(groupId, petId)
        val ref = if (record.recordId.isBlank()) collection.document()
        else collection.document(record.recordId)
        return ref.set(record.copy(recordId = ref.id), SetOptions.merge())
    }

    fun deleteRecord(groupId: String, petId: String, recordId: String): Task<Void> {
        val recordRef = records(groupId, petId).document(recordId)
        return firestore.runTransaction { transaction ->
            val record = transaction.get(recordRef)
            if (record.exists()) {
                val sourceOccurrenceId = record.getString("sourceOccurrenceId")
                    ?.takeIf { it.isNotBlank() }
                    ?: record.getString("sourceTaskId").orEmpty()
                if (sourceOccurrenceId.isNotBlank()) {
                    val sourceDate = record.getString("sourceTaskDate")
                        ?.takeIf { it.isNotBlank() }
                        ?: record.getString("date").orEmpty()
                    if (sourceDate.isNotBlank()) {
                        transaction.delete(
                            careItems(groupId, petId, sourceDate).document(sourceOccurrenceId)
                        )
                    }
                }
                transaction.delete(recordRef)
            }
            null
        }
    }

    fun deletePet(uid: String, pet: Pet): Task<Void> {
        val batch = firestore.batch()
        if (pet.petId.isNotBlank()) {
            batch.delete(userDocument(uid).collection("pets").document(pet.petId))
        }
        if (pet.groupId.isBlank()) {
            return batch.commit()
        }

        val group = groupDocument(pet.groupId)
        val groupPetRef = group.collection("pets").document(pet.petId)
        return group.get().continueWithTask { groupTask ->
            if (!groupTask.isSuccessful) {
                throw groupTask.exception ?: IllegalStateException("그룹 정보를 확인하지 못했습니다.")
            }
            val groupSnapshot = groupTask.result
            val isOwner = groupSnapshot?.getString("ownerUid") == uid

            if (isOwner) {
                batch.delete(groupPetRef)
                batch.delete(userDocument(uid).collection("groups").document(pet.groupId))
                return@continueWithTask group.collection("pets").get().continueWithTask { petsTask ->
                    if (!petsTask.isSuccessful) {
                        throw petsTask.exception ?: IllegalStateException("반려동물 목록을 확인하지 못했습니다.")
                    }
                    val remainingPets = petsTask.result?.documents
                        .orEmpty()
                        .filter { it.id != pet.petId }
                        .mapNotNull { it.toObject(Pet::class.java)?.copy(petId = it.id, groupId = pet.groupId) }
                    val ownerUpdateBatch = firestore.batch()
                    if (pet.petId.isNotBlank()) {
                        ownerUpdateBatch.delete(groupPetRef)
                        ownerUpdateBatch.delete(userDocument(uid).collection("pets").document(pet.petId))
                    }
                    if (remainingPets.isEmpty()) {
                        ownerUpdateBatch.delete(group)
                    } else {
                        ownerUpdateBatch.set(
                            userDocument(uid).collection("groups").document(pet.groupId),
                            remainingPets.first()
                        )
                    }
                    ownerUpdateBatch.commit()
                }
            }

            batch.delete(group.collection("members").document(uid))
            batch.delete(userDocument(uid).collection("groups").document(pet.groupId))
            batch.commit()
        }
    }

    fun removeGroupMember(groupId: String, memberUid: String): Task<Void> {
        val requesterUid = FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
        if (requesterUid.isBlank()) {
            return Tasks.forException(IllegalStateException("로그인 정보가 없습니다."))
        }
        val batch = firestore.batch()
        batch.delete(groupDocument(groupId).collection("members").document(memberUid))
        batch.delete(userDocument(memberUid).collection("groups").document(groupId))
        return batch.commit()
    }

    private fun userDocument(uid: String) = firestore.collection("users").document(uid)
    private fun groupDocument(groupId: String) = firestore.collection("groups").document(groupId)
    private fun petDocument(groupId: String, petId: String) =
        groupDocument(groupId).collection("pets").document(petId)

    private fun careItems(groupId: String, petId: String, date: String): CollectionReference =
        petDocument(groupId, petId).collection("careDays").document(date).collection("items")

    private fun careAssignments(groupId: String, petId: String): CollectionReference =
        petDocument(groupId, petId).collection("careAssignments")

    private fun careTasks(groupId: String, petId: String): CollectionReference =
        petDocument(groupId, petId).collection("careTasks")

    private fun records(groupId: String, petId: String): CollectionReference =
        petDocument(groupId, petId).collection("records")
}