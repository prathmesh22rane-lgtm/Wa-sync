package com.example.data

import com.example.util.ExtraFieldsCodec
import com.example.util.ImportedContactRow
import com.example.util.PhoneFormatter
import kotlinx.coroutines.flow.Flow

class WaveSendRepository(
    private val groupDao: GroupDao,
    private val contactDao: ContactDao,
    private val templateDao: TemplateDao,
    private val dispatchLogDao: DispatchLogDao,
    private val scheduledCampaignDao: ScheduledCampaignDao
) {
    val groups: Flow<List<ContactGroupEntity>> = groupDao.observeAll()
    val contacts: Flow<List<ContactEntity>> = contactDao.observeAll()
    val templates: Flow<List<MessageTemplateEntity>> = templateDao.observeAll()
    val dispatchLogs: Flow<List<DispatchLogEntity>> = dispatchLogDao.observeAll()
    val scheduledCampaigns: Flow<List<ScheduledCampaignEntity>> = scheduledCampaignDao.observeAll()

    suspend fun createGroup(name: String): Long {
        val trimmed = name.trim()
        val existing = groupDao.findByName(trimmed)
        if (existing != null) return existing.id
        return groupDao.insert(ContactGroupEntity(name = trimmed))
    }

    suspend fun renameGroup(group: ContactGroupEntity, newName: String) {
        groupDao.update(group.copy(name = newName.trim()))
    }

    suspend fun deleteGroup(group: ContactGroupEntity) {
        groupDao.delete(group)
    }

    suspend fun upsertContact(contact: ContactEntity): Long {
        val normalized = contact.copy(
            name = contact.name.trim(),
            phone = PhoneFormatter.normalizeForStorage(contact.phone),
            notes = contact.notes.trim(),
            lastUpdated = System.currentTimeMillis()
        )
        return if (normalized.id == 0L) {
            contactDao.insert(normalized)
        } else {
            contactDao.update(normalized)
            normalized.id
        }
    }

    suspend fun updateContactStatus(contactId: Long, status: ContactStatus) {
        contactDao.updateStatus(contactId, status.name)
    }

    suspend fun resetStatusesForScope(groupId: Long?) {
        contactDao.resetStatusesForScope(groupId)
    }

    suspend fun deleteContact(contact: ContactEntity) {
        contactDao.delete(contact)
    }

    suspend fun deleteAllContacts() {
        contactDao.deleteAll()
    }

    suspend fun importContactRows(
        rows: List<ImportedContactRow>,
        targetGroupId: Long?,
        defaultCountryCode: String
    ): Pair<Int, Int> {
        val existingDigits = contactDao.getAllPhones()
            .map { PhoneFormatter.digitsOnly(it) }
            .toMutableSet()

        val toInsert = mutableListOf<ContactEntity>()
        var duplicates = 0

        for (row in rows) {
            val normalized = PhoneFormatter.normalizeWithCountryCode(row.phone, defaultCountryCode)
            val digits = PhoneFormatter.digitsOnly(normalized)
            if (digits.length < 7) continue
            if (!existingDigits.add(digits)) {
                duplicates++
                continue
            }
            toInsert.add(
                ContactEntity(
                    name = row.name.trim().ifBlank { PhoneFormatter.formatDisplay(normalized) },
                    phone = normalized,
                    groupId = targetGroupId,
                    notes = row.notes.trim(),
                    extraFields = ExtraFieldsCodec.encode(row.extraFields),
                    status = ContactStatus.PENDING.name
                )
            )
        }

        if (toInsert.isNotEmpty()) {
            contactDao.insertAll(toInsert)
        }
        return toInsert.size to duplicates
    }

    suspend fun upsertTemplate(template: MessageTemplateEntity): Long {
        val now = System.currentTimeMillis()
        val clean = template.copy(
            title = template.title.trim(),
            content = template.content.trim(),
            updatedAt = now,
            createdAt = if (template.id == 0L) now else template.createdAt
        )
        return if (clean.id == 0L) {
            templateDao.insert(clean)
        } else {
            templateDao.update(clean)
            clean.id
        }
    }

    suspend fun deleteTemplate(template: MessageTemplateEntity) {
        templateDao.delete(template)
    }

    suspend fun recordDispatchLog(log: DispatchLogEntity) {
        dispatchLogDao.insert(log)
    }

    suspend fun clearDispatchLogs() {
        dispatchLogDao.clearAll()
    }

    // ---- Scheduled Campaigns ----

    suspend fun upsertCampaign(campaign: ScheduledCampaignEntity): Long {
        return if (campaign.id == 0L) {
            scheduledCampaignDao.insert(campaign)
        } else {
            scheduledCampaignDao.update(campaign)
            campaign.id
        }
    }

    suspend fun getCampaignById(id: Long): ScheduledCampaignEntity? =
        scheduledCampaignDao.getById(id)

    suspend fun getEnabledCampaigns(): List<ScheduledCampaignEntity> =
        scheduledCampaignDao.getAllEnabled()

    suspend fun deleteCampaign(campaign: ScheduledCampaignEntity) {
        scheduledCampaignDao.delete(campaign)
    }
}
