package com.yamtrack.app.ui.details

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load
import coil.transform.RoundedCornersTransformation
import com.google.android.material.chip.Chip
import com.yamtrack.app.R
import com.yamtrack.app.data.model.CastMember
import com.yamtrack.app.data.model.MediaDetails
import com.yamtrack.app.data.model.MediaItem
import com.yamtrack.app.data.model.MediaStatus
import com.yamtrack.app.data.model.MediaType
import com.yamtrack.app.data.model.Result
import com.yamtrack.app.data.model.SearchResult
import com.yamtrack.app.data.model.Sources
import com.yamtrack.app.data.model.TimeToBeat
import com.yamtrack.app.data.repository.ArtworkOverrides
import com.yamtrack.app.databinding.ActivityMediaDetailsBinding
import com.yamtrack.app.links.ProviderLauncher
import com.yamtrack.app.ui.common.ArtworkPicker
import com.yamtrack.app.ui.person.PersonActivity
import com.yamtrack.app.util.fitContentToSystemBars
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Detail screen for a tracked item.
 * 
 * The new API requires three path params: media_type, source (tmdb/mal/igdb/etc.),
 * and media_id. All three are passed as intent extras.
 */
@AndroidEntryPoint
class MediaDetailsActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_MEDIA_TYPE = "media_type"
        const val EXTRA_SOURCE = "source"
        const val EXTRA_MEDIA_ID = "media_id"
        private const val MENU_ADD_TO_LIST = 1
        private const val MENU_CHANGE_ARTWORK = 2
    }

    private lateinit var binding: ActivityMediaDetailsBinding
    private val viewModel: MediaDetailsViewModel by viewModels()

    @Inject lateinit var artworkPicker: ArtworkPicker

    /** Until the server is asked, assume it can (the picker reports any error). */
    private var artworkAvailable = true

    private lateinit var mediaType: MediaType
    private lateinit var source: String
    private lateinit var mediaId: String

    private lateinit var recommendationsAdapter: RecommendationsAdapter
    private lateinit var seasonsAdapter: SeasonsAdapter
    private lateinit var castAdapter: CastAdapter
    private lateinit var freeProvidersAdapter: ProvidersAdapter
    private lateinit var paidProvidersAdapter: ProvidersAdapter
    private var providersLink: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMediaDetailsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        fitContentToSystemBars()

        val typeStr = intent.getStringExtra(EXTRA_MEDIA_TYPE) ?: "movie"
        mediaType = MediaType.fromValue(typeStr) ?: MediaType.MOVIE
        source = intent.getStringExtra(EXTRA_SOURCE) ?: "tmdb"
        mediaId = intent.getStringExtra(EXTRA_MEDIA_ID) ?: return finish()

        setupToolbar()
        setupStatusChips()
        setupButtons()
        setupRecommendations()
        observeViewModel()

        viewModel.loadDetails(mediaType, source, mediaId)
    }

    private fun setupRecommendations() {
        recommendationsAdapter = RecommendationsAdapter { rec ->
            openRecommendation(rec)
        }
        binding.rvRecommendations.apply {
            layoutManager = LinearLayoutManager(
                this@MediaDetailsActivity,
                LinearLayoutManager.HORIZONTAL,
                false
            )
            adapter = recommendationsAdapter
        }

        // item_media_card is match_parent (fills a library grid column); in
        // this horizontal rail that stretches each card to the full screen,
        // so pin a fixed card width like the home rails do.
        val seasonCardWidth = (resources.displayMetrics.density * 120).toInt()
        seasonsAdapter = SeasonsAdapter(
            seasonCardWidth,
            onClick = { season -> openEpisodes(season) },
            onLongClick = { season ->
                season.item?.seasonNumber?.let { number ->
                    if (artworkAvailable) showArtworkPicker(number)
                    else Toast.makeText(this, R.string.artwork_server_unsupported, Toast.LENGTH_SHORT).show()
                }
            }
        )
        binding.rvSeasons.apply {
            layoutManager = LinearLayoutManager(
                this@MediaDetailsActivity,
                LinearLayoutManager.HORIZONTAL,
                false
            )
            adapter = seasonsAdapter
        }

        // People pages exist for TMDB only; anime voice actors (AniList)
        // render without a click target.
        val onCastClick: ((CastMember) -> Unit)? =
            if (source == Sources.TMDB) ::openPerson else null
        castAdapter = CastAdapter(onCastClick)
        binding.rvCast.horizontalRail(castAdapter)

        freeProvidersAdapter = ProvidersAdapter { ProviderLauncher.open(this, it, providersLink) }
        paidProvidersAdapter = ProvidersAdapter { ProviderLauncher.open(this, it, providersLink) }
        binding.rvProvidersFree.horizontalRail(freeProvidersAdapter)
        binding.rvProvidersPaid.horizontalRail(paidProvidersAdapter)
        // The header opens TMDB's region-wide "where to watch" page.
        binding.tvProvidersHeader.setOnClickListener { ProviderLauncher.openInBrowser(this, providersLink) }
    }

    private fun RecyclerView.horizontalRail(rvAdapter: RecyclerView.Adapter<*>) {
        layoutManager = LinearLayoutManager(
            this@MediaDetailsActivity,
            LinearLayoutManager.HORIZONTAL,
            false
        )
        adapter = rvAdapter
    }

    private fun openPerson(member: CastMember) {
        val personId = member.personId ?: return
        startActivity(
            Intent(this, PersonActivity::class.java).apply {
                putExtra(PersonActivity.EXTRA_SOURCE, Sources.TMDB)
                putExtra(PersonActivity.EXTRA_PERSON_ID, personId)
                putExtra(PersonActivity.EXTRA_NAME, member.name)
            }
        )
    }

    private fun openEpisodes(season: MediaItem) {
        val seasonNumber = season.item?.seasonNumber ?: return
        startActivity(
            android.content.Intent(this, com.yamtrack.app.ui.episodes.EpisodesActivity::class.java).apply {
                putExtra(com.yamtrack.app.ui.episodes.EpisodesActivity.EXTRA_SOURCE, source)
                putExtra(com.yamtrack.app.ui.episodes.EpisodesActivity.EXTRA_MEDIA_ID, mediaId)
                putExtra(com.yamtrack.app.ui.episodes.EpisodesActivity.EXTRA_SEASON, seasonNumber)
            }
        )
    }

    private fun openRecommendation(rec: SearchResult) {
        val type = rec.type ?: return
        val recSource = rec.source ?: return
        val recId = rec.mediaId ?: return
        val intent = Intent(this, MediaDetailsActivity::class.java).apply {
            putExtra(EXTRA_MEDIA_TYPE, type.value)
            putExtra(EXTRA_SOURCE, recSource)
            putExtra(EXTRA_MEDIA_ID, recId)
        }
        startActivity(intent)
    }

    private fun setupToolbar() {
        binding.toolbar.setNavigationOnClickListener { finish() }
    }

    private fun setupStatusChips() {
        binding.chipGroupStatus.removeAllViews()

        // Show all 5 trackable statuses. The "ALL" filter from the library
        // screen doesn't apply to a single item.
        MediaStatus.values().forEach { status ->
            val chip = Chip(this).apply {
                text = status.displayName
                isCheckable = true
                tag = status
                setOnClickListener {
                    if ((it as Chip).isChecked) {
                        viewModel.updateStatus(status)
                    }
                }
            }
            binding.chipGroupStatus.addView(chip)
        }
    }

    private fun setupButtons() {
        // The library button's role (add vs remove) is bound in the
        // viewModel.tracked observer once details load.
        binding.tvScore.setOnClickListener {
            showScoreDialog()
        }
        binding.tvProgress.setOnClickListener { showProgressDialog() }
        // Tap the poster to pick new artwork; long-press for all actions.
        // Artwork is offered only when the server has the endpoints for it.
        lifecycleScope.launch { artworkAvailable = artworkPicker.isAvailable() }
        binding.ivPoster.setOnClickListener { if (artworkAvailable) showArtworkPicker() }
        binding.ivPoster.isLongClickable = true
        binding.ivPoster.setOnLongClickListener { anchor ->
            android.widget.PopupMenu(this, anchor).apply {
                if (artworkAvailable) menu.add(0, MENU_CHANGE_ARTWORK, 0, R.string.change_artwork)
                menu.add(0, MENU_ADD_TO_LIST, 1, R.string.add_to_list)
                setOnMenuItemClickListener { item ->
                    when (item.itemId) {
                        MENU_CHANGE_ARTWORK -> { showArtworkPicker(); true }
                        MENU_ADD_TO_LIST -> { showAddToListDialog(); true }
                        else -> false
                    }
                }
                show()
            }
            true
        }
    }

    /** Cover picker for this item, or for one of its seasons when [seasonNumber] is set. */
    private fun showArtworkPicker(seasonNumber: Int? = null) {
        artworkPicker.show(
            this,
            lifecycleScope,
            ArtworkPicker.Target(mediaType, source, mediaId, seasonNumber)
        )
    }

    private fun bindPoster(item: MediaDetails) {
        val url = item.displayImage
        if (!url.isNullOrBlank()) {
            binding.ivPoster.load(url) {
                crossfade(true)
                placeholder(R.drawable.placeholder_poster)
                error(R.drawable.placeholder_poster)
                transformations(RoundedCornersTransformation(16f))
            }
        } else {
            binding.ivPoster.setImageResource(R.drawable.placeholder_poster)
        }
    }

    private fun bindTimeToBeat(ttb: TimeToBeat?) {
        val show = mediaType == MediaType.GAME && ttb != null && !ttb.isEmpty
        binding.tvTimeToBeatHeader.visibility = if (show) View.VISIBLE else View.GONE
        binding.layoutTimeToBeat.visibility = if (show) View.VISIBLE else View.GONE
        if (!show || ttb == null) return
        binding.tvTtbHastily.text = formatHours(ttb.hastily)
        binding.tvTtbNormally.text = formatHours(ttb.normally)
        binding.tvTtbCompletely.text = formatHours(ttb.completely)
    }

    /** Seconds -> "12h" / "12.5h"; IGDB times are coarse so one decimal is plenty. */
    private fun formatHours(seconds: Long?): String {
        if (seconds == null || seconds <= 0) return getString(R.string.time_unknown)
        val hours = seconds / 3600.0
        val text = if (hours >= 10 || hours % 1.0 < 0.05) {
            Math.round(hours).toString()
        } else {
            String.format(java.util.Locale.getDefault(), "%.1f", hours)
        }
        return getString(R.string.time_hours_format, text)
    }

    private fun showAddToListDialog() {
        val current = (viewModel.details.value as? Result.Success)?.data
        val tracked = current?.tracked == true
        if (!tracked) {
            Toast.makeText(this, R.string.add_to_list_requires_track, Toast.LENGTH_LONG).show()
            return
        }
        val containingIds = current?.lists.orEmpty()
            .mapNotNull { it.listId }.toHashSet()

        lifecycleScope.launchWhenStarted {
            val all = viewModel.fetchUserLists()
            if (all.isEmpty()) {
                Toast.makeText(
                    this@MediaDetailsActivity,
                    R.string.add_to_list_no_lists,
                    Toast.LENGTH_LONG
                ).show()
                return@launchWhenStarted
            }
            val names = all.map { it.name }.toTypedArray()
            val checked = BooleanArray(all.size) { containingIds.contains(all[it].id) }
            AlertDialog.Builder(this@MediaDetailsActivity)
                .setTitle(R.string.add_to_list)
                .setMultiChoiceItems(names, checked) { _, which, isChecked ->
                    checked[which] = isChecked
                }
                .setPositiveButton(R.string.save) { _, _ ->
                    all.forEachIndexed { i, list ->
                        val was = containingIds.contains(list.id)
                        val now = checked[i]
                        when {
                            now && !was -> viewModel.addToList(list.id)
                            !now && was -> viewModel.removeFromList(list.id)
                        }
                    }
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
    }

    private fun bindLibraryButton(tracked: Boolean) {
        if (tracked) {
            binding.btnRemove.text = getString(R.string.remove_from_library)
            binding.btnRemove.setIconResource(R.drawable.ic_delete)
            binding.btnRemove.setOnClickListener { showRemoveConfirmation() }
        } else {
            binding.btnRemove.text = getString(R.string.add_to_library)
            binding.btnRemove.setIconResource(R.drawable.ic_add_circle)
            binding.btnRemove.setOnClickListener { viewModel.addToLibrary() }
        }
    }

    /**
     * The rating of the one site picked in Settings, when only one is and it
     * rates this title: it takes the header's score line. Null otherwise.
     */
    private fun singleSiteRating(): Pair<com.yamtrack.app.data.model.MediaRating, String>? {
        val key = viewModel.singleRatingSource() ?: return null
        val rating = viewModel.ratings.value?.ratings?.firstOrNull { it.source == key } ?: return null
        return RatingFormat.value(rating)?.let { rating to it }
    }

    /**
     * The header's score line: the one site picked in Settings ("83% ·
     * Rotten Tomatoes", opening it there) when it rates this title, else the
     * provider's score ("7.3 / 10 · TMDB").
     */
    private fun bindSourceScore(item: MediaDetails?) {
        val tv = binding.tvSourceScore
        singleSiteRating()?.let { (rating, value) ->
            val name = rating.name ?: rating.source.orEmpty()
            tv.text = getString(R.string.site_rating_format, value, name)
            tv.visibility = View.VISIBLE
            val url = rating.url
            if (url.isNullOrBlank()) tv.setOnClickListener(null)
            else tv.setOnClickListener { ProviderLauncher.openInBrowser(this, url) }
            return
        }
        tv.setOnClickListener(null)
        tv.isClickable = false
        val sourceScore = item?.score
        if (sourceScore != null && sourceScore > 0) {
            // Name the provider the score comes from ("7.3 / 10 · TMDB").
            tv.text = Sources.label(item?.source)
                ?.let { getString(R.string.source_score_format, sourceScore, it) }
                ?: getString(R.string.provider_score_format, sourceScore)
            tv.visibility = View.VISIBLE
        } else {
            tv.visibility = View.GONE
        }
    }

    /**
     * A tile per site ("8.7/10 · IMDb"), opening the title on that site, and
     * MDBList's credit, which it asks clients to show with the ratings. With
     * one site picked, its rating is in the header and only the credit shows.
     */
    private fun bindRatings(ratings: com.yamtrack.app.data.model.MediaRatings?) {
        bindSourceScore((viewModel.details.value as? Result.Success)?.data)
        val single = singleSiteRating() != null
        val shown = if (single) emptyList()
        else ratings?.ratings.orEmpty().mapNotNull { r -> RatingFormat.value(r)?.let { r to it } }
        binding.llRatings.visibility = if (shown.isEmpty() && !single) View.GONE else View.VISIBLE
        binding.hsvRatings.visibility = if (single) View.GONE else View.VISIBLE
        binding.llRatingItems.removeAllViews()
        if (shown.isEmpty() && !single) return
        val inflater = layoutInflater
        shown.forEach { (rating, value) ->
            val tile = com.yamtrack.app.databinding.ItemRatingBinding.inflate(inflater, binding.llRatingItems, false)
            val name = rating.name ?: rating.source.orEmpty()
            tile.tvRatingValue.text = value
            tile.tvRatingName.text = name
            tile.root.contentDescription = getString(R.string.rating_description, name, value)
            val url = rating.url
            if (url.isNullOrBlank()) {
                tile.root.isClickable = false
                tile.root.foreground = null
            } else {
                tile.root.setOnClickListener { ProviderLauncher.openInBrowser(this, url) }
            }
            binding.llRatingItems.addView(tile.root)
        }
        binding.tvRatingsAttribution.text = ratings?.attribution ?: getString(R.string.ratings_attribution)
        val attributionUrl = ratings?.attributionUrl
        binding.tvRatingsAttribution.setOnClickListener(
            attributionUrl?.let { link -> View.OnClickListener { ProviderLauncher.openInBrowser(this, link) } }
        )
    }

    /**
     * Types whose progress can be set: not TV (progress is per episode) and
     * not movies, whose progress the server doesn't take.
     */
    private val noProgressTypes = setOf(MediaType.TV, MediaType.SEASON, MediaType.EPISODE, MediaType.MOVIE)

    /** What progress counts, by type. Games: hours (the server keeps minutes). */
    private fun progressUnit(type: MediaType): String = getString(
        when (type) {
            MediaType.BOOK -> R.string.unit_pages
            MediaType.MANGA, MediaType.COMIC -> R.string.unit_chapters
            MediaType.GAME -> R.string.unit_hours
            MediaType.BOARDGAME -> R.string.unit_plays
            else -> R.string.unit_episodes
        }
    )

    /** Progress in the unit shown: hours for games, else as stored. */
    private fun displayProgress(stored: Int?): Int? =
        if (mediaType == MediaType.GAME) stored?.let { it / 60 } else stored

    /**
     * The total in the unit shown, or null when unknown. Games have none.
     * Servers that send null for an unknown total make 1 a real total (a
     * one-shot); older ones send 1 for unknown too (a book with no page
     * count), so there 1 counts as unknown rather than capping progress.
     */
    private fun displayMax(item: MediaDetails): Int? {
        if (mediaType == MediaType.GAME) return null
        val least = if (viewModel.totalOfOneIsReal()) 1 else 2
        return item.maxProgress?.takeIf { it >= least }
    }

    /** "184 / 304 pages", "40 chapters", or "Tap to log progress". */
    private fun bindProgress(item: MediaDetails) {
        val show = item.tracked && mediaType !in noProgressTypes
        binding.tvProgress.visibility = if (show) View.VISIBLE else View.GONE
        if (!show) return
        val unit = progressUnit(mediaType)
        val p = displayProgress(item.userProgress)
        val max = displayMax(item)
        binding.tvProgress.text = when {
            p == null || (p == 0 && max == null) -> getString(R.string.tap_to_log_progress)
            max != null -> "$p / $max $unit"
            else -> "$p $unit"
        }
    }

    /** Like the score dialog: a whole number from 0 to the total, when known. */
    private fun showProgressDialog() {
        val item = (viewModel.details.value as? Result.Success)?.data ?: return
        val current = displayProgress(item.userProgress)
        val max = displayMax(item)
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = if (max != null) getString(R.string.progress_hint, max) else getString(R.string.progress_hint_open)
            current?.let {
                setText(it.toString())
                setSelection(text.length)
            }
        }
        val padding = (resources.displayMetrics.density * 20).toInt()
        val container = android.widget.FrameLayout(this).apply {
            setPadding(padding, padding / 2, padding, 0)
            addView(input)
        }

        AlertDialog.Builder(this)
            .setTitle(R.string.update_progress_title)
            .setView(container)
            .setPositiveButton(R.string.save) { _, _ ->
                val parsed = input.text.toString().trim().toIntOrNull()
                if (parsed == null || parsed < 0 || (max != null && parsed > max)) {
                    Toast.makeText(this, input.hint, Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                // Games are typed in hours; the server keeps minutes.
                viewModel.updateProgress(if (mediaType == MediaType.GAME) parsed * 60 else parsed)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    /**
     * "Watch again" (Read / Play again by type) for tracked media other than
     * tv, whose re-watches are per episode. Adds a completed consumption.
     */
    private fun bindWatchAgain(item: MediaDetails) {
        val show = item.tracked && mediaType !in setOf(MediaType.TV, MediaType.SEASON, MediaType.EPISODE)
        binding.btnWatchAgain.visibility = if (show) View.VISIBLE else View.GONE
        if (!show) return
        val (label, noun) = when (mediaType) {
            MediaType.BOOK, MediaType.MANGA, MediaType.COMIC -> R.string.read_again to R.string.consumption_read
            MediaType.GAME, MediaType.BOARDGAME -> R.string.play_again to R.string.consumption_play
            else -> R.string.watch_again to R.string.consumption_watch
        }
        binding.btnWatchAgain.text = if (item.consumptionsNumber > 0) {
            getString(R.string.consumption_count, getString(label), item.consumptionsNumber)
        } else getString(label)
        binding.btnWatchAgain.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle(R.string.watch_again_confirm_title)
                .setMessage(getString(R.string.watch_again_confirm, getString(noun), item.title.orEmpty()))
                .setPositiveButton(R.string.add) { _, _ -> viewModel.watchAgain() }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
    }

    private fun showScoreDialog() {
        val current = (viewModel.details.value as? Result.Success)?.data?.userScore
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = getString(R.string.set_score_hint)
            current?.let { setText(String.format("%.1f", it)) }
        }
        val padding = (resources.displayMetrics.density * 20).toInt()
        val container = android.widget.FrameLayout(this).apply {
            setPadding(padding, padding / 2, padding, 0)
            addView(input)
        }

        AlertDialog.Builder(this)
            .setTitle(R.string.set_score_title)
            .setView(container)
            .setPositiveButton(R.string.save) { _, _ ->
                val raw = input.text.toString().trim()
                val parsed = raw.toDoubleOrNull()
                // Server only accepts 0–10; it has no "unset" — so there is
                // no Clear action, an empty/out-of-range entry is rejected.
                if (parsed == null || parsed < 0.0 || parsed > 10.0) {
                    Toast.makeText(this, R.string.set_score_hint, Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                viewModel.updateScore(parsed)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun observeViewModel() {
        viewModel.details.observe(this) { result ->
            when (result) {
                is Result.Success -> {
                    displayDetails(result.data)
                    binding.progressBar.visibility = View.GONE
                    binding.contentLayout.visibility = View.VISIBLE
                }
                is Result.Error -> {
                    binding.progressBar.visibility = View.GONE
                    Toast.makeText(this, result.message, Toast.LENGTH_LONG).show()
                }
                is Result.Loading -> {
                    binding.progressBar.visibility = View.VISIBLE
                    binding.contentLayout.visibility = View.GONE
                }
            }
        }

        viewModel.updateResult.observe(this) { opResult ->
            when (opResult) {
                is MediaDetailsViewModel.OperationResult.Success -> {
                    Toast.makeText(this, R.string.updated, Toast.LENGTH_SHORT).show()
                }
                is MediaDetailsViewModel.OperationResult.Error -> {
                    Toast.makeText(this, opResult.message, Toast.LENGTH_LONG).show()
                }
            }
        }

        viewModel.progressError.observe(this) { message ->
            if (message != null) {
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                viewModel.progressErrorShown()
            }
        }

        viewModel.watchAgainResult.observe(this) { opResult ->
            val text = when (opResult) {
                is MediaDetailsViewModel.OperationResult.Success -> getString(R.string.watch_again_added)
                is MediaDetailsViewModel.OperationResult.Error -> opResult.message
            }
            Toast.makeText(this, text, Toast.LENGTH_LONG).show()
        }

        viewModel.removeResult.observe(this) { opResult ->
            when (opResult) {
                is MediaDetailsViewModel.OperationResult.Success -> {
                    Toast.makeText(this, R.string.removed_from_library, Toast.LENGTH_SHORT).show()
                    finish()
                }
                is MediaDetailsViewModel.OperationResult.Error -> {
                    Toast.makeText(this, opResult.message, Toast.LENGTH_LONG).show()
                }
            }
        }

        viewModel.tracked.observe(this) { tracked ->
            bindLibraryButton(tracked)
        }

        viewModel.recommendations.observe(this) { recs ->
            recommendationsAdapter.submitList(recs)
            val visible = recs.isNotEmpty()
            binding.tvRecommendationsHeader.visibility =
                if (visible) View.VISIBLE else View.GONE
            binding.rvRecommendations.visibility =
                if (visible) View.VISIBLE else View.GONE
        }

        viewModel.cast.observe(this) { cast ->
            castAdapter.submitList(cast)
            val visible = cast.isNotEmpty()
            binding.tvCastHeader.visibility = if (visible) View.VISIBLE else View.GONE
            binding.rvCast.visibility = if (visible) View.VISIBLE else View.GONE
        }

        viewModel.ratings.observe(this) { ratings -> bindRatings(ratings) }

        viewModel.providers.observe(this) { providers ->
            providersLink = providers?.link
            val free = providers?.noCharge.orEmpty()
            val paid = providers?.paid.orEmpty()
            // Installed apps first, add-on channels last; the package manager
            // lookups run off the main thread.
            lifecycleScope.launch {
                val (sortedFree, sortedPaid) = withContext(Dispatchers.Default) {
                    ProviderLauncher.arrange(applicationContext, free) to
                        ProviderLauncher.arrange(applicationContext, paid)
                }
                freeProvidersAdapter.submitList(sortedFree)
                paidProvidersAdapter.submitList(sortedPaid)
            }
            binding.tvProvidersHeader.visibility =
                if (free.isNotEmpty() || paid.isNotEmpty()) View.VISIBLE else View.GONE
            binding.tvProvidersFreeLabel.visibility = if (free.isNotEmpty()) View.VISIBLE else View.GONE
            binding.rvProvidersFree.visibility = if (free.isNotEmpty()) View.VISIBLE else View.GONE
            binding.tvProvidersPaidLabel.visibility = if (paid.isNotEmpty()) View.VISIBLE else View.GONE
            binding.rvProvidersPaid.visibility = if (paid.isNotEmpty()) View.VISIBLE else View.GONE
        }

        // Artwork changed elsewhere (or here) — rebind everything that
        // shows an overridable image.
        ArtworkOverrides.version.observe(this) {
            (viewModel.details.value as? Result.Success)?.data?.let { bindPoster(it) }
            recommendationsAdapter.notifyDataSetChanged()
            seasonsAdapter.notifyDataSetChanged()
        }

        viewModel.seasons.observe(this) { seasons ->
            seasonsAdapter.submitList(seasons)
            val visible = seasons.isNotEmpty()
            binding.tvSeasonsHeader.visibility = if (visible) View.VISIBLE else View.GONE
            binding.rvSeasons.visibility = if (visible) View.VISIBLE else View.GONE
        }
    }

    private fun displayDetails(item: MediaDetails) {
        bindWatchAgain(item)
        bindProgress(item)
        binding.apply {
            val displayTitle = item.title.orEmpty()
            toolbar.title = displayTitle
            tvTitle.text = displayTitle

            // Prefer the upstream synopsis; fall back to the user's note if any.
            tvOverview.text = item.synopsis?.takeIf { it.isNotBlank() }
                ?: item.userNotes?.takeIf { it.isNotBlank() }
                ?: "No overview available."

            bindPoster(item)
            bindTimeToBeat(item.timeToBeat)

            // Release date (or air-date range) and runtime, e.g.
            // "Nov 9, 2012 · 2h 30m" or "Sep 3, 2015 – May 2, 2019 · 45m per episode".
            val runtime = item.runtimeLabel?.let {
                if (item.type == MediaType.TV) getString(R.string.runtime_per_episode, it) else it
            }
            val releaseLine = listOfNotNull(
                item.releaseLabel?.takeIf { it.isNotBlank() },
                runtime?.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
            if (releaseLine.isNotEmpty()) {
                tvReleaseDate.text = releaseLine
                tvReleaseDate.visibility = View.VISIBLE
            } else {
                tvReleaseDate.visibility = View.GONE
            }

            // Status chips reflect the user's current tracked status (or none).
            val currentStatus = item.userStatus
            for (i in 0 until chipGroupStatus.childCount) {
                val chip = chipGroupStatus.getChildAt(i) as? Chip ?: continue
                val chipStatus = chip.tag as? MediaStatus
                chip.isChecked = chipStatus == currentStatus
            }

            bindSourceScore(item)

            // User's score — always visible & clickable so they can tap to
            // rate even when nothing has been set yet.
            val userScore = item.userScore
            tvScore.text = if (userScore != null && userScore > 0) {
                getString(R.string.your_score_format, userScore)
            } else {
                getString(R.string.tap_to_rate)
            }
            tvScore.visibility = View.VISIBLE

            // Genres come from upstream metadata.
            val genres = item.genres.orEmpty()
            if (genres.isNotEmpty()) {
                chipGroupGenres.removeAllViews()
                genres.forEach { genreName ->
                    val chip = Chip(this@MediaDetailsActivity).apply {
                        text = genreName
                        isClickable = false
                    }
                    chipGroupGenres.addView(chip)
                }
                chipGroupGenres.visibility = View.VISIBLE
            } else {
                chipGroupGenres.visibility = View.GONE
            }
        }
    }

    private fun showRemoveConfirmation() {
        AlertDialog.Builder(this)
            .setTitle(R.string.remove_confirm_title)
            .setMessage(R.string.remove_confirm_message)
            .setPositiveButton(R.string.remove) { _, _ -> viewModel.remove() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
