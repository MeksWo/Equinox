package com.personal.equinox.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.personal.equinox.data.settings.AudioQuality
import com.personal.equinox.desktop.DesktopBuildInfo
import com.personal.equinox.desktop.data.DesktopAuthStore
import com.personal.equinox.desktop.data.DesktopColorTheme
import com.personal.equinox.desktop.data.DesktopFont
import com.personal.equinox.desktop.data.DesktopHosts
import com.personal.equinox.desktop.data.DesktopSettings
import com.personal.equinox.desktop.data.DesktopThemeMode
import com.personal.equinox.desktop.data.DesktopUpdateChecker
import com.personal.equinox.desktop.data.DesktopUpdateState
import com.personal.equinox.desktop.playback.DesktopPlayerController
import com.personal.equinox.playback.EqLayout
import com.personal.equinox.playback.EqualizerPreset
import kotlinx.coroutines.launch
import java.awt.Desktop
import java.net.URI
import java.util.Locale
import kotlin.math.roundToInt

private val eqBandLabels = listOf("60 Hz", "150 Hz", "400 Hz", "1 kHz", "2.5 kHz", "6 kHz", "14 kHz")
private val translationOptions = listOf(
    "" to "Off",
    "id" to "Indonesian",
    "en" to "English",
    "ja" to "Japanese",
    "ko" to "Korean",
    "es" to "Spanish",
    "fr" to "French",
    "de" to "German",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DesktopSettingsView(
    controller: DesktopPlayerController,
    onSignedInChanged: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val themeMode by DesktopSettings.themeMode.collectAsState()
    val colorTheme by DesktopSettings.colorTheme.collectAsState()
    val font by DesktopSettings.font.collectAsState()
    val audioQuality by DesktopSettings.audioQualityWifi.collectAsState()
    val wasapiExclusive by DesktopSettings.wasapiExclusive.collectAsState()
    val activeDevice by DesktopSettings.audioDeviceName.collectAsState()
    val eqEnabled by DesktopSettings.eqEnabled.collectAsState()
    val eqBands by DesktopSettings.eqBandsDb.collectAsState()
    val syncedLyrics by DesktopSettings.syncedLyrics.collectAsState()
    val lyricsBlur by DesktopSettings.lyricsBlur.collectAsState()
    val translationLang by DesktopSettings.translationLanguage.collectAsState()
    val reduceAnimation by DesktopSettings.reduceAnimation.collectAsState()
    val reduceBlur by DesktopSettings.reduceDynamicBlur.collectAsState()
    val autoCheckUpdates by DesktopSettings.autoCheckUpdates.collectAsState()
    val updateState by DesktopUpdateChecker.state.collectAsState()
    val signedIn by DesktopAuthStore.signedIn.collectAsState()
    val account by DesktopAuthStore.account.collectAsState()

    var mpvDevices by remember { mutableStateOf(controller.engine.listAudioDevices()) }
    var cookieInput by remember { mutableStateOf("") }
    var authBusy by remember { mutableStateOf(false) }

    val darkTheme = when (themeMode) {
        DesktopThemeMode.DARK -> true
        DesktopThemeMode.LIGHT -> false
        DesktopThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    LaunchedEffect(Unit) {
        mpvDevices = controller.engine.listAudioDevices()
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            Column(
                modifier = Modifier
                    .widthIn(max = 820.dp)
                    .fillMaxWidth(),
            ) {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.displayLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(6.dp))
                EclipseHorizonRule(modifier = Modifier.widthIn(max = 360.dp))
                Spacer(Modifier.height(22.dp))

                // --- APPEARANCE ---
                SettingsSectionCard(title = "APPEARANCE") {
                    Text("Theme Mode", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DesktopThemeMode.entries.forEach { mode ->
                            SelectableChip(
                                label = mode.name.lowercase().replaceFirstChar { it.uppercase() },
                                selected = themeMode == mode,
                                onClick = { DesktopSettings.setThemeMode(mode) },
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    Text("Accent Theme", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DesktopColorTheme.entries.forEach { ct ->
                            val selected = colorTheme == ct
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.surfaceVariant,
                                    )
                                    .clickable { DesktopSettings.setColorTheme(ct) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(ct.swatchColor(darkTheme))
                                        .border(1.dp, Color.Gray.copy(alpha = 0.5f), CircleShape),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = ct.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    Text("Typography", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SelectableChip(
                            label = "Equinox (Space Grotesk + Inter)",
                            selected = font == DesktopFont.DEFAULT,
                            onClick = { DesktopSettings.setFont(DesktopFont.DEFAULT) },
                        )
                        SelectableChip(
                            label = "Classic (Inter)",
                            selected = font == DesktopFont.CLASSIC,
                            onClick = { DesktopSettings.setFont(DesktopFont.CLASSIC) },
                        )
                    }

                    SettingsDivider()
                    SettingsSwitchRow(
                        title = "Reduce animations",
                        subtitle = "Keep transitions minimal and save GPU overhead",
                        checked = reduceAnimation,
                        onCheckedChange = { DesktopSettings.setReduceAnimation(it) },
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        title = "Reduce dynamic blur",
                        subtitle = "Use solid obsidian surfaces instead of live backdrop blur",
                        checked = reduceBlur,
                        onCheckedChange = { DesktopSettings.setReduceDynamicBlur(it) },
                    )
                }

                Spacer(Modifier.height(18.dp))

                // --- AUDIO & OUTPUT (WASAPI / libmpv) ---
                SettingsSectionCard(title = "AUDIO & OUTPUT (LIBMPV WASAPI)") {
                    Text("Streaming Quality", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AudioQuality.entries.forEach { q ->
                            SelectableChip(
                                label = q.name.lowercase().replaceFirstChar { it.uppercase() },
                                selected = audioQuality == q,
                                onClick = { DesktopSettings.setAudioQuality(q) },
                            )
                        }
                    }

                    SettingsDivider()
                    SettingsSwitchRow(
                        title = "WASAPI Exclusive (Bit-Perfect)",
                        subtitle = "Bypass the Windows audio mixer for direct USB DAC playback (takes effect on next track or seek)",
                        checked = wasapiExclusive,
                        onCheckedChange = { controller.setWasapiExclusive(it) },
                    )

                    SettingsDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Audio Output Device", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            text = "Refresh",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    controller.refreshAudioDevices()
                                    mpvDevices = controller.engine.listAudioDevices()
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    if (mpvDevices.isEmpty()) {
                        Text(
                            text = if (controller.engine.isAvailable) "Using Windows system default output"
                            else "libmpv-2.dll unavailable: ${controller.engine.unavailableReason ?: "missing"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            mpvDevices.forEach { dev ->
                                SelectableChip(
                                    label = dev.description,
                                    selected = activeDevice == dev.mpvName,
                                    onClick = { controller.selectAudioDeviceByName(dev.mpvName) },
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))

                // --- 7-BAND EQUALIZER ---
                SettingsSectionCard(title = "7-BAND PARAMETRIC EQUALIZER") {
                    SettingsSwitchRow(
                        title = "Enable Equalizer",
                        subtitle = "Live lavfi shelf and bell EQ matching Equinox Android (${EqLayout.MANUAL_BANDS_HZ.size} bands)",
                        checked = eqEnabled,
                        onCheckedChange = { controller.applyEqualizer(it, eqBands) },
                    )
                    if (eqEnabled) {
                        Spacer(Modifier.height(12.dp))
                        val activePreset = EqualizerPreset.matching(eqBands)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf(
                                EqualizerPreset.FLAT,
                                EqualizerPreset.BASS_BOOST,
                                EqualizerPreset.VOCAL,
                                EqualizerPreset.TREBLE_BOOST,
                                EqualizerPreset.LOUDNESS,
                                EqualizerPreset.ELECTRONIC,
                                EqualizerPreset.ROCK,
                                EqualizerPreset.HIP_HOP,
                                EqualizerPreset.JAZZ,
                                EqualizerPreset.CLASSICAL,
                                EqualizerPreset.LATE_NIGHT,
                            ).forEach { preset ->
                                SelectableChip(
                                    label = preset.name.replace('_', ' ').lowercase()
                                        .split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } },
                                    selected = activePreset == preset,
                                    onClick = {
                                        DesktopSettings.setEqPreset(preset)
                                        controller.applyEqualizer(true, preset.bands)
                                    },
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        eqBandLabels.forEachIndexed { idx, label ->
                            val gain = eqBands.getOrElse(idx) { 0f }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(56.dp),
                                )
                                Slider(
                                    value = gain,
                                    onValueChange = { v ->
                                        val next = eqBands.toMutableList()
                                        while (next.size < 7) next.add(0f)
                                        next[idx] = (v * 2f).roundToInt() / 2f
                                        controller.applyEqualizer(true, next)
                                    },
                                    valueRange = -12f..12f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = MaterialTheme.colorScheme.primary,
                                        activeTrackColor = MaterialTheme.colorScheme.primary,
                                    ),
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = String.format(Locale.US, "%+.1f dB", gain),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.width(62.dp),
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))

                // --- LYRICS ---
                SettingsSectionCard(title = "LYRICS") {
                    SettingsSwitchRow(
                        title = "Synced Lyrics",
                        subtitle = "Fetch word- and line-synced lyrics across Equinox providers",
                        checked = syncedLyrics,
                        onCheckedChange = { DesktopSettings.setSyncedLyrics(it) },
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        title = "Focus blur on inactive lines",
                        subtitle = "Soften surrounding lyric lines while the active line stays sharp",
                        checked = lyricsBlur,
                        onCheckedChange = { DesktopSettings.setLyricsBlur(it) },
                    )
                    SettingsDivider()
                    Text("Translation Language", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        translationOptions.forEach { (tag, label) ->
                            SelectableChip(
                                label = label,
                                selected = translationLang == tag,
                                onClick = { DesktopSettings.setTranslationLanguage(tag) },
                            )
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))

                // --- YOUTUBE MUSIC ACCOUNT ---
                SettingsSectionCard(title = "YOUTUBE MUSIC ACCOUNT") {
                    if (signedIn) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = account?.name ?: "Signed in to YouTube Music",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                account?.email?.takeIf { it.isNotBlank() }?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            ActionButton(
                                label = "Sign Out",
                                primary = false,
                                onClick = {
                                    DesktopAuthStore.signOut()
                                    DesktopHosts.showToast("Signed out")
                                    onSignedInChanged()
                                },
                            )
                        }
                    } else {
                        Text(
                            text = "Browsing and streaming work immediately in Guest mode. Sign in with your YouTube Music browser cookie to sync personalized mixes, playlists, and likes.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = cookieInput,
                            onValueChange = { cookieInput = it },
                            label = { Text("Paste music.youtube.com Cookie header (contains SAPISID)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            ActionButton(
                                label = if (authBusy) "Verifying…" else "Sign In",
                                primary = true,
                                enabled = !authBusy && cookieInput.isNotBlank(),
                                onClick = {
                                    authBusy = true
                                    scope.launch {
                                        val res = DesktopAuthStore.signInWithCookie(cookieInput)
                                        authBusy = false
                                        res.onSuccess { acc ->
                                            cookieInput = ""
                                            DesktopHosts.showToast("Signed in as ${acc.name}")
                                            onSignedInChanged()
                                        }.onFailure { err ->
                                            DesktopHosts.showToast(err.message ?: "Invalid cookie")
                                        }
                                    }
                                },
                            )
                            ActionButton(
                                label = "Open YouTube Music",
                                primary = false,
                                onClick = {
                                    runCatching {
                                        if (Desktop.isDesktopSupported()) {
                                            Desktop.getDesktop().browse(URI("https://music.youtube.com"))
                                        }
                                    }
                                },
                            )
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))

                // --- SOFTWARE UPDATE ---
                SettingsSectionCard(title = "SOFTWARE UPDATE") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Equinox Desktop ${DesktopBuildInfo.DISPLAY_VERSION}",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            val statusLine = when (val st = updateState) {
                                DesktopUpdateState.Checking -> "Checking GitHub Releases…"
                                is DesktopUpdateState.UpToDate -> "Equinox v${st.currentVersion} is the latest release."
                                is DesktopUpdateState.Available -> "Update available: Equinox v${st.info.version}"
                                is DesktopUpdateState.Error -> st.message
                                DesktopUpdateState.Idle -> "Check MeksWo/Equinox GitHub Releases for Windows updates"
                            }
                            Text(
                                text = statusLine,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        ActionButton(
                            label = if (updateState is DesktopUpdateState.Checking) "Checking…" else "Check Updates",
                            primary = true,
                            enabled = updateState !is DesktopUpdateState.Checking,
                            onClick = { scope.launch { DesktopUpdateChecker.check(manual = true) } },
                        )
                    }
                    SettingsDivider()
                    SettingsSwitchRow(
                        title = "Auto-check updates on startup",
                        subtitle = "Check GitHub Releases automatically when Equinox opens",
                        checked = autoCheckUpdates,
                        onCheckedChange = { DesktopSettings.setAutoCheckUpdates(it) },
                    )
                }

                Spacer(Modifier.height(24.dp))
                Text(
                    text = "Equinox Desktop ${DesktopBuildInfo.DISPLAY_VERSION} · GNU GPL-3.0 · github.com/MeksWo/Equinox",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
        )
        val shape = RoundedCornerShape(16.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(MaterialTheme.colorScheme.surface)
                .border(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), shape)
                .padding(18.dp),
        ) {
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 12.dp),
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
    )
}

@Composable
internal fun SelectableChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceVariant,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun ActionButton(
    label: String,
    primary: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val bg = when {
        !enabled -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        primary -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val fg = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
        primary -> MaterialTheme.colorScheme.onPrimary
        else -> MaterialTheme.colorScheme.onSurface
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.W600,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
