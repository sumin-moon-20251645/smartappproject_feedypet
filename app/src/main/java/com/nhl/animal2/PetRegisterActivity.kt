package com.nhl.animal2

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.nhl.animal2.databinding.ActivityPetRegisterBinding

class PetRegisterActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPetRegisterBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPetRegisterBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnRegister.setOnClickListener {
            val petName = binding.etPetName.text.toString().trim()
            val petType = binding.etPetType.text.toString().trim()
            val petNote = binding.etPetNote.text.toString().trim()

            if (petName.isEmpty() || petType.isEmpty()) {
                Toast.makeText(this, "이름과 종을 입력해 주세요.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val uid = FirebaseAuth.getInstance().currentUser?.uid
            if (uid == null) {
                Toast.makeText(this, "로그인 후 반려동물을 등록해 주세요.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val pet = Pet(
                name = petName,
                type = petType,
                specialNote = petNote
            )
            val groupId = intent.getStringExtra(EXTRA_GROUP_ID)
            val saveTask = if (groupId.isNullOrBlank()) {
                RealtimeCareRepository.savePet(uid, pet)
                    .continueWithTask { task ->
                        if (!task.isSuccessful) {
                            throw task.exception ?: IllegalStateException("반려동물을 저장하지 못했습니다.")
                        }
                        RealtimeCareRepository.ensureGroup(uid, pet.copy(petId = task.result.id))
                    }
            } else {
                RealtimeCareRepository.savePetToGroup(uid, groupId, pet)
            }
            saveTask
                .addOnSuccessListener { sharedPet ->
                    PetSession.selectPet(this, sharedPet)
                    Toast.makeText(this, "$petName 등록이 완료되었습니다!", Toast.LENGTH_SHORT).show()
                    startActivity(Intent(this, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                    finish()
                }
                .addOnFailureListener { error ->
                    Toast.makeText(
                        this,
                        error.localizedMessage ?: "반려동물 등록에 실패했습니다.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
        }

        binding.btnJoinFamily.setOnClickListener {
            startActivity(Intent(this, JoinGroupActivity::class.java))
        }

        findViewById<android.widget.TextView>(R.id.btnPetRegisterBack).setOnClickListener {
            startActivity(
                Intent(this, PetChooserActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            )
            finish()
        }
    }

    companion object {
        const val EXTRA_GROUP_ID = "GROUP_ID"
    }
}