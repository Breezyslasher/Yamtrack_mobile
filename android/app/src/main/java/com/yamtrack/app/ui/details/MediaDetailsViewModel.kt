package com.yamtrack.app.ui.details

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yamtrack.app.data.model.*
import com.yamtrack.app.data.repository.ArtworkOverrides
import com.yamtrack.app.data.repository.YamtrackRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MediaDetailsViewModel @Inject constructor(
    private val repository: YamtrackRepository,
    private val preferencesManager: com.yamtrack.app.data.repository.PreferencesManager
) : ViewModel() {

    private val _details = MutableLiveData<Result<MediaDetails>>()
    val details: LiveData<Result<MediaDetails>> = _details

    private val _updateResult = MutableLiveData<OperationResult>()
    val updateResult: LiveData<OperationResult> = _updateResult

    private val _removeResult = MutableLiveData<OperationResult>()
    val removeResult: LiveData<OperationResult> = _removeResult

    private val _recommendations = MutableLiveData<List<SearchResult>>(emptyList())
    val recommendations: LiveData<List<SearchResult>> = _recommendations

    /** Whether the item is currently in the user's library. Drives the
     *  Add-vs-Remove button and whether edits PATCH or POST. */
    private val _tracked = MutableLiveData(false)
    val tracked: LiveData<Boolean> = _tracked

    private val _seasons = MutableLiveData<List<MediaItem>>(emptyList())
    val seasons: LiveData<List<MediaItem>> = _seasons

    private val _cast = MutableLiveData<List<CastMember>>(emptyList())
    val cast: LiveData<List<CastMember>> = _cast

    /** Ratings on other sites; null until loaded, or when there are none to show. */
    private val _ratings = MutableLiveData<MediaRatings?>(null)
    val ratings: LiveData<MediaRatings?> = _ratings

    /** Null until loaded, or when the item has no providers in this region. */
    private val _providers = MutableLiveData<WatchProviders?>(null)
    val providers: LiveData<WatchProviders?> = _providers

    private var currentMediaType: MediaType = MediaType.MOVIE
    private var currentSource: String = "tmdb"
    private var currentMediaId: String = ""
    private var isTracked: Boolean = false

    /** [quiet]: refresh without the loading spinner hiding the screen. */
    fun loadDetails(mediaType: MediaType, source: String, mediaId: String, quiet: Boolean = false) {
        currentMediaType = mediaType
        currentSource = source
        currentMediaId = mediaId

        viewModelScope.launch {
            if (!quiet) _details.value = Result.Loading
            val result = repository.getMediaDetails(mediaType, source, mediaId)
            _details.value = result
            if (result is Result.Success) {
                isTracked = result.data.tracked
                _tracked.value = isTracked
                ArtworkOverrides.sync(result.data.artworkKey, result.data.image)
            }
        }
        if (mediaType == MediaType.TV) loadSeasons()

        // Recommendations, cast and providers don't change when the user
        // edits status/score, so only fetch them once per item.
        val key = "${mediaType.value}|$source|$mediaId"
        if (key == extrasLoadedFor) return
        extrasLoadedFor = key
        loadRecommendations()
        if (mediaType in CAST_TYPES) loadCast()
        if (mediaType == MediaType.MOVIE || mediaType == MediaType.TV) loadProviders()
        if (RatingFormat.supported(mediaType, source)) loadRatings()
    }

    private var extrasLoadedFor: String? = null

    private fun loadCast() {
        viewModelScope.launch {
            _cast.value = when (val r = repository.getCast(currentMediaType, currentSource, currentMediaId)) {
                is Result.Success -> r.data.sortedBy { it.order ?: Int.MAX_VALUE }
                else -> emptyList()
            }
        }
    }

    /** Which sites' ratings to show: the account's choice, else the phone's. */
    private var ratingChoice = RatingChoice(null, preferencesManager.hiddenRatingSources())

    /** The one rating site picked, or null when several (or none) are. */
    fun singleRatingSource(): String? = ratingChoice.single()

    private fun loadRatings() {
        viewModelScope.launch {
            // Only the sites picked (on the account, else on this phone); hidden
            // when the server has no MDBList key, none of them rates it, or
            // the server has no ratings endpoint.
            val result = repository.getRatings(currentMediaType, currentSource, currentMediaId)
            ratingChoice = RatingChoice(
                repository.getAccountPreferences()?.ratingSources,
                preferencesManager.hiddenRatingSources(),
            )
            _ratings.value = (result as? Result.Success)
                ?.data
                ?.let { it.copy(ratings = it.ratings.orEmpty().filter { r -> ratingChoice.shows(r.source) }) }
                ?.takeIf { it.enabled && it.ratings.orEmpty().any { r -> RatingFormat.value(r) != null } }
        }
    }

    private fun loadProviders() {
        viewModelScope.launch {
            _providers.value = when (val r = repository.getProviders(currentMediaType, currentSource, currentMediaId)) {
                is Result.Success -> r.data
                else -> null
            }
        }
    }

    private fun loadSeasons() {
        viewModelScope.launch {
            _seasons.value = when (val r = repository.getSeasons(currentSource, currentMediaId)) {
                is Result.Success -> {
                    r.data.forEach { ArtworkOverrides.sync(it.item?.artworkKey, it.item?.image) }
                    r.data.sortedBy { it.item?.seasonNumber ?: 0 }
                }
                else -> emptyList()
            }
        }
    }

    // Episode-level tracking lives in EpisodesActivity/EpisodesViewModel
    // (via the correct POST /media/episode/ + DELETE endpoints), not here.

    /** Returns all the user's lists. */
    suspend fun fetchUserLists(): List<com.yamtrack.app.data.model.CustomList> =
        when (val r = repository.getLists(limit = 100)) {
            is Result.Success -> r.data
            else -> emptyList()
        }

    fun addToList(listId: Long) {
        viewModelScope.launch {
            val r = repository.addMediaToList(
                currentMediaType, currentSource, currentMediaId, listId
            )
            _updateResult.value = when (r) {
                is Result.Success -> {
                    loadDetails(currentMediaType, currentSource, currentMediaId)
                    OperationResult.Success
                }
                is Result.Error -> OperationResult.Error(r.message)
                else -> OperationResult.Error("Unknown error")
            }
        }
    }

    fun removeFromList(listId: Long) {
        viewModelScope.launch {
            val r = repository.removeMediaFromList(
                currentMediaType, currentSource, currentMediaId, listId
            )
            _updateResult.value = when (r) {
                is Result.Success -> {
                    loadDetails(currentMediaType, currentSource, currentMediaId)
                    OperationResult.Success
                }
                is Result.Error -> OperationResult.Error(r.message)
                else -> OperationResult.Error("Unknown error")
            }
        }
    }

    private val _watchAgainResult = MutableLiveData<OperationResult>()
    val watchAgainResult: LiveData<OperationResult> = _watchAgainResult

    /** Records another completed watch / read / play, finished now. */
    fun watchAgain() {
        viewModelScope.launch {
            val r = repository.watchAgain(currentMediaType, currentSource, currentMediaId)
            _watchAgainResult.value = when (r) {
                is Result.Success -> {
                    loadDetails(currentMediaType, currentSource, currentMediaId)
                    OperationResult.Success
                }
                is Result.Error -> OperationResult.Error(r.message)
                else -> OperationResult.Error("Unknown error")
            }
        }
    }

    /** Add with default Planning status (used by the explicit button). */
    fun addToLibrary() {
        viewModelScope.launch {
            val result = repository.addMedia(
                currentMediaType, currentSource, currentMediaId,
                status = MediaStatus.PLANNING
            )
            _updateResult.value = applyMutationResult(result)
        }
    }

    private fun loadRecommendations() {
        viewModelScope.launch {
            when (val result = repository.getMediaRecommendations(
                currentMediaType, currentSource, currentMediaId
            )) {
                is Result.Success -> _recommendations.value = result.data
                else -> _recommendations.value = emptyList()
            }
        }
    }

    fun updateStatus(status: MediaStatus) {
        viewModelScope.launch {
            // Untracked items have no record to PATCH — create it instead so
            // picking a status (or score) from a search result just works.
            val result = if (isTracked) {
                repository.updateMedia(
                    currentMediaType, currentSource, currentMediaId,
                    UpdateMediaRequest(status = status.code)
                )
            } else {
                repository.addMedia(
                    currentMediaType, currentSource, currentMediaId,
                    status = status
                )
            }
            _updateResult.value = applyMutationResult(result)
        }
    }

    fun updateScore(score: Double?) {
        viewModelScope.launch {
            val result = if (isTracked) {
                repository.updateMedia(
                    currentMediaType, currentSource, currentMediaId,
                    UpdateMediaRequest(score = score)
                )
            } else {
                repository.addMedia(
                    currentMediaType, currentSource, currentMediaId,
                    status = MediaStatus.PLANNING,
                    score = score
                )
            }
            _updateResult.value = applyMutationResult(result)
        }
    }

    private val _progressError = MutableLiveData<String?>()
    /** Why the last progress change failed; null once shown. */
    val progressError: LiveData<String?> = _progressError

    fun progressErrorShown() { _progressError.value = null }

    /** Whether a total of 1 is real (see YamtrackRepository.totalOfOneIsReal). */
    fun totalOfOneIsReal(): Boolean = repository.totalOfOneIsReal()

    /** Saves progress, quietly unless it fails, then refreshes without the spinner. */
    fun updateProgress(progress: Int) {
        viewModelScope.launch {
            val result = if (isTracked) {
                repository.updateMedia(
                    currentMediaType, currentSource, currentMediaId,
                    UpdateMediaRequest(progress = progress)
                )
            } else {
                repository.addMedia(
                    currentMediaType, currentSource, currentMediaId,
                    status = MediaStatus.PLANNING,
                    progress = progress
                )
            }
            if (result is Result.Error) _progressError.value = result.message
            loadDetails(currentMediaType, currentSource, currentMediaId, quiet = true)
        }
    }

    private fun <T> applyMutationResult(result: Result<T>): OperationResult = when (result) {
        is Result.Success -> {
            loadDetails(currentMediaType, currentSource, currentMediaId)
            OperationResult.Success
        }
        is Result.Error -> OperationResult.Error(result.message)
        else -> OperationResult.Error("Unknown error")
    }

    fun remove() {
        viewModelScope.launch {
            val result = repository.deleteMedia(
                currentMediaType,
                currentSource,
                currentMediaId
            )
            _removeResult.value = when (result) {
                is Result.Success -> OperationResult.Success
                is Result.Error -> OperationResult.Error(result.message)
                else -> OperationResult.Error("Unknown error")
            }
        }
    }

    companion object {
        /** Media types the server can return a cast for. */
        private val CAST_TYPES = setOf(MediaType.MOVIE, MediaType.TV, MediaType.ANIME)
    }

    sealed class OperationResult {
        object Success : OperationResult()
        data class Error(val message: String) : OperationResult()
    }
}
