package com.nhl.animal2

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.nhl.animal2.databinding.ActivitySignUpBinding

class SignUpActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySignUpBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySignUpBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val auth = FirebaseAuth.getInstance()

        // '가입 완료' 버튼 클릭 시 정보 저장 후 로그인 화면으로 복귀
        binding.btnSignUpComplete.setOnClickListener {
            val email = binding.etSignUpEmail.text.toString().trim()
            val pw = binding.etSignUpPassword.text.toString().trim()

            if (email.isEmpty() || pw.isEmpty()) {
                Toast.makeText(this, "이메일과 비밀번호를 모두 입력해 주세요.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            auth.createUserWithEmailAndPassword(email, pw)
                .addOnSuccessListener {
                    auth.signOut()
                    Toast.makeText(
                        this,
                        "회원가입이 완료되었습니다! 로그인해 주세요.",
                        Toast.LENGTH_SHORT
                    ).show()
                    finish()
                }
                .addOnFailureListener { error ->
                    Toast.makeText(
                        this,
                        error.localizedMessage ?: "회원가입에 실패했습니다.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
        }
    }
}