package com.devson.nvplayer.util

import android.content.Context
import android.net.Uri
import android.os.Build
import java.io.File

/**
 * Validates incoming URIs from external ACTION_VIEW / ACTION_SEND intents
 * to prevent local private-file disclosure or self-FileProvider abuse.
 */
object IntentUriSanitizer {

    private val ALLOWED_NETWORK_SCHEMES = setOf("http", "https", "rtsp", "rtmp", "mms", "udp")

    fun isSafeIncomingUri(context: Context, uri: Uri?): Boolean {
        if (uri == null) return false
        val scheme = uri.scheme?.lowercase()

        if (scheme in ALLOWED_NETWORK_SCHEMES) {
            return true
        }

        if (scheme == "content") {
            val authority = uri.authority?.lowercase() ?: return false
            val ownAuthority = "${context.packageName}.fileprovider".lowercase()
            return authority != ownAuthority
        }

        if (scheme == "file" || scheme == null) {
            val rawPath = uri.path ?: return false
            return !isInsidePrivateAppDir(context, rawPath)
        }

        return false
    }

    private fun isInsidePrivateAppDir(context: Context, rawPath: String): Boolean {
        val canonicalPath = runCatching { File(rawPath).canonicalPath }.getOrNull() ?: return true
        val pkg = context.packageName

        val dataDirPath = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching { context.dataDir.canonicalPath }.getOrNull()
        } else {
            runCatching { context.filesDir.parentFile?.canonicalPath }.getOrNull()
        }

        if (dataDirPath != null && (canonicalPath == dataDirPath || canonicalPath.startsWith("$dataDirPath/"))) {
            return true
        }

        val legacyPrefix = "/data/data/$pkg"
        if (canonicalPath == legacyPrefix || canonicalPath.startsWith("$legacyPrefix/")) {
            return true
        }

        val multiUserRegex = Regex("^/data/(?:user|user_de)/[0-9]+/$pkg(?:/.*)?$")
        if (multiUserRegex.matches(canonicalPath)) {
            return true
        }

        return false
    }
}
