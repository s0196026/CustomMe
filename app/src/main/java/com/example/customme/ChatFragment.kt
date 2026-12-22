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
import com.example.customme.databinding.FragmentChatBinding
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class ChatFragment : Fragment(R.layout.fragment_chat) {

    private var _binding: FragmentChatBinding? = null
    private val binding get() = _binding!!

    private var chatId: String? = null
    private var otherName: String? = null

    private lateinit var adapter: MessagesAdapter

    private var lastMessageCount = 0

    private var serverMessages: List<Message> = emptyList()

    private val pendingMessages = mutableListOf<Message>()

    /** Есть ли блокировка с собеседником — тогда ввод в чате закрыт (Д-3). */
    private var blocked = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        chatId = arguments?.getString(ARG_CHAT_ID)
        otherName = arguments?.getString(ARG_NAME)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentChatBinding.bind(view)

        val uid = FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
        adapter = MessagesAdapter(uid)

        // Сообщения прижаты к низу, как в мессенджерах:
        // reverseLayout ставит позицию 0 у нижнего края, поэтому отдаём
        // адаптеру список от нового сообщения к старому.
        val layoutManager = LinearLayoutManager(requireContext())
        layoutManager.reverseLayout = true
        binding.rvMessages.layoutManager = layoutManager
        binding.rvMessages.adapter = adapter

        binding.tvChatName.text = otherName ?: "чат"

        binding.btnBack.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        binding.btnSend.setOnClickListener { sendMessage() }

        val id = chatId
        if (id == null) {
            binding.tvEmpty.isVisible = true
            binding.tvEmpty.text = "чат не найден"
        } else {
            loadMessages(id)
            checkBlock(id)
        }
    }

    /**
     * Проверяет блокировку между собеседниками в любую сторону (Д-3):
     * при блокировке поле ввода и кнопка отправки отключаются —
     * прочитать историю можно, писать нельзя.
     */
    private fun checkBlock(chatId: String) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val otherUid = ChatRepository.getOtherUid(chatId)
                blocked = otherUid != null &&
                    UserRepository.isBlockedBetween(otherUid)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                // Не смогли проверить — не блокируем чат зря, ошибку правил
                // покажет сама отправка сообщения.
                Log.w(TAG, "Не удалось проверить блокировку", error)
                blocked = false
            }

            applyBlockState()
        }
    }

    private fun applyBlockState() {
        if (_binding == null) return

        binding.etMessage.isEnabled = !blocked
        binding.btnSend.isEnabled = !blocked
        binding.etMessage.hint =
            if (blocked) "переписка недоступна: пользователь заблокирован"
            else "сообщение"
    }

    private fun loadMessages(chatId: String) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                // Слушатель переподключаемся: если поток оборвался (сбой сети,
                // ошибка Firestore), через пару секунд пробуем снова — иначе
                // экран перестанет обновляться вживую до повторного открытия.
                while (true) {
                    try {
                        ChatRepository.observeMessages(chatId).collect { messages ->
                            renderMessages(messages)
                        }
                        delay(RETRY_DELAY_MS)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        Log.w(TAG, "Слушатель сообщений оборвался", error)

                        if (_binding != null && adapter.itemCount == 0) {
                            binding.tvEmpty.isVisible = true
                            binding.tvEmpty.text =
                                "не удалось загрузить сообщения\n${FirebaseErrorMapper.message(error)}"
                        }

                        delay(RETRY_DELAY_MS)
                    }
                }
            }
        }
    }

    /** Единая точка отрисовки: серверные сообщения + отправленные локально. */
    private fun renderMessages(messages: List<Message>) {
        if (_binding == null) return

        serverMessages = messages

        // Сервер подтвердил отправленное — убираем его из «ожидаемых».
        pendingMessages.removeAll { pending ->
            messages.any { it.id == pending.id }
        }

        val visible = (messages + pendingMessages).sortedBy { it.createdAt }

        adapter.submitList(visible.reversed())

        binding.tvEmpty.isVisible = visible.isEmpty()
        if (visible.isEmpty()) {
            binding.tvEmpty.text = "сообщений пока нет\nнапишите первым"
        }

        // Прокручиваем вниз, только если список вырос.
        if (visible.size > lastMessageCount) {
            binding.rvMessages.scrollToPosition(0)
        }
        lastMessageCount = visible.size
    }

    private fun sendMessage() {
        val id = chatId ?: return
        if (blocked) return
        val text = binding.etMessage.text?.toString().orEmpty().trim()
        if (text.isEmpty()) return

        // Очищаем сразу, как в мессенджерах: сообщение уходит, поле пустое.
        // Если отправка упадёт — вернём текст обратно (см. catch).
        binding.etMessage.setText("")
        binding.btnSend.isEnabled = false

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val sent = ChatRepository.sendMessage(id, text)

                // Показываем сообщение сразу, не дожидаясь слушателя.
                pendingMessages.add(sent)

                if (_binding != null) {
                    renderMessages(serverMessages)
                }
            } catch (error: Exception) {
                if (_binding != null) {
                    // Отправка не удалась — возвращаем текст, чтобы не потерять.
                    if (binding.etMessage.text.isNullOrEmpty()) {
                        binding.etMessage.setText(text)
                    }
                    Toast.makeText(
                        requireContext(),
                        FirebaseErrorMapper.message(error),
                        Toast.LENGTH_LONG
                    ).show()
                }
            } finally {
                if (_binding != null) {
                    binding.btnSend.isEnabled = true
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val TAG = "ChatFragment"
        private const val RETRY_DELAY_MS = 3_000L

        private const val ARG_CHAT_ID = "chat_id"
        private const val ARG_NAME = "chat_name"

        fun newInstance(chatId: String, otherName: String?): ChatFragment {
            return ChatFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_CHAT_ID, chatId)
                    putString(ARG_NAME, otherName)
                }
            }
        }
    }
}
