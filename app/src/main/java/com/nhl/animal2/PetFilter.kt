package com.nhl.animal2

import android.widget.ArrayAdapter
import android.widget.Spinner

object PetFilter {
    const val ALL_PETS = "*"

    fun bind(
        spinner: Spinner,
        pets: List<Pet>,
        selectedPetId: String?,
        onChanged: (Pet?) -> Unit
    ) {
        val labels = listOf("전체 동물") + pets.map { "${it.name} (${it.type})" }
        spinner.adapter = ArrayAdapter(
            spinner.context,
            android.R.layout.simple_spinner_dropdown_item,
            labels
        )
        val selectedIndex = pets.indexOfFirst { it.petId == selectedPetId }
        spinner.setSelection(if (selectedIndex < 0) 0 else selectedIndex + 1)
        spinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit

            override fun onItemSelected(
                parent: android.widget.AdapterView<*>?,
                view: android.view.View?,
                position: Int,
                id: Long
            ) {
                onChanged(pets.getOrNull(position - 1))
            }
        }
    }
}
