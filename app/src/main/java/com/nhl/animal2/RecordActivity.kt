package com.nhl.animal2

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ArrayAdapter
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration
import org.json.JSONArray
import org.json.JSONException
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import android.text.InputFilter

class RecordActivity : AppCompatActivity() {
    private val records = mutableListOf<Record>()
    private lateinit var recordAdapter: RecordAdapter
    private var petsListener: ListenerRegistration? = null
    private val perPetRecordListeners = mutableMapOf<String, ListenerRegistration>()
    private val membersListeners = mutableMapOf<String, ListenerRegistration>()
    private val recordsByPet = mutableMapOf<String, List<Record>>()
    private val membersByGroup = mutableMapOf<String, List<GroupMember>>()
    private var selectedRecordId: String? = null
    private var uid: String? = null
    private var groupId: String? = null
    private var pets = emptyList<Pet>()
    private var selectedFilterPetId: String? = null
    private var searchTerm = ""
    private var searchType = ""
    private var startDate = ""
    private var endDate = ""
    private var selectedPetType = ""

    private val searchLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                searchTerm = result.data?.getStringExtra("SEARCH_TERM").orEmpty()
                searchType = result.data?.getStringExtra("SEARCH_TYPE").orEmpty()
                selectedPetType = result.data?.getStringExtra("PET_TYPE").orEmpty()
                startDate = result.data?.getStringExtra("START_DATE").orEmpty()
                endDate = result.data?.getStringExtra("END_DATE").orEmpty()
                showFilteredRecords()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_record)

        uid = FirebaseAuth.getInstance().currentUser?.uid
        groupId = PetSession.selectedGroupId(this)
        selectedFilterPetId = intent.getStringExtra(EXTRA_PET_ID)
        if (uid == null || groupId == null) {
            startActivity(Intent(this, PetChooserActivity::class.java))
            finish()
            return
        }

        recordAdapter = RecordAdapter { record ->
            selectedRecordId = if (selectedRecordId == record.selectionKey()) null else record.selectionKey()
            recordAdapter.selectRecord(selectedRecordId)
            updateSelectedRecordActions()
        }
        findViewById<View>(R.id.btnEditSelectedRecord).setOnClickListener {
            selectedRecord()?.let(::showEditRecordDialog)
        }
        findViewById<View>(R.id.btnDiarySelectedRecord).setOnClickListener {
            selectedRecord()?.let(::showDiaryEditor)
        }
        findViewById<View>(R.id.btnReactSelectedRecord).setOnClickListener {
            selectedRecord()?.let(::showReactionPicker)
        }
        findViewById<View>(R.id.btnDeleteSelectedRecord).setOnClickListener {
            selectedRecord()?.let(::confirmDeleteRecord)
        }

        val rvRecord = findViewById<RecyclerView>(R.id.rvRecord)
        rvRecord.layoutManager = LinearLayoutManager(this)
        rvRecord.adapter = recordAdapter

        findViewById<ImageView>(R.id.btnSearch).setOnClickListener {
            searchLauncher.launch(Intent(this, SearchActivity::class.java))
        }
        findViewById<View>(R.id.btnAccountMenu).setOnClickListener {
            AccountMenu.show(this)
        }
        findViewById<View>(R.id.btnAddRecord).setOnClickListener {
            showAddOptions(intent.getStringExtra("RECORD_DATE").orEmpty())
        }

        findViewById<LinearLayout>(R.id.btnNavCare).setOnClickListener {
            startActivity(Intent(this, RealtimeCareActivity::class.java))
            finish()
        }
        findViewById<LinearLayout>(R.id.btnNavRecord).setOnClickListener { }
        findViewById<LinearLayout>(R.id.btnNavCalendar).setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java).putExtra("TARGET_TAB", "CALENDAR"))
            finish()
        }
        findViewById<LinearLayout>(R.id.btnNavGroup).setOnClickListener {
            startActivity(Intent(this, GroupActivity::class.java))
            finish()
        }

        BottomNav.setActive(findViewById(android.R.id.content), R.id.btnNavRecord)
    }

    override fun onStart() {
        super.onStart()
        val currentUid = uid ?: return
        petsListener?.remove()
        petsListener = RealtimeCareRepository.listenPetsForUser(
            currentUid,
            { updatedPets ->
                pets = updatedPets
                if (pets.none { it.petId == selectedFilterPetId }) selectedFilterPetId = null
                PetFilter.bind(
                    findViewById(R.id.spRecordPetFilter),
                    pets,
                    selectedFilterPetId
                ) { selected ->
                    if (selectedFilterPetId != selected?.petId) {
                        selectedFilterPetId = selected?.petId
                        showFilteredRecords()
                    }
                }
                syncRecordListeners(currentUid)
                maybeOpenRequestedRecord()
            },
            { error -> showMessage(error, "그룹 반려동물을 불러오지 못했습니다.") }
        )
    }

    override fun onStop() {
        petsListener?.remove()
        petsListener = null
        perPetRecordListeners.values.forEach(ListenerRegistration::remove)
        perPetRecordListeners.clear()
        membersListeners.values.forEach(ListenerRegistration::remove)
        membersListeners.clear()
        membersByGroup.clear()
        recordsByPet.clear()
        super.onStop()
    }

    private fun syncRecordListeners(currentUid: String) {
        val activePetIds = pets.map { it.petId }.toSet()
        (perPetRecordListeners.keys - activePetIds).forEach { petId ->
            perPetRecordListeners.remove(petId)?.remove()
            recordsByPet.remove(petId)
        }
        pets.forEach { pet ->
            if (pet.groupId.isBlank()) return@forEach
            if (perPetRecordListeners.containsKey(pet.petId)) return@forEach
            perPetRecordListeners[pet.petId] = RealtimeCareRepository.listenRecords(
                pet.groupId,
                pet.petId,
                { updated ->
                    recordsByPet[pet.petId] = updated
                    records.clear()
                    records.addAll(recordsByPet.values.flatten().sortedWith(
                        compareByDescending<Record> { it.date }.thenByDescending { it.recordTime }
                    ))
                    showFilteredRecords()
                },
                { error -> showMessage(error, "기록을 불러오지 못했습니다.") }
            )
            migrateLegacyRecordsIfNeeded(currentUid, pet)
        }
        syncMemberListeners()
        records.clear()
        records.addAll(recordsByPet.values.flatten().sortedWith(
            compareByDescending<Record> { it.date }.thenByDescending { it.recordTime }
        ))
        showFilteredRecords()
    }

    private fun syncMemberListeners() {
        val groupIds = pets.map { it.groupId }.filter { it.isNotBlank() }.toSet()
        (membersListeners.keys - groupIds).forEach { groupId ->
            membersListeners.remove(groupId)?.remove()
            membersByGroup.remove(groupId)
        }
        groupIds.forEach { groupId ->
            if (membersListeners.containsKey(groupId)) return@forEach
            membersListeners[groupId] = RealtimeCareRepository.listenMembers(
                groupId,
                { members ->
                    membersByGroup[groupId] = members
                    recordAdapter.setGroupMembersByGroup(membersByGroup.toMap())
                },
                { error -> showMessage(error, "그룹 구성원을 불러오지 못했습니다.") }
            )
        }
    }

    private fun maybeOpenRequestedRecord() {
        if (!intent.getBooleanExtra("OPEN_ADD_RECORD", false) || pets.isEmpty()) return
        intent.removeExtra("OPEN_ADD_RECORD")
        val date = intent.getStringExtra("RECORD_DATE").orEmpty()
        showAddRecordDialog(date, intent.getStringExtra(EXTRA_PET_ID))
        intent.removeExtra(EXTRA_PET_ID)
    }

    private fun showAddOptions(date: String) {
        CareAddMenu.show(
            this,
            onAddCareTask = { openCareTaskEditor(date, selectedFilterPetId) },
            onAddCareRecord = { showAddRecordDialog(date, selectedFilterPetId) }
        )
    }

    private fun openCareTaskEditor(date: String, targetPetId: String?) {
        startActivity(
            Intent(this, RealtimeCareActivity::class.java)
                .putExtra(RealtimeCareActivity.EXTRA_OPEN_ADD_CARE_TASK, true)
                .putExtra(RealtimeCareActivity.EXTRA_CARE_TASK_START_DATE, date)
                .putExtra(RealtimeCareActivity.EXTRA_PET_ID, targetPetId)
        )
    }

    private fun showAddRecordDialog(date: String = "", targetPetId: String? = selectedFilterPetId) {
        val selectedPet = targetPetId?.let { id -> pets.firstOrNull { it.petId == id } }
        if (selectedPet == null) {
            if (pets.isEmpty()) {
                showMessage(IllegalStateException("먼저 그룹에 반려동물을 추가해 주세요."), "반려동물을 찾을 수 없습니다.")
                return
            }
            if (pets.size == 1) {
                showAddRecordDialog(date, pets.first())
            } else {
                androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle("기록할 반려동물")
                    .setItems(pets.map { it.name }.toTypedArray()) { _, index ->
                        showAddRecordDialog(date, pets[index])
                    }
                    .setNegativeButton("취소", null)
                    .show()
            }
            return
        }
        showAddRecordDialog(date, selectedPet)
    }

    private fun showAddRecordDialog(date: String, pet: Pet) {
        RealtimeCareRepository.getMembers(pet.groupId)
            .addOnSuccessListener { members ->
                membersByGroup[pet.groupId] = members
                showAddRecordDialog(members, date, pet)
            }
            .addOnFailureListener { error ->
                Toast.makeText(
                    this,
                    error.localizedMessage ?: "그룹 구성원을 불러오지 못했습니다.",
                    Toast.LENGTH_SHORT
                ).show()
            }
    }

    private fun showAddRecordDialog(members: List<GroupMember>, date: String, pet: Pet) {
        showRecordEditor(null, members, date, pet)
    }

    private fun showEditRecordDialog(record: Record) {
        val pet = pets.firstOrNull { it.petId == record.petId } ?: return
        RealtimeCareRepository.getMembers(pet.groupId)
            .addOnSuccessListener {
                membersByGroup[pet.groupId] = it
                showRecordEditor(record, it, record.date, pet)
            }
            .addOnFailureListener { error -> showMessage(error, "그룹 구성원을 불러오지 못했습니다.") }
    }

    private fun showRecordEditor(existing: Record?, members: List<GroupMember>, date: String, pet: Pet) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 8)
        }
        val etTitle = EditText(this).apply {
            hint = "기록 내용 (예: 산책 30분)"
            setText(existing?.title?.removePrefix("${pet.name} ") ?: "")
        }
        val etType = EditText(this).apply {
            hint = "종류 (산책, 병원, 약, 건강 등)"
            setText(existing?.type.orEmpty())
        }
        val defaultDate = date.takeIf { it.isNotBlank() }
            ?.takeIf { it.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) }
            ?.takeIf { existing == null }
            ?: existing?.date?.takeIf { it.isNotBlank() }
            ?: LocalDate.now().toString()
        val etDate = EditText(this).apply {
            hint = "날짜 (yyyy-MM-dd)"
            setText(existing?.date ?: defaultDate)
            inputType = android.text.InputType.TYPE_NULL
            isFocusable = false
            setOnClickListener {
                DateTimeWheelPicker.showDate(
                    this@RecordActivity,
                    text.toString(),
                    allowClear = false
                ) { selected -> setText(selected.orEmpty()) }
            }
        }
        val etTime = EditText(this).apply {
            hint = "시간 (HH:mm)"
            setText(existing?.recordTime?.takeIf { it.isNotBlank() }
                ?: LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")))
            inputType = android.text.InputType.TYPE_NULL
            isFocusable = false
            setOnClickListener {
                DateTimeWheelPicker.showTime(this@RecordActivity, text.toString()) { selected ->
                    setText(selected)
                }
            }
        }
        val memberNames = listOf("담당자 없음") + members.map {
            it.displayName.ifBlank { it.email.substringBefore("@").ifBlank { "그룹 구성원" } }
        }
        val assigneeSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@RecordActivity,
                android.R.layout.simple_spinner_dropdown_item,
                memberNames
            )
            val assigneeUid = existing?.assignedToUid ?: uid
            val currentMemberIndex = members.indexOfFirst { it.uid == assigneeUid }
            setSelection(if (currentMemberIndex >= 0) currentMemberIndex + 1 else 0)
        }
        val etMemo = EditText(this).apply {
            hint = "메모"
            minLines = 2
            setText(existing?.memo.orEmpty())
        }
        layout.addView(etTitle)
        layout.addView(etType)
        layout.addView(etDate)
        layout.addView(etTime)
        layout.addView(etMemo)
        val assigneeLabel = TextView(this).apply {
            text = "완료한 사람"
            setPadding(0, 12, 0, 0)
        }
        layout.addView(assigneeLabel)
        layout.addView(assigneeSpinner)

        val editorDialog = AlertDialog.Builder(this)
            .setTitle(if (existing == null) "완료한 케어 기록 추가" else "케어 기록 수정")
            .setView(layout)
            .setPositiveButton(if (existing == null) "추가" else "저장", null)
            .setNegativeButton("취소", null)
            .create()
        editorDialog.setOnShowListener {
            editorDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val title = etTitle.text.toString().trim()
                val type = etType.text.toString().trim()
                val dateInput = etDate.text.toString().trim()
                val timeInput = etTime.text.toString().trim()
                val parsedDate = runCatching {
                    LocalDate.parse(dateInput, DateTimeFormatter.ISO_LOCAL_DATE)
                }.getOrNull()
                val parsedTime = runCatching { LocalTime.parse(timeInput) }.getOrNull()
                val cleanTitle = title.removePrefix("${pet.name} ").trim()
                if (cleanTitle.isEmpty()) {
                    etTitle.error = "기록 내용을 입력해 주세요."
                    return@setOnClickListener
                }
                if (type.isEmpty()) {
                    etType.error = "기록 종류를 입력해 주세요."
                    return@setOnClickListener
                }
                if (parsedDate == null) {
                    etDate.error = "날짜를 선택해 주세요."
                    return@setOnClickListener
                }
                if (parsedTime == null) {
                    etTime.error = "시간을 선택해 주세요."
                    return@setOnClickListener
                }
                val currentPetId = pet.petId
                val assignedMember = members.getOrNull(assigneeSpinner.selectedItemPosition - 1)
                val completedByName = assignedMember?.let { member ->
                    member.displayName.ifBlank { member.email.substringBefore("@") }
                } ?: FirebaseAuth.getInstance().currentUser?.email?.substringBefore("@").orEmpty()
                val record = existing?.copy(
                    title = "${pet.name} $cleanTitle",
                    petId = pet.petId,
                    groupId = pet.groupId,
                    petName = pet.name,
                    date = parsedDate.toString(),
                    type = type,
                    completed = true,
                    recordTime = parsedTime.format(DateTimeFormatter.ofPattern("HH:mm")),
                    assignedToUid = assignedMember?.uid.orEmpty(),
                    assignedToName = assignedMember?.let { member ->
                        member.displayName.ifBlank { member.email.substringBefore("@") }
                    }.orEmpty(),
                    completedByUid = assignedMember?.uid ?: uid.orEmpty(),
                    completedByName = completedByName,
                    memo = etMemo.text.toString().trim()
                ) ?: Record(
                    title = "${pet.name} $cleanTitle",
                    petId = pet.petId,
                    groupId = pet.groupId,
                    petName = pet.name,
                    date = parsedDate.toString(),
                    type = type,
                    completed = true,
                    recordTime = parsedTime.format(DateTimeFormatter.ofPattern("HH:mm")),
                    assignedToUid = assignedMember?.uid.orEmpty(),
                    assignedToName = assignedMember?.let { member ->
                        member.displayName.ifBlank { member.email.substringBefore("@") }
                    }.orEmpty(),
                    completedByUid = assignedMember?.uid ?: uid.orEmpty(),
                    completedByName = completedByName,
                    memo = etMemo.text.toString().trim()
                )
                editorDialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
                RealtimeCareRepository.saveRecord(
                    pet.groupId,
                    currentPetId,
                    record
                ).addOnSuccessListener {
                    editorDialog.dismiss()
                }.addOnFailureListener { error ->
                    editorDialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                    showMessage(error, "기록을 저장하지 못했습니다.")
                }
            }
        }
        editorDialog.show()
    }

    private fun showFilteredRecords() {
        val filtered = records.filter { record ->
            val matchesTerm = searchTerm.isBlank() ||
                record.title.contains(searchTerm, ignoreCase = true) ||
                record.type.contains(searchTerm, ignoreCase = true) ||
                record.memo.contains(searchTerm, ignoreCase = true) ||
                record.completedByName.contains(searchTerm, ignoreCase = true)
            val matchesType = searchType.isBlank() ||
                searchType == "전체" ||
                record.type.contains(searchType, ignoreCase = true)
            val matchesPetType = selectedPetType.isBlank() ||
                selectedPetType == "전체" ||
                pets.firstOrNull { it.petId == record.petId }
                    ?.type?.contains(selectedPetType, ignoreCase = true) == true
            val matchesDate = (startDate.isBlank() || record.date >= startDate) &&
                (endDate.isBlank() || record.date <= endDate)
            val matchesPet = selectedFilterPetId == null || record.petId == selectedFilterPetId
            matchesTerm && matchesType && matchesPetType && matchesDate && matchesPet
        }
        recordAdapter.submitItems(filtered)
        if (filtered.none { it.selectionKey() == selectedRecordId }) selectedRecordId = null
        recordAdapter.selectRecord(selectedRecordId)
        updateSelectedRecordActions()
    }

    private fun selectedRecord(): Record? =
        records.firstOrNull { it.selectionKey() == selectedRecordId }

    private fun updateSelectedRecordActions() {
        val record = selectedRecord()
        findViewById<LinearLayout>(R.id.llSelectedRecordActions).visibility =
            if (record == null) View.GONE else View.VISIBLE
        findViewById<TextView>(R.id.tvSelectedRecordTitle).text =
            record?.let { "선택: ${it.title}" }.orEmpty()
    }

    private fun confirmDeleteRecord(record: Record) {
        AlertDialog.Builder(this)
            .setTitle("기록 삭제")
            .setMessage("'${record.title}' 기록을 삭제할까요?")
            .setPositiveButton("삭제") { _, _ ->
                val currentPetId = record.petId
                RealtimeCareRepository.deleteRecord(record.groupId, currentPetId, record.recordId)
                    .addOnSuccessListener {
                        selectedRecordId = null
                        recordAdapter.selectRecord(null)
                        updateSelectedRecordActions()
                    }
                    .addOnFailureListener { error -> showMessage(error, "기록을 삭제하지 못했습니다.") }
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showDiaryEditor(record: Record) {
        val diary = EditText(this).apply {
            hint = "오늘의 케어를 짧게 기록해 보세요."
            minLines = 3
            filters = arrayOf(InputFilter.LengthFilter(500))
            setText(record.memo)
            setPadding(48, 32, 48, 24)
        }
        AlertDialog.Builder(this)
            .setTitle("짧은 케어 일기")
            .setView(diary)
            .setPositiveButton("저장") { _, _ ->
                saveRecordChange(record.copy(memo = diary.text.toString().trim()))
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showReactionPicker(record: Record) {
        val uid = uid ?: return
        val currentReaction = record.reactions[uid]
        val choices = RecordReactions.choices.map { emoji ->
            if (currentReaction == emoji) "$emoji  내 반응 취소" else emoji
        }
        AlertDialog.Builder(this)
            .setTitle("기록에 반응하기")
            .setItems(choices.toTypedArray()) { _, index ->
                val currentPetId = record.petId
                RealtimeCareRepository.setRecordReaction(
                    record.groupId,
                    currentPetId,
                    record.recordId,
                    uid,
                    RecordReactions.choices[index]
                ).addOnFailureListener { error ->
                    showMessage(error, "반응을 저장하지 못했습니다.")
                }
            }
            .show()
    }

    private fun saveRecordChange(record: Record) {
        val currentPetId = record.petId
        RealtimeCareRepository.saveRecord(record.groupId, currentPetId, record)
            .addOnFailureListener { error -> showMessage(error, "기록을 저장하지 못했습니다.") }
    }

    private fun showMessage(error: Exception, fallback: String) {
        Toast.makeText(this, error.localizedMessage ?: fallback, Toast.LENGTH_SHORT).show()
    }

    private fun migrateLegacyRecordsIfNeeded(currentUid: String, pet: Pet) {
        val prefs = getSharedPreferences("care_records_prefs", MODE_PRIVATE)
        val migrationKey = "legacy_records_migrated_${currentUid}_${pet.petId}"
        if (prefs.getBoolean(migrationKey, false)) return

        RealtimeCareRepository.getRecords(pet.groupId, pet.petId)
            .addOnSuccessListener { snapshot ->
                if (!snapshot.isEmpty) {
                    prefs.edit().putBoolean(migrationKey, true).apply()
                    return@addOnSuccessListener
                }

                val json = prefs.getString("records_json", null)
                if (json.isNullOrBlank()) {
                    prefs.edit().putBoolean(migrationKey, true).apply()
                    return@addOnSuccessListener
                }
                val legacyRecords = try {
                    val array = JSONArray(json)
                    (0 until array.length()).mapNotNull { index ->
                        val item = array.getJSONObject(index)
                        val name = item.optString("petName")
                        if (name != pet.name) return@mapNotNull null
                        val oldDate = item.optString("date")
                        val normalizedDate = runCatching {
                            LocalDate.parse(oldDate.replace('.', '-')).toString()
                        }.getOrNull() ?: return@mapNotNull null
                        val title = item.optString("title")
                        val type = title.removePrefix("$name ").ifBlank { title }
                        Record(
                            title = title,
                            petId = pet.petId,
                            petName = name,
                            date = normalizedDate,
                            type = type
                        )
                    }
                } catch (error: JSONException) {
                    Toast.makeText(
                        this,
                        "기존 기록을 읽지 못했습니다: ${error.localizedMessage}",
                        Toast.LENGTH_LONG
                    ).show()
                    return@addOnSuccessListener
                }

                RealtimeCareRepository.importRecords(pet.groupId, pet.petId, legacyRecords)
                    .addOnSuccessListener {
                        prefs.edit().putBoolean(migrationKey, true).apply()
                    }
                    .addOnFailureListener { error ->
                        Toast.makeText(
                            this,
                            error.localizedMessage ?: "기존 기록을 동기화하지 못했습니다.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }

            }
            .addOnFailureListener { error ->
                Toast.makeText(
                    this,
                    error.localizedMessage ?: "기존 기록을 확인하지 못했습니다.",
                    Toast.LENGTH_SHORT
                ).show()
            }
    }

    companion object {
        const val EXTRA_PET_ID = "RECORD_PET_ID"
    }
}
