package com.example.customme

import android.content.Intent
import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.auth.FirebaseAuth

/** Настройки профиля (выход из аккаунта) — общие для всех экранов с меню профиля. */
object ProfileSettings {

    fun showLogoutDialog(fragment: Fragment) {
        MaterialAlertDialogBuilder(fragment.requireContext())
            .setTitle("Выход из аккаунта")
            .setMessage("Выйти из аккаунта?")
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Выйти") { _, _ -> logout(fragment) }
            .show()
    }

    private fun logout(fragment: Fragment) {
        FirebaseAuth.getInstance().signOut()

        val intent = Intent(fragment.requireContext(), AuthActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        fragment.startActivity(intent)
        fragment.requireActivity().finish()
    }
}
