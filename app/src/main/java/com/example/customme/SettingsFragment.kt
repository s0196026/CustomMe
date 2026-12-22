package com.example.customme

import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.customme.databinding.FragmentSettingsBinding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Экран настроек: сворачивающийся список заблокированных пользователей
 * и выход из аккаунта. Панель меню профиля остаётся внизу — с тем же
 * положением и дизайном, что на экране профиля; активный раздел — «настройки».
 */
class SettingsFragment : Fragment(R.layout.fragment_settings) {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!

    private var blockedAdapter: BlockedUsersAdapter? = null

    /** Список развёрнут по умолчанию — как на открытии экрана. */
    private var blockedExpanded = true

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentSettingsBinding.bind(view)

        setupHeader()
        setupBlockedList()
        setupLogout()
        setupMenu()

        loadBlocked()
    }

    override fun onDestroyView() {
        blockedAdapter = null
        _binding = null
        super.onDestroyView()
    }

    private fun setupHeader() {
        binding.btnBack.setOnClickListener {
            parentFragmentManager.popBackStack()
        }
    }

    // --- Заблокированные пользователи ---

    private fun setupBlockedList() {
        val adapter = BlockedUsersAdapter { blocked -> unblock(blocked) }
        blockedAdapter = adapter

        binding.rvBlocked.layoutManager = LinearLayoutManager(requireContext())
        binding.rvBlocked.adapter = adapter

        // Сворачивание/разворачивание списка: стрелка разворачивается на 180°.
        binding.btnBlockedToggle.setOnClickListener {
            blockedExpanded = !blockedExpanded

            binding.blockedContainer.isVisible = blockedExpanded
            binding.icBlockedArrow.rotation = if (blockedExpanded) 0f else 180f
        }
    }

    private fun loadBlocked() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                // Переподключение слушателя при обрыве — список обновляется вживую.
                while (true) {
                    try {
                        UserRepository.observeBlocked().collect { users ->
                            renderBlocked(users)
                        }
                        delay(RETRY_DELAY_MS)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        Log.w(TAG, "Слушатель заблокированных оборвался", error)

                        if (_binding != null && blockedAdapter?.itemCount == 0) {
                            binding.tvBlockedError.isVisible = true
                            binding.tvBlockedError.text =
                                FirebaseErrorMapper.message(error)
                        }

                        delay(RETRY_DELAY_MS)
                    }
                }
            }
        }
    }

    private fun renderBlocked(users: List<BlockedUser>) {
        val adapter = blockedAdapter ?: return
        if (_binding == null) return

        adapter.submitList(users)

        binding.tvBlockedTitle.text = if (users.isEmpty()) {
            "заблокированные пользователи"
        } else {
            "заблокированные пользователи (${users.size})"
        }

        binding.tvBlockedEmpty.isVisible = users.isEmpty()
        binding.rvBlocked.isVisible = users.isNotEmpty()
        binding.tvBlockedError.isVisible = false
    }

    private fun unblock(user: BlockedUser) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                UserRepository.unblock(user.uid)
                Toast.makeText(
                    requireContext(),
                    "пользователь «${user.name}» разблокирован",
                    Toast.LENGTH_SHORT
                ).show()
            } catch (error: Exception) {
                if (_binding != null) {
                    Toast.makeText(
                        requireContext(),
                        FirebaseErrorMapper.message(error),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    // --- Выход из аккаунта ---

    private fun setupLogout() {
        binding.btnLogout.setOnClickListener {
            ProfileSettings.showLogoutDialog(this)
        }
    }

    // --- Меню профиля ---

    private fun setupMenu() {
        binding.btnMessages.setOnClickListener {
            (activity as? MainActivity)?.openFragment(
                ChatsFragment(),
                addToBackStack = true
            )
        }
        binding.btnBoxes.setOnClickListener {
            (activity as? MainActivity)?.openFragment(
                FavoritesFragment(),
                addToBackStack = true
            )
        }
        binding.btnNotifications.setOnClickListener {
            (activity as? MainActivity)?.openFragment(
                NotificationsFragment(),
                addToBackStack = true
            )
        }
        binding.btnCart.setOnClickListener {
            (activity as? MainActivity)?.openFragment(
                CartFragment(),
                addToBackStack = true
            )
        }
        // «Настройки» — текущий экран, повторное нажатие ничего не делает.
        binding.btnSettings.setOnClickListener { }
    }

    companion object {
        private const val TAG = "SettingsFragment"
        private const val RETRY_DELAY_MS = 3_000L
    }
}
