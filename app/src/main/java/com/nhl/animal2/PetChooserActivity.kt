package com.nhl.animal2

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth

class PetChooserActivity : AppCompatActivity() {
    private val pets = mutableListOf<Pet>()
    private lateinit var adapter: ArrayAdapter<Pet>
    private lateinit var tvEmpty: TextView
    private lateinit var tvPetLoadError: TextView
    private lateinit var petSelectionProgress: ProgressBar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_choose_pet)

        tvEmpty = findViewById(R.id.tvEmptyPets)
        tvPetLoadError = findViewById(R.id.tvPetLoadError)
        petSelectionProgress = findViewById(R.id.pbPetSelection)

        adapter = object : ArrayAdapter<Pet>(this, R.layout.item_pet_chooser, pets) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = convertView ?: LayoutInflater.from(context)
                    .inflate(R.layout.item_pet_chooser, parent, false)
                val pet = getItem(position) ?: return view

                val tvPetName = view.findViewById<TextView>(R.id.tvPetName)
                val btnPetMore = view.findViewById<TextView>(R.id.btnPetMore)

                tvPetName.text = "${pet.name} (${pet.type})"
                view.setOnClickListener { selectPet(pet) }
                btnPetMore.setOnClickListener { showDeletePetDialog(pet) }

                return view
            }
        }

        findViewById<ListView>(R.id.lvPets).adapter = adapter

        findViewById<Button>(R.id.btnAddPet).setOnClickListener {
            val intent = Intent(this, PetRegisterActivity::class.java)
            PetSession.selectedGroupId(this)?.let { groupId ->
                intent.putExtra(PetRegisterActivity.EXTRA_GROUP_ID, groupId)
            }
            startActivity(intent)
        }
        findViewById<TextView>(R.id.btnLogout).setOnClickListener {
            FirebaseAuth.getInstance().signOut()
            startActivity(
                Intent(this, LoginActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            )
        }
        findViewById<Button>(R.id.btnJoinWithCode).setOnClickListener {
            val code = findViewById<EditText>(R.id.etJoinCode).text.toString().trim()
            if (code.length != 8) {
                findViewById<EditText>(R.id.etJoinCode).error = "8자리 초대 코드를 입력해 주세요."
                return@setOnClickListener
            }
            findViewById<Button>(R.id.btnJoinWithCode).isEnabled = false
            RealtimeCareRepository.joinGroup(code)
                .addOnSuccessListener { pet ->
                    PetSession.selectPet(this, pet)
                    startActivity(
                        Intent(this, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    )
                    finish()
                }
                .addOnFailureListener { error ->
                    findViewById<Button>(R.id.btnJoinWithCode).isEnabled = true
                    Toast.makeText(
                        this,
                        error.localizedMessage ?: "그룹에 참여하지 못했습니다.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
        }
        findViewById<TextView>(R.id.btnChooserBack).setOnClickListener { onBackPressed() }
    }

    override fun onResume() {
        super.onResume()
        loadPets()
    }

    private fun loadPets() {
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        if (uid == null) {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
            return
        }
        RealtimeCareRepository.listPets(uid)
            .addOnSuccessListener { availablePets ->
                tvPetLoadError.visibility = TextView.GONE
                pets.clear()
                pets.addAll(availablePets)
                adapter.notifyDataSetChanged()
                tvEmpty.visibility = if (pets.isEmpty()) TextView.VISIBLE else TextView.GONE
            }
            .addOnFailureListener { error ->
                tvPetLoadError.text =
                    "동물 목록을 불러오지 못했습니다. Firebase Firestore 규칙을 확인해 주세요."
                tvPetLoadError.visibility = TextView.VISIBLE
                Toast.makeText(
                    this,
                    error.localizedMessage ?: "등록된 반려동물을 불러오지 못했습니다.",
                    Toast.LENGTH_SHORT
                ).show()
            }
    }

    private fun selectPet(pet: Pet) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val petList = findViewById<ListView>(R.id.lvPets)
        petList.isEnabled = false
        petSelectionProgress.visibility = ProgressBar.VISIBLE
        tvPetLoadError.visibility = TextView.GONE

        if (pet.groupId.isNotBlank()) {
            PetSession.selectPet(this, pet)
            openMain()
            return
        }

        RealtimeCareRepository.ensureGroup(uid, pet)
            .addOnSuccessListener { sharedPet ->
                PetSession.selectPet(this, sharedPet)
                openMain()
            }
            .addOnFailureListener { error ->
                petList.isEnabled = true
                petSelectionProgress.visibility = ProgressBar.GONE
                val detail = error.localizedMessage.orEmpty()
                tvPetLoadError.text = if (
                    detail.contains("PERMISSION_DENIED", ignoreCase = true) ||
                    detail.contains("permission", ignoreCase = true)
                ) {
                    "Firestore 권한이 거부되었습니다. Firebase Console의 Firestore Rules에 프로젝트의 firestore.rules를 게시한 뒤 다시 시도해 주세요."
                } else {
                    detail.ifBlank { "반려동물을 열지 못했습니다. 네트워크 연결을 확인하고 다시 시도해 주세요." }
                }
                tvPetLoadError.visibility = TextView.VISIBLE
                Toast.makeText(
                    this,
                    tvPetLoadError.text,
                    Toast.LENGTH_SHORT
                ).show()
            }
    }

    private fun openMain() {
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        finish()
    }

    private fun showDeletePetDialog(pet: Pet) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
        val isSharedPet = pet.groupId.isNotBlank()
        AlertDialog.Builder(this)
            .setTitle(if (isSharedPet) "그룹에서 나가기" else "반려동물 삭제")
            .setMessage(
                if (isSharedPet) {
                    "'${pet.name}'을(를) 목록에서 삭제할까요? 소유자는 이 동물의 공유 그룹에서 제거되고 구성원은 접근 권한을 잃을 수 있습니다."
                } else {
                    "'${pet.name}'을(를) 목록에서 삭제할까요?"
                }
            )
            .setPositiveButton(if (isSharedPet) "삭제" else "삭제") { _, _ ->
                if (uid.isBlank()) return@setPositiveButton
                petSelectionProgress.visibility = ProgressBar.VISIBLE
                RealtimeCareRepository.deletePet(uid, pet)
                    .addOnSuccessListener {
                        petSelectionProgress.visibility = ProgressBar.GONE
                        PetSession.clearSelection(this, pet.petId)
                        val message = if (isSharedPet) {
                            "${pet.name} 그룹에서 나왔습니다."
                        } else {
                            "'${pet.name}'이(가) 삭제되었습니다."
                        }
                        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
                        loadPets()
                    }
                    .addOnFailureListener { error ->
                        petSelectionProgress.visibility = ProgressBar.GONE
                        Toast.makeText(
                            this,
                            error.localizedMessage ?: "삭제하지 못했습니다.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun goBack() {
        val petId = PetSession.selectedPetId(this)
        val groupId = PetSession.selectedGroupId(this)
        if (!petId.isNullOrBlank() && !groupId.isNullOrBlank()) {
            openMain()
        } else {
            finish()
        }
    }

    override fun onBackPressed() {
        goBack()
    }
}