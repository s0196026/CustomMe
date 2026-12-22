package com.example.customme

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.example.customme.databinding.ItemFiltersBinding
import com.example.customme.databinding.ItemPostBinding
import com.google.firebase.auth.FirebaseAuth

class PostAdapter(
    private val showFilters: Boolean = true,
    private val showComplexity: Boolean = true,
    private val onPostClick: (Post) -> Unit = {},
    private val onMenuClick: (Post) -> Unit = onPostClick,
    private val onFiltersClick: () -> Unit = {},
    private val onDropOffPointsClick: () -> Unit = {},
    private val onFavoriteClick: (Post) -> Unit = {},
    /** Нажатие на иконку корзины у объявления (вместо сердечка). */
    private val onCartClick: (Post) -> Unit = {}
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val typeFilters = 0
    private val typePost = 1

    private var posts: List<Post> = emptyList()
    private var filtersCount: Int = 0

    /** id избранных публикаций — для заливки сердечка. */
    private var favoriteIds: Set<String> = emptySet()

    /** id объявлений в корзине — для состояния иконки корзины. */
    private var cartIds: Set<String> = emptySet()

    private val headerCount: Int
        get() = if (showFilters) 1 else 0

    inner class FiltersViewHolder(val binding: ItemFiltersBinding) :
        RecyclerView.ViewHolder(binding.root)

    inner class PostViewHolder(val binding: ItemPostBinding) :
        RecyclerView.ViewHolder(binding.root) {
        var carouselAdapter: PostCarouselAdapter? = null
    }

    fun submitList(newPosts: List<Post>) {
        posts = newPosts
        notifyDataSetChanged()
    }

    /** Обновляет счётчик применённых фильтров на шапке ленты. */
    fun setFiltersCount(count: Int) {
        if (filtersCount == count) return

        filtersCount = count
        if (showFilters && hasObservers()) {
            notifyItemChanged(0)
        }
    }

    /** Обновляет множество избранных публикаций (заливка сердечек). */
    fun setFavoriteIds(ids: Set<String>) {
        if (favoriteIds == ids) return

        favoriteIds = ids
        notifyDataSetChanged()
    }

    /** Обновляет множество объявлений в корзине (состояние иконки корзины). */
    fun setCartIds(ids: Set<String>) {
        if (cartIds == ids) return

        cartIds = ids
        notifyDataSetChanged()
    }

    override fun getItemViewType(position: Int): Int {
        return if (showFilters && position == 0) typeFilters else typePost
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)

        return if (viewType == typeFilters) {
            val holder = FiltersViewHolder(ItemFiltersBinding.inflate(inflater, parent, false))
            holder.binding.btnFilters.setOnClickListener { onFiltersClick() }
            holder.binding.btnDropOffPoints.setOnClickListener { onDropOffPointsClick() }
            holder
        } else {
            val holder = PostViewHolder(ItemPostBinding.inflate(inflater, parent, false))

            holder.binding.postImages.registerOnPageChangeCallback(
                object : ViewPager2.OnPageChangeCallback() {
                    override fun onPageSelected(position: Int) {
                        val count = holder.carouselAdapter?.itemCount ?: 0
                        if (count > 1) {
                            holder.binding.tvImageCounter.text = "${position + 1}/$count"
                        }
                    }
                }
            )

            holder
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (holder) {
            is FiltersViewHolder -> bindFilters(holder)

            is PostViewHolder -> bindPost(
                holder,
                posts[position - headerCount]
            )
        }
    }

    private fun bindFilters(holder: FiltersViewHolder) {
        holder.binding.tvFiltersLabel.text = if (filtersCount > 0) {
            "фильтры ($filtersCount)"
        } else {
            "фильтры"
        }
    }

    private fun bindPost(holder: PostViewHolder, post: Post) {
        val images = post.imageUrls

        with(holder.binding) {
            postTitle.text = post.title

            /*val stars = PostComplexity.normalize(post.complexity)
            postComplexity.text = stars
            postComplexity.isVisible = showComplexity && stars.isNotBlank()
*/
            val carouselAdapter = PostCarouselAdapter(images) { onPostClick(post) }
            holder.carouselAdapter = carouselAdapter
            postImages.adapter = carouselAdapter
            postImages.setCurrentItem(0, false)

            // Цена объявления — в левом нижнем углу картинки.
            tvPrice.isVisible = post.isListing && post.priceLabel != null
            tvPrice.text = post.priceLabel

            // У объявления счётчик фото уходит наверх — чтобы не перекрывать цену.
            val counterParams = tvImageCounter.layoutParams as ConstraintLayout.LayoutParams
            if (post.isListing) {
                counterParams.topToTop = cardImage.id
                counterParams.bottomToBottom = ConstraintLayout.LayoutParams.UNSET
            } else {
                counterParams.topToTop = ConstraintLayout.LayoutParams.UNSET
                counterParams.bottomToBottom = cardImage.id
            }
            tvImageCounter.layoutParams = counterParams

            tvImageCounter.isVisible = images.size > 1
            tvImageCounter.text = "1/${images.size}"

            root.setOnClickListener { onPostClick(post) }
            btnMore.setOnClickListener { onMenuClick(post) }

            if (post.isListing) {
                // У своего объявления иконки корзины нет — свой товар
                // в корзину не кладут (Д-4).
                val isOwner = post.authorId ==
                    FirebaseAuth.getInstance().currentUser?.uid
                btnHeart.isVisible = !isOwner

                if (!isOwner) {
                    // У объявления вместо сердечка — корзина.
                    val inCart = post.id in cartIds
                    btnHeart.setImageResource(
                        if (inCart) R.drawable.ic_cart_f else R.drawable.ic_cart
                    )
                    btnHeart.contentDescription =
                        if (inCart) "убрать из корзины" else "добавить в корзину"
                    btnHeart.setOnClickListener { onCartClick(post) }
                }
            } else {
                // Сердечко: пустое — не в избранном, залитое — в избранном.
                btnHeart.isVisible = true
                val isFavorite = post.id in favoriteIds
                btnHeart.setImageResource(
                    if (isFavorite) R.drawable.ic_heart_f else R.drawable.ic_heart
                )
                btnHeart.contentDescription =
                    if (isFavorite) "убрать из избранного" else "добавить в избранное"
                btnHeart.setOnClickListener { onFavoriteClick(post) }
            }
        }
    }

    override fun getItemCount(): Int = posts.size + headerCount
}
