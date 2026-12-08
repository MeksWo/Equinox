package com.personal.equinox.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.personal.equinox.R
import com.personal.equinox.data.AppUpdateChecker
import com.personal.equinox.data.AppUpdateInfo
import com.personal.equinox.data.UpdateState
import java.util.Locale

/**
 * Equinox Smoked Obsidian update dialog offering both install flows:
 * Option A (in-app download + FileProvider install) and Option B (browser download).
 */
@Composable
fun AppUpdateDialog(
    state: UpdateState,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val shape = remember { RoundedCornerShape(ALERT_CORNER) }
    val surface = MaterialTheme.colorScheme.surface
    val accent = MaterialTheme.colorScheme.primary
    val secondarySurface = MaterialTheme.colorScheme.surfaceVariant

    Dialog(
        onDismissRequest = {
            if (state !is UpdateState.Downloading) onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .widthIn(min = ALERT_WIDTH, max = 360.dp)
                .clip(shape)
                .background(surface)
                .border(0.6.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f), shape)
                .padding(top = 20.dp, bottom = 12.dp),
        ) {
            when (state) {
                is UpdateState.Checking -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            strokeWidth = 2.5.dp,
                            color = accent,
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = stringResource(R.string.update_checking),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                is UpdateState.UpToDate -> {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        UpdateDialogHeader(
                            title = stringResource(R.string.update_up_to_date_title),
                            subtitle = stringResource(R.string.update_up_to_date_body, "v${state.currentVersion}"),
                            accent = accent,
                        )
                        Spacer(Modifier.height(14.dp))
                        AlertAction(
                            label = stringResource(R.string.close),
                            emphasised = true,
                            onClick = onDismiss,
                        )
                    }
                }

                is UpdateState.Error -> {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        UpdateDialogHeader(
                            title = stringResource(R.string.software_update),
                            subtitle = state.message,
                            accent = accent,
                        )
                        Spacer(Modifier.height(12.dp))
                        if (state.info != null) {
                            AlertAction(
                                label = stringResource(R.string.update_install_in_app),
                                emphasised = true,
                                onClick = { AppUpdateChecker.downloadAndInstall(context, state.info) },
                            )
                            SecondarySquircleAction(
                                label = stringResource(R.string.update_download_browser),
                                background = secondarySurface,
                                onClick = { AppUpdateChecker.openInBrowser(context, state.info) },
                            )
                        } else {
                            AlertAction(
                                label = stringResource(R.string.retry),
                                emphasised = true,
                                onClick = {
                                    AppUpdateChecker.checkInBackground(context, force = true, openDialogOnResult = true)
                                },
                            )
                        }
                        AlertAction(
                            label = stringResource(R.string.close),
                            emphasised = false,
                            onClick = onDismiss,
                        )
                    }
                }

                is UpdateState.Available -> {
                    UpdateAvailableBody(
                        info = state.info,
                        accent = accent,
                        secondarySurface = secondarySurface,
                        onInstallInApp = { AppUpdateChecker.downloadAndInstall(context, state.info) },
                        onDownloadBrowser = { AppUpdateChecker.openInBrowser(context, state.info) },
                        onOpenReleasePage = {
                            AppUpdateChecker.openInBrowser(context, state.info, preferReleasePage = true)
                        },
                        onSkip = { AppUpdateChecker.skipVersion(state.info.version) },
                        onLater = onDismiss,
                    )
                }

                is UpdateState.Downloading -> {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        UpdateDialogHeader(
                            title = stringResource(R.string.update_downloading_title, "v${state.info.version}"),
                            subtitle = formatTransferProgress(state.downloadedBytes, state.totalBytes),
                            accent = accent,
                        )
                        Spacer(Modifier.height(14.dp))
                        if (state.totalBytes > 0L) {
                            LinearProgressIndicator(
                                progress = { state.progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = accent,
                                trackColor = secondarySurface,
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = accent,
                                trackColor = secondarySurface,
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        AlertAction(
                            label = stringResource(R.string.cancel),
                            emphasised = false,
                            destructive = true,
                            onClick = { AppUpdateChecker.cancelDownload() },
                        )
                    }
                }

                is UpdateState.ReadyToInstall -> {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        UpdateDialogHeader(
                            title = stringResource(R.string.software_update),
                            subtitle = stringResource(R.string.update_ready_body, "v${state.info.version}"),
                            accent = accent,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.update_unknown_sources_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp),
                        )
                        Spacer(Modifier.height(14.dp))
                        AlertAction(
                            label = stringResource(R.string.install_now),
                            emphasised = true,
                            onClick = { AppUpdateChecker.launchInstaller(context, state.apkFile) },
                        )
                        SecondarySquircleAction(
                            label = stringResource(R.string.update_download_browser),
                            background = secondarySurface,
                            onClick = { AppUpdateChecker.openInBrowser(context, state.info) },
                        )
                        AlertAction(
                            label = stringResource(R.string.update_later),
                            emphasised = false,
                            onClick = onDismiss,
                        )
                    }
                }

                UpdateState.Idle -> onDismiss()
            }
        }
    }
}

@Composable
private fun UpdateAvailableBody(
    info: AppUpdateInfo,
    accent: Color,
    secondarySurface: Color,
    onInstallInApp: () -> Unit,
    onDownloadBrowser: () -> Unit,
    onOpenReleasePage: () -> Unit,
    onSkip: () -> Unit,
    onLater: () -> Unit,
) {
    val sizeText = if (info.apkSizeBytes > 0L) {
        String.format(Locale.US, "%.1f MB", info.apkSizeBytes / (1024f * 1024f))
    } else {
        null
    }
    val packageMeta = listOfNotNull(info.apkName, sizeText).joinToString(" · ")
    val cleanedNotes = remember(info.releaseNotes) { formatReleaseNotes(info.releaseNotes) }

    Column(modifier = Modifier.fillMaxWidth()) {
        UpdateDialogHeader(
            title = "Equinox v${info.version}",
            subtitle = packageMeta.ifBlank { stringResource(R.string.update_ready_body, "v${info.version}") },
            accent = accent,
        )
        if (cleanedNotes.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .heightIn(max = 200.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(secondarySurface.copy(alpha = 0.65f))
                    .padding(12.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = cleanedNotes,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.90f),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        // Option A: In-app download + FileProvider install
        AlertAction(
            label = stringResource(R.string.update_install_in_app),
            emphasised = true,
            onClick = onInstallInApp,
        )
        // Option B: Direct browser download
        SecondarySquircleAction(
            label = stringResource(R.string.update_download_browser),
            background = secondarySurface,
            onClick = onDownloadBrowser,
        )
        Text(
            text = stringResource(R.string.update_view_on_github),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenReleasePage)
                .padding(vertical = 6.dp),
        )
        AlertRule(Modifier.padding(top = 4.dp, bottom = 4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(modifier = Modifier.weight(1f)) {
                AlertAction(
                    label = stringResource(R.string.update_skip_version),
                    emphasised = false,
                    onClick = onSkip,
                )
            }
            Spacer(Modifier.width(4.dp))
            Box(modifier = Modifier.weight(1f)) {
                AlertAction(
                    label = stringResource(R.string.update_later),
                    emphasised = false,
                    onClick = onLater,
                )
            }
        }
    }
}

@Composable
private fun UpdateDialogHeader(
    title: String,
    subtitle: String,
    accent: Color,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(8.dp))
        // Signature Equinox Eclipse Horizon rule
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp),
        ) {
            val r = 3.dp.toPx()
            val cy = size.height / 2f
            drawCircle(
                color = accent,
                radius = r,
                center = Offset(r + 1.dp.toPx(), cy),
                style = Stroke(width = 1.4.dp.toPx()),
            )
            val startX = r * 2f + 8.dp.toPx()
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(accent.copy(alpha = 0.50f), Color.Transparent),
                    startX = startX,
                    endX = size.width * 0.72f,
                ),
                start = Offset(startX, cy),
                end = Offset(size.width * 0.72f, cy),
                strokeWidth = 1.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SecondarySquircleAction(
    label: String,
    background: Color,
    onClick: () -> Unit,
) {
    val shape = remember { RoundedCornerShape(12.dp) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .height(ACTION_HEIGHT)
            .clip(shape)
            .background(background)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 15.sp,
                fontWeight = FontWeight.W600,
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun formatTransferProgress(downloaded: Long, total: Long): String {
    val downMb = downloaded / (1024f * 1024f)
    return if (total > 0L) {
        val totalMb = total / (1024f * 1024f)
        val pct = ((downloaded * 100L) / total).coerceIn(0L, 100L)
        String.format(Locale.US, "%.1f / %.1f MB (%d%%)", downMb, totalMb, pct)
    } else {
        String.format(Locale.US, "%.1f MB", downMb)
    }
}

private fun formatReleaseNotes(raw: String): String = raw
    .lineSequence()
    .map { line ->
        line.trim()
            .replace(Regex("^#{1,6}\\s*"), "")
            .replace("**", "")
            .replace("`", "")
    }
    .filter { it.isNotEmpty() }
    .joinToString("\n")
