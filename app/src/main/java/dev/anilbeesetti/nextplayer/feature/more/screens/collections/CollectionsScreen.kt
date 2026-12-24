package dev.anilbeesetti.nextplayer.feature.more.screens.collections

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.base.DataState
import dev.anilbeesetti.nextplayer.core.ui.components.NextTopAppBar
import dev.anilbeesetti.nextplayer.core.ui.components.tvFocusRing
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.core.ui.extensions.copy
import dev.anilbeesetti.nextplayer.feature.videopicker.composables.CenterCircularProgressBar
import dev.anilbeesetti.nextplayer.feature.videopicker.composables.VideoListItem

@Composable
fun CollectionsScreen(viewModel: CollectionsViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    CollectionsScreenContent(
        state = state,
        onAction = viewModel::onAction,
    )
}

@Composable
internal fun CollectionsScreenContent(state: CollectionsUiState, onAction: (CollectionsAction) -> Unit) {
    Scaffold(
        topBar = {
            NextTopAppBar(
                title = stringResource(R.string.mod69_collections),
                navigationIcon = {
                    FilledTonalIconButton(
                        onClick = { onAction(CollectionsAction.NavigateUp) },
                        modifier = Modifier.tvFocusRing(),
                    ) {
                        Icon(
                            imageVector = NextIcons.ArrowBack,
                            contentDescription = stringResource(R.string.navigate_up),
                        )
                    }
                },
            )
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) { scaffoldPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(scaffoldPadding.copy(bottom = 0.dp))
                .clip(shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(MaterialTheme.colorScheme.background),
        ) {
            Row(
                modifier = Modifier.horizontalScroll(state = rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Collection.entries.forEach { collection ->
                    FilterChip(
                        selected = state.collection == collection,
                        onClick = { onAction(CollectionsAction.Show(collection = collection)) },
                        label = { Text(text = collection.title) },
                    )
                }
            }
            when (val videos = state.videos) {
                DataState.Loading -> CenterCircularProgressBar()

                is DataState.Error -> Text(
                    text = videos.value.message.orEmpty(),
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.error,
                )

                is DataState.Success -> if (videos.value.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(text = stringResource(R.string.no_videos_found))
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(
                            start = 8.dp,
                            end = 8.dp,
                            top = 4.dp,
                            bottom = scaffoldPadding.calculateBottomPadding() + 16.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        itemsIndexed(
                            items = videos.value,
                            key = { _, video -> video.uriString },
                        ) { index, video ->
                            VideoListItem(
                                video = video,
                                isRecentlyPlayedVideo = false,
                                preferences = state.preferences,
                                selected = false,
                                isFirstItem = index == 0,
                                isLastItem = index == videos.value.lastIndex,
                                onClick = { onAction(CollectionsAction.Play(video.uriString)) },
                                onLongClick = {},
                            )
                        }
                    }
                }
            }
        }
    }
}
