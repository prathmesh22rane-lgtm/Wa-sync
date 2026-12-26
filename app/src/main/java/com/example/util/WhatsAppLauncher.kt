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

    fun normalizePhoneForWhatsApp(phone: String, defaultCountryCode: String = "+91"): String {
        val normalized = PhoneFormatter.normalizeWithCountryCode(phone, defaultCountryCode)
        return PhoneFormatter.digitsOnly(normalized)
    }

    fun encodeMessage(message: String): String {
        return URLEncoder.encode(message, "UTF-8").replace("+", "%20")
    }

    fun buildWhatsAppUri(
        phone: String,
        message: String,
        defaultCountryCode: String = "+91",
        useDirectScheme: Boolean = false
    ): Uri {
        val digits = normalizePhoneForWhatsApp(phone, defaultCountryCode)
        val encoded = encodeMessage(message)
        val base = if (useDirectScheme) "whatsapp://send" else "https://api.whatsapp.com/send"
        return Uri.parse("$base?phone=$digits&text=$encoded")
    }

    fun launchChat(
        context: Context,
        phone: String,
        message: String,
        preferredApp: TargetApp,
        defaultCountryCode: String = "+91"
    ): LaunchOutcome {
        val digits = normalizePhoneForWhatsApp(phone, defaultCountryCode)
        if (digits.length < 7) {
            return LaunchOutcome.Failed("Invalid phone number.")
        }

        val targetPackage = preferredApp.packageName?.takeIf { isPackageInstalled(context, it) }
        val httpsUri = buildWhatsAppUri(phone, message, defaultCountryCode, useDirectScheme = false)
        val directUri = buildWhatsAppUri(phone, message, defaultCountryCode, useDirectScheme = true)

        val candidates = buildList {
            if (targetPackage != null) {
                add(
                    Intent(Intent.ACTION_VIEW, directUri).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        setPackage(targetPackage)
                    }
                )
                add(
                    Intent(Intent.ACTION_VIEW, httpsUri).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        setPackage(targetPackage)
                    }
                )
            }
            add(
                Intent(Intent.ACTION_VIEW, httpsUri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }

        for (intent in candidates) {
            try {
                context.startActivity(intent)
                val label = when (intent.`package`) {
                    TargetApp.WHATSAPP.packageName -> TargetApp.WHATSAPP.label
                    TargetApp.WHATSAPP_BUSINESS.packageName -> TargetApp.WHATSAPP_BUSINESS.label
                    else -> "WhatsApp / Link"
                }
                return LaunchOutcome.Opened(label)
            } catch (_: Exception) {
                // try next candidate
            }
        }
        return LaunchOutcome.Failed("No compatible app found to open this WhatsApp link.")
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
