package com.nhl.animal2

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.nhl.animal2.databinding.ActivityLoginBinding

class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val auth = FirebaseAuth.getInstance()

        val currentUser = auth.currentUser
        val hasSelectedPet = currentUser != null &&
            !PetSession.selectedPetId(this).isNullOrBlank() &&
            !PetSession.selectedGroupId(this).isNullOrBlank()
        if (hasSelectedPet) {
            binding.btnLoginSubmit.isEnabled = false
            openMain()
            return
        }
        if (currentUser != null) {
            binding.btnLoginSubmit.isEnabled = false
            openAppForRegisteredPets()
            return
        }

        // 로그인 성공 후 반려동물 선택/등록 화면으로 이동
        binding.btnLoginSubmit.setOnClickListener {
            val email = binding.etLoginEmail.text.toString().trim()
            val pw = binding.etLoginPassword.text.toString().trim()

            if (email.isEmpty() || pw.isEmpty()) {
                Toast.makeText(this, "이메일과 비밀번호를 입력해 주세요.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            auth.signInWithEmailAndPassword(email, pw)
                .addOnSuccessListener {
                    openAppForRegisteredPets()
                }
                .addOnFailureListener { error ->
                    Toast.makeText(
                        this,
                        error.localizedMessage ?: "로그인에 실패했습니다.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
        }

        // '회원가입' 글씨 클릭 -> 회원가입 화면(SignUpActivity)으로 이동
        binding.btnGoSignUp.setOnClickListener {
            val intent = Intent(this, SignUpActivity::class.java)
            startActivity(intent)
        }
    }

    private fun openAppForRegisteredPets() {
        val user = FirebaseAuth.getInstance().currentUser
        if (user == null) {
            Toast.makeText(this, "로그인 정보를 확인할 수 없습니다.", Toast.LENGTH_SHORT).show()
            return
        }

        binding.btnLoginSubmit.isEnabled = false
        RealtimeCareRepository.listPets(user.uid)
            .addOnSuccessListener { pets ->
                if (pets.isEmpty()) {
                    startActivity(
                        Intent(this, PetRegisterActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    )
                    finish()
                    return@addOnSuccessListener
                }

                val pet = pets.first()
                RealtimeCareRepository.ensureGroup(user.uid, pet)
                    .addOnSuccessListener { readyPet ->
                        PetSession.selectPet(this, readyPet)
                        openMain()
                    }
                    .addOnFailureListener { error ->
                        binding.btnLoginSubmit.isEnabled = true
                        Toast.makeText(
                            this,
                            error.localizedMessage ?: "반려동물 정보를 준비하지 못했습니다.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
            }
            .addOnFailureListener { error ->
                binding.btnLoginSubmit.isEnabled = true
                Toast.makeText(
                    this,
                    error.localizedMessage ?: "등록된 반려동물을 확인하지 못했습니다.",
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
}