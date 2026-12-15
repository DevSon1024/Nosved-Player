package com.devson.nvplayer.feature.vault.api

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import java.util.ServiceLoader

/**
 * Service-locator resolving the active [VaultFeatureEntry] implementation
 * supplied by either `:feature:vault-impl` or `:feature:vault-noop`.
 */
object VaultFeatureProvider {
    private val entry: VaultFeatureEntry by lazy {
        ServiceLoader.load(VaultFeatureEntry::class.java, VaultFeatureEntry::class.java.classLoader)
            .firstOrNull()
            ?: FallbackNoOpVaultFeatureEntry
    }

    fun get(): VaultFeatureEntry = entry
}

private object FallbackNoOpVaultFeatureEntry : VaultFeatureEntry {
    override val isEnabled: Boolean = false
    override val requiresAllFilesAccess: Boolean = false

    override fun isVaultMedia(uri: String?, path: String?, folderName: String?): Boolean = false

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
