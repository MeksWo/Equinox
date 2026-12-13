package com.personal.equinox.desktop.data

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.personal.equinox.data.canvas.CanvasArtwork
import com.personal.equinox.data.lyrics.LyricLine
import com.personal.equinox.data.lyrics.LyricsTranslation
import com.personal.equinox.data.model.Song
import com.personal.equinox.desktop.playback.DesktopPlayerController
import com.personal.equinox.ui.AppUi
import com.personal.equinox.ui.AppUiHost
import com.personal.equinox.ui.player.AudioOutputDevice
import com.personal.equinox.ui.player.CanvasVideoSpec
import com.personal.equinox.ui.player.LyricsRomanizationResult
import com.personal.equinox.ui.player.LyricsTranslationResult
import com.personal.equinox.ui.player.OutputFormatUi
import com.personal.equinox.ui.player.PlayerHost
import com.personal.equinox.ui.player.PlayerPlatform
import com.personal.equinox.ui.player.PlayerSettingsSource
import com.personal.equinox.ui.player.SystemVolume
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Installs `:sharedUi`'s [AppUiHost] and [PlayerHost] backed by our real
 * `MpvAudioEngine`, `DesktopSettings`, and `LyricsTranslation`.
 */
object DesktopHosts {
    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    fun showToast(message: String) {
        _toastMessage.value = message
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    fun install(controller: DesktopPlayerController) {
        AppUi.install(
            object : AppUiHost {
                override val swipeToPlayNext = DesktopSettings.swipeToPlayNext
                override val pinnedPlaylists = DesktopSettings.pinnedPlaylists
                override val librarySort = DesktopSettings.librarySort

                @Composable
                override fun downloadedIds(): Set<String> = emptySet()
            },
        )

        val systemVolume = object : SystemVolume {
            override val level: StateFlow<Float> = DesktopSettings.volume
            override fun set(level: Float) = controller.setVolume(level)
            override fun refresh() = Unit
        }

        PlayerPlatform.install(
            object : PlayerHost {
                override val settings: PlayerSettingsSource = DesktopSettings
                override fun cachedCanvas(song: Song): CanvasArtwork? = null
                override suspend fun canvasFor(song: Song): CanvasArtwork? = null

                @Composable
                override fun CanvasVideo(spec: CanvasVideoSpec, modifier: Modifier) = Unit

                @Composable
                override fun rememberRemoteArtworkUrl(song: Song?): String? = song?.thumbnailUrl

                override val volume: SystemVolume = systemVolume

                @Composable
                override fun rememberAudioOutputs(): List<AudioOutputDevice> {
                    LaunchedEffect(Unit) { controller.refreshAudioDevices() }
                    val devices by controller.audioDevices.collectAsState()
                    return devices
                }

                @Composable
                override fun rememberOutputPicker(onOpen: () -> Unit): () -> Unit = {
                    controller.refreshAudioDevices()
                    onOpen()
                }

                override fun selectAudioOutput(id: Int?) {
                    controller.selectAudioDeviceById(id)
                }

                override val outputFormat: StateFlow<OutputFormatUi> = controller.outputFormat

                override suspend fun translateLyrics(
                    trackId: String,
                    lines: List<LyricLine>,
                    targetLanguageTag: String,
                ): LyricsTranslationResult {
                    return when (val r = LyricsTranslation.translate(trackId, lines, targetLanguageTag)) {
                        is LyricsTranslation.Result.Translated -> LyricsTranslationResult.Translated(r.lines)
                        is LyricsTranslation.Result.SameLanguage -> LyricsTranslationResult.SameLanguage(r.language)
                        LyricsTranslation.Result.Unavailable -> LyricsTranslationResult.Unavailable
                    }
                }

                override suspend fun romanizeLyrics(
                    trackId: String,
                    lines: List<LyricLine>,
                    targetLanguageTag: String,
                ): LyricsRomanizationResult {
                    return when (val r = LyricsTranslation.romanize(trackId, lines, targetLanguageTag)) {
                        is LyricsTranslation.RomanizationResult.Romanized -> LyricsRomanizationResult.Romanized(r.lines)
                        LyricsTranslation.RomanizationResult.AlreadyRomanized -> LyricsRomanizationResult.AlreadyRomanized
                        LyricsTranslation.RomanizationResult.Unavailable -> LyricsRomanizationResult.Unavailable
                    }
                }

                override fun showMessage(message: String) = showToast(message)

                @Composable
                override fun AudioPipelineDialog(
                    hazeState: HazeState,
                    isPlaying: Boolean,
                    onDismiss: () -> Unit,
                ) {
                    val fmt by controller.outputFormat.collectAsState()
                    val exclusive by DesktopSettings.wasapiExclusive.collectAsState()
                    val eqEnabled by DesktopSettings.eqEnabled.collectAsState()
                    val deviceName by DesktopSettings.audioDeviceName.collectAsState()
                    Dialog(onDismissRequest = onDismiss) {
                        val shape = RoundedCornerShape(18.dp)
                        Column(
                            modifier = Modifier
                                .widthIn(min = 320.dp, max = 420.dp)
                                .clip(shape)
                                .background(MaterialTheme.colorScheme.surface)
                                .border(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f), shape)
                                .padding(20.dp),
                        ) {
                            Text(
                                text = "Audio Signal Path",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(12.dp))
                            PipelineRow("Engine", if (controller.engine.isAvailable) "libmpv (Windows WASAPI)" else "Unavailable")
                            PipelineRow("Output Mode", if (exclusive) "WASAPI Exclusive (Bit-Perfect)" else "WASAPI Shared")
                            PipelineRow("Output Device", if (deviceName == "auto") "System Default" else deviceName.removePrefix("wasapi/"))
                            PipelineRow("Active Stream", fmt.summary.ifBlank { if (isPlaying) "Negotiating…" else "Idle" })
                            PipelineRow("Equalizer", if (eqEnabled) "7-Band Parametric Active" else "Bypassed (Flat)")
                            Spacer(Modifier.height(16.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.primary)
                                    .clickable(onClick = onDismiss)
                                    .padding(vertical = 11.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "Close",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.W600,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            }
                        }
                    }
                }
            },
        )
    }
}

@Composable
private fun PipelineRow(label: String, value: String) {
    Column(modifier = Modifier.padding(vertical = 5.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
