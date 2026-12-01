package com.nhl.animal2

import android.content.Context
import com.google.firebase.auth.FirebaseAuth

object PetSession {
    fun selectedPetId(context: Context): String? {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return null
        return context.getSharedPreferences("selected_pet_prefs", Context.MODE_PRIVATE)
            .getString("selected_pet_$uid", null)
    }

    fun selectPet(context: Context, pet: Pet) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid
            ?: throw IllegalStateException("로그인 정보가 없습니다.")
        context.getSharedPreferences("selected_pet_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString("selected_pet_$uid", pet.petId)
            .putString("selected_group_$uid", pet.groupId)
            .putString("selected_pet_name_$uid", pet.name)
            .putString("selected_pet_type_$uid", pet.type)
            .apply()
    }

    fun clearSelection(context: Context, petId: String) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val preferences = context.getSharedPreferences("selected_pet_prefs", Context.MODE_PRIVATE)
        if (preferences.getString("selected_pet_$uid", null) != petId) return
        preferences.edit()
            .remove("selected_pet_$uid")
            .remove("selected_group_$uid")
            .remove("selected_pet_name_$uid")
            .remove("selected_pet_type_$uid")
            .apply()
    }

    fun selectedGroupId(context: Context): String? {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return null
        return context.getSharedPreferences("selected_pet_prefs", Context.MODE_PRIVATE)
            .getString("selected_group_$uid", null)
    }

    fun selectedPetName(context: Context): String? {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return null
        return context.getSharedPreferences("selected_pet_prefs", Context.MODE_PRIVATE)
            .getString("selected_pet_name_$uid", null)
    }
}
