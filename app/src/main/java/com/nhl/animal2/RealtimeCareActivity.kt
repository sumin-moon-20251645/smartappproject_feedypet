package com.nhl.animal2

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class RealtimeCareActivity : AppCompatActivity() {
    private lateinit var tvCareSummary: TextView
    private lateinit var tvCareProgress: TextView
    private lateinit var pbCareProgress: ProgressBar
    private lateinit var tasksContainer: LinearLayout
    private lateinit var selectedCareActions: LinearLayout
    private lateinit var selectedCareTitle: TextView
    private var petsListener: ListenerRegistration? = null
    private val membersListeners = mutableMapOf<String, ListenerRegistration>()
    private val taskListeners = mutableMapOf<String, ListenerRegistration>()
    private val careListeners = mutableMapOf<String, ListenerRegistration>()
    private var groupId: String? = null
    private var careDate = LocalDate.now().toString()
    private var pets = emptyList<Pet>()
    private var selectedFilterPetId: String? = null
    private val careTasks = mutableMapOf<String, List<CareTask>>()
    private val completions = mutableMapOf<String, Map<String, RealtimeCareItem>>()
    private val membersByGroup = mutableMapOf<String, List<GroupMember>>()
    private var selectedCareTaskId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_realtime_care)
        tvCareSummary = findViewById(R.id.tvCareSummary)
        tvCareProgress = findViewById(R.id.tvCareProgress)
        pbCareProgress = findViewById(R.id.pbCareProgress)
        tasksContainer = findViewById(R.id.llCareTasks)
        selectedCareActions = findViewById(R.id.llSelectedCareActions)
        selectedCareTitle = findViewById(R.id.tvSelectedCareTitle)

        findViewById<View>(R.id.btnAccountMenu).setOnClickListener { AccountMenu.show(this) }
        findViewById<View>(R.id.btnAddCareTask).setOnClickListener { showTaskEditor(null) }
        findViewById<View>(R.id.btnEditSelectedCare).setOnClickListener {
            selectedTask()?.let(::showTaskEditor)
        }
        findViewById<View>(R.id.btnDeleteSelectedCare).setOnClickListener {
            selectedTask()?.let(::confirmDelete)
        }
        findViewById<View>(R.id.btnNavCare)?.setOnClickListener { }
        findViewById<View>(R.id.btnNavRecord)?.setOnClickListener {
            startActivity(Intent(this, RecordActivity::class.java))
            finish()
        }
        findViewById<View>(R.id.btnNavCalendar)?.setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java).putExtra("TARGET_TAB", "CALENDAR"))
            finish()
        }
        findViewById<View>(R.id.btnNavGroup)?.setOnClickListener {
            startActivity(Intent(this, GroupActivity::class.java))
            finish()
        }
        BottomNav.setActive(findViewById(android.R.id.content), R.id.btnNavCare)
    }

    override fun onResume() {
        super.onResume()
        careDate = LocalDate.now().toString()
        val selectedGroupId = PetSession.selectedGroupId(this)
        if (FirebaseAuth.getInstance().currentUser == null ||
            selectedGroupId == null
        ) {
            Toast.makeText(this, "로그인 후 반려동물을 선택해 주세요.", Toast.LENGTH_SHORT).show()
            startActivity(Intent(this, PetChooserActivity::class.java))
            finish()
            return
        }
        groupId = selectedGroupId
        removePetListeners()
        petsListener?.remove()
        petsListener = null
        membersListeners.values.forEach(ListenerRegistration::remove)
        membersListeners.clear()
        membersByGroup.clear()

        petsListener = RealtimeCareRepository.listenPetsForUser(
            FirebaseAuth.getInstance().currentUser?.uid ?: return,
            { updatedPets ->
                pets = updatedPets
                if (pets.none { it.petId == selectedFilterPetId }) selectedFilterPetId = null
                val spinner = findViewById<Spinner>(R.id.spCarePetFilter)
                PetFilter.bind(spinner, pets, selectedFilterPetId) { selected ->
                    if (selectedFilterPetId != selected?.petId) {
                        selectedFilterPetId = selected?.petId
                        selectedCareTaskId = null
                        renderTasks()
                    }
                }
                syncPetListeners()
                maybeOpenRequestedEditor()
            },
            ::showError
        )
    }

    private fun maybeOpenRequestedEditor() {
        if (!intent.getBooleanExtra(EXTRA_OPEN_ADD_CARE_TASK, false) || pets.isEmpty()) return
        intent.removeExtra(EXTRA_OPEN_ADD_CARE_TASK)
        val initialDate = intent.getStringExtra(EXTRA_CARE_TASK_START_DATE).orEmpty()
        val petId = intent.getStringExtra(EXTRA_PET_ID)
        showTaskEditor(null, initialDate, petId)
        intent.removeExtra(EXTRA_CARE_TASK_START_DATE)
        intent.removeExtra(EXTRA_PET_ID)
    }

    override fun onPause() {
        petsListener?.remove()
        petsListener = null
        removePetListeners()
        membersListeners.values.forEach(ListenerRegistration::remove)
        membersListeners.clear()
        membersByGroup.clear()
        super.onPause()
    }

    private fun syncPetListeners() {
        val livePetIds = pets.map { it.petId }.toSet()
        (taskListeners.keys - livePetIds).forEach { petId ->
            taskListeners.remove(petId)?.remove()
            careListeners.remove(petId)?.remove()
            careTasks.remove(petId)
            completions.remove(petId)
        }
        pets.forEach { pet ->
            if (pet.groupId.isBlank()) return@forEach
            if (taskListeners.containsKey(pet.petId)) return@forEach
            RealtimeCareRepository.initializeCareTasks(pet.groupId, pet.petId)
                .addOnFailureListener(::showError)
            taskListeners[pet.petId] = RealtimeCareRepository.listenCareTasks(
                pet.groupId,
                pet.petId,
                { tasks ->
                    careTasks[pet.petId] = tasks
                    renderTasks()
                },
                ::showError
            )
            careListeners[pet.petId] = RealtimeCareRepository.listenCareItems(
                pet.groupId,
                pet.petId,
                careDate,
                { items ->
                    completions[pet.petId] = items.associateBy { it.id }
                    renderTasks()
                    RealtimeCareRepository.ensureCareHistory(
                        pet.groupId,
                        pet.petId,
                        careDate,
                        pet.name,
                        items
                    ).addOnFailureListener(::showError)
                },
                ::showError
            )
        }
        syncMemberListeners()
        renderTasks()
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
                    renderTasks()
                },
                { error -> showError(error, "그룹 구성원을 불러오지 못했습니다.") }
            )
        }
    }

    private fun membersForPet(petId: String): List<GroupMember> =
        pets.firstOrNull { it.petId == petId }?.groupId?.let { membersByGroup[it] }.orEmpty()

    private fun removePetListeners() {
        taskListeners.values.forEach(ListenerRegistration::remove)
        careListeners.values.forEach(ListenerRegistration::remove)
        taskListeners.clear()
        careListeners.clear()
        careTasks.clear()
        completions.clear()
    }

    private fun renderTasks() {
        val today = runCatching { LocalDate.parse(careDate) }.getOrNull() ?: return
        val visiblePets = pets.filter { selectedFilterPetId == null || it.petId == selectedFilterPetId }
        val todayTasks = visiblePets.flatMap { pet ->
            careTasks[pet.petId].orEmpty()
                .filter { it.isScheduledOn(today) }
                .map { it.copy(petId = pet.petId) }
        }.sortedWith(compareBy<CareTask> { it.scheduledTime }.thenBy { petName(it.petId) })
        if (todayTasks.none { taskKey(it) == selectedCareTaskId }) selectedCareTaskId = null
        val totalSlots = todayTasks.sumOf { it.times().size }
        val doneCount = todayTasks.sumOf { task ->
            task.completedCount(completions[task.petId].orEmpty())
        }
        val scopeName = selectedFilterPetId?.let(::petName) ?: "전체 동물"
        tvCareSummary.text = "${scopeName} 오늘 케어 ($doneCount / $totalSlots 완료)"
        tvCareProgress.text = "$doneCount / $totalSlots 완료"
        pbCareProgress.max = totalSlots.coerceAtLeast(1)
        pbCareProgress.progress = doneCount
        findViewById<TextView>(R.id.tvCareDate).text =
            today.format(DateTimeFormatter.ofPattern("M월 d일 EEEE", Locale.KOREAN))
        tasksContainer.removeAllViews()
        if (todayTasks.isEmpty()) {
            tasksContainer.addView(TextView(this).apply {
                text = "오늘 예정된 케어가 없습니다. 새 케어를 추가해 보세요."
                textSize = 16f
                setTextColor(getColor(R.color.text_secondary))
                setPadding(dp(16), dp(20), dp(16), dp(20))
            })
        }
        todayTasks.forEach { task ->
            val taskCompletions = completions[task.petId].orEmpty()
            val completedCount = task.completedCount(taskCompletions)
            val totalCount = task.times().size
            val completion = task.times().mapNotNull { task.completionFor(it, taskCompletions) }
                .lastOrNull { it.completed }
            val pet = pets.firstOrNull { it.petId == task.petId }
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(16), dp(16), dp(16))
                background = taskCardBackground(
                    taskKey(task) == selectedCareTaskId,
                    completedCount,
                    totalCount
                )
                scaleX = if (taskKey(task) == selectedCareTaskId) 0.97f else 1f
                scaleY = if (taskKey(task) == selectedCareTaskId) 0.97f else 1f
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
                setOnClickListener {
                    selectedCareTaskId = if (selectedCareTaskId == taskKey(task)) null else taskKey(task)
                    renderTasks()
                }
            }
            card.addView(TextView(this).apply {
                text = task.icon
                textSize = 24f
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
            })
            card.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                val title = TextView(this@RealtimeCareActivity).apply {
                    text = task.title
                    textSize = 18f
                    setTextColor(getColor(R.color.text_primary))
                    typeface = resources.getFont(R.font.cafe24_ssurround_air)
                }
                addView(title)
                addView(android.widget.HorizontalScrollView(this@RealtimeCareActivity).apply {
                    isHorizontalScrollBarEnabled = false
                    addView(LinearLayout(this@RealtimeCareActivity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, dp(5), 0, 0)
                        addView(RoundedUi.chip(this@RealtimeCareActivity, pet?.name.orEmpty()))
                        addView(RoundedUi.chip(
                            this@RealtimeCareActivity,
                            task.times().joinToString(" · "),
                            getColor(R.color.cream),
                            getColor(R.color.cocoa_soft)
                        ))
                        addView(RoundedUi.chip(
                            this@RealtimeCareActivity,
                            task.assigneeDisplayName(membersForPet(task.petId))
                        ))
                    })
                })
                if (task.description.isNotBlank()) {
                    addView(TextView(this@RealtimeCareActivity).apply {
                        text = task.description
                        textSize = 14f
                        setTextColor(getColor(R.color.text_secondary))
                        setPadding(dp(2), dp(2), 0, 0)
                    })
                }
                if (completion != null) {
                    addView(TextView(this@RealtimeCareActivity).apply {
                        text = "완료 ${completion?.completedAt.orEmpty()} · " +
                            completion?.completedByDisplayName(membersForPet(task.petId)).orEmpty()
                        textSize = 14f
                        setTextColor(getColor(R.color.success))
                        setPadding(0, dp(3), 0, 0)
                    })
                }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { marginStart = dp(10) }
            })
            val status = TextView(this).apply {
                val nextTime = task.nextIncompleteTime(taskCompletions)
                text = if (nextTime == null) {
                    "완료\n$completedCount/$totalCount"
                } else {
                    "$nextTime\n미완료"
                }
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(
                    if (nextTime == null) getColor(R.color.success)
                    else Color.rgb(217, 83, 79)
                )
                setPadding(dp(8), dp(7), dp(8), dp(7))
                minWidth = dp(72)
                background = GradientDrawable().apply {
                    cornerRadius = dp(8).toFloat()
                    setColor(
                        if (nextTime == null) getColor(R.color.success_light)
                        else Color.rgb(251, 235, 230)
                    )
                }
                setOnClickListener { toggleTask(task) }
                setOnLongClickListener {
                    undoLastCompletedTask(task)
                    true
                }
            }
            card.addView(status, LinearLayout.LayoutParams(dp(88), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(8)
            })
            tasksContainer.addView(card)
        }
        updateSelectedActions()
    }

    private fun toggleTask(task: CareTask) {
        val taskCompletions = completions[task.petId].orEmpty()
        val time = task.nextTimeToToggle(taskCompletions) ?: return
        saveTaskOccurrence(task, time)
    }

    private fun undoLastCompletedTask(task: CareTask) {
        val taskCompletions = completions[task.petId].orEmpty()
        val time = task.lastCompletedTime(taskCompletions)
        if (time == null) {
            Toast.makeText(this, "취소할 완료 기록이 없습니다.", Toast.LENGTH_SHORT).show()
            return
        }
        saveTaskOccurrence(task, time)
    }

    private fun saveTaskOccurrence(task: CareTask, time: String) {
        val selectedPetId = task.petId
        val pet = pets.firstOrNull { it.petId == selectedPetId } ?: return
        val taskCompletions = completions[selectedPetId].orEmpty()
        val previous = task.completionFor(time, taskCompletions)
        val wasCompleted = previous?.completed == true
        val currentUserName = FirebaseAuth.getInstance().currentUser?.email
            ?.substringBefore("@").orEmpty()
        val item = RealtimeCareItem(
            id = task.occurrenceId(time),
            petId = selectedPetId,
            icon = task.icon,
            title = task.title,
            scheduledTime = time,
            description = task.description,
            assignedToUid = task.assignedToUid,
            assignedToName = task.assignedToName,
            taskId = task.id
        )
        RealtimeCareRepository.saveCareItem(
            pet.groupId,
            selectedPetId,
            careDate,
            item,
            !wasCompleted,
            if (wasCompleted) "" else currentUserName,
            pet.name
        ).addOnFailureListener(::showError)
    }

    private fun selectedTask(): CareTask? =
        pets.asSequence().flatMap { careTasks[it.petId].orEmpty().asSequence() }
            .firstOrNull { taskKey(it) == selectedCareTaskId }

    private fun updateSelectedActions() {
        val task = selectedTask()
        selectedCareActions.visibility = if (task == null) View.GONE else View.VISIBLE
        selectedCareTitle.text = task?.let { "선택: ${petName(it.petId)} ${it.title}" }.orEmpty()
    }

    private fun taskKey(task: CareTask): String = "${task.petId}/${task.id}"

    private fun petName(petId: String): String =
        pets.firstOrNull { it.petId == petId }?.name.orEmpty()

    private fun taskCardBackground(selected: Boolean, completed: Int, total: Int): LayerDrawable {
        val border = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(Color.TRANSPARENT)
            setStroke(
                dp(if (selected) 2 else 1),
                if (selected) Color.rgb(74, 107, 93) else Color.rgb(232, 230, 222)
            )
        }
        return LayerDrawable(
            arrayOf(
                GradientDrawable().apply {
                    cornerRadius = dp(14).toFloat()
                    setColor(getColor(R.color.surface))
                },
                ClipDrawable(
                    GradientDrawable().apply {
                        cornerRadius = dp(14).toFloat()
                        setColor(Color.rgb(186, 225, 194))
                    },
                    Gravity.START,
                    ClipDrawable.HORIZONTAL
                ),
                border
            )
        ).apply {
            setLevel(if (total == 0) 0 else completed * 10000 / total)
        }
    }

    private fun clearSelectedTask(taskId: String, taskPetId: String) {
        if (selectedCareTaskId == "$taskPetId/$taskId") {
            selectedCareTaskId = null
            renderTasks()
        }
    }

    private fun confirmDelete(task: CareTask) {
        AlertDialog.Builder(this)
            .setTitle("케어 삭제")
            .setMessage("'${task.title}' 케어 항목을 삭제할까요?")
            .setPositiveButton("삭제") { _, _ ->
                val selectedPetId = task.petId
                val pet = pets.firstOrNull { it.petId == selectedPetId } ?: return@setPositiveButton
                RealtimeCareRepository.deleteCareTask(pet.groupId, selectedPetId, task.id)
                    .addOnSuccessListener { clearSelectedTask(task.id, selectedPetId) }
                    .addOnFailureListener(::showError)
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showTaskEditor(
        existing: CareTask?,
        initialStartDate: String = "",
        targetPetId: String? = existing?.petId ?: selectedFilterPetId
    ) {
        val selectedPet = targetPetId?.let { id -> pets.firstOrNull { it.petId == id } }
        if (selectedPet == null) {
            if (pets.isEmpty()) {
                showError(IllegalStateException("먼저 그룹에 반려동물을 추가해 주세요."))
            } else if (pets.size == 1) {
                showTaskEditor(existing, initialStartDate, pets.first().petId)
            } else {
                AlertDialog.Builder(this)
                    .setTitle("케어를 추가할 반려동물")
                    .setItems(pets.map { it.name }.toTypedArray()) { _, index ->
                        showTaskEditor(existing, initialStartDate, pets[index].petId)
                    }
                    .setNegativeButton("취소", null)
                    .show()
            }
            return
        }
        RealtimeCareRepository.getMembers(selectedPet.groupId)
            .addOnSuccessListener { members ->
                membersByGroup[selectedPet.groupId] = members
                showTaskEditor(existing, members, selectedPet, initialStartDate)
            }
            .addOnFailureListener { error -> showError(error, "그룹 구성원을 불러오지 못했습니다.") }
    }

    private fun showTaskEditor(
        existing: CareTask?,
        members: List<GroupMember>,
        selectedPet: Pet,
        initialStartDate: String
    ) {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(12), dp(24), dp(8))
        }
        fun input(hintText: String, value: String = "", inputType: Int = android.text.InputType.TYPE_CLASS_TEXT) =
            EditText(this).apply {
                hint = hintText
                setText(value)
                this.inputType = inputType
            }

        val iconOptions = listOf("🐾", "🍚", "🥣", "💧", "💊", "🩺", "🐕", "🐈", "🦴", "🎾", "🛁", "✂️", "❤️", "🌿")
        val iconSelection = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val iconPreview = TextView(this).apply {
            text = existing?.icon ?: "🐾"
            textSize = 24f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.WHITE)
                setStroke(dp(1), Color.rgb(232, 230, 222))
            }
        }
        val iconInput = input("이모티콘 입력", existing?.icon ?: "🐾").apply {
            isSingleLine = true
            filters = arrayOf(android.text.InputFilter.LengthFilter(12))
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    iconPreview.text = s?.toString()?.ifBlank { "🐾" } ?: "🐾"
                }
                override fun afterTextChanged(s: android.text.Editable?) = Unit
            })
        }
        fun showIconPicker() {
            val grid = GridLayout(this).apply {
                columnCount = 4
                setPadding(dp(8), dp(8), dp(8), dp(8))
            }
            iconOptions.forEach { option ->
                val cell = TextView(this).apply {
                    text = option
                    textSize = 25f
                    gravity = Gravity.CENTER
                    background = GradientDrawable().apply {
                        cornerRadius = dp(12).toFloat()
                        setColor(Color.WHITE)
                        setStroke(dp(1), Color.rgb(232, 230, 222))
                    }
                    setOnClickListener {
                        iconInput.setText(option)
                        iconPreview.text = option
                    }
                }
                grid.addView(
                    cell,
                    GridLayout.LayoutParams().apply {
                        width = dp(56)
                        height = dp(56)
                        setMargins(dp(5), dp(5), dp(5), dp(5))
                    }
                )
            }
            val pickerContent = android.widget.ScrollView(this).apply {
                addView(grid)
            }
            AlertDialog.Builder(this)
                .setTitle("아이콘 선택")
                .setView(pickerContent)
                .setNegativeButton("닫기", null)
                .show()
        }
        val iconPickerButton = TextView(this).apply {
            text = "이모지 선택"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(getColor(R.color.cocoa_soft))
            setPadding(dp(8), dp(10), dp(8), dp(10))
            setBackgroundResource(R.drawable.bg_surface_round)
            setOnClickListener { showIconPicker() }
        }
        iconPreview.setOnClickListener { showIconPicker() }
        iconSelection.addView(iconPreview, LinearLayout.LayoutParams(dp(48), dp(48)).apply {
            marginEnd = dp(8)
        })
        iconSelection.addView(iconInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        iconSelection.addView(iconPickerButton, LinearLayout.LayoutParams(dp(112), dp(48)).apply {
            marginStart = dp(8)
        })
        val title = input("케어 이름", existing?.title.orEmpty())
        val detail = input("내용 (예: 80g, 30분)", existing?.description.orEmpty())
        val scheduledTimes = (existing?.times() ?: listOf("09:00")).toMutableList()
        val timeRows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun renderTimeRows() {
            timeRows.removeAllViews()
            scheduledTimes.forEachIndexed { index, value ->
                timeRows.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    val timeView = TextView(this@RealtimeCareActivity).apply {
                        text = value
                        textSize = 16f
                        setPadding(dp(12), dp(10), dp(12), dp(10))
                        setOnClickListener {
                            DateTimeWheelPicker.showTime(this@RealtimeCareActivity, value) { selected ->
                                scheduledTimes[index] = selected
                                renderTimeRows()
                            }
                        }
                    }
                    addView(timeView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    addView(TextView(this@RealtimeCareActivity).apply {
                        text = "삭제"
                        setTextColor(getColor(R.color.strawberry_dark))
                        setPadding(dp(12), dp(10), dp(12), dp(10))
                        setOnClickListener {
                            if (scheduledTimes.size > 1) {
                                scheduledTimes.removeAt(index)
                                renderTimeRows()
                            } else {
                                showError(IllegalArgumentException("시간은 최소 한 개 필요합니다."))
                            }
                        }
                    })
                })
            }
        }
        renderTimeRows()
        val addTime = TextView(this).apply {
            text = "+ 시간 추가"
            setTextColor(getColor(R.color.cocoa_soft))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnClickListener {
                DateTimeWheelPicker.showTime(this@RealtimeCareActivity, scheduledTimes.last()) { selected ->
                    if (selected !in scheduledTimes) {
                        scheduledTimes.add(selected)
                        scheduledTimes.sort()
                        renderTimeRows()
                    } else {
                        Toast.makeText(this@RealtimeCareActivity, "이미 등록된 시간입니다.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
        content.addView(label("아이콘"))
        content.addView(iconSelection)
        content.addView(title)
        content.addView(detail)
        content.addView(label("하루 시간"))
        content.addView(timeRows)
        content.addView(addTime)

        val recurrenceOptions = listOf("한 번", "매일", "매주", "매달")
        val recurrenceValues = listOf("once", "daily", "weekly", "monthly")
        val recurrence = Spinner(this).apply {
            adapter = ArrayAdapter(this@RealtimeCareActivity, android.R.layout.simple_spinner_dropdown_item, recurrenceOptions)
            setSelection(recurrenceValues.indexOf(existing?.recurrence ?: "daily").coerceAtLeast(0))
        }
        content.addView(label("반복"))
        content.addView(recurrence)

        val weekdays = listOf("월요일", "화요일", "수요일", "목요일", "금요일", "토요일", "일요일")
        val weekday = Spinner(this).apply {
            adapter = ArrayAdapter(this@RealtimeCareActivity, android.R.layout.simple_spinner_dropdown_item, weekdays)
            setSelection(((existing?.dayOfWeek ?: LocalDate.now().dayOfWeek.value) - 1).coerceIn(0, 6))
        }
        content.addView(label("매주 요일"))
        content.addView(weekday)
        val monthDay = input(
            "매달 날짜 (1~31)",
            (existing?.dayOfMonth ?: 1).toString(),
            android.text.InputType.TYPE_CLASS_NUMBER
        )
        content.addView(monthDay)
        val start = input(
            if ((existing?.recurrence ?: "daily") == "once") "날짜 (yyyy-MM-dd)" else "시작일 (선택, yyyy-MM-dd)",
            existing?.startDate ?: initialStartDate
        ).apply {
            inputType = android.text.InputType.TYPE_NULL
            isFocusable = false
            setOnClickListener {
                DateTimeWheelPicker.showDate(
                    this@RealtimeCareActivity,
                    text.toString(),
                    allowClear = true
                ) {
                    setText(it.orEmpty())
                    error = null
                }
            }
        }
        val end = input("종료일 (선택, yyyy-MM-dd)", existing?.endDate.orEmpty()).apply {
            inputType = android.text.InputType.TYPE_NULL
            isFocusable = false
            setOnClickListener {
                DateTimeWheelPicker.showDate(
                    this@RealtimeCareActivity,
                    text.toString(),
                    allowClear = true
                ) {
                    setText(it.orEmpty())
                    error = null
                }
            }
        }
        recurrence.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
            override fun onItemSelected(
                parent: android.widget.AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long
            ) {
                weekday.visibility = if (recurrenceValues[position] == "weekly") View.VISIBLE else View.GONE
                monthDay.visibility = if (recurrenceValues[position] == "monthly") View.VISIBLE else View.GONE
                start.hint = if (recurrenceValues[position] == "once") {
                    "날짜 (yyyy-MM-dd)"
                } else {
                    "시작일 (선택, yyyy-MM-dd)"
                }
                if (recurrenceValues[position] != "once") start.error = null
            }
        }
        content.addView(label("기간"))
        content.addView(start)
        content.addView(end)

        val assigneeLabels = listOf("담당자 없음") + members.map {
            it.displayName.ifBlank { it.email.substringBefore("@").ifBlank { "그룹 구성원" } }
        }
        val assignee = Spinner(this).apply {
            adapter = ArrayAdapter(this@RealtimeCareActivity, android.R.layout.simple_spinner_dropdown_item, assigneeLabels)
            val index = members.indexOfFirst { it.uid == existing?.assignedToUid }
            setSelection(if (index < 0) 0 else index + 1)
        }
        content.addView(label("담당자"))
        content.addView(assignee)

        val dialog = AlertDialog.Builder(this)
            .setTitle(if (existing == null) "케어 추가" else "케어 수정")
            .setView(content)
            .setPositiveButton("저장", null)
            .setNegativeButton("취소", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = title.text.toString().trim()
                val timeValues = scheduledTimes.distinct().sorted()
                val recurrenceType = recurrenceValues[recurrence.selectedItemPosition]
                val startValue = start.text.toString().trim()
                val endValue = end.text.toString().trim()
                val dayOfMonth = monthDay.text.toString().toIntOrNull()
                if (name.isBlank()) {
                    title.error = "케어 이름을 입력해 주세요."
                    return@setOnClickListener
                }
                if (timeValues.isEmpty() || timeValues.any {
                        runCatching { LocalTime.parse(it) }.isFailure
                    } || timeValues.size != scheduledTimes.size
                ) {
                    Toast.makeText(this, "시간을 확인하고 중복을 제거해 주세요.", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                when (CarePeriod.validate(startValue, endValue, recurrenceType == "once")) {
                    CarePeriodError.START_REQUIRED -> {
                        start.error = "한 번 일정은 날짜를 선택해 주세요."
                        return@setOnClickListener
                    }
                    CarePeriodError.START_INVALID -> {
                        start.error = "시작일을 다시 선택해 주세요."
                        return@setOnClickListener
                    }
                    CarePeriodError.END_INVALID -> {
                        end.error = "종료일을 다시 선택해 주세요."
                        return@setOnClickListener
                    }
                    CarePeriodError.END_BEFORE_START -> {
                        end.error = "종료일은 시작일과 같거나 이후여야 합니다."
                        return@setOnClickListener
                    }
                    null -> Unit
                }
                if (recurrenceType == "monthly" && (dayOfMonth == null || dayOfMonth !in 1..31)) {
                    monthDay.error = "1부터 31까지 입력해 주세요."
                    return@setOnClickListener
                }
                val member = members.getOrNull(assignee.selectedItemPosition - 1)
                val task = CareTask(
                    id = existing?.id.orEmpty(),
                    petId = selectedPet.petId,
                    icon = iconInput.text.toString().trim().ifBlank { "🐾" },
                    title = name,
                    scheduledTime = timeValues.first(),
                    description = detail.text.toString().trim(),
                    assignedToUid = member?.uid.orEmpty(),
                    assignedToName = member?.let {
                        it.displayName.ifBlank { it.email.substringBefore("@") }
                    }.orEmpty(),
                    recurrence = recurrenceType,
                    dayOfWeek = weekday.selectedItemPosition + 1,
                    dayOfMonth = dayOfMonth ?: 1,
                    startDate = startValue,
                    endDate = endValue,
                    scheduledTimes = timeValues
                )
                RealtimeCareRepository.saveCareTask(selectedPet.groupId, selectedPet.petId, task)
                    .addOnSuccessListener {
                        dialog.dismiss()
                        clearSelectedTask(task.id, selectedPet.petId)
                    }
                    .addOnFailureListener { error -> showError(error) }
            }
        }
        dialog.show()
    }

    private fun label(text: String) = TextView(this).apply {
        this.text = text
        textSize = 16f
        setTextColor(getColor(R.color.cocoa))
        setPadding(0, dp(8), 0, 0)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun showError(error: Exception) =
        showError(error, error.localizedMessage ?: "케어 정보를 저장하지 못했습니다.")

    private fun showError(error: Exception, fallback: String) {
        Toast.makeText(this, error.localizedMessage ?: fallback, Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val EXTRA_OPEN_ADD_CARE_TASK = "OPEN_ADD_CARE_TASK"
        const val EXTRA_CARE_TASK_START_DATE = "CARE_TASK_START_DATE"
        const val EXTRA_PET_ID = "PET_ID"
    }
}
