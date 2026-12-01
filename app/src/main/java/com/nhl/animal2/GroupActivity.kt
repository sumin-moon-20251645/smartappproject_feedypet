package com.nhl.animal2

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AlertDialog
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration

class GroupActivity : AppCompatActivity() {
    private val avatarOptions = listOf("🐾", "🐶", "🐱", "🐰", "🦊", "🐻")
    private var selectedAvatar = avatarOptions.first()
    private var membersListener: ListenerRegistration? = null
    private var petsListener: ListenerRegistration? = null
    private lateinit var membersContainer: LinearLayout
    private lateinit var petsContainer: LinearLayout
    private lateinit var avatarChoices: LinearLayout
    private lateinit var etNickname: EditText
    private lateinit var inviteCodeView: TextView
    private lateinit var etInviteCode: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_group)
        membersContainer = findViewById(R.id.llGroupMembers)
        petsContainer = findViewById(R.id.llGroupPets)
        avatarChoices = findViewById(R.id.llAvatarChoices)
        etNickname = findViewById(R.id.etNickname)
        inviteCodeView = findViewById(R.id.tvInviteCode)
        etInviteCode = findViewById(R.id.etInviteCode)
        setupAvatarChoices()
        loadProfile()

        findViewById<Button>(R.id.btnSaveProfile).setOnClickListener {
            val nickname = etNickname.text.toString().trim()
            val uid = FirebaseAuth.getInstance().currentUser?.uid
            val groupId = PetSession.selectedGroupId(this)
            if (nickname.isBlank()) {
                etNickname.error = "닉네임을 입력해 주세요."
                return@setOnClickListener
            }
            if (uid == null || groupId == null) {
                showMessage("로그인 후 반려동물을 선택해 주세요.")
                return@setOnClickListener
            }
            findViewById<Button>(R.id.btnSaveProfile).isEnabled = false
            RealtimeCareRepository.saveMemberProfile(uid, groupId, nickname, selectedAvatar)
                .addOnSuccessListener {
                    findViewById<Button>(R.id.btnSaveProfile).isEnabled = true
                    showMessage("그룹 프로필을 저장했습니다.")
                }
                .addOnFailureListener { error ->
                    findViewById<Button>(R.id.btnSaveProfile).isEnabled = true
                    showMessage(error.localizedMessage ?: "프로필을 저장하지 못했습니다.")
                }
        }

        findViewById<Button>(R.id.btnCreateInvite).setOnClickListener {
            val groupId = PetSession.selectedGroupId(this)
            val petId = PetSession.selectedPetId(this)
            if (groupId == null || petId == null) {
                showMessage("선택된 반려동물이 없습니다.")
                return@setOnClickListener
            }
            RealtimeCareRepository.createInvite(groupId, petId)
                .addOnSuccessListener { code ->
                    inviteCodeView.text = "초대 코드: $code\n24시간 동안 사용할 수 있습니다."
                }
                .addOnFailureListener { error ->
                    showMessage(error.localizedMessage ?: "초대 코드를 만들지 못했습니다.")
                }
        }

        findViewById<Button>(R.id.btnAddGroupPet).setOnClickListener {
            val groupId = PetSession.selectedGroupId(this)
            if (groupId == null) {
                showMessage("그룹 정보를 찾을 수 없습니다.")
                return@setOnClickListener
            }
            startActivity(
                Intent(this, PetRegisterActivity::class.java)
                    .putExtra(PetRegisterActivity.EXTRA_GROUP_ID, groupId)
            )
        }

        findViewById<Button>(R.id.btnJoinGroup).setOnClickListener {
            val code = etInviteCode.text.toString().trim()
            if (code.length != 8) {
                etInviteCode.error = "8자리 초대 코드를 입력해 주세요."
                return@setOnClickListener
            }
            findViewById<Button>(R.id.btnJoinGroup).isEnabled = false
            RealtimeCareRepository.joinGroup(code)
                .addOnSuccessListener { pet ->
                    PetSession.selectPet(this, pet)
                    showMessage("${pet.name} 그룹에 참여했습니다.")
                    startActivity(
                        Intent(this, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    )
                }
                .addOnFailureListener { error ->
                    findViewById<Button>(R.id.btnJoinGroup).isEnabled = true
                    showMessage(error.localizedMessage ?: "그룹에 참여하지 못했습니다.")
                }
        }

        findViewById<View>(R.id.btnNavCare).setOnClickListener {
            startActivity(Intent(this, RealtimeCareActivity::class.java))
            finish()
        }
        findViewById<View>(R.id.btnNavRecord).setOnClickListener {
            startActivity(Intent(this, RecordActivity::class.java))
            finish()
        }
        findViewById<View>(R.id.btnNavCalendar).setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java).putExtra("TARGET_TAB", "CALENDAR"))
            finish()
        }
        findViewById<View>(R.id.btnNavGroup).setOnClickListener { }

        BottomNav.setActive(findViewById(android.R.id.content), R.id.btnNavGroup)
    }

    override fun onStart() {
        super.onStart()
        val groupId = PetSession.selectedGroupId(this) ?: return
        membersListener?.remove()
        petsListener?.remove()
        petsListener = RealtimeCareRepository.listenGroupPets(
            groupId,
            ::renderPets,
            { error -> showMessage(error.localizedMessage ?: "그룹 반려동물을 불러오지 못했습니다.") }
        )
        membersListener = RealtimeCareRepository.listenMembers(
            groupId,
            { members -> renderMembers(members) },
            { error -> showMessage(error.localizedMessage ?: "그룹 구성원을 불러오지 못했습니다.") }
        )
    }

    override fun onStop() {
        membersListener?.remove()
        membersListener = null
        petsListener?.remove()
        petsListener = null
        super.onStop()
    }

    private fun renderPets(pets: List<Pet>) {
        petsContainer.removeAllViews()
        pets.forEach { pet ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(14), dp(16), dp(14))
                background = getDrawable(R.drawable.bg_realtime_item)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
            }
            row.addView(TextView(this).apply {
                text = "${pet.name} (${pet.type})"
                textSize = 16f
                setTextColor(getColor(R.color.text_primary))
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(TextView(this).apply {
                text = "삭제"
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(getColor(R.color.surface))
                setPadding(dp(12), dp(8), dp(12), dp(8))
                background = getDrawable(R.drawable.bg_button_coral_round)
                setOnClickListener { confirmDeletePet(pet) }
            })
            petsContainer.addView(row)
        }
        if (pets.isEmpty()) {
            petsContainer.addView(TextView(this).apply {
                text = "등록된 반려동물이 없습니다."
                textSize = 16f
                setPadding(dp(16), dp(14), dp(16), dp(14))
                setTextColor(getColor(R.color.text_secondary))
            })
        }
    }

    private fun renderMembers(members: List<GroupMember>) {
        membersContainer.removeAllViews()
        if (members.isEmpty()) {
            membersContainer.addView(TextView(this).apply {
                text = "그룹 구성원이 없습니다."
                setPadding(dp(16), dp(20), dp(16), dp(20))
            })
            return
        }

        val uid = FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
        val groupId = PetSession.selectedGroupId(this).orEmpty()
        val ownerUid = groupId.substringBefore("_")

        members.forEach { member ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(14), dp(16), dp(14))
                background = getDrawable(R.drawable.bg_realtime_item)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
            }
            row.addView(TextView(this).apply {
                text = member.avatarIcon.ifBlank { "🐾" }
                textSize = 28f
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
            })

            val middle = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                val nickname = TextView(this@GroupActivity).apply {
                    text = member.displayName.ifBlank { "닉네임 미설정" }
                    textSize = 16f
                    setTextColor(getColor(R.color.text_primary))
                }
                addView(nickname)
                if (member.uid == ownerUid) {
                    addView(TextView(this@GroupActivity).apply {
                        text = "소유자"
                        textSize = 12f
                        setTextColor(getColor(R.color.text_secondary))
                    })
                }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { marginStart = dp(12) }
            }
            row.addView(middle)

            val canRemove = member.uid != ownerUid && (uid == ownerUid || member.uid == uid)
            if (canRemove) {
                row.addView(TextView(this).apply {
                    text = if (member.uid == uid) "나가기" else "삭제"
                    textSize = 13f
                    gravity = Gravity.CENTER
                    setTextColor(getColor(R.color.surface))
                    setPadding(dp(12), dp(8), dp(12), dp(8))
                    background = getDrawable(R.drawable.bg_button_coral_round)
                    setOnClickListener { confirmRemoveMember(member) }
                })
            }
            membersContainer.addView(row)
        }
    }

    private fun setupAvatarChoices() {
        avatarChoices.removeAllViews()
        avatarOptions.forEach { avatar ->
            val option = TextView(this).apply {
                text = avatar
                textSize = 26f
                gravity = Gravity.CENTER
                setPadding(8, 6, 8, 6)
                setOnClickListener {
                    selectedAvatar = avatar
                    updateAvatarSelection()
                }
            }
            avatarChoices.addView(option)
        }
        updateAvatarSelection()
    }

    private fun updateAvatarSelection() {
        for (index in 0 until avatarChoices.childCount) {
            val option = avatarChoices.getChildAt(index) as TextView
            option.setBackgroundColor(
                if (option.text.toString() == selectedAvatar) {
                    Color.rgb(255, 236, 232)
                } else {
                    Color.TRANSPARENT
                }
            )
        }
    }

    private fun loadProfile() {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        RealtimeCareRepository.getUserProfile(uid)
            .addOnSuccessListener { profile ->
                val nickname = profile["displayName"] as? String
                val avatar = profile["avatarIcon"] as? String
                if (!nickname.isNullOrBlank()) {
                    etNickname.setText(nickname)
                } else {
                    etNickname.setText(
                        FirebaseAuth.getInstance().currentUser?.email?.substringBefore("@").orEmpty()
                    )
                }
                if (avatar in avatarOptions) selectedAvatar = avatar!!
                updateAvatarSelection()
            }
            .addOnFailureListener { error ->
                showMessage(error.localizedMessage ?: "프로필을 불러오지 못했습니다.")
            }
    }

    private fun confirmDeletePet(pet: Pet) {
        AlertDialog.Builder(this)
            .setTitle("반려동물 삭제")
            .setMessage("${pet.name} 반려동물을 정말 삭제할까요?\n이 작업은 되돌릴 수 없습니다.")
            .setPositiveButton("삭제") { _, _ ->
                val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return@setPositiveButton
                RealtimeCareRepository.deletePet(uid, pet)
                    .addOnSuccessListener {
                        PetSession.clearSelection(this, pet.petId)
                        showMessage("${pet.name} 반려동물을 삭제했습니다.")
                    }
                    .addOnFailureListener { error ->
                        showMessage(error.localizedMessage ?: "반려동물을 삭제하지 못했습니다.")
                    }
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun confirmRemoveMember(member: GroupMember) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
        val groupId = PetSession.selectedGroupId(this).orEmpty()
        val isLeaving = member.uid == uid
        AlertDialog.Builder(this)
            .setTitle(if (isLeaving) "그룹 나가기" else "구성원 삭제")
            .setMessage(
                if (isLeaving) "이 가족 그룹에서 나갈까요?\n공유 케어와 기록에 접근할 수 없게 됩니다."
                else "${member.displayName.ifBlank { "구성원" }}님을 가족 그룹에서 정말 삭제할까요?"
            )
            .setPositiveButton(if (isLeaving) "나가기" else "삭제") { _, _ ->
                if (groupId.isBlank()) {
                    showMessage("그룹 정보를 찾을 수 없습니다.")
                    return@setPositiveButton
                }
                RealtimeCareRepository.removeGroupMember(groupId, member.uid)
                    .addOnSuccessListener {
                        if (isLeaving) {
                            PetSession.clearSelection(this, PetSession.selectedPetId(this).orEmpty())
                            startActivity(
                                Intent(this, PetChooserActivity::class.java)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                            )
                            finish()
                        } else {
                            showMessage("구성원을 삭제했습니다.")
                        }
                    }
                    .addOnFailureListener { error ->
                        showMessage(error.localizedMessage ?: "구성원 정보를 변경하지 못했습니다.")
                    }
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showMessage(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
