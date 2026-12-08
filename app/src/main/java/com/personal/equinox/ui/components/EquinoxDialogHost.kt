package com.personal.equinox.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.personal.equinox.R
import com.personal.equinox.auth.DiscordLoginScreen
import com.personal.equinox.auth.GoogleAccountSession
import com.personal.equinox.auth.YouTubeProfile
import com.personal.equinox.data.model.DetailPage
import com.personal.equinox.data.settings.AppSettings
import com.personal.equinox.data.settings.SongSort
import com.personal.equinox.ui.screens.DiscordDialog
import com.personal.equinox.ui.screens.DiscordDialogHost
import dev.chrisbanes.haze.HazeState

/**
 * Dedicated root dialog and overlay host for Equinox.
 * Decouples all modal alert lifecycle and scrim handling from MainActivity.
 */
@Composable
fun EquinoxDialogHost(
    hazeState: HazeState,
    showLyricsSources: Boolean,
    onDismissLyricsSources: () -> Unit,
    songSortMenuOpen: Boolean,
    songSort: SongSort,
    detail: DetailPage?,
    onDismissSongSort: () -> Unit,
    showAccountSelector: Boolean,
    googleAccounts: List<GoogleAccountSession>,
    activeAccountId: String?,
    activeProfileId: String?,
    onSelectProfile: (GoogleAccountSession, YouTubeProfile) -> Unit,
    onAddAccount: () -> Unit,
    onRemoveAccount: (GoogleAccountSession) -> Unit,
    onOpenSettings: () -> Unit,
    onDismissAccountSelector: () -> Unit,
    showAppLanguage: Boolean,
    onDismissAppLanguage: () -> Unit,
    showDiscordLogin: Boolean,
    onDismissDiscordLogin: () -> Unit,
    discordDialog: DiscordDialog?,
    onDismissDiscordDialog: () -> Unit,
) {
    if (showLyricsSources) {
        BackHandler(onBack = onDismissLyricsSources)
        LyricsSourcesDialog(
            hazeState = hazeState,
            onDismiss = onDismissLyricsSources,
        )
    }

    if (songSortMenuOpen) {
        BackHandler(onBack = onDismissSongSort)
        FrostedSortMenu(
            hazeState = hazeState,
            selected = songSort,
            onSelect = { option ->
                detail?.browseId?.let { AppSettings.setDetailSongSort(it, option) }
                onDismissSongSort()
            },
            onFlipDateDirection = {
                detail?.browseId?.let { browseId ->
                    val next = when (songSort) {
                        SongSort.DATE_ADDED_DESC -> SongSort.DATE_ADDED_ASC
                        SongSort.DATE_ADDED_ASC -> SongSort.DATE_ADDED_DESC
                        else -> SongSort.DATE_ADDED_DESC
                    }
                    AppSettings.setDetailSongSort(browseId, next)
                }
            },
            onDismiss = onDismissSongSort,
        )
    }

    if (showAccountSelector) {
        BackHandler(onBack = onDismissAccountSelector)
        AccountProfileSelector(
            accounts = googleAccounts,
            activeAccountId = activeAccountId,
            activeProfileId = activeProfileId,
            hazeState = hazeState,
            onSelect = onSelectProfile,
            onAddAccount = onAddAccount,
            onRemoveAccount = onRemoveAccount,
            onOpenSettings = onOpenSettings,
            onDismiss = onDismissAccountSelector,
        )
    }

    if (showAppLanguage) {
        BackHandler(onBack = onDismissAppLanguage)
        AppLanguageDialog(
            hazeState = hazeState,
            onDismiss = onDismissAppLanguage,
        )
    }

    if (showDiscordLogin) {
        BackHandler(onBack = onDismissDiscordLogin)
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onDismissDiscordLogin) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.close),
                            tint = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    Text(
                        "Sign in to Discord",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
                DiscordLoginScreen(
                    onTokenCaptured = { token ->
                        AppSettings.setDiscordToken(token)
                        onDismissDiscordLogin()
                    },
                )
            }
        }
    }

    discordDialog?.let { which ->
        DiscordDialogHost(
            which = which,
            hazeState = hazeState,
            onDismiss = onDismissDiscordDialog,
        )
    }
}
