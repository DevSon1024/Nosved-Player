package com.devson.nvplayer.feature.vault.impl

import android.app.Application
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.devson.nvplayer.feature.vault.api.VaultFeatureEntry
import com.devson.nvplayer.feature.vault.api.VaultVideoCandidate
import com.devson.nvplayer.feature.vault.impl.data.database.VaultDatabase
import com.devson.nvplayer.feature.vault.impl.data.security.VaultFileManager
import com.devson.nvplayer.feature.vault.impl.data.security.VaultSecurityManager
import com.devson.nvplayer.feature.vault.impl.ui.screen.settings.VaultSettingsBottomSheet as ImplVaultSettingsBottomSheet
import com.devson.nvplayer.feature.vault.impl.ui.screen.vault.VaultScreen
import com.devson.nvplayer.feature.vault.impl.viewmodel.VaultAuthViewModel
import com.devson.nvplayer.feature.vault.impl.viewmodel.VaultGalleryViewModel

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

    override fun isPinConfigured(context: Context): Boolean {
        return VaultSecurityManager(context.applicationContext).isPinSet()
    }

    @Composable
    override fun VaultTabScreen(
        onPlayVaultVideo: (uri: Uri, title: String, startPositionMs: Long, isVaultVideo: Boolean) -> Unit,
        onBackClick: () -> Unit
    ) {
        val context = LocalContext.current
        val application = context.applicationContext as Application
        val database = remember { VaultDatabase.getDatabase(application) }
        val securityManager = remember { VaultSecurityManager(application) }
        val fileManager = remember { VaultFileManager(application, database.vaultDao()) }

        val authViewModel: VaultAuthViewModel = viewModel(
            factory = VaultAuthViewModel.Factory(
                application = application,
                securityManager = securityManager,
                vaultFileManager = fileManager
            )
        )
        val galleryViewModel: VaultGalleryViewModel = viewModel(
            factory = VaultGalleryViewModel.Factory(
                application = application,
                vaultDao = database.vaultDao(),
                vaultFileManager = fileManager,
                vaultSecurityManager = securityManager
            )
        )

        VaultScreen(
            authViewModel = authViewModel,
            galleryViewModel = galleryViewModel,
            onPlayMedia = { vaultEntity, _, item ->
                onPlayVaultVideo(item.uri, item.title, vaultEntity.lastPlaybackPosition, true)
            }
        )
    }

    @Composable
    override fun VaultSettingsBottomSheet(
        visible: Boolean,
        onDismiss: () -> Unit
    ) {
        if (!visible) return
        val context = LocalContext.current
        val application = context.applicationContext as Application
        val database = remember { VaultDatabase.getDatabase(application) }
        val securityManager = remember { VaultSecurityManager(application) }
        val fileManager = remember { VaultFileManager(application, database.vaultDao()) }

        val authViewModel: VaultAuthViewModel = viewModel(
            factory = VaultAuthViewModel.Factory(
                application = application,
                securityManager = securityManager,
                vaultFileManager = fileManager
            )
        )

        ImplVaultSettingsBottomSheet(
            onDismissRequest = onDismiss,
            securityManager = securityManager,
            onRequestVaultReset = {
                authViewModel.requestVaultReset()
                onDismiss()
            }
        )
    }

    @Composable
    override fun VideoListVaultHost(
        videosToMove: List<VaultVideoCandidate>,
        onClearSelection: () -> Unit,
        onNavigateToVault: () -> Unit
    ) {
        val context = LocalContext.current
        val application = context.applicationContext as Application
        val database = remember { VaultDatabase.getDatabase(application) }
        val securityManager = remember { VaultSecurityManager(application) }
        val fileManager = remember { VaultFileManager(application, database.vaultDao()) }

        val galleryViewModel: VaultGalleryViewModel = viewModel(
            factory = VaultGalleryViewModel.Factory(
                application = application,
                vaultDao = database.vaultDao(),
                vaultFileManager = fileManager,
                vaultSecurityManager = securityManager
            )
        )

        val pendingIntentSender by galleryViewModel.pendingIntentSender.collectAsStateWithLifecycle()
        val intentSenderLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.StartIntentSenderForResult()
        ) {
            galleryViewModel.clearPendingIntentSender()
        }
        LaunchedEffect(pendingIntentSender) {
            pendingIntentSender?.let { sender ->
                intentSenderLauncher.launch(
                    IntentSenderRequest.Builder(sender).build()
                )
            }
        }

        val statusMessage by galleryViewModel.statusMessage.collectAsStateWithLifecycle()
        LaunchedEffect(statusMessage) {
            statusMessage?.let { msg ->
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                galleryViewModel.clearStatusMessage()
            }
        }

        if (videosToMove.isEmpty()) return

        val isPinSet = remember(videosToMove) { securityManager.isPinSet() }
        if (!isPinSet) {
            AlertDialog(
                onDismissRequest = onClearSelection,
                title = {
                    Text(
                        text = "Vault Not Set Up",
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Text(
                        text = "A PIN has not been created for your Vault yet. Set up your Vault security first to lock videos.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            onClearSelection()
                            onNavigateToVault()
                        }
                    ) {
                        Text("Set Up Vault")
                    }
                },
                dismissButton = {
                    TextButton(onClick = onClearSelection) {
                        Text("Cancel")
                    }
                }
            )
        } else {
            val count = videosToMove.size
            AlertDialog(
                onDismissRequest = onClearSelection,
                title = {
                    Text(
                        text = if (count == 1) "Move to Vault?" else "Move $count Videos to Vault?",
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Text(
                        text = if (count == 1) {
                            "This video will be encrypted and moved into your private vault. It will no longer appear in your public gallery."
                        } else {
                            "These $count videos will be encrypted and moved into your private vault. They will no longer appear in your public gallery."
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val uris = videosToMove.map { Uri.parse(it.uri) }
                            val titles = videosToMove.map { it.title }
                            onClearSelection()
                            galleryViewModel.importVideos(uris, titles)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Text("Move to Vault")
                    }
                },
                dismissButton = {
                    TextButton(onClick = onClearSelection) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}
