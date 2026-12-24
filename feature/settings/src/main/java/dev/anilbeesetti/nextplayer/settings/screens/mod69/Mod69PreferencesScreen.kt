package dev.anilbeesetti.nextplayer.settings.screens.mod69

import kotlinx.coroutines.launch
import dev.anilbeesetti.nextplayer.core.ui.components.ClickablePreferenceItem
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import dev.anilbeesetti.nextplayer.core.common.mod69.SafLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.anilbeesetti.nextplayer.core.model.PlayerPreferences
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.ListSectionTitle
import dev.anilbeesetti.nextplayer.core.ui.components.NextTopAppBar
import dev.anilbeesetti.nextplayer.core.ui.components.PreferenceSlider
import dev.anilbeesetti.nextplayer.core.ui.components.PreferenceSwitch
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons

private val SWATCHES = listOf(
    0xFF000000L, 0xFF424242L, 0xFFFFFFFFL, 0xFF2196F3L, 0xFF03A9F4L, 0xFF009688L,
    0xFF4CAF50L, 0xFFFFC107L, 0xFFFF9800L, 0xFFF44336L, 0xFFE91E63L, 0xFF9C27B0L,
    0xFF3F51B5L, 0xFF673AB7L, 0xFF00BCD4L, 0xFF8BC34AL, 0xFFCDDC39L, 0xFFFFEB3BL,
    0xFFFF5722L, 0xFF795548L, 0xFF607D8BL, 0xFFFF4081L, 0xFF7C4DFFL, 0xFF00E676L,
)

private val QUICK_IDS = listOf(
    "decoder", "playlist", "chapters", "audio_track", "subtitle_track",
    "tools", "speed", "screenshot", "bookmark", "night", "background", "rotate", "loop", "shuffle", "pip",
    "mute", "equalizer", "sleep", "ab", "aspect", "zoom", "picture", "info", "sub_look", "cut", "share", "help",
    "lock", "scale", "frame_back", "frame_next",
)

@Composable
private fun quickLabel(id: String): String = when (id) {
    "speed" -> stringResource(R.string.mod69_quick_speed)
    "background" -> stringResource(R.string.mod69_quick_background)
    "rotate" -> stringResource(R.string.mod69_quick_rotate)
    "loop" -> stringResource(R.string.mod69_quick_loop)
    "shuffle" -> stringResource(R.string.mod69_quick_shuffle)
    "pip" -> stringResource(R.string.mod69_quick_pip)
    "tools" -> "Tools (sleep, A-B, picture, info…)"
    "screenshot" -> "Screenshot"
    "bookmark" -> "Add bookmark"
    "night" -> "Night mode"
    "mute" -> "Mute"
    "equalizer" -> "Equalizer"
    "sleep" -> "Sleep timer"
    "ab" -> "A-B repeat"
    "help" -> "Gesture help"
    "decoder" -> "Decoder (HW / SW)"
    "playlist" -> "Playlist"
    "chapters" -> "Chapters list"
    "audio_track" -> "Audio track"
    "subtitle_track" -> "Subtitle track"
    "aspect" -> "Aspect ratio"
    "zoom" -> "Zoom / fit"
    "picture" -> "Picture (colour, rotate, mirror)"
    "info" -> "Information"
    "sub_look" -> "Subtitle look"
    "cut" -> "Cut / MP3"
    "share" -> "Share"
    "lock" -> "Lock"
    "scale" -> "Zoom mode"
    "frame_back" -> "Frame back"
    "frame_next" -> "Frame next"
    else -> id
}

@Composable
fun Mod69PreferencesScreen(viewModel: Mod69PreferencesViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val exporter = rememberLauncherForActivityResult(dev.anilbeesetti.nextplayer.core.common.mod69.Mod69PickerContracts.Create("application/json")) { uri ->
        if (uri != null) {
            val ok = runCatching {
                context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(viewModel.exportSettings(context).toByteArray()) }
            }.isSuccess
            android.widget.Toast.makeText(context, if (ok) "Settings exported" else "Export failed", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    val importer = rememberLauncherForActivityResult(dev.anilbeesetti.nextplayer.core.common.mod69.Mod69PickerContracts.Open()) { uri ->
        if (uri != null) {
            val text = runCatching { context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }.getOrNull()
            val ok = text != null && viewModel.importSettings(context, text)
            android.widget.Toast.makeText(
                context,
                if (ok) "Settings imported. Restart the app for audio / subtitle look." else "Not a 69-Next Player settings file",
                android.widget.Toast.LENGTH_LONG,
            ).show()
        }
    }
    Mod69PreferencesContent(
        state = state,
        onAction = viewModel::onAction,
        onExport = { runCatching { exporter.launch("69-next-player-settings.json") } },
        onImport = { runCatching { importer.launch(arrayOf("application/json", "text/plain", "*/*")) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Mod69PreferencesContent(
    state: Mod69PreferencesUiState,
    onAction: (Mod69PreferencesUiEvent) -> Unit,
    onExport: () -> Unit = {},
    onImport: () -> Unit = {},
) {
    val p = state.player
    val a = state.app
    fun player(t: (PlayerPreferences) -> PlayerPreferences) = onAction(Mod69PreferencesUiEvent.UpdatePlayer(t))

    Scaffold(
        topBar = {
            NextTopAppBar(
                title = stringResource(R.string.mod69_settings),
                navigationIcon = {
                    FilledTonalIconButton(onClick = { onAction(Mod69PreferencesUiEvent.NavigateUp) }) {
                        Icon(NextIcons.ArrowBack, contentDescription = stringResource(R.string.navigate_up))
                    }
                },
            )
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
        ) {
            ListSectionTitle(text = stringResource(R.string.mod69_player_look))
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                PreferenceSwitch(
                    title = stringResource(R.string.mod69_bottom_controls),
                    description = stringResource(R.string.mod69_bottom_controls_description),
                    icon = NextIcons.ButtonsPosition,
                    isChecked = p.mod69BottomPlayControls,
                    onClick = { player { it.copy(mod69BottomPlayControls = !it.mod69BottomPlayControls) } },
                    isFirstItem = true,
                )
                ColorCard(
                    title = stringResource(R.string.mod69_button_background),
                    description = stringResource(R.string.mod69_button_background_description),
                    color = p.mod69ButtonBackgroundColor,
                    showAlpha = true,
                    onChange = { c -> player { it.copy(mod69ButtonBackgroundColor = c, mod69ButtonBgCustom = true) } },
                )
                if (p.mod69ButtonBgCustom) {
                    androidx.compose.material3.TextButton(onClick = {
                        player { it.copy(mod69ButtonBgCustom = false, mod69ButtonBackgroundColor = 0x00000000L) }
                    }) { Text("Default button look") }
                }
                PreferenceSwitch(
                    title = stringResource(R.string.mod69_seek_preview),
                    description = stringResource(R.string.mod69_seek_preview_description),
                    icon = NextIcons.Image,
                    isChecked = p.mod69SeekPreview,
                    onClick = { player { it.copy(mod69SeekPreview = !it.mod69SeekPreview) } },
                )
                PreferenceSwitch(
                    title = stringResource(R.string.mod69_mini_progress),
                    description = stringResource(R.string.mod69_mini_progress_description),
                    icon = NextIcons.Length,
                    isChecked = p.mod69MiniProgressBar,
                    onClick = { player { it.copy(mod69MiniProgressBar = !it.mod69MiniProgressBar) } },
                )
                if (p.mod69MiniProgressBar) {
                    ColorCard(
                        title = stringResource(R.string.mod69_mini_progress_color),
                        description = null,
                        color = p.mod69MiniProgressColor,
                        showAlpha = false,
                        onChange = { c -> player { it.copy(mod69MiniProgressColor = c) } },
                    )
                    var barH by remember(p.mod69MiniBarHeight) { mutableFloatStateOf(p.mod69MiniBarHeight.toFloat()) }
                    PreferenceSlider(
                        title = "Progress line thickness",
                        description = "The thin line at the bottom while the buttons are hidden",
                        icon = NextIcons.Length,
                        value = barH,
                        valueRange = 1f..12f,
                        steps = 10,
                        onValueChange = { barH = it },
                        onValueChangeFinished = { player { it.copy(mod69MiniBarHeight = barH.toInt()) } },
                        trailingContent = { Text("${barH.toInt()} dp") },
                    )
                }
                PreferenceSwitch(
                    title = "Title bar buttons in one ⋮ menu",
                    description = "Decoder, playlist, audio and subtitles go in a menu so the video title has room. Tap the title to read all of it",
                    icon = NextIcons.ButtonsPosition,
                    isChecked = p.mod69TopButtonsMenu,
                    onClick = { player { it.copy(mod69TopButtonsMenu = !it.mod69TopButtonsMenu) } },
                )
                PreferenceSwitch(
                    title = "69- Row buttons in a side column",
                    description = "Row 1 and Row 2 go into a column at the side, in the middle of the screen, so you don't have to reach the top",
                    icon = NextIcons.ButtonsPosition,
                    isChecked = p.mod69RowsVertical,
                    onClick = { player { it.copy(mod69RowsVertical = !it.mod69RowsVertical) } },
                )
                if (p.mod69RowsVertical) {
                    PreferenceSwitch(
                        title = "69- Side column on the left",
                        icon = NextIcons.ButtonsPosition,
                        isChecked = p.mod69RowsVerticalLeft,
                        onClick = { player { it.copy(mod69RowsVerticalLeft = !it.mod69RowsVerticalLeft) } },
                    )
                }
                PreferenceSwitch(
                    title = "69- Dark shade behind the buttons",
                    description = "A soft black fade behind the top, bottom and side buttons (like MX Player)",
                    icon = NextIcons.ButtonsPosition,
                    isChecked = p.mod69ButtonShade,
                    onClick = { player { it.copy(mod69ButtonShade = !it.mod69ButtonShade) } },
                )
                PreferenceSwitch(
                    title = "Tools as a side column",
                    description = "A slim column at the screen edge instead of a big panel over the video",
                    icon = NextIcons.ButtonsPosition,
                    isChecked = p.mod69ToolsLayout != 0,
                    onClick = { player { it.copy(mod69ToolsLayout = if (it.mod69ToolsLayout == 0) 2 else 0) } },
                )
                if (p.mod69ToolsLayout != 0) {
                    PreferenceSwitch(
                        title = "Put the tools column on the left",
                        description = "Off = right side",
                        icon = NextIcons.SwipeVertical,
                        isChecked = p.mod69ToolsLayout == 1,
                        onClick = { player { it.copy(mod69ToolsLayout = if (it.mod69ToolsLayout == 1) 2 else 1) } },
                    )
                    var toolsN by remember(p.mod69ToolsVisible) { mutableFloatStateOf(p.mod69ToolsVisible.toFloat()) }
                    PreferenceSlider(
                        title = "Tool buttons shown at once",
                        description = "Scroll the column for the rest",
                        icon = NextIcons.Length,
                        value = toolsN,
                        valueRange = 3f..12f,
                        steps = 8,
                        onValueChange = { toolsN = it },
                        onValueChangeFinished = { player { it.copy(mod69ToolsVisible = toolsN.toInt()) } },
                        trailingContent = { Text("${toolsN.toInt()}") },
                    )
                }
                PreferenceSwitch(
                    title = stringResource(R.string.mod69_corner_time),
                    description = stringResource(R.string.mod69_corner_time_description),
                    icon = NextIcons.Timer,
                    isChecked = p.mod69CornerTime,
                    onClick = { player { it.copy(mod69CornerTime = !it.mod69CornerTime) } },
                )
                PreferenceSwitch(
                    title = stringResource(R.string.mod69_corner_battery),
                    description = stringResource(R.string.mod69_corner_battery_description),
                    icon = NextIcons.Info,
                    isChecked = p.mod69CornerBatteryClock,
                    onClick = { player { it.copy(mod69CornerBatteryClock = !it.mod69CornerBatteryClock) } },
                    isLastItem = true,
                )
            }

            ListSectionTitle(text = "Gestures & playback")
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                PreferenceSwitch(
                    title = "Swap brightness and volume sides",
                    description = "Volume on the left, brightness on the right",
                    icon = NextIcons.SwipeVertical,
                    isChecked = p.mod69SwapGestureSides,
                    onClick = { player { it.copy(mod69SwapGestureSides = !it.mod69SwapGestureSides) } },
                    isFirstItem = true,
                )
                var edge by remember(p.mod69GestureEdgePercent) { mutableFloatStateOf(p.mod69GestureEdgePercent.toFloat()) }
                PreferenceSlider(
                    title = "Dead zone at the screen edges",
                    description = "Swipes starting this close to the left/right edge are ignored (avoids the system back gesture)",
                    icon = NextIcons.Pan,
                    value = edge,
                    valueRange = 0f..15f,
                    steps = 14,
                    onValueChange = { edge = it },
                    onValueChangeFinished = { player { it.copy(mod69GestureEdgePercent = edge.toInt()) } },
                    trailingContent = { Text("${edge.toInt()}%") },
                )
                PreferenceSwitch(
                    title = "Chapter gaps on the seek bar",
                    description = "Off: one smooth bar (chapters are still in the chapter menu)",
                    icon = NextIcons.Length,
                    isChecked = p.mod69ChapterGaps,
                    onClick = { player { it.copy(mod69ChapterGaps = !it.mod69ChapterGaps) } },
                )
                PreferenceSwitch(
                    title = "Snap to chapters while dragging",
                    description = "The seek bar sticks to a chapter start when you get close to it",
                    icon = NextIcons.Length,
                    isChecked = p.mod69ChapterSnap,
                    onClick = { player { it.copy(mod69ChapterSnap = !it.mod69ChapterSnap) } },
                )
                PreferenceSwitch(
                    title = "Hold to fast forward",
                    description = "Press and hold the video to play faster, let go to go back",
                    icon = NextIcons.FastForward,
                    isChecked = p.useLongPressControls,
                    onClick = { player { it.copy(useLongPressControls = !it.useLongPressControls) } },
                )
                if (p.useLongPressControls) {
                    var holdSpeed by remember(p.longPressControlsSpeed) { mutableFloatStateOf(p.longPressControlsSpeed.coerceIn(2f, 8f)) }
                    PreferenceSlider(
                        title = "Hold speed",
                        icon = NextIcons.Speed,
                        value = holdSpeed,
                        valueRange = 2f..8f,
                        steps = 11,
                        onValueChange = { holdSpeed = (it * 2).toInt() / 2f },
                        onValueChangeFinished = { player { it.copy(longPressControlsSpeed = holdSpeed) } },
                        trailingContent = { Text("${holdSpeed}x") },
                    )
                }
                PreferenceSwitch(
                    title = "Press back twice to close the player",
                    icon = NextIcons.ArrowBack,
                    isChecked = p.mod69DoubleBackToExit,
                    onClick = { player { it.copy(mod69DoubleBackToExit = !it.mod69DoubleBackToExit) } },
                )
                PreferenceSwitch(
                    title = "Resume only the video I opened",
                    description = "Next videos in the list start from the beginning",
                    icon = NextIcons.Resume,
                    isChecked = p.mod69ResumeFirstOnly,
                    onClick = { player { it.copy(mod69ResumeFirstOnly = !it.mod69ResumeFirstOnly) } },
                    isLastItem = true,
                )
            }

            ListSectionTitle(text = "Player behaviour")
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                SectionSurface {
                    Text("Single tap on the video", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        listOf("Show/hide controls", "Play/pause", "Play/pause + show").forEachIndexed { i, name ->
                            androidx.compose.material3.FilterChip(
                                selected = p.mod69TapAction == i,
                                onClick = { player { it.copy(mod69TapAction = i) } },
                                label = { Text(name) },
                            )
                        }
                    }
                }
                PreferenceSwitch(
                    title = "Kids lock",
                    description = "While locked, back does nothing and the lock needs a long press to open",
                    icon = NextIcons.Lock,
                    isChecked = p.mod69KidsLock,
                    onClick = { player { it.copy(mod69KidsLock = !it.mod69KidsLock) } },
                    isFirstItem = true,
                )
                if (p.mod69KidsLock) {
                    PreferenceSwitch(
                        title = "Stars for kids",
                        description = "While locked, touching the video makes stars and dots",
                        icon = NextIcons.Lock,
                        isChecked = p.mod69KidsEffects,
                        onClick = { player { it.copy(mod69KidsEffects = !it.mod69KidsEffects) } },
                    )
                }
                PreferenceSwitch(
                    title = "Touch the subtitle to change it",
                    description = "Drag it up / down to move it, pinch it for its size, swipe it right to hear the line again, left for one line more back",
                    icon = NextIcons.Subtitle,
                    isChecked = p.mod69SubtitleGestures,
                    onClick = { player { it.copy(mod69SubtitleGestures = !it.mod69SubtitleGestures) } },
                )
                PreferenceSwitch(
                    title = "Keep the screen on while paused",
                    icon = NextIcons.Brightness,
                    isChecked = p.mod69KeepScreenOn,
                    onClick = { player { it.copy(mod69KeepScreenOn = !it.mod69KeepScreenOn) } },
                )
                PreferenceSwitch(
                    title = "Smooth switch to background play",
                    description = "The sound comes in softly when you leave the video or come back",
                    icon = NextIcons.Audio,
                    isChecked = p.mod69SmoothSwitch,
                    onClick = { player { it.copy(mod69SmoothSwitch = !it.mod69SmoothSwitch) } },
                )
                PreferenceSwitch(
                    title = "Show controls when a video starts",
                    icon = NextIcons.Player,
                    isChecked = p.mod69ShowUiAtStart,
                    onClick = { player { it.copy(mod69ShowUiAtStart = !it.mod69ShowUiAtStart) } },
                )
                PreferenceSwitch(
                    title = "\"Continue / Start over\" bar",
                    description = "Shows when a video resumes, tap START OVER to play from the beginning",
                    icon = NextIcons.Resume,
                    isChecked = p.mod69ResumeBar,
                    onClick = { player { it.copy(mod69ResumeBar = !it.mod69ResumeBar) } },
                )
                PreferenceSwitch(
                    title = "Double-tap the middle to zoom",
                    description = "Double-tap the centre of the video to zoom in 2x, again to go back (sides still seek)",
                    icon = NextIcons.Size,
                    isChecked = p.mod69DoubleTapZoom,
                    onClick = { player { it.copy(mod69DoubleTapZoom = !it.mod69DoubleTapZoom) } },
                )
                PreferenceSwitch(
                    title = "Two fingers change the speed",
                    description = "Slide two fingers up for faster, down for slower (0.05x steps). Pinch still zooms",
                    icon = NextIcons.Speed,
                    isChecked = p.mod69TwoFingerSpeed,
                    onClick = { player { it.copy(mod69TwoFingerSpeed = !it.mod69TwoFingerSpeed) } },
                )
                PreferenceSwitch(
                    title = "Fast seeking",
                    description = "Jump to the nearest key frame. Faster, but less exact",
                    icon = NextIcons.FastForward,
                    isChecked = p.mod69FastSeek,
                    onClick = { player { it.copy(mod69FastSeek = !it.mod69FastSeek) } },
                )
                PreferenceSwitch(
                    title = "Loading circle",
                    description = "Spinner while the video buffers",
                    icon = NextIcons.Timer,
                    isChecked = p.mod69LoadingCircle,
                    onClick = { player { it.copy(mod69LoadingCircle = !it.mod69LoadingCircle) } },
                )
                PreferenceSwitch(
                    title = "Suppress error messages",
                    description = "Skip to the next video instead of showing an error",
                    icon = NextIcons.BugReport,
                    isChecked = p.mod69SuppressErrors,
                    onClick = { player { it.copy(mod69SuppressErrors = !it.mod69SuppressErrors) } },
                )
                PreferenceSwitch(
                    title = "Media buttons",
                    description = "React to headset / Bluetooth buttons",
                    icon = NextIcons.Headset,
                    isChecked = p.mod69MediaButtons,
                    onClick = { player { it.copy(mod69MediaButtons = !it.mod69MediaButtons) } },
                )
                PreferenceSwitch(
                    title = "Next / previous buttons seek",
                    description = "Headset next/previous jump forward/back by the seek step instead of changing video",
                    icon = NextIcons.SwipeHorizontal,
                    isChecked = p.mod69NextPrevAsSeek,
                    onClick = { player { it.copy(mod69NextPrevAsSeek = !it.mod69NextPrevAsSeek) } },
                )
                PreferenceSwitch(
                    title = "Double / triple press → next / previous",
                    description = "Headset button: press once to play/pause, twice for the next video, three times for the previous one",
                    icon = NextIcons.Headset,
                    isChecked = p.mod69MultiPress,
                    onClick = { player { it.copy(mod69MultiPress = !it.mod69MultiPress) } },
                )
                PreferenceSwitch(
                    title = "Play button also pauses",
                    description = "For headsets that only send \"play\": pressing it again pauses",
                    icon = NextIcons.Play,
                    isChecked = p.mod69PlayToggles,
                    onClick = { player { it.copy(mod69PlayToggles = !it.mod69PlayToggles) } },
                    isLastItem = true,
                )
                SectionSurface {
                    Text("File types for the software decoder", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "For types your phone plays badly, for example: avi wmv flv",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    var types by remember(p.mod69SoftwareTypes) { mutableStateOf(p.mod69SoftwareTypes) }
                    androidx.compose.material3.OutlinedTextField(
                        value = types,
                        onValueChange = { types = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        trailingIcon = {
                            androidx.compose.material3.TextButton(
                                onClick = { player { it.copy(mod69SoftwareTypes = types.trim()) } },
                            ) { Text("Save") }
                        },
                    )
                }
                SectionSurface {
                    Text("Extra file types in the list", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Shown from cloud and hidden folders, for example: iso dat. Rescan the folder afterwards",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val fileTypes = dev.anilbeesetti.nextplayer.core.common.mod69.Mod69FileTypes
                    val typesContext = LocalContext.current
                    var extra by remember { mutableStateOf(fileTypes.extra(typesContext).joinToString(" ")) }
                    androidx.compose.material3.OutlinedTextField(
                        value = extra,
                        onValueChange = { extra = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        trailingIcon = {
                            androidx.compose.material3.TextButton(
                                onClick = { fileTypes.setExtra(typesContext, extra) },
                            ) { Text("Save") }
                        },
                    )
                }
                SectionSurface {
                    Text("HTTP User-Agent", style = MaterialTheme.typography.titleMedium)
                    Text("For network links. Leave empty for the default", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    var ua by remember(p.mod69UserAgent) { mutableStateOf(p.mod69UserAgent) }
                    androidx.compose.material3.OutlinedTextField(
                        value = ua,
                        onValueChange = { ua = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        trailingIcon = {
                            androidx.compose.material3.TextButton(onClick = { player { it.copy(mod69UserAgent = ua.trim()) } }) { Text("Save") }
                        },
                    )
                }
            }

            ListSectionTitle(text = "Colours")
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                ColorCard(
                    title = "App accent colour",
                    description = if (a.mod69AccentColor == 0L) "Using the theme colour" else "Tap Default to go back to the theme colour",
                    color = a.mod69AccentColor,
                    showAlpha = false,
                    onChange = { c -> onAction(Mod69PreferencesUiEvent.UpdateApp { it.copy(mod69AccentColor = c) }) },
                )
                if (a.mod69AccentColor != 0L) {
                    androidx.compose.material3.TextButton(onClick = { onAction(Mod69PreferencesUiEvent.UpdateApp { it.copy(mod69AccentColor = 0L) }) }) { Text("Default app colour") }
                }
                ColorCard(
                    title = "Player accent colour",
                    description = "Seek bar and highlights in the player",
                    color = p.mod69PlayerAccent,
                    showAlpha = false,
                    onChange = { c -> player { it.copy(mod69PlayerAccent = c) } },
                )
                if (p.mod69PlayerAccent != 0L) {
                    androidx.compose.material3.TextButton(onClick = { player { it.copy(mod69PlayerAccent = 0L) } }) { Text("Default player colour") }
                }
                Text(
                    "Pure black (AMOLED): Settings → Appearance → high contrast dark theme.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }

            ListSectionTitle(text = "Player buttons")
            PlayerButtonsCard(
                top = p.mod69TopRowItems,
                second = p.mod69QuickItems,
                hidden = p.mod69HiddenItems,
                bottom = p.mod69BottomItems,
                onChange = { top, second, hidden, bottom ->
                    player {
                        it.copy(
                            mod69TopRowItems = top,
                            mod69QuickItems = second,
                            mod69HiddenItems = hidden,
                            mod69BottomItems = bottom,
                        )
                    }
                },
            )
            PreferenceSwitch(
                title = "Names under the buttons",
                description = "Small labels under the player and tools buttons. Long-press a button to see its name anyway",
                icon = NextIcons.Title,
                isChecked = p.mod69ButtonLabels,
                onClick = { player { it.copy(mod69ButtonLabels = !it.mod69ButtonLabels) } },
                isFirstItem = true,
                isLastItem = true,
            )

            ListSectionTitle(text = stringResource(R.string.mod69_list))
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                ColumnsSlider(
                    title = stringResource(R.string.mod69_video_columns),
                    value = a.mod69VideoColumns,
                    isFirst = true,
                    onDone = { v -> onAction(Mod69PreferencesUiEvent.UpdateApp { it.copy(mod69VideoColumns = v) }) },
                )
                ColumnsSlider(
                    title = stringResource(R.string.mod69_folder_columns),
                    value = a.mod69FolderColumns,
                    isFirst = false,
                    onDone = { v -> onAction(Mod69PreferencesUiEvent.UpdateApp { it.copy(mod69FolderColumns = v) }) },
                )
                PreferenceSwitch(
                    title = "Mark the last watched video in each folder",
                    icon = NextIcons.History,
                    isChecked = a.mod69MarkLastInFolder,
                    onClick = { onAction(Mod69PreferencesUiEvent.UpdateApp { it.copy(mod69MarkLastInFolder = !it.mod69MarkLastInFolder) }) },
                    isFirstItem = true,
                )
                val mod69HidCtx = androidx.compose.ui.platform.LocalContext.current
                var mod69Hidden by remember {
                    mutableStateOf(dev.anilbeesetti.nextplayer.core.common.mod69.Mod69HiddenScan.showHidden(mod69HidCtx))
                }
                PreferenceSwitch(
                    title = "Show hidden files and folders",
                    description = "Also lists videos in dot-folders and in folders with a .nomedia file " +
                        "(needs All files access; pull down in the list to rescan)",
                    icon = NextIcons.Folder,
                    isChecked = mod69Hidden,
                    onClick = {
                        mod69Hidden = !mod69Hidden
                        dev.anilbeesetti.nextplayer.core.common.mod69.Mod69HiddenScan.setShowHidden(mod69HidCtx, mod69Hidden)
                        if (mod69Hidden && !dev.anilbeesetti.nextplayer.core.common.mod69.Mod69HiddenScan.hasAccess()) {
                            runCatching {
                                mod69HidCtx.startActivity(
                                    android.content.Intent(
                                        android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                        android.net.Uri.fromParts("package", mod69HidCtx.packageName, null),
                                    ),
                                )
                            }
                        }
                    },
                )
                var mod69DelSubs by remember {
                    mutableStateOf(dev.anilbeesetti.nextplayer.core.common.mod69.Mod69SubtitleCleanup.enabled(mod69HidCtx))
                }
                PreferenceSwitch(
                    title = "Delete subtitle files together",
                    description = "Deleting a video also deletes movie.srt / movie.en.srt / movie.ass … next to it " +
                        "(for good, even when the video goes to the trash; needs All files access)",
                    icon = NextIcons.Delete,
                    isChecked = mod69DelSubs,
                    onClick = {
                        mod69DelSubs = !mod69DelSubs
                        dev.anilbeesetti.nextplayer.core.common.mod69.Mod69SubtitleCleanup.setEnabled(mod69HidCtx, mod69DelSubs)
                    },
                )
                PreferenceSwitch(
                    title = "Tap a thumbnail to select",
                    description = "Tapping the picture selects the video; tapping the name still plays it",
                    icon = NextIcons.CheckBox,
                    isChecked = a.mod69SelectByThumb,
                    onClick = { onAction(Mod69PreferencesUiEvent.UpdateApp { it.copy(mod69SelectByThumb = !it.mod69SelectByThumb) }) },
                )
                PreferenceSwitch(
                    title = "Scroll to the last watched video",
                    description = "When you open a folder",
                    icon = NextIcons.ArrowDownward,
                    isChecked = a.mod69ScrollToLast,
                    onClick = { onAction(Mod69PreferencesUiEvent.UpdateApp { it.copy(mod69ScrollToLast = !it.mod69ScrollToLast) }) },
                )
                PreferenceSwitch(
                    title = "Title bar at the bottom",
                    description = "The folder / video list bar (title, search, menu) moves to the bottom of the screen",
                    icon = NextIcons.ArrowDownward,
                    isChecked = a.mod69ListBarAtBottom,
                    onClick = { onAction(Mod69PreferencesUiEvent.UpdateApp { it.copy(mod69ListBarAtBottom = !it.mod69ListBarAtBottom) }) },
                )
                PreferenceSwitch(
                    title = "Folders always A–Z",
                    description = "Folders are sorted by name; the sort choice only changes videos (like MX)",
                    icon = NextIcons.Folder,
                    isChecked = a.mod69FoldersByName,
                    onClick = { onAction(Mod69PreferencesUiEvent.UpdateApp { it.copy(mod69FoldersByName = !it.mod69FoldersByName) }) },
                )
                PreferenceSwitch(
                    title = "Video names on the left",
                    description = "Names under grid thumbnails start at the left (like MX) instead of centred",
                    icon = NextIcons.Title,
                    isChecked = a.mod69TitleLeft,
                    onClick = { onAction(Mod69PreferencesUiEvent.UpdateApp { it.copy(mod69TitleLeft = !it.mod69TitleLeft) }) },
                )
                PreferenceSwitch(
                    title = "Allow editing",
                    description = "Show Rename and Delete on the long-press bar. Turn off so nothing gets deleted by accident",
                    icon = NextIcons.Edit,
                    isChecked = a.mod69AllowEditing,
                    onClick = { onAction(Mod69PreferencesUiEvent.UpdateApp { it.copy(mod69AllowEditing = !it.mod69AllowEditing) }) },
                )
                PreferenceSwitch(
                    title = "Hide words on the long-press bar",
                    description = "Only icons in the bottom bar while marking, so all buttons fit",
                    icon = NextIcons.SelectAll,
                    isChecked = a.mod69HideActionLabels,
                    onClick = { onAction(Mod69PreferencesUiEvent.UpdateApp { it.copy(mod69HideActionLabels = !it.mod69HideActionLabels) }) },
                )
                ColorCard(
                    title = "Play button while marking – not marked",
                    description = "Icon colour",
                    color = a.mod69PlayIconUnmarked,
                    showAlpha = false,
                    onChange = { c -> onAction(Mod69PreferencesUiEvent.UpdateApp { it.copy(mod69PlayIconUnmarked = c) }) },
                )
                ColorCard(
                    title = "Play button while marking – not marked",
                    description = "Background colour and transparency",
                    color = a.mod69PlayBgUnmarked,
                    showAlpha = true,
                    onChange = { c -> onAction(Mod69PreferencesUiEvent.UpdateApp { it.copy(mod69PlayBgUnmarked = c) }) },
                )
                ColorCard(
                    title = "Play button while marking – marked",
                    description = "Icon colour",
                    color = a.mod69PlayIconMarked,
                    showAlpha = false,
                    onChange = { c -> onAction(Mod69PreferencesUiEvent.UpdateApp { it.copy(mod69PlayIconMarked = c) }) },
                )
                ColorCard(
                    title = "Play button while marking – marked",
                    description = "Background colour and transparency",
                    color = a.mod69PlayBgMarked,
                    showAlpha = true,
                    onChange = { c -> onAction(Mod69PreferencesUiEvent.UpdateApp { it.copy(mod69PlayBgMarked = c) }) },
                )
                PreferenceSwitch(
                    title = "Folder path bar",
                    description = "Shows the folder path at the bottom of the list",
                    icon = NextIcons.Folder,
                    isChecked = a.mod69PathBar,
                    onClick = { onAction(Mod69PreferencesUiEvent.UpdateApp { it.copy(mod69PathBar = !it.mod69PathBar) }) },
                    isLastItem = true,
                )
            }
            ListSectionTitle(text = stringResource(R.string.mod69_cloud_folders))
            CloudFoldersCard()

            Column(
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                modifier = Modifier.padding(top = 16.dp),
            ) {
                var px by remember(a.mod69ThumbnailMaxPx) { mutableFloatStateOf(a.mod69ThumbnailMaxPx.toFloat()) }
                PreferenceSlider(
                    title = stringResource(R.string.mod69_thumb_size),
                    description = stringResource(R.string.mod69_thumb_size_description),
                    icon = NextIcons.Image,
                    value = px,
                    valueRange = 192f..768f,
                    steps = 11,
                    onValueChange = { px = it },
                    onValueChangeFinished = {
                        val v = px.toInt()
                        onAction(Mod69PreferencesUiEvent.UpdateApp { it.copy(mod69ThumbnailMaxPx = v) })
                    },
                    isFirstItem = true,
                    isLastItem = true,
                    trailingContent = { Text("${px.toInt()} px") },
                )
            }
            ListSectionTitle(text = "Folder / file picker")
            val mod69PickCtx = androidx.compose.ui.platform.LocalContext.current
            var mod69PickName by remember {
                mutableStateOf(dev.anilbeesetti.nextplayer.core.common.mod69.Mod69Picker.choiceName(mod69PickCtx))
            }
            ClickablePreferenceItem(
                title = "Folder / file picker",
                description = mod69PickName,
                icon = NextIcons.Folder,
                onClick = {
                    dev.anilbeesetti.nextplayer.core.common.mod69.Mod69Picker.showSettingDialog(mod69PickCtx) {
                        mod69PickName = dev.anilbeesetti.nextplayer.core.common.mod69.Mod69Picker.choiceName(mod69PickCtx)
                    }
                },
                isFirstItem = true,
                isLastItem = true,
            )
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                val mod69LangCtx = androidx.compose.ui.platform.LocalContext.current
                ListSectionTitle(text = "Language")
                ClickablePreferenceItem(
                    title = "App language",
                    description = "Use a different language for this app only (opens the phone's language screen)",
                    icon = NextIcons.Language,
                    onClick = {
                        runCatching {
                            mod69LangCtx.startActivity(
                                android.content.Intent(
                                    android.provider.Settings.ACTION_APP_LOCALE_SETTINGS,
                                    android.net.Uri.fromParts("package", mod69LangCtx.packageName, null),
                                ),
                            )
                        }
                    },
                    isFirstItem = true,
                    isLastItem = true,
                )
            }
            ListSectionTitle(text = "Debug log")
            val mod69Ctx = androidx.compose.ui.platform.LocalContext.current
            ClickablePreferenceItem(
                title = "Share debug log",
                description = "Saves this app's recent log to Download/69-Next Player log.txt and opens Share. " +
                    "Play the problem video first, then tap this.",
                icon = NextIcons.BugReport,
                onClick = { mod69ShareLog(mod69Ctx) },
                isFirstItem = true,
                isLastItem = true,
            )
            ListSectionTitle(text = "Backup")
            SectionSurface {
                Text(
                    "Save all settings to a file (for example in Download), or load them back after reinstalling.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
                    Button(onClick = onExport) { Text("Export settings") }
                    OutlinedButton(onClick = onImport) { Text("Import") }
                }
            }
            Text(
                text = "",
                modifier = Modifier.padding(bottom = 24.dp),
            )
        }
    }
}

@Composable
private fun ColumnsSlider(title: String, value: Int, isFirst: Boolean, onDone: (Int) -> Unit) {
    var v by remember(value) { mutableFloatStateOf(value.toFloat()) }
    PreferenceSlider(
        title = title,
        description = stringResource(R.string.mod69_columns_description),
        icon = NextIcons.DashBoard,
        value = v,
        valueRange = 0f..6f,
        steps = 5,
        onValueChange = { v = it },
        onValueChangeFinished = { onDone(v.toInt()) },
        isFirstItem = isFirst,
        isLastItem = !isFirst,
        trailingContent = { Text(if (v.toInt() == 0) "Auto" else v.toInt().toString()) },
    )
}

@Composable
private fun SectionSurface(content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(4.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) { content() }
    }
}

@Composable
private fun ColorCard(
    title: String,
    description: String?,
    color: Long,
    showAlpha: Boolean,
    onChange: (Long) -> Unit,
) {
    val rgb = color and 0x00FFFFFFL
    val alpha = ((color ushr 24) and 0xFF).toInt()
    var alphaF by remember(alpha) { mutableFloatStateOf(alpha / 255f) }
    SectionSurface {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (description != null) {
            Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(
            modifier = Modifier
                .padding(top = 12.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SWATCHES.forEach { sw ->
                val swRgb = sw and 0x00FFFFFFL
                val selected = swRgb == rgb
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(sw.toInt()))
                        .border(
                            width = if (selected) 3.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            shape = CircleShape,
                        )
                        .clickable {
                            val a = if (showAlpha) alpha.toLong() else 0xFFL
                            onChange((a shl 24) or swRgb)
                        },
                )
            }
        }
        if (showAlpha) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                Text(stringResource(R.string.mod69_transparency), modifier = Modifier.padding(end = 8.dp))
                androidx.compose.material3.Slider(
                    value = 1f - alphaF,
                    onValueChange = { alphaF = 1f - it },
                    onValueChangeFinished = {
                        val a = (alphaF * 255).toInt().coerceIn(0, 255).toLong()
                        onChange((a shl 24) or rgb)
                    },
                    modifier = Modifier.weight(1f),
                )
                Text("${((1f - alphaF) * 100).toInt()}%", modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

/**
 * One list of all player buttons. Each goes in the row under the title, the second row,
 * the Tools panel, or is hidden. Arrows change the order inside a row.
 */
@Composable
private fun PlayerButtonsCard(
    top: List<String>,
    second: List<String>,
    hidden: List<String>,
    bottom: List<String>,
    onChange: (List<String>, List<String>, List<String>, List<String>) -> Unit,
) {
    // 69 mod: one simple list per place, all buttons with their icon in 2 columns and a tick box.
    // Ticking a button in a place moves it there (each button is in one place only, the newest
    // tick wins). A button that is not ticked anywhere is hidden. Buttons show in the order they were ticked.
    fun place(id: String): Int = when (id) {
        in top -> 0
        in second -> 1
        in bottom -> 4
        in hidden -> 3
        else -> 2
    }
    val ids = QUICK_IDS.filter { it != "tools" } + "tools"
    val titles = listOf("Row 1 (next to the title)", "Row 2", "Tools panel", "", "Bottom bar (left / right of the play buttons)")
    titles.forEachIndexed { section, title ->
        if (title.isEmpty()) return@forEachIndexed
        SectionSurface {
            Text(title, style = MaterialTheme.typography.titleMedium)
            ids.filter { section != 2 || it != "tools" }.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth()) {
                    pair.forEach { id ->
                        val checked = place(id) == section
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    val t = top - id
                                    val s2 = second - id
                                    val h = hidden - id
                                    val b = bottom - id
                                    // unticked = hidden; ticked = only in this place
                                    val target = if (checked) 3 else section
                                    when (target) {
                                        0 -> onChange(t + id, s2, h, b)
                                        1 -> onChange(t, s2 + id, h, b)
                                        3 -> onChange(t, s2, h + id, b)
                                        4 -> onChange(t, s2, h, b + id)
                                        else -> onChange(t, s2, h, b)
                                    }
                                }
                                .padding(vertical = 2.dp),
                        ) {
                            androidx.compose.material3.Checkbox(checked = checked, onCheckedChange = null)
                            Icon(
                                dev.anilbeesetti.nextplayer.core.ui.components.Mod69ButtonIcons.icon(id),
                                contentDescription = null,
                                modifier = Modifier.padding(horizontal = 6.dp).size(20.dp),
                            )
                            Text(
                                quickLabel(id),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2,
                            )
                        }
                    }
                    if (pair.size == 1) androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun CloudFoldersCard() {
    val context = LocalContext.current
    val version by SafLibrary.version.collectAsState()
    val scanning by SafLibrary.scanState.collectAsState()
    val roots = remember(version) { SafLibrary.roots(context) }
    val counts = remember(version) {
        val all = SafLibrary.entries(context)
        roots.associate { r -> r.treeUri to all.count { it.path.startsWith(r.virtualPath + "/") } }
    }
    val picker = rememberLauncherForActivityResult(dev.anilbeesetti.nextplayer.core.common.mod69.Mod69PickerContracts.Tree()) { uri ->
        if (uri != null) {
            val root = SafLibrary.addRoot(context, uri)
            SafLibrary.rescanInBackground(context, root)
        }
    }
    SectionSurface {
        Text(
            stringResource(R.string.mod69_cloud_folders_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        roots.forEach { root ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Icon(NextIcons.Cloud, contentDescription = null, modifier = Modifier.padding(end = 12.dp))
                Column(Modifier.weight(1f)) {
                    Text(root.label, style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.mod69_cloud_count, counts[root.treeUri] ?: 0),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { SafLibrary.removeRoot(context, root) }) {
                    Text(stringResource(R.string.mod69_cloud_remove))
                }
            }
        }
        scanning?.let {
            Text(
                stringResource(R.string.mod69_cloud_scanning, it),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
            Button(onClick = { runCatching { picker.launch(null) } }) {
                Text(stringResource(R.string.mod69_cloud_add))
            }
            if (roots.isNotEmpty()) {
                OutlinedButton(enabled = scanning == null, onClick = { SafLibrary.rescanInBackground(context) }) {
                    Text(stringResource(R.string.mod69_cloud_rescan))
                }
            }
        }
    }
}

/** 69 mod: an app may read its own log without adb; save it and share it. */
private fun mod69ShareLog(context: android.content.Context) {
    val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO)
    scope.launch {
        val text = runCatching {
            val p = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-v", "threadtime", "-t", "6000"))
            p.inputStream.bufferedReader().use { it.readText() }
        }.getOrElse { "Could not read the log: ${it.message}" }
        val header = "69-Next Player log\n" +
            "Device: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}, Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})\n" +
            "Time: ${java.util.Date()}\n\n"
        val uri = runCatching {
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "69-Next Player log.txt")
                put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS)
                }
            }
            val cr = context.contentResolver
            val u = cr.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)!!
            cr.openOutputStream(u)!!.use { it.write((header + text).toByteArray()) }
            u
        }.getOrNull()
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
            if (uri == null) {
                android.widget.Toast.makeText(context, "Could not save the log", android.widget.Toast.LENGTH_LONG).show()
                return@withContext
            }
            android.widget.Toast.makeText(context, "Saved to Download/69-Next Player log.txt", android.widget.Toast.LENGTH_LONG).show()
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching {
                context.startActivity(
                    android.content.Intent.createChooser(send, "Share log").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
    }
}
