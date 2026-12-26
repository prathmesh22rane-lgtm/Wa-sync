package com.example.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface GroupDao {
    @Query("SELECT * FROM contact_groups ORDER BY name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<ContactGroupEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(group: ContactGroupEntity): Long

    @Update
    suspend fun update(group: ContactGroupEntity)

    @Delete
    suspend fun delete(group: ContactGroupEntity)

    @Query("SELECT * FROM contact_groups WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun findByName(name: String): ContactGroupEntity?
}

@Dao
interface ContactDao {
    @Query("SELECT * FROM contacts ORDER BY id ASC")
    fun observeAll(): Flow<List<ContactEntity>>

    @Query("SELECT phone FROM contacts")
    suspend fun getAllPhones(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(contact: ContactEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(contacts: List<ContactEntity>): List<Long>

    @Update
    suspend fun update(contact: ContactEntity)

    @Query("UPDATE contacts SET status = :status, lastUpdated = :timestamp WHERE id = :contactId")
    suspend fun updateStatus(contactId: Long, status: String, timestamp: Long = System.currentTimeMillis())

    @Query(
        "UPDATE contacts SET status = :status, lastUpdated = :timestamp " +
            "WHERE (:groupId IS NULL OR groupId = :groupId) AND status != :excludedStatus"
    )
    suspend fun resetStatusesForScope(
        groupId: Long?,
        status: String = ContactStatus.PENDING.name,
        excludedStatus: String = ContactStatus.OPTED_OUT.name,
        timestamp: Long = System.currentTimeMillis()
    )

    @Delete
    suspend fun delete(contact: ContactEntity)

    @Query("DELETE FROM contacts WHERE groupId = :groupId")
    suspend fun deleteByGroup(groupId: Long)

    @Query("DELETE FROM contacts")
    suspend fun deleteAll()
}

@Dao
interface TemplateDao {
    @Query("SELECT * FROM message_templates ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<MessageTemplateEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(template: MessageTemplateEntity): Long

    @Update
    suspend fun update(template: MessageTemplateEntity)

    @Delete
    suspend fun delete(template: MessageTemplateEntity)
}

@Dao
interface DispatchLogDao {
    @Query("SELECT * FROM dispatch_logs ORDER BY completedAt DESC")
    fun observeAll(): Flow<List<DispatchLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: DispatchLogEntity): Long

    @Query("DELETE FROM dispatch_logs")
    suspend fun clearAll()
}

@Dao
interface ScheduledCampaignDao {
    @Query("SELECT * FROM scheduled_campaigns ORDER BY scheduledAtMillis ASC")
    fun observeAll(): Flow<List<ScheduledCampaignEntity>>

    @Query("SELECT * FROM scheduled_campaigns WHERE isEnabled = 1")
    suspend fun getAllEnabled(): List<ScheduledCampaignEntity>

    @Query("SELECT * FROM scheduled_campaigns WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ScheduledCampaignEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(campaign: ScheduledCampaignEntity): Long

    @Update
    suspend fun update(campaign: ScheduledCampaignEntity)

    @Delete
    suspend fun delete(campaign: ScheduledCampaignEntity)
}
