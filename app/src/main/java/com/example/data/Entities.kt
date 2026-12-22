package com.example.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class ContactStatus(val label: String) {
    PENDING("Pending"),
    OPENED("Opened"),
    SENT("Sent"),
    SKIPPED("Skipped"),
    FAILED("Failed")
}

enum class TargetApp(val label: String, val packageName: String?) {
    WHATSAPP("WhatsApp", "com.whatsapp"),
    WHATSAPP_BUSINESS("WhatsApp Business", "com.whatsapp.w4b"),
    BROWSER_OR_ASK("Browser / Ask", null)
}

@Entity(tableName = "contact_groups")
data class ContactGroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "contacts",
    foreignKeys = [
        ForeignKey(
            entity = ContactGroupEntity::class,
            parentColumns = ["id"],
            childColumns = ["groupId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("groupId"), Index("phone")]
)
data class ContactEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String,
    val groupId: Long? = null,
    val status: String = ContactStatus.PENDING.name,
    val notes: String = "",
    val lastUpdated: Long = System.currentTimeMillis()
) {
    val contactStatus: ContactStatus
        get() = ContactStatus.entries.firstOrNull { it.name == status } ?: ContactStatus.PENDING
}

@Entity(tableName = "message_templates")
data class MessageTemplateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val content: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "dispatch_logs")
data class DispatchLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val groupName: String,
    val templateTitle: String,
    val totalCount: Int,
    val sentCount: Int,
    val openedCount: Int,
    val skippedCount: Int,
    val failedCount: Int,
    val startedAt: Long,
    val completedAt: Long = System.currentTimeMillis()
)
