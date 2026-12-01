package com.nhl.animal2

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CalendarView
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CalendarFragment : Fragment() {
    private var petsListener: ListenerRegistration? = null
    private val membersListeners = mutableMapOf<String, ListenerRegistration>()
    private val careListeners = mutableMapOf<String, ListenerRegistration>()
    private val taskListeners = mutableMapOf<String, ListenerRegistration>()
    private val recordsListeners = mutableMapOf<String, ListenerRegistration>()
    private var activeGroupId: String? = null
    private var selectedDate = dateString(Date())
    private var pets = emptyList<Pet>()
    private var selectedFilterPetId: String? = null
    private val careTasks = mutableMapOf<String, List<CareTask>>()
    private val careCompletions = mutableMapOf<String, Map<String, RealtimeCareItem>>()
    private val recordsByPet = mutableMapOf<String, List<Record>>()
    private val membersByGroup = mutableMapOf<String, List<GroupMember>>()
    private var itemsContainer: LinearLayout? = null
    private var selectedDateView: TextView? = null
    private var calendarView: CalendarView? = null
    private var screenContext: android.content.Context? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_calendar_live, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        screenContext = requireContext()
        val context = requireContext()
        itemsContainer = view.findViewById(R.id.llCalendarItems)
        selectedDateView = view.findViewById(R.id.tvSelectedDate)
        calendarView = view.findViewById(R.id.calendarView)
        selectedDateView?.text = formatDate(selectedDate)

        val uid = FirebaseAuth.getInstance().currentUser?.uid
        val groupId = PetSession.selectedGroupId(context)
        if (uid == null || groupId == null) {
            Toast.makeText(context, "로그인 후 반려동물을 선택해 주세요.", Toast.LENGTH_SHORT).show()
            startActivity(Intent(context, PetChooserActivity::class.java))
            return
        }
        activeGroupId = groupId
        val filter = view.findViewById<Spinner>(R.id.spCalendarPetFilter)
        petsListener = RealtimeCareRepository.listenPetsForUser(
            uid,
            { updatedPets ->
                pets = updatedPets
                if (pets.none { it.petId == selectedFilterPetId }) selectedFilterPetId = null
                PetFilter.bind(filter, pets, selectedFilterPetId) { selected ->
                    if (selectedFilterPetId != selected?.petId) {
                        selectedFilterPetId = selected?.petId
                        renderItems()
                    }
                }
                syncPetListeners()
                listenForSelectedDate()
            },
            ::showError
        )
        view.findViewById<TextView>(R.id.tvCalendarPet).text = "캘린더"

        calendarView?.setOnDateChangeListener { _, year, month, day ->
            selectedDate = String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, day)
            selectedDateView?.text = formatDate(selectedDate)
            listenForSelectedDate()
        }
        listenForSelectedDate()

        view.findViewById<TextView>(R.id.btnAccountMenu).setOnClickListener {
            AccountMenu.show(context)
        }


        view.findViewById<View>(R.id.btnNavCare).setOnClickListener {
            startActivity(Intent(context, RealtimeCareActivity::class.java))
        }
        view.findViewById<View>(R.id.btnNavRecord).setOnClickListener {
            startActivity(Intent(context, RecordActivity::class.java))
        }
        view.findViewById<View>(R.id.btnNavCalendar).setOnClickListener { }
        view.findViewById<View>(R.id.btnNavGroup).setOnClickListener {
            startActivity(Intent(context, GroupActivity::class.java))
            requireActivity().finish()
        }
        BottomNav.setActive(view, R.id.btnNavCalendar)
    }

    override fun onDestroyView() {
        removeDateListeners()
        petsListener?.remove()
        petsListener = null
        taskListeners.values.forEach(ListenerRegistration::remove)
        taskListeners.clear()
        membersListeners.values.forEach(ListenerRegistration::remove)
        membersListeners.clear()
        membersByGroup.clear()
        itemsContainer = null
        selectedDateView = null
        calendarView = null
        screenContext = null
        super.onDestroyView()
    }

    private fun listenForSelectedDate() {
        if (activeGroupId == null) return
        removeDateListeners()
        careCompletions.clear()
        pets.forEach { pet ->
            if (pet.groupId.isBlank()) return@forEach
            careListeners[pet.petId] = RealtimeCareRepository.listenCareItems(
                pet.groupId,
                pet.petId,
                selectedDate,
                { updates ->
                    careCompletions[pet.petId] = updates.associateBy { it.id }
                    renderItems()
                    RealtimeCareRepository.ensureCareHistory(
                        pet.groupId,
                        pet.petId,
                        selectedDate,
                        pet.name,
                        updates
                    ).addOnFailureListener(::showError)
                },
                ::showError
            )
        }
        renderItems()
    }

    private fun removeDateListeners() {
        careListeners.values.forEach(ListenerRegistration::remove)
        careListeners.clear()
    }

    private fun syncPetListeners() {
        val activePetIds = pets.map { it.petId }.toSet()
        (taskListeners.keys - activePetIds).forEach { petId ->
            taskListeners.remove(petId)?.remove()
            careTasks.remove(petId)
            careCompletions.remove(petId)
            recordsByPet.remove(petId)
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
                    renderItems()
                },
                ::showError
            )
        }
        syncMemberListeners()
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
                    renderItems()
                },
                ::showError
            )
        }
    }

    private fun renderItems() {
        val container = itemsContainer ?: return
        val context = screenContext ?: return
        container.removeAllViews()
        val careTitle = TextView(context).apply {
            text = "오늘의 케어"
            textSize = 18f
            setTextColor(context.getColor(R.color.cocoa))
            setPadding(0, RoundedUi.dp(context, 4), 0, RoundedUi.dp(context, 8))
        }
        container.addView(careTitle)
        val selectedLocalDate = runCatching { java.time.LocalDate.parse(selectedDate) }.getOrNull()
        val visiblePets = pets.filter { selectedFilterPetId == null || it.petId == selectedFilterPetId }
        val scheduledTasks = visiblePets.flatMap { pet ->
            careTasks[pet.petId].orEmpty()
                .filter { selectedLocalDate != null && it.isScheduledOn(selectedLocalDate) }
                .map { it.copy(petId = pet.petId) }
        }.sortedWith(compareBy<CareTask> { it.scheduledTime }.thenBy { petName(it.petId) })
        if (scheduledTasks.isEmpty()) {
            container.addView(makeRow(context, "예정된 케어가 없습니다", ""))
        }
        scheduledTasks.forEach { task ->
                val taskCompletions = careCompletions[task.petId].orEmpty()
                val completedCount = task.completedCount(taskCompletions)
                val totalCount = task.times().size
                val completion = task.times().mapNotNull { task.completionFor(it, taskCompletions) }
                    .lastOrNull { it.completed }
                val pet = pets.firstOrNull { it.petId == task.petId } ?: return@forEach
                val row = makeRow(
                    context,
                    "${task.icon} ${task.title}",
                    chips = buildList {
                        add(pet.name)
                        add(task.times().joinToString(" · "))
                        add(task.assigneeDisplayName(membersForPet(task.petId)))
                        val nextTime = task.nextIncompleteTime(taskCompletions)
                        if (nextTime == null && completion != null) {
                            add("완료 ${completion.completedAt}")
                        } else if (nextTime != null) {
                            add("$nextTime 미완료")
                        } else {
                            add("$completedCount/$totalCount 완료")
                        }
                    }
                )
                row.setOnClickListener {
                        val currentGroupId = pet.groupId
                        val currentPetId = task.petId
                        val currentUserName = FirebaseAuth.getInstance().currentUser?.email
                            ?.substringBefore("@").orEmpty()
                        val time = task.nextTimeToToggle(taskCompletions) ?: return@setOnClickListener
                        val previous = task.completionFor(time, taskCompletions)
                        val wasCompleted = previous?.completed == true
                        val item = RealtimeCareItem(
                            id = task.occurrenceId(time),
                            petId = currentPetId,
                            icon = task.icon,
                            title = task.title,
                            scheduledTime = time,
                            description = task.description,
                            assignedToUid = task.assignedToUid,
                            assignedToName = task.assignedToName,
                            taskId = task.id
                        )
                        RealtimeCareRepository.saveCareItem(
                            currentGroupId,
                            currentPetId,
                            selectedDate,
                            item,
                            !wasCompleted,
                            if (wasCompleted) "" else currentUserName,
                            pet.name
                        ).addOnFailureListener(::showError)
                }
                container.addView(row)
            }
    }

    private fun makeRow(
        context: android.content.Context,
        title: String,
        subtitle: String = "",
        chips: List<String> = emptyList()
    ) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        background = context.getDrawable(R.drawable.bg_surface_round)
        setPadding(
            RoundedUi.dp(context, 18),
            RoundedUi.dp(context, 16),
            RoundedUi.dp(context, 18),
            RoundedUi.dp(context, 16)
        )
        val titleView = TextView(context).apply {
            text = title
            textSize = 18f
            setTextColor(context.getColor(R.color.text_primary))
            typeface = context.resources.getFont(R.font.cafe24_ssurround_air)
        }
        addView(titleView)
        if (chips.isNotEmpty()) {
            addView(android.widget.HorizontalScrollView(context).apply {
                isHorizontalScrollBarEnabled = false
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, RoundedUi.dp(context, 8), 0, 0)
                    chips.forEachIndexed { index, chip ->
                        val background = if (index == chips.lastIndex) {
                            Color.rgb(246, 239, 222)
                        } else {
                            Color.rgb(238, 244, 236)
                        }
                        val foreground = if (index == chips.lastIndex) {
                            Color.rgb(112, 82, 35)
                        } else {
                            Color.rgb(58, 91, 67)
                        }
                        addView(RoundedUi.chip(context, chip, background, foreground))
                    }
                })
            })
        }
        if (subtitle.isNotBlank()) {
            addView(TextView(context).apply {
                text = subtitle
                    textSize = 15f
                setTextColor(context.getColor(R.color.text_secondary))
                setPadding(0, RoundedUi.dp(context, 6), 0, 0)
            })
        }
        val margin = (6 * resources.displayMetrics.density).toInt()
        layoutParams = ViewGroup.MarginLayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = margin
        }
    }

    private fun showError(error: Exception) {
        screenContext?.let { context ->
            Toast.makeText(
                context,
                error.localizedMessage ?: "캘린더 정보를 불러오지 못했습니다.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun formatDate(date: String): String =
        runCatching { java.time.LocalDate.parse(date).format(java.time.format.DateTimeFormatter.ofPattern("yyyy년 M월 d일")) }
            .getOrDefault(date)

    private fun petName(petId: String): String =
        pets.firstOrNull { it.petId == petId }?.name.orEmpty()

    private fun membersForPet(petId: String): List<GroupMember> =
        pets.firstOrNull { it.petId == petId }?.groupId?.let { membersByGroup[it] }.orEmpty()

    companion object {
        private fun dateString(date: Date): String =
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(date)
    }
}
