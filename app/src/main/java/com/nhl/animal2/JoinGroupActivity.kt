package com.nhl.animal2

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth

class JoinGroupActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_join_group)

        val codeInput = findViewById<EditText>(R.id.etJoinGroupCode)
        val joinButton = findViewById<Button>(R.id.btnJoinGroupSubmit)

        joinButton.setOnClickListener {
            val code = codeInput.text.toString().trim()
            if (code.length != 8) {
                codeInput.error = "8자리 초대 코드를 입력해 주세요."
                codeInput.requestFocus()
                return@setOnClickListener
            }

            if (FirebaseAuth.getInstance().currentUser == null) {
                Toast.makeText(this, "로그인 정보를 확인할 수 없습니다.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            joinButton.isEnabled = false
            RealtimeCareRepository.joinGroup(code)
                .addOnSuccessListener { pet ->
                    PetSession.selectPet(this, pet)
                    Toast.makeText(this, "${pet.name} 가족 그룹에 참여했습니다.", Toast.LENGTH_SHORT).show()
                    startActivity(
                        Intent(this, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    )
                    finish()
                }
                .addOnFailureListener { error ->
                    joinButton.isEnabled = true
                    Toast.makeText(
                        this,
                        error.localizedMessage ?: "그룹에 참여하지 못했습니다.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
        }

        findViewById<Button>(R.id.btnBackToPetRegister).setOnClickListener {
            finish()
        }
    }
}

