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
import androidx.viewpager2.widget.ViewPager2
import com.example.customme.databinding.FragmentPostDetailBinding
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PostDetailFragment : Fragment(R.layout.fragment_post_detail) {

    private var _binding: FragmentPostDetailBinding? = null
    private val binding get() = _binding!!

    private var postId: String? = null
    private var post: Post? = null

    private var commentsAdapter: CommentsAdapter? = null

    /** Комментарии, пришедшие от слушателя Firestore. */
    private var serverComments: List<Comment> = emptyList()

    /**
     * Отправленные с этого экрана, но ещё не подтверждённые слушателем —
     * показываем сразу после отправки (дедупликация по id, как в чате).
     */
    private val pendingComments = mutableListOf<Comment>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        postId = arguments?.getString(ARG_POST_ID)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentPostDetailBinding.bind(view)

        binding.btnBack.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        // Меню «⋮» в шапке: редактирование и удаление своей публикации.
        binding.btnMore.setOnClickListener { openPostMenu() }

        // По имени автора переходим на его профиль.
        binding.tvAuthor.setOnClickListener { openAuthorProfile() }

        binding.imagesPager.registerOnPageChangeCallback(
            object : ViewPager2.OnPageChangeCallback() {
                override fun onPageSelected(position: Int) {
                    val count = binding.imagesPager.adapter?.itemCount ?: 0
                    if (count > 1) {
                        binding.tvImageCounter.text = "${position + 1}/$count"
                    }
                }
            }
        )

        setupComments()
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) {
            loadPost()
        }
    }

    private fun loadPost() {
        val id = postId ?: run {
            showError("Публикация не найдена")
            return
        }

        binding.tvError.isVisible = false
        binding.btnMore.isVisible = false
        setLoading(true)

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val loadedPost = PostRepository.getPost(id)
                    ?: throw IllegalStateException("Публикация не найдена")

                post = loadedPost
                bindPost(loadedPost)

                val isOwner = loadedPost.authorId ==
                    FirebaseAuth.getInstance().currentUser?.uid
                // Управлять публикацией может только её владелец.
                binding.btnMore.isVisible = isOwner

                setLoading(false)
            } catch (error: Exception) {
                setLoading(false)
                showError(FirebaseErrorMapper.message(error))
            }
        }
    }

    private fun bindPost(post: Post) {
        binding.tvPostTitle.text = post.title

        binding.tvAuthor.text = "автор: ${
            post.authorName.takeIf { it.isNotBlank() } ?: "пользователь"
        }"

        if (post.createdAt > 0L) {
            val formatter = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())
            binding.tvDate.text = formatter.format(Date(post.createdAt))
            binding.tvDate.isVisible = true
        } else {
            binding.tvDate.isVisible = false
        }

        val stars = PostComplexity.normalize(post.complexity)
        if (stars.isNotBlank()) {
            binding.tvComplexity.text = stars
            binding.tvComplexity.contentDescription = "сложность: $stars"
            binding.tvComplexity.isVisible = true
        } else {
            binding.tvComplexity.isVisible = false
        }

        if (post.tags.isNotEmpty()) {
            binding.tvTags.text = post.tags.joinToString("   ") { tag -> "#$tag" }
            binding.tvTags.isVisible = true
        } else {
            binding.tvTags.isVisible = false
        }

        if (post.description.isNotBlank()) {
            binding.tvDescription.text = post.description
            binding.tvDescription.isVisible = true
        } else {
            binding.tvDescription.isVisible = false
        }

        binding.imagesContainer.isVisible = post.imageUrls.isNotEmpty()
        binding.tvImageCounter.isVisible = post.imageUrls.size > 1
        binding.tvImageCounter.text = "1/${post.imageUrls.size}"

        if (post.imageUrls.isNotEmpty()) {
            binding.imagesPager.adapter = PostCarouselAdapter(post.imageUrls)
            binding.imagesPager.setCurrentItem(0, false)
        }
    }

    /** Меню «⋮»: редактирование и удаление своей публикации. */
    private fun openPostMenu() {
        val currentPost = post ?: return

        PostActions.showOwnerMenu(
            this,
            currentPost,
            onEdit = {
                (activity as? MainActivity)?.openFragment(
                    CreateFragment.newInstance(currentPost.id),
                    addToBackStack = true
                )
            },
            // После удаления возвращаемся назад — публикации больше нет.
            onDelete = { parentFragmentManager.popBackStack() }
        )
    }

    /** Переход на профиль автора публикации. */
    private fun openAuthorProfile() {
        val currentPost = post ?: return
        if (currentPost.authorId.isBlank()) return

        (activity as? MainActivity)?.openFragment(
            ProfileFragment.newInstance(currentPost.authorId, currentPost.authorName),
            addToBackStack = true
        )
    }

    // --- Комментарии ---

    private fun setupComments() {
        val adapter = CommentsAdapter()
        commentsAdapter = adapter

        binding.rvComments.layoutManager = LinearLayoutManager(requireContext())
        binding.rvComments.adapter = adapter

        binding.btnSendComment.setOnClickListener { sendComment() }

        val id = postId
        if (id != null) {
            loadComments(id)
        }
    }

    private fun loadComments(postId: String) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                // Переподключение слушателя при обрыве — чтобы новые комментарии
                // появлялись вживую, а не только после повторного открытия.
                while (true) {
                    try {
                        CommentRepository.observeComments(postId).collect { comments ->
                            renderComments(comments)
                        }
                        delay(RETRY_DELAY_MS)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        Log.w(TAG, "Слушатель комментариев оборвался", error)

                        if (_binding != null && commentsAdapter?.itemCount == 0) {
                            binding.tvCommentsEmpty.isVisible = true
                            binding.tvCommentsEmpty.text =
                                "не удалось загрузить комментарии\n${FirebaseErrorMapper.message(error)}"
                        }

                        delay(RETRY_DELAY_MS)
                    }
                }
            }
        }
    }

    /** Единая точка отрисовки: серверные комментарии + отправленные локально. */
    private fun renderComments(comments: List<Comment>) {
        val adapter = commentsAdapter ?: return
        if (_binding == null) return

        serverComments = comments

        // Сервер подтвердил отправленный — убираем его из «ожидаемых».
        pendingComments.removeAll { pending ->
            comments.any { it.id == pending.id }
        }

        val visible = comments + pendingComments
        adapter.submitList(visible)

        binding.tvCommentsTitle.text = if (visible.isEmpty()) {
            "комментарии"
        } else {
            "комментарии (${visible.size})"
        }

        binding.rvComments.isVisible = visible.isNotEmpty()
        binding.tvCommentsEmpty.isVisible = visible.isEmpty()

        if (visible.isEmpty()) {
            binding.tvCommentsEmpty.text = "комментариев пока нет"
        }
    }

    private fun sendComment() {
        val id = postId ?: return
        val text = binding.etComment.text?.toString().orEmpty().trim()
        if (text.isEmpty()) return

        binding.btnSendComment.isEnabled = false

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val comment = CommentRepository.addComment(id, text)

                // Показываем комментарий сразу, не дожидаясь слушателя.
                pendingComments.add(comment)

                if (_binding != null) {
                    binding.etComment.setText("")
                    renderComments(serverComments)

                    // Прокручиваем к свежему комментарию.
                    binding.scrollContent.post {
                        _binding?.scrollContent?.fullScroll(View.FOCUS_DOWN)
                    }
                }
            } catch (error: Exception) {
                if (_binding != null) {
                    Toast.makeText(
                        requireContext(),
                        FirebaseErrorMapper.message(error),
                        Toast.LENGTH_LONG
                    ).show()
                }
            } finally {
                if (_binding != null) {
                    binding.btnSendComment.isEnabled = true
                }
            }
        }
    }

    private fun setLoading(loading: Boolean) {
        binding.progress.isVisible = loading
        binding.btnMore.isEnabled = !loading
    }

    private fun showError(message: String) {
        binding.tvError.text = message
        binding.tvError.isVisible = true
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val TAG = "PostDetailFragment"
        private const val RETRY_DELAY_MS = 3_000L

        private const val ARG_POST_ID = "post_id"

        fun newInstance(postId: String): PostDetailFragment {
            return PostDetailFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_POST_ID, postId)
                }
            }
        }
    }
}
