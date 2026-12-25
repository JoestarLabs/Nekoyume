package com.bl4ckswordsman.nekoyume.ui.mixer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bl4ckswordsman.nekoyume.R
import com.bl4ckswordsman.nekoyume.core.audio.model.SoundCategory
import com.bl4ckswordsman.nekoyume.core.audio.model.TrackPlaybackStatus
import com.bl4ckswordsman.nekoyume.core.audio.service.ServicePlaybackState
import com.bl4ckswordsman.nekoyume.core.audio.service.ServiceState
import com.bl4ckswordsman.nekoyume.ui.theme.NekoyumeTheme
import com.bl4ckswordsman.nekoyume.ui.theme.appColors
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

object MixerIcons {
    val Pause: ImageVector = ImageVector.Builder(
        name = "Pause",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(6f, 19f)
            horizontalLineToRelative(4f)
            verticalLineTo(5f)
            horizontalLineTo(6f)
            verticalLineToRelative(14f)
            close()
            moveTo(14f, 5f)
            verticalLineToRelative(14f)
            horizontalLineToRelative(4f)
            verticalLineTo(5f)
            horizontalLineToRelative(-4f)
            close()
        }
    }.build()

    val Stop: ImageVector = ImageVector.Builder(
        name = "Stop",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(6f, 6f)
            horizontalLineToRelative(12f)
            verticalLineToRelative(12f)
            horizontalLineTo(6f)
            close()
        }
    }.build()

    val VolumeUp: ImageVector = ImageVector.Builder(
        name = "VolumeUp",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(3f, 9f)
            verticalLineToRelative(6f)
            horizontalLineToRelative(4f)
            lineToRelative(5f, 5f)
            verticalLineTo(4f)
            lineTo(7f, 9f)
            horizontalLineTo(3f)
            close()
            moveTo(16.5f, 12f)
            curveToRelative(0f, -1.77f, -1.02f, -3.29f, -2.5f, -4.03f)
            verticalLineToRelative(8.05f)
            curveToRelative(1.48f, -0.73f, 2.5f, -2.25f, 2.5f, -4.02f)
            close()
            moveTo(14f, 3.23f)
            verticalLineToRelative(2.06f)
            curveToRelative(2.89f, 0.86f, 5f, 3.54f, 5f, 6.71f)
            reflectiveCurveToRelative(-2.11f, 5.85f, -5f, 6.71f)
            verticalLineToRelative(2.06f)
            curveToRelative(4.01f, -0.91f, 7f, -4.49f, 7f, -8.77f)
            reflectiveCurveToRelative(-2.99f, -7.86f, -7f, -8.77f)
            close()
        }
    }.build()

    val VolumeOff: ImageVector = ImageVector.Builder(
        name = "VolumeOff",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(16.5f, 12f)
            curveToRelative(0f, -1.77f, -1.02f, -3.29f, -2.5f, -4.03f)
            verticalLineToRelative(2.21f)
            lineToRelative(2.45f, 2.45f)
            curveToRelative(0.03f, -0.2f, 0.05f, -0.41f, 0.05f, -0.63f)
            close()
            moveTo(19f, 12f)
            curveToRelative(0f, 0.94f, -0.2f, 1.82f, -0.54f, 2.64f)
            lineToRelative(1.51f, 1.51f)
            curveTo(20.63f, 14.91f, 21f, 13.5f, 21f, 12f)
            curveToRelative(0f, -4.28f, -2.99f, -7.86f, -7f, -8.77f)
            verticalLineToRelative(2.06f)
            curveToRelative(2.89f, 0.86f, 5f, 3.54f, 5f, 6.71f)
            close()
            moveTo(4.27f, 3f)
            lineTo(3f, 4.27f)
            lineTo(7.73f, 9f)
            horizontalLineTo(3f)
            verticalLineToRelative(6f)
            horizontalLineToRelative(4f)
            lineToRelative(5f, 5f)
            verticalLineToRelative(-6.73f)
            lineToRelative(4.25f, 4.25f)
            curveToRelative(-0.67f, 0.52f, -1.42f, 0.93f, -2.25f, 1.18f)
            verticalLineToRelative(2.06f)
            curveToRelative(1.38f, -0.31f, 2.63f, -0.95f, 3.69f, -1.81f)
            lineTo(19.73f, 21f)
            lineTo(21f, 19.73f)
            lineToRelative(-9f, -9f)
            lineTo(4.27f, 3f)
            close()
            moveTo(12f, 4f)
            lineTo(9.91f, 6.09f)
            lineTo(12f, 8.18f)
            verticalLineTo(4f)
            close()
        }
    }.build()
}

/**
 * Stateless Material 3 Expressive sound mixer screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoundMixerScreen(
    uiState: SoundMixerUiState,
    onToggleTrack: (String) -> Unit,
    onTrackVolumeChange: (String, Float) -> Unit,
    onTrackMuteToggle: (String) -> Unit,
    onMasterVolumeChange: (Float) -> Unit,
    onPlayPauseClick: () -> Unit,
    onStopClick: () -> Unit,
    onRetryCatalog: () -> Unit,
    onDismissPermissionWarning: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = statusSubtitle(uiState),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                scrollBehavior = scrollBehavior
            )
        },
        bottomBar = {
            MasterControlsBar(
                masterVolume = uiState.masterVolume,
                isPlaying = uiState.isPlaying,
                hasActiveTracks = uiState.activeTrackCount > 0,
                onMasterVolumeChange = onMasterVolumeChange,
                onStopClick = onStopClick,
                onPlayPauseClick = onPlayPauseClick
            )
        }
    ) { innerPadding ->
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                AnimatedVisibility(visible = uiState.showNotificationPermissionWarning) {
                    NotificationPermissionBanner(
                        onDismiss = onDismissPermissionWarning,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }

                when {
                    uiState.isLoading -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }

                    uiState.catalogError != null -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = stringResource(R.string.mixer_catalog_error),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(onClick = onRetryCatalog) {
                                Text(text = stringResource(R.string.mixer_retry))
                            }
                        }
                    }

                    uiState.tracks.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.mixer_empty_catalog),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(
                                items = uiState.tracks,
                                key = { it.id }
                            ) { track ->
                                SoundTrackCard(
                                    track = track,
                                    onToggle = { onToggleTrack(track.id) },
                                    onVolumeChange = { volume -> onTrackVolumeChange(track.id, volume) },
                                    onMuteToggle = { onTrackMuteToggle(track.id) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun statusSubtitle(uiState: SoundMixerUiState): String {
    return when {
        uiState.isPlaying -> pluralStringResource(
            id = R.plurals.sounds_playing_status,
            count = uiState.serviceState.activeTrackCount,
            uiState.serviceState.activeTrackCount
        )
        uiState.serviceState.playbackState == ServicePlaybackState.PAUSED -> {
            stringResource(R.string.mixer_paused_status)
        }
        uiState.activeTrackCount > 0 -> pluralStringResource(
            id = R.plurals.active_sounds_selected,
            count = uiState.activeTrackCount,
            uiState.activeTrackCount
        )
        else -> stringResource(R.string.mixer_ready_status)
    }
}

@Composable
private fun NotificationPermissionBanner(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.notification_permission_denied_message),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.action_dismiss)
                )
            }
        }
    }
}

/**
 * Big expressive sound toggle card with dynamic corner-radius shape morphing and an
 * animated wave playback indicator when actively playing.
 */
@Composable
fun SoundTrackCard(
    track: SoundTrackUiItem,
    onToggle: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onMuteToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cornerRadius by animateDpAsState(
        targetValue = if (track.isActive) 28.dp else 16.dp,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 400f),
        label = "cardCornerMorph"
    )
    val containerColor by animateColorAsState(
        targetValue = if (track.isActive) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = tween(durationMillis = 220),
        label = "cardContainerColor"
    )
    val contentColor by animateColorAsState(
        targetValue = if (track.isActive) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = tween(durationMillis = 220),
        label = "cardContentColor"
    )
    val toggleDescription = stringResource(R.string.sound_card_toggle_cd, track.name)

    Card(
        onClick = onToggle,
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = toggleDescription },
        shape = RoundedCornerShape(cornerRadius),
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = if (track.isActive) 4.dp else 1.dp
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = if (track.isActive) FontWeight.SemiBold else FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${categoryLabel(track.category)} · ${trackStatusLabel(track)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = contentColor.copy(alpha = 0.78f)
                    )
                }

                if (track.isActive) {
                    IconButton(onClick = onMuteToggle) {
                        Icon(
                            imageVector = if (track.isMuted) MixerIcons.VolumeOff else MixerIcons.VolumeUp,
                            contentDescription = stringResource(
                                if (track.isMuted) R.string.action_unmute else R.string.action_mute,
                                track.name
                            )
                        )
                    }
                }
            }

            AnimatedVisibility(visible = track.isActive) {
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    if (track.isPlaying && !track.isMuted) {
                        SquigglyPlaybackIndicator(
                            color = MaterialTheme.colorScheme.appColors.soundWave,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(14.dp)
                                .padding(bottom = 4.dp)
                        )
                    }

                    val sliderCd = stringResource(R.string.sound_slider_cd, track.name)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Slider(
                            value = track.volume,
                            onValueChange = onVolumeChange,
                            valueRange = 0f..1f,
                            enabled = !track.isMuted,
                            modifier = Modifier
                                .weight(1f)
                                .semantics { contentDescription = sliderCd }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(
                                R.string.volume_percent,
                                (track.volume * 100f).roundToInt()
                            ),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }

            if (track.status == TrackPlaybackStatus.ERROR && !track.errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = track.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun SquigglyPlaybackIndicator(
    color: Color,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "squigglyWave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wavePhase"
    )

    Canvas(modifier = modifier) {
        val path = Path()
        val midY = size.height / 2f
        val amplitude = size.height * 0.35f
        val wavelength = 36.dp.toPx()
        val step = 4f
        var x = 0f
        path.moveTo(0f, midY + sin(phase) * amplitude)
        while (x <= size.width) {
            val angle = (x / wavelength) * (2f * PI).toFloat() + phase
            path.lineTo(x, midY + sin(angle) * amplitude)
            x += step
        }
        drawPath(
            path = path,
            color = color.copy(alpha = 0.85f),
            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
        )
        drawLine(
            color = color.copy(alpha = 0.2f),
            start = Offset(0f, midY),
            end = Offset(size.width, midY),
            strokeWidth = 1.dp.toPx()
        )
    }
}

@Composable
private fun MasterControlsBar(
    masterVolume: Float,
    isPlaying: Boolean,
    hasActiveTracks: Boolean,
    onMasterVolumeChange: (Float) -> Unit,
    onStopClick: () -> Unit,
    onPlayPauseClick: () -> Unit
) {
    Surface(
        tonalElevation = 3.dp,
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.master_volume_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = stringResource(
                            R.string.volume_percent,
                            (masterVolume * 100f).roundToInt()
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Slider(
                    value = masterVolume,
                    onValueChange = onMasterVolumeChange,
                    valueRange = 0f..1f
                )
            }

            if (hasActiveTracks) {
                FilledTonalIconButton(
                    onClick = onStopClick,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = MixerIcons.Stop,
                        contentDescription = stringResource(R.string.action_stop)
                    )
                }
            }

            FloatingActionButton(
                onClick = onPlayPauseClick,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Icon(
                    imageVector = if (isPlaying) MixerIcons.Pause else Icons.Default.PlayArrow,
                    contentDescription = stringResource(
                        if (isPlaying) R.string.action_pause else R.string.action_play
                    )
                )
            }
        }
    }
}

@Composable
private fun categoryLabel(category: SoundCategory): String {
    return stringResource(
        when (category) {
            SoundCategory.NATURE -> R.string.category_nature
            SoundCategory.WEATHER -> R.string.category_weather
            SoundCategory.AMBIENCE -> R.string.category_ambience
            SoundCategory.NOISE -> R.string.category_noise
            SoundCategory.SLEEP -> R.string.category_sleep
        }
    )
}

@Composable
private fun trackStatusLabel(track: SoundTrackUiItem): String {
    return stringResource(
        when {
            !track.isActive -> R.string.track_status_paused
            track.status == TrackPlaybackStatus.ERROR -> R.string.track_status_error
            track.isMuted -> R.string.track_status_muted
            track.status == TrackPlaybackStatus.LOADING -> R.string.track_status_loading
            track.isPlaying -> R.string.track_status_playing
            else -> R.string.track_status_active
        }
    )
}

private val PreviewSampleState = SoundMixerUiState(
    isLoading = false,
    masterVolume = 0.8f,
    serviceState = ServiceState(
        playbackState = ServicePlaybackState.PLAYING,
        isForeground = true,
        activeTrackCount = 2
    ),
    tracks = listOf(
        SoundTrackUiItem(
            id = "rain",
            name = "Gentle Rain",
            category = SoundCategory.WEATHER,
            volume = 0.7f,
            isActive = true,
            isPlaying = true,
            status = TrackPlaybackStatus.PLAYING
        ),
        SoundTrackUiItem(
            id = "forest",
            name = "Forest Ambience",
            category = SoundCategory.NATURE,
            volume = 0.55f,
            isActive = true,
            isPlaying = true,
            status = TrackPlaybackStatus.PLAYING
        ),
        SoundTrackUiItem(
            id = "white_noise",
            name = "Classic White Noise",
            category = SoundCategory.NOISE,
            volume = 0.5f,
            isActive = false
        )
    )
)

@Preview(showBackground = true)
@Composable
fun SoundMixerScreenLightPreview() {
    NekoyumeTheme(darkTheme = false, dynamicColor = false) {
        SoundMixerScreen(
            uiState = PreviewSampleState,
            onToggleTrack = {},
            onTrackVolumeChange = { _, _ -> },
            onTrackMuteToggle = {},
            onMasterVolumeChange = {},
            onPlayPauseClick = {},
            onStopClick = {},
            onRetryCatalog = {},
            onDismissPermissionWarning = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
fun SoundMixerScreenDarkPreview() {
    NekoyumeTheme(darkTheme = true, dynamicColor = false) {
        SoundMixerScreen(
            uiState = PreviewSampleState,
            onToggleTrack = {},
            onTrackVolumeChange = { _, _ -> },
            onTrackMuteToggle = {},
            onMasterVolumeChange = {},
            onPlayPauseClick = {},
            onStopClick = {},
            onRetryCatalog = {},
            onDismissPermissionWarning = {}
        )
    }
}
