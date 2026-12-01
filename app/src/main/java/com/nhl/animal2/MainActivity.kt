package com.nhl.animal2

import android.os.Bundle
import android.content.Intent
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.nhl.animal2.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (FirebaseAuth.getInstance().currentUser == null ||
            PetSession.selectedPetId(this) == null
        ) {
            startActivity(Intent(this, PetChooserActivity::class.java))
            finish()
            return
        }

        if (savedInstanceState == null) {
            val targetTab = intent.getStringExtra("TARGET_TAB")
            if (targetTab != "CALENDAR") {
                startActivity(Intent(this, RealtimeCareActivity::class.java))
                finish()
                return
            }

            supportFragmentManager.beginTransaction()
                .replace(R.id.fragment_container, CalendarFragment())
                .commit()
        }
    }
}