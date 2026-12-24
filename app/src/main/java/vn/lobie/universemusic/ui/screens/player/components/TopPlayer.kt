package vn.lobie.universemusic.ui.screens.player.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import vn.lobie.universemusic.R
import vn.lobie.universemusic.core.Constants
import vn.lobie.universemusic.models.Song
import vn.lobie.universemusic.ui.components.LoadingAnimation
import vn.lobie.universemusic.ui.screens.player.LyricsState
import vn.lobie.universemusic.ui.screens.player.Thumbnail
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import vn.lobie.universemusic.core.managers.PlayerManager

@Composable
fun TopPlayer(
    currentSong: Song?,
    isLyricsShown: Boolean,
    lyricsState: LyricsState,
    positionMs: () -> Long,
    modifier: Modifier
) {
    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        val availableHeight = maxHeight.takeIf { it != Dp.Infinity } ?: maxWidth

        val collapsedHeight = minOf(maxWidth, availableHeight)
        val height by animateDpAsState(
            targetValue = if (isLyricsShown) {
                availableHeight
            } else {
                collapsedHeight
            },
            animationSpec = tween(
                durationMillis = Constants.Player.LYRICS_TRANSITION_DURATION,
                easing = FastOutSlowInEasing
            ),
            label = "topPlayerHeight"
        )

        val videoMode by PlayerManager.videoMode.collectAsState()
        var seekIndicator by androidx.compose.runtime.remember {
            androidx.compose.runtime.mutableIntStateOf(0)
        }
        // Nonce so a repeat double-tap in the same direction restarts the
        // hide timer instead of inheriting the first tap's deadline.
        var seekIndicatorNonce by androidx.compose.runtime.remember {
            androidx.compose.runtime.mutableIntStateOf(0)
        }
        // Last direction shown: when the indicator clears to 0 the
        // pill must fade out on the side it appeared on, not jump
        // to the right because 0 is not < 0.
        var lastSeekDirection by androidx.compose.runtime.remember {
            androidx.compose.runtime.mutableIntStateOf(1)
        }
        androidx.compose.runtime.LaunchedEffect(seekIndicatorNonce) {
            if (seekIndicator != 0) {
                kotlinx.coroutines.delay(600)
                seekIndicator = 0
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = { offset ->
                            seekIndicator =
                                if (offset.x < size.width / 2) -10 else 10
                            lastSeekDirection = seekIndicator
                            seekIndicatorNonce++
                            val controller =
                                PlayerManager.currentController
                            if (controller != null) {
                                val delta = if (offset.x < size.width / 2) {
                                    -10_000L
                                } else {
                                    10_000L
                                }
                                val duration = controller.duration
                                val target =
                                    controller.currentPosition + delta
                                controller.seekTo(
                                    if (duration > 0L) {
                                        target.coerceIn(0L, duration)
                                    } else {
                                        target.coerceAtLeast(0L)
                                    }
                                )
                            }
                        }
                    )
                }
        ) {
            if (!isLyricsShown && videoMode) {
                var fullscreen by androidx.compose.runtime.remember {
                    androidx.compose.runtime.mutableStateOf(false)
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(16.dp))
                ) {
                    // Only one VideoSurface may own the player's
                    // TextureView at a time. Keeping the inline surface
                    // composed under the fullscreen dialog let its
                    // AndroidView update steal the texture back on any
                    // recomposition, leaving fullscreen black; the
                    // dialog surface is the sole owner while open.
                    if (!fullscreen) {
                        VideoSurface(modifier = Modifier.fillMaxSize())
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(androidx.compose.ui.graphics.Color.Black)
                        )
                    }
                    val quality by PlayerManager.videoQuality.collectAsState()
                    Text(
                        "⛶",
                        color = androidx.compose.ui.graphics.Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier
                            .align(androidx.compose.ui.Alignment.TopEnd)
                            .clickable { fullscreen = true }
                            .padding(12.dp)
                    )
                    Text(
                        quality.label,
                        color = androidx.compose.ui.graphics.Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier
                            .align(androidx.compose.ui.Alignment.BottomEnd)
                            .padding(8.dp)
                    )
                }
                if (fullscreen) {
                    androidx.compose.ui.window.Dialog(
                        onDismissRequest = { fullscreen = false },
                        properties = androidx.compose.ui.window.DialogProperties(
                            usePlatformDefaultWidth = false
                        )
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onTap = { fullscreen = false },
                                        onDoubleTap = { offset ->
                                            seekIndicator = if (
                                                offset.x < size.width / 2
                                            ) -10 else 10
                                            lastSeekDirection =
                                                seekIndicator
                                            seekIndicatorNonce++
                                            val controller = PlayerManager
                                                .currentController
                                            if (controller != null) {
                                                val delta = if (
                                                    offset.x < size.width / 2
                                                ) -10_000L else 10_000L
                                                val duration =
                                                    controller.duration
                                                val target = controller
                                                    .currentPosition + delta
                                                controller.seekTo(
                                                    if (duration > 0L) {
                                                        target.coerceIn(
                                                            0L, duration
                                                        )
                                                    } else {
                                                        target.coerceAtLeast(0L)
                                                    }
                                                )
                                            }
                                        }
                                    )
                                }
                        ) {
                            VideoSurface(modifier = Modifier.fillMaxSize())
                            // The pill in the outer Box sits behind
                            // this dialog, so a fullscreen double-tap
                            // seeked with no feedback at all.
                            SeekIndicatorPill(
                                visible = seekIndicator != 0,
                                direction = lastSeekDirection,
                                modifier = Modifier.align(
                                    if (lastSeekDirection < 0) {
                                        androidx.compose.ui.Alignment
                                            .CenterStart
                                    } else {
                                        androidx.compose.ui.Alignment
                                            .CenterEnd
                                    }
                                )
                            )
                        }
                    }
                }
            } else if (!isLyricsShown) {
                Thumbnail(
                    href = currentSong?.thumbnailHref.toString(),
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Card(
                    shape = RoundedCornerShape(16.dp), modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        when (lyricsState) {
                            is LyricsState.Loaded -> {
                                val lyrics = lyricsState.data
                                if (lyrics == null) {
                                    Text(
                                        stringResource(R.string.no_lyrics_found),
                                        style = MaterialTheme.typography.headlineSmall,
                                        textAlign = TextAlign.Center
                                    )
                                } else {
                                    LyricsDisplay(lyrics = lyrics, positionMs = positionMs)
                                }

                            }

                            LyricsState.Unloaded -> {
                                LoadingAnimation()
                            }
                        }
                    }
                }
            }
            // Seek feedback overlays every mode (music cover, video,
            // lyrics); it used to live in the video branch only, so the
            // default music mode jumped 10s with nothing on screen.
            SeekIndicatorPill(
                visible = seekIndicator != 0,
                direction = lastSeekDirection,
                modifier = Modifier.align(
                    if (lastSeekDirection < 0) {
                        androidx.compose.ui.Alignment.CenterStart
                    } else {
                        androidx.compose.ui.Alignment.CenterEnd
                    }
                )
            )
        }
    }
}

/**
 * Double-tap ±10s feedback pill. [direction] is the last seek
 * direction, kept after the pill hides so the exit animation
 * stays on the side the pill appeared on.
 */
@Composable
private fun SeekIndicatorPill(
    visible: Boolean,
    direction: Int,
    modifier: Modifier = Modifier
) {
    androidx.compose.animation.AnimatedVisibility(
        visible = visible,
        enter = androidx.compose.animation.fadeIn() +
            androidx.compose.animation.scaleIn(),
        exit = androidx.compose.animation.fadeOut(),
        modifier = modifier
    ) {
        Text(
            if (direction < 0) "⏪ 10s" else "10s ⏩",
            color = androidx.compose.ui.graphics.Color.White,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier
                .background(
                    androidx.compose.ui.graphics.Color.Black
                        .copy(alpha = 0.45f),
                    RoundedCornerShape(24.dp)
                )
                .padding(horizontal = 16.dp, vertical = 8.dp)
        )
    }
}

/**
 * Attaches the session player's video output to a SurfaceView.
 * Detaching on dispose keeps audio playing in music-only mode.
 */
@Composable
private fun VideoSurface(modifier: Modifier = Modifier) {
    val controller by PlayerManager.controllerState.collectAsState()
    // Seed from the player's current video size: onVideoSizeChanged is
    // not replayed to a fresh listener, so reopening the player (or
    // entering fullscreen) mid-track kept the 16:9 default and
    // stretched portrait/4:3 video until the next size change.
    var aspectRatio by androidx.compose.runtime.remember(controller) {
        val size = controller?.videoSize
        androidx.compose.runtime.mutableFloatStateOf(
            if (size != null && size.width > 0 && size.height > 0) {
                size.width.toFloat() / size.height
            } else {
                16f / 9f
            }
        )
    }

    DisposableEffect(controller) {
        val player = controller
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    aspectRatio = videoSize.width.toFloat() / videoSize.height
                    vn.lobie.universemusic.core.helpers.LogHelper.printd(
                        "Video size ${videoSize.width}x${videoSize.height}"
                    )
                }
            }

            override fun onRenderedFirstFrame() {
                vn.lobie.universemusic.core.helpers.LogHelper.printd(
                    "Video first frame rendered"
                )
            }
        }
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }

    Box(
        modifier = modifier.background(androidx.compose.ui.graphics.Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            factory = { context -> TextureView(context) },
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspectRatio),
            update = { textureView ->
                controller?.setVideoTextureView(textureView)
            },
            onRelease = { textureView ->
                controller?.clearVideoTextureView(textureView)
            },
        )
    }
}
