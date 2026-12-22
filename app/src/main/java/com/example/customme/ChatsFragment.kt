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
import com.example.customme.databinding.FragmentChatsBinding
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Список чатов текущего пользователя («Сообщения» в меню профиля).
 * Меню профиля остаётся на экране — активный раздел «сообщения» подсвечен
 * заполненной иконкой. Тап по чату открывает переписку — [ChatFragment].
 */
class ChatsFragment : Fragment(R.layout.fragment_chats) {

    private var _binding: FragmentChatsBinding? = null
    private val binding get() = _binding!!

    private lateinit var adapter: ChatsAdapter

    private val currentUid: String?
        get() = FirebaseAuth.getInstance().currentUser?.uid

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentChatsBinding.bind(view)

        adapter = ChatsAdapter(currentUid.orEmpty()) { chat -> openChat(chat) }

        binding.rvChats.layoutManager = LinearLayoutManager(requireContext())
        binding.rvChats.adapter = adapter

        binding.btnBack.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        setupMenu()

        val uid = currentUid
        if (uid == null) {
            binding.tvEmpty.isVisible = true
            binding.tvEmpty.text = "вы не авторизованы"
        } else {
            loadChats(uid)
        }
    }

    /** Меню профиля на экране сообщений: активный раздел — «сообщения». */
    private fun setupMenu() {
        // Уже на экране сообщений — раздел активен (иконка заполнена).
        binding.btnMessages.setOnClickListener { }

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
        binding.btnSettings.setOnClickListener {
            (activity as? MainActivity)?.openFragment(
                SettingsFragment(),
                addToBackStack = true
            )
        }
    }

    private fun loadChats(uid: String) {
        binding.progress.isVisible = true

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                // Переподключение слушателя при обрыве — чтобы список чатов
                // обновлялся вживую, а не только после повторного открытия.
                while (true) {
                    try {
                        // Чаты с заблокированными пользователями не показываем (Д-3).
                        combine(
                            ChatRepository.observeChats(uid),
                            UserRepository.observeBlockedIds()
                        ) { chats, blockedIds ->
                            chats.filter { chat ->
                                chat.participants.none { it in blockedIds }
                            }
                        }.collect { chats ->
                            if (_binding == null) return@collect

                            binding.progress.isVisible = false
                            adapter.submitList(chats)

                            binding.tvEmpty.isVisible = chats.isEmpty()
                            if (chats.isEmpty()) {
                                binding.tvEmpty.text =
                                    "у вас пока нет чатов\nоткройте профиль автора и нажмите «написать»"
                            }
                        }
                        delay(RETRY_DELAY_MS)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        Log.w(TAG, "Слушатель чатов оборвался", error)

                        if (_binding != null) {
                            binding.progress.isVisible = false

                            if (adapter.itemCount == 0) {
                                binding.tvEmpty.isVisible = true
                                binding.tvEmpty.text =
                                    "не удалось загрузить чаты\n${FirebaseErrorMapper.message(error)}"
                            }
                        }

                        delay(RETRY_DELAY_MS)
                    }
                }
            }
        }
    }

    private fun openChat(chat: Chat) {
        val otherName = chat.participantNames.entries
            .firstOrNull { (uid, _) -> uid != currentUid }
            ?.value

        (activity as? MainActivity)?.openFragment(
            ChatFragment.newInstance(chat.id, otherName),
            addToBackStack = true
        )
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val TAG = "ChatsFragment"
        private const val RETRY_DELAY_MS = 3_000L
    }
}
