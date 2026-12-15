package com.devson.nvplayer.feature.vault.impl

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import com.devson.nvplayer.feature.vault.api.VaultFeatureEntry
import com.devson.nvplayer.feature.vault.api.VaultVideoCandidate

/**
 * Real Privacy Vault feature entry.
 * Full Vault implementation, VaultDatabase, and UI will be migrated into this module in Step 2.
 */
class RealVaultFeatureEntry : VaultFeatureEntry {
    override val isEnabled: Boolean = true
    override val requiresAllFilesAccess: Boolean = true

    override fun isVaultMedia(uri: String?, path: String?, folderName: String?): Boolean {
        if (folderName.equals("Vault", ignoreCase = true)) return true
        val u = uri.orEmpty()
        val p = path.orEmpty()
        return u.contains(".vault_secure_media") ||
            u.contains("vault_playback") ||
            u.contains("playback_") ||
            p.contains(".vault_secure_media") ||
            p.contains("vault_playback") ||
            p.contains("playback_")
    }

    override fun isPinConfigured(context: Context): Boolean = false

    @Composable
    override fun VaultTabScreen(
        onPlayVaultVideo: (uri: Uri, title: String, startPositionMs: Long, isVaultVideo: Boolean) -> Unit,
        onBackClick: () -> Unit
    ) = Unit

    @Composable
    override fun VaultSettingsBottomSheet(
        visible: Boolean,
        onDismiss: () -> Unit
    ) = Unit

    @Composable
    override fun VideoListVaultHost(
        videosToMove: List<VaultVideoCandidate>,
        onClearSelection: () -> Unit,
        onNavigateToVault: () -> Unit
    ) = Unit
}
