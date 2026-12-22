package com.example.customme

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Работа с чатами: коллекция «chats», у каждого чата подколлекция «messages».
 *
 * Структура документа чата:
 * - participants: [uid1, uid2] — поиск чатов через whereArrayContains;
 * - participantNames: {uid: имя} — имя собеседника без дополнительных запросов;
 * - lastMessage / lastMessageAt — последнее сообщение для списка чатов.
 */
object ChatRepository {

    private const val COLLECTION = "chats"
    private const val MESSAGES = "messages"

    private val firestore by lazy { FirebaseFirestore.getInstance() }
    private val chats by lazy { firestore.collection(COLLECTION) }

    private val currentUid: String
        get() = FirebaseAuth.getInstance().currentUser?.uid
            ?: error("Пользователь не авторизован")

    /**
     * Возвращает id чата с пользователем [otherUid]: уже существующий или созданный.
     * Один чат на пару пользователей — повторное «написать» открывает тот же диалог.
     */
    suspend fun getOrCreateChat(otherUid: String, otherName: String?): String {
        val uid = currentUid
        require(otherUid.isNotBlank() && otherUid != uid) {
            "Нельзя написать самому себе"
        }

        val existing = chats
            .whereArrayContains("participants", uid)
            .get()
            .await()
            .documents
            .firstOrNull { document ->
                @Suppress("UNCHECKED_CAST")
                (document.get("participants") as? List<*>)?.contains(otherUid) == true
            }

        if (existing != null) return existing.id

        val now = System.currentTimeMillis()
        val data = hashMapOf<String, Any>(
            "participants" to listOf(uid, otherUid),
            "participantNames" to mapOf(
                uid to displayName(),
                otherUid to (otherName?.takeIf { it.isNotBlank() } ?: "пользователь")
            ),
            "lastMessage" to "",
            "lastMessageAt" to now,
            "createdAt" to now
        )

        return chats.add(data).await().id
    }

    /** Чаты пользователя [uid], свежие сверху. */
    fun observeChats(uid: String): Flow<List<Chat>> = callbackFlow {
        val listener = chats
            .whereArrayContains("participants", uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }

                // Сортировку делаем на устройстве: запрос array-contains + orderBy
                // потребовал бы составной индекс в Firestore.
                val result = snapshot?.documents
                    ?.mapNotNull { document -> document.toObject(Chat::class.java) }
                    ?.sortedByDescending { chat -> chat.lastMessageAt }
                    ?: emptyList()

                trySend(result)
            }

        awaitClose { listener.remove() }
    }

    /** Сообщения чата в порядке отправки. */
    fun observeMessages(chatId: String): Flow<List<Message>> = callbackFlow {
        val listener = chats.document(chatId)
            .collection(MESSAGES)
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }

                val result = snapshot?.documents
                    ?.mapNotNull { document -> document.toObject(Message::class.java) }
                    ?: emptyList()

                trySend(result)
            }

        awaitClose { listener.remove() }
    }

    /**
     * Отправляет сообщение, обновляет «последнее сообщение» чата
     * и возвращает его (с id — чтобы показать локально до прихода слушателя).
     */
    suspend fun sendMessage(chatId: String, text: String): Message {
        val trimmed = text.trim()
        require(trimmed.isNotEmpty()) { "Текст сообщения пуст" }

        val senderId = currentUid
        val now = System.currentTimeMillis()

        val reference = chats.document(chatId).collection(MESSAGES).add(
            hashMapOf<String, Any>(
                "senderId" to senderId,
                "text" to trimmed,
                "createdAt" to now
            )
        ).await()

        chats.document(chatId).update(
            mapOf(
                "lastMessage" to trimmed,
                "lastMessageAt" to now
            )
        ).await()

        return Message(
            id = reference.id,
            senderId = senderId,
            text = trimmed,
            createdAt = now
        )
    }

    /** Имя текущего пользователя — для participantNames при создании чата. */
    private fun displayName(): String {
        val user = FirebaseAuth.getInstance().currentUser
        return user?.displayName?.takeIf { it.isNotBlank() }
            ?: user?.email?.substringBefore("@")
            ?: "пользователь"
    }

    /** uid собеседника в чате [chatId] (второй участник пары). */
    suspend fun getOtherUid(chatId: String): String? {
        val uid = currentUid
        val document = chats.document(chatId).get().await()

        @Suppress("UNCHECKED_CAST")
        val participants = document.get("participants") as? List<*>
        return participants
            ?.filterIsInstance<String>()
            ?.firstOrNull { participant -> participant != uid }
    }
}
