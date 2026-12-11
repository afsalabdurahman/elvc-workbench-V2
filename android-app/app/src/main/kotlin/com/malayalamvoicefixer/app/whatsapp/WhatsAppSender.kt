package com.malayalamvoicefixer.app.whatsapp

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import java.io.File

enum class ShareTarget {
    WHATSAPP,
    WHATSAPP_BUSINESS,
    SYSTEM_CHOOSER,
}

object WhatsAppSender {
    private const val WHATSAPP_PACKAGE = "com.whatsapp"
    private const val WHATSAPP_BUSINESS_PACKAGE = "com.whatsapp.w4b"

    fun resolveInstalledWhatsAppPackage(context: Context): String? {
        val pm = context.packageManager
        for (pkg in listOf(WHATSAPP_PACKAGE, WHATSAPP_BUSINESS_PACKAGE)) {
            if (isPackageInstalled(pm, pkg)) return pkg
        }
        return null
    }

    fun sendAudioToWhatsApp(context: Context, audioFile: File): ShareTarget {
        val authority = "${context.packageName}.fileprovider"
        val contentUri = FileProvider.getUriForFile(context, authority, audioFile)
        val mimeType = when (audioFile.extension.lowercase()) {
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "ogg", "opus" -> "audio/ogg"
            "wav" -> "audio/wav"
            else -> "audio/*"
        }

        val whatsAppPkg = resolveInstalledWhatsAppPackage(context)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, contentUri)
            clipData = ClipData.newRawUri("Malayalam Voice", contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (whatsAppPkg != null) {
                setPackage(whatsAppPkg)
            }
        }

        return if (whatsAppPkg != null) {
            sendIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(sendIntent)
            if (whatsAppPkg == WHATSAPP_BUSINESS_PACKAGE) {
                ShareTarget.WHATSAPP_BUSINESS
            } else {
                ShareTarget.WHATSAPP
            }
        } else {
            val chooser = Intent.createChooser(sendIntent, "Send Malayalam voice to WhatsApp").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(chooser)
            ShareTarget.SYSTEM_CHOOSER
        }
    }

    private fun isPackageInstalled(pm: PackageManager, packageName: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }
}
