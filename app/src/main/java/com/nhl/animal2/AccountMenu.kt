package com.nhl.animal2

import android.content.Context
import android.content.Intent
import androidx.appcompat.app.AlertDialog
import com.google.firebase.auth.FirebaseAuth

object AccountMenu {
    fun show(context: Context) {
        AlertDialog.Builder(context)
            .setTitle("계정 및 반려동물")
            .setItems(arrayOf("가족 그룹 / 초대", "관리 그룹 바꾸기", "로그아웃")) { _, which ->
                when (which) {
                    0 -> context.startActivity(Intent(context, GroupActivity::class.java))
                    1 -> context.startActivity(
                        Intent(context, PetChooserActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    )
                    2 -> {
                        FirebaseAuth.getInstance().signOut()
                        context.startActivity(
                            Intent(context, LoginActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                        )
                    }
                }
            }
            .show()
    }
}
