package com.personal.equinox.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personal.equinox.R
import com.personal.equinox.connect.AndroidEquiConnect
import com.personal.equinox.connect.EquiDevicePlatform
import com.personal.equinox.playback.cast.CastController
import com.personal.equinox.ui.haptics.Haptic
import com.personal.equinox.ui.haptics.rememberHaptics
import dev.chrisbanes.haze.HazeState

/**
 * Where to send the music: Equi Connect devices (Windows Desktop / phones on the same Wi-Fi)
 * and Cast receivers on this network, opened from the output drawer.
 */
@Composable
fun CastDialog(
    hazeState: HazeState,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cast by CastController.state.collectAsStateWithLifecycle()
    val equiPeers by AndroidEquiConnect.peers.collectAsStateWithLifecycle()
    val activeEquiPeerId by AndroidEquiConnect.activeTargetPeerId.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    var picked by remember { mutableStateOf(false) }

    DisposableEffect(cast.supported) {
        val stop = CastController.discover(active = true)
        onDispose(stop)
    }
    LaunchedEffect(cast.connectedName, picked) {
        if (picked && cast.connectedName != null) onDismiss()
    }

    AudioPopupCard(
        hazeState = hazeState,
        title = stringResource(R.string.cast_dialog_title),
        subtitle = stringResource(R.string.cast_dialog_subtitle),
        doneLabel = stringResource(R.string.done),
        onDismiss = onDismiss,
        modifier = modifier,
    ) {
        Column(Modifier.fillMaxWidth()) {
            PipelineRule(Modifier)

            // Equi Connect devices (same Wi-Fi auto-discovery)
            equiPeers.forEach { peer ->
                val isSelected = activeEquiPeerId == peer.deviceId
                CastDeviceRow(
                    name = peer.deviceName,
                    icon = if (peer.platform == EquiDevicePlatform.WINDOWS) {
                        Icons.Rounded.Computer
                    } else {
                        Icons.Rounded.PhoneAndroid
                    },
                    subtitle = when {
                        isSelected -> "Listening on this device"
                        !peer.activeTitle.isNullOrBlank() -> peer.activeTitle
                        else -> "Equi Connect"
                    },
                    connecting = false,
                    connected = isSelected,
                    onClick = {
                        haptics.play(Haptic.Select)
                        if (!isSelected) {
                            AndroidEquiConnect.switchToPeer(peer)
                        }
                        onDismiss()
                    },
                )
                PipelineRule(Modifier.padding(start = 56.dp))
            }

            // Google Cast receivers
            cast.devices.forEach { device ->
                CastDeviceRow(
                    name = device.name,
                    icon = if (cast.casting && device.connected) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                    subtitle = when {
                        device.connecting -> stringResource(R.string.cast_device_connecting)
                        cast.casting && device.connected -> stringResource(R.string.cast_device_connected)
                        else -> null
                    },
                    connecting = device.connecting,
                    connected = cast.casting && device.connected,
                    onClick = {
                        if (!device.connected) {
                            haptics.play(Haptic.Select)
                            picked = true
                            CastController.connect(device.id)
                        }
                    },
                )
                PipelineRule(Modifier.padding(start = 56.dp))
            }

            if (equiPeers.isEmpty() && cast.devices.isEmpty()) {
                SearchingRow()
            }

            // More Equi Connect options (manual IP / toggle)
            CastDeviceRow(
                name = "Equi Connect",
                icon = Icons.Rounded.Devices,
                subtitle = "Manage devices or connect by IP",
                connecting = false,
                connected = false,
                onClick = {
                    haptics.play(Haptic.Tap)
                    onDismiss()
                    AndroidEquiConnect.openSheet()
                },
            )

            if (activeEquiPeerId != null) {
                PipelineRule(Modifier)
                CastActionRow(
                    label = "Switch playback to this phone",
                    onClick = {
                        haptics.play(Haptic.Select)
                        AndroidEquiConnect.switchToThisPhone()
                        onDismiss()
                    },
                )
            } else if (cast.casting) {
                PipelineRule(Modifier)
                CastActionRow(
                    label = stringResource(R.string.cast_stop),
                    onClick = {
                        haptics.play(Haptic.Select)
                        CastController.disconnect(resumeHere = true)
                        onDismiss()
                    },
                )
            }
        }
    }
}

@Composable
private fun CastDeviceRow(
    name: String,
    icon: ImageVector,
    subtitle: String?,
    connecting: Boolean,
    connected: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (pressed) Color.White.copy(alpha = 0.09f) else Color.Transparent)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White.copy(alpha = if (connected) 1f else 0.8f),
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 15.sp,
                    fontWeight = if (connected) FontWeight.W600 else FontWeight.Normal,
                ),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    modifier = Modifier.padding(top = 1.dp),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                    color = Color.White.copy(alpha = 0.6f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        when {
            connecting -> CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                color = Color.White.copy(alpha = 0.8f),
                strokeWidth = 1.75.dp,
            )
            connected -> Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** Shown until the first receiver turns up; it is also what an empty network looks like. */
@Composable
private fun SearchingRow() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(20.dp),
            color = Color.White.copy(alpha = 0.7f),
            strokeWidth = 2.dp,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.cast_searching),
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
            color = Color.White,
        )
        Text(
            text = stringResource(R.string.cast_searching_hint),
            modifier = Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 17.sp),
            color = Color.White.copy(alpha = 0.6f),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

@Composable
private fun CastActionRow(label: String, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (pressed) Color.White.copy(alpha = 0.09f) else Color.Transparent)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 15.sp,
                fontWeight = FontWeight.W600,
            ),
            color = Color(0xFFFF6B63),
        )
    }
}
