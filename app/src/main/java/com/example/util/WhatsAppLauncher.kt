package com.example.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.example.data.ContactEntity
import com.example.data.TargetApp
import java.net.URLEncoder
import kotlin.random.Random

sealed class LaunchOutcome {
    data class Opened(val appLabel: String) : LaunchOutcome()
    data class Failed(val reason: String) : LaunchOutcome()
}

object WhatsAppLauncher {
    val templateTokens = listOf("{name}", "{first_name}", "{phone}", "{group}")
    private val spintaxRegex = Regex("\\{([^{}]+\\|[^{}]+)\\}")
    private val customTokenRegex = Regex("\\{([a-zA-Z0-9_]+)\\}")

    /**
     * Resolves spintax blocks like `{Namaskar|Hello|Hi}` into one random choice so every
     * recipient receives a slightly varied message (reduces repetitive spam fingerprints).
     */
    fun resolveSpintax(text: String, random: Random = Random.Default): String {
        var result = text
        repeat(3) {
            if (!spintaxRegex.containsMatchIn(result)) return@repeat
            result = spintaxRegex.replace(result) { match ->
                val options = match.groupValues[1].split('|').filter { it.isNotEmpty() }
                if (options.isEmpty()) match.value else options[random.nextInt(options.size)]
            }
        }
        return result
    }

    fun renderTemplate(
        template: String,
        contact: ContactEntity,
        groupName: String?,
        random: Random = Random.Default
    ): String {
        val safeName = contact.name.trim().ifBlank { "there" }
        val firstName = safeName.substringBefore(" ").ifBlank { safeName }
        val safeGroup = groupName?.takeIf { it.isNotBlank() } ?: "our list"
        val extras = ExtraFieldsCodec.decode(contact.extraFields)

        var rendered = resolveSpintax(template, random)
            .replace(Regex("\\{first_name\\}", RegexOption.IGNORE_CASE), firstName)
            .replace(Regex("\\{name\\}", RegexOption.IGNORE_CASE), safeName)
            .replace(Regex("\\{phone\\}", RegexOption.IGNORE_CASE), PhoneFormatter.formatDisplay(contact.phone))
            .replace(Regex("\\{group\\}", RegexOption.IGNORE_CASE), safeGroup)

        if (extras.isNotEmpty()) {
            rendered = customTokenRegex.replace(rendered) { match ->
                val key = match.groupValues[1].lowercase()
                extras[key] ?: match.value
            }
        }
        return rendered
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

    fun shareSampleCsv(context: Context) {
        val sample = buildString {
            appendLine("Name,Phone,City,Notes")
            appendLine("Rahul Patil,+919876543210,Pune,Regular customer")
            appendLine("Sneha Kulkarni,+919822334455,Mumbai,VIP inquiry")
            appendLine("Amit Deshmukh,+919765432109,Nashik,Follow up")
        }
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_SUBJECT, "wavesend_sample_contacts.csv")
            putExtra(Intent.EXTRA_TEXT, sample)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(Intent.createChooser(shareIntent, "Share sample Excel/CSV template").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }
    }
}
