package com.devson.nvplayer.feature.vault.api

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable

@Immutable
data class VaultVideoCandidate(
    val uri: String,
    val title: String
)

/**
 * Public boundary contract for the plug-and-play Privacy Vault feature.
 * Implemented by `:feature:vault-impl` when enabled or `:feature:vault-noop` when disabled.
 */
interface VaultFeatureEntry {
    val isEnabled: Boolean
    val requiresAllFilesAccess: Boolean

    fun isVaultMedia(uri: String?, path: String? = null, folderName: String? = null): Boolean

    fun isPinConfigured(context: Context): Boolean

    @Composable
    fun VaultTabScreen(
        onPlayVaultVideo: (uri: Uri, title: String, startPositionMs: Long, isVaultVideo: Boolean) -> Unit,
        onBackClick: () -> Unit
    )

    @Composable
    fun VaultSettingsBottomSheet(
        visible: Boolean,
        onDismiss: () -> Unit
    )

    @Composable
    fun VideoListVaultHost(
        videosToMove: List<VaultVideoCandidate>,
        onClearSelection: () -> Unit,
        onNavigateToVault: () -> Unit
    )
}
