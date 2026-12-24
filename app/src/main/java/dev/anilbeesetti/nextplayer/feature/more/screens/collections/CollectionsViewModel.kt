package dev.anilbeesetti.nextplayer.feature.more.screens.collections

import androidx.lifecycle.viewModelScope
import dev.anilbeesetti.nextplayer.core.data.repository.MediaRepository
import dev.anilbeesetti.nextplayer.core.data.repository.PreferencesRepository
import dev.anilbeesetti.nextplayer.core.model.ApplicationPreferences
import dev.anilbeesetti.nextplayer.core.model.Video
import dev.anilbeesetti.nextplayer.core.ui.base.DataState
import dev.anilbeesetti.nextplayer.core.ui.base.MviViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel

/** 69 mod: lists that fill themselves, from all folders. */
enum class Collection(val title: String) {
    NOT_WATCHED("Not watched"),
    STARTED("Started"),
    RECENT("Newest"),
    LARGE("Largest"),
}

@KoinViewModel
class CollectionsViewModel(
    mediaRepository: MediaRepository,
    preferencesRepository: PreferencesRepository,
    @InjectedParam internal var output: Output,
) : MviViewModel<CollectionsUiState, CollectionsAction>() {

    data class Output(val navigateUp: () -> Unit, val playVideo: (String, List<String>) -> Unit)

    private val stateInternal = MutableStateFlow(value = CollectionsUiState())
    override val state: StateFlow<CollectionsUiState> = stateInternal.asStateFlow()

    private val shown = MutableStateFlow(value = Collection.NOT_WATCHED)

    init {
        viewModelScope.launch {
            combine(
                mediaRepository.observeVideos(),
                preferencesRepository.applicationPreferences,
                flow3 = shown,
            ) { videos, preferences, collection ->
                val list = videos.filterNot { it.parentPath in preferences.excludeFolders }.pick(collection = collection)
                CollectionsUiState(
                    collection = collection,
                    videos = DataState.Success(value = list),
                    preferences = preferences,
                )
            }
                .flowOn(context = Dispatchers.Default)
                .catch { error ->
                    stateInternal.update { it.copy(videos = DataState.Error(value = error)) }
                }
                .collect { new -> stateInternal.value = new }
        }
    }

    private fun List<Video>.pick(collection: Collection): List<Video> = when (collection) {
        Collection.NOT_WATCHED ->
            filter { it.lastPlayedAt == null && it.playedPercentage == null }.sortedByDescending { it.dateModified }
        Collection.STARTED ->
            filter { (it.playedPercentage ?: 0f) in 0.01f..0.97f }.sortedByDescending { it.lastPlayedAt?.time ?: 0L }
        Collection.RECENT -> sortedByDescending { it.dateAdded }
        Collection.LARGE -> sortedByDescending { it.size }
    }.take(n = LIMIT)

    override fun onAction(action: CollectionsAction) {
        when (action) {
            is CollectionsAction.NavigateUp -> output.navigateUp()
            is CollectionsAction.Show -> shown.value = action.collection
            is CollectionsAction.Play -> output.playVideo(
                action.uri,
                stateInternal.value.videos.result.orEmpty().map { it.uriString },
            )
        }
    }

    private companion object {
        const val LIMIT = 300
    }
}

data class CollectionsUiState(
    val collection: Collection = Collection.NOT_WATCHED,
    val videos: DataState<List<Video>> = DataState.Loading,
    val preferences: ApplicationPreferences = ApplicationPreferences(),
)

sealed interface CollectionsAction {
    data object NavigateUp : CollectionsAction
    data class Show(val collection: Collection) : CollectionsAction
    data class Play(val uri: String) : CollectionsAction
}
