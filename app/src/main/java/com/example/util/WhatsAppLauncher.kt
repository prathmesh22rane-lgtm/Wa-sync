package com.example.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.example.data.ContactEntity
import com.example.data.TargetApp
import java.net.URLEncoder

sealed class LaunchOutcome {
    data class Opened(val appLabel: String) : LaunchOutcome()
    data class Failed(val reason: String) : LaunchOutcome()
}

object WhatsAppLauncher {
    val templateTokens = listOf("{name}", "{first_name}", "{phone}", "{group}")

    fun renderTemplate(
        template: String,
        contact: ContactEntity,
        groupName: String?
    ): String {
        val safeName = contact.name.trim().ifBlank { "there" }
        val firstName = safeName.substringBefore(" ").ifBlank { safeName }
        val safeGroup = groupName?.takeIf { it.isNotBlank() } ?: "our list"
        return template
            .replace(Regex("\\{first_name\\}", RegexOption.IGNORE_CASE), firstName)
            .replace(Regex("\\{name\\}", RegexOption.IGNORE_CASE), safeName)
            .replace(Regex("\\{phone\\}", RegexOption.IGNORE_CASE), PhoneFormatter.formatDisplay(contact.phone))
            .replace(Regex("\\{group\\}", RegexOption.IGNORE_CASE), safeGroup)
    }

    fun isPackageInstalled(context: Context, packageName: String): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
            true
        }.getOrDefault(false)
    }

    fun buildWhatsAppUri(phone: String, message: String): Uri {
        val digits = PhoneFormatter.digitsOnly(phone)
        val encoded = URLEncoder.encode(message, "UTF-8")
        return Uri.parse("https://api.whatsapp.com/send?phone=$digits&text=$encoded")
    }

    fun launchChat(
        context: Context,
        phone: String,
        message: String,
        preferredApp: TargetApp
    ): LaunchOutcome {
        val digits = PhoneFormatter.digitsOnly(phone)
        if (digits.length < 7) {
            return LaunchOutcome.Failed("Invalid phone number.")
        }

        val uri = buildWhatsAppUri(phone, message)
        val targetPackage = preferredApp.packageName?.takeIf { isPackageInstalled(context, it) }

        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (targetPackage != null) {
                setPackage(targetPackage)
            }
        }

        return try {
            context.startActivity(intent)
            val label = when (targetPackage) {
                TargetApp.WHATSAPP.packageName -> TargetApp.WHATSAPP.label
                TargetApp.WHATSAPP_BUSINESS.packageName -> TargetApp.WHATSAPP_BUSINESS.label
                else -> "WhatsApp link"
            }
            LaunchOutcome.Opened(label)
        } catch (_: Exception) {
            // Fallback to generic handler without package pin
            try {
                val fallback = Intent(Intent.ACTION_VIEW, uri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
                LaunchOutcome.Opened("Browser / Link")
            } catch (_: Exception) {
                LaunchOutcome.Failed("No compatible app found to open this WhatsApp link.")
            }
        }
    }
}
