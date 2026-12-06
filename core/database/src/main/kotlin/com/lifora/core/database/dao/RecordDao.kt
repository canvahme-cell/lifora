package com.lifora.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.lifora.core.database.entity.AttachmentEntity
import com.lifora.core.database.entity.CollectionDefEntity
import com.lifora.core.database.entity.LinkEntity
import com.lifora.core.database.entity.RecordEntity
import com.lifora.core.database.entity.RecordVersionEntity
import com.lifora.core.database.entity.SearchEntryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface RecordDao {
    @Upsert suspend fun upsert(e: RecordEntity)

    @Query("SELECT * FROM record WHERE id = :id")
    suspend fun get(id: String): RecordEntity?

    @Query("SELECT * FROM record WHERE id = :id")
    fun observe(id: String): Flow<RecordEntity?>

    @Query("SELECT * FROM record WHERE kind = :kind AND deleted_at IS NULL ORDER BY pinned DESC, updated_at DESC")
    fun observeKind(kind: String): Flow<List<RecordEntity>>

    @Query("SELECT * FROM record WHERE kind IN (:kinds) AND deleted_at IS NULL ORDER BY updated_at DESC")
    fun observeKinds(kinds: List<String>): Flow<List<RecordEntity>>

    @Query("SELECT * FROM record WHERE project_id = :projectId AND deleted_at IS NULL ORDER BY created_at")
    fun observeProject(projectId: String): Flow<List<RecordEntity>>

    @Query("SELECT * FROM record WHERE parent_id = :parentId AND deleted_at IS NULL ORDER BY created_at")
    fun observeChildren(parentId: String): Flow<List<RecordEntity>>

    @Query("SELECT * FROM record WHERE collection_id = :collectionId AND deleted_at IS NULL ORDER BY updated_at DESC")
    fun observeCollection(collectionId: String): Flow<List<RecordEntity>>

    @Query("SELECT * FROM record WHERE person_id = :personId AND deleted_at IS NULL ORDER BY updated_at DESC")
    fun observePerson(personId: String): Flow<List<RecordEntity>>

    @Query("SELECT * FROM record WHERE id IN (:ids) AND deleted_at IS NULL")
    suspend fun getMany(ids: List<String>): List<RecordEntity>

    @Query("SELECT * FROM record WHERE deleted_at IS NULL")
    suspend fun allActive(): List<RecordEntity>

    @Query("SELECT * FROM record WHERE deleted_at IS NOT NULL AND kind != 'PRICE' ORDER BY deleted_at DESC")
    fun observeTrashed(): Flow<List<RecordEntity>>

    @Query("UPDATE record SET deleted_at = :at, updated_at = :now, dirty = 1 WHERE id = :id OR parent_id = :id")
    suspend fun setDeleted(id: String, at: Long?, now: Long)

    @Query("DELETE FROM record WHERE (id = :id OR parent_id = :id) AND deleted_at IS NOT NULL")
    suspend fun deleteForever(id: String)

    @Query("DELETE FROM record WHERE deleted_at IS NOT NULL AND deleted_at < :cutoff")
    suspend fun purge(cutoff: Long): Int

    /** Tasks that are open and due before [before] (for reminders). */
    @Query("SELECT * FROM record WHERE kind = 'TASK' AND status != 'DONE' AND due_at IS NOT NULL AND due_at < :before AND deleted_at IS NULL")
    suspend fun openTasksDueBefore(before: Long): List<RecordEntity>

    @Query("SELECT * FROM record WHERE kind IN ('DOCUMENT', 'ASSET') AND due_at IS NOT NULL AND deleted_at IS NULL")
    suspend fun documentsWithExpiry(): List<RecordEntity>

    /** Health records that list vaccines (checked for doses due soon). */
    @Query("SELECT * FROM record WHERE kind = 'HEALTH' AND deleted_at IS NULL AND data LIKE '%vaccines%'")
    suspend fun healthWithData(): List<RecordEntity>

    @Query("SELECT * FROM record WHERE kind = 'ASSET' AND deleted_at IS NULL")
    fun observeAssets(): kotlinx.coroutines.flow.Flow<List<RecordEntity>>

    // ---- versions
    @Insert suspend fun insertVersion(e: RecordVersionEntity)

    @Query("SELECT * FROM record_version WHERE record_id = :recordId ORDER BY created_at DESC")
    fun observeVersions(recordId: String): Flow<List<RecordVersionEntity>>

    @Query("DELETE FROM record_version WHERE record_id = :recordId AND id NOT IN (SELECT id FROM record_version WHERE record_id = :recordId ORDER BY created_at DESC LIMIT :keep)")
    suspend fun trimVersions(recordId: String, keep: Int)

    // ---- collections
    @Upsert suspend fun upsertCollection(e: CollectionDefEntity)

    @Query("SELECT * FROM collection_def WHERE deleted_at IS NULL ORDER BY created_at")
    fun observeCollections(): Flow<List<CollectionDefEntity>>

    @Query("UPDATE collection_def SET deleted_at = :at, updated_at = :at, dirty = 1 WHERE id = :id")
    suspend fun deleteCollection(id: String, at: Long)
}

@Dao
interface LinkDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(e: LinkEntity)

    @Query("DELETE FROM link WHERE (from_type = :aType AND from_id = :aId AND to_type = :bType AND to_id = :bId) OR (from_type = :bType AND from_id = :bId AND to_type = :aType AND to_id = :aId)")
    suspend fun delete(aType: String, aId: String, bType: String, bId: String)

    /** Links in both directions for one item. */
    @Query("SELECT * FROM link WHERE (from_type = :type AND from_id = :id) OR (to_type = :type AND to_id = :id)")
    fun observeFor(type: String, id: String): Flow<List<LinkEntity>>

    @Query("SELECT * FROM link WHERE (from_type = :type AND from_id = :id) OR (to_type = :type AND to_id = :id)")
    suspend fun linksFor(type: String, id: String): List<LinkEntity>
}

@Dao
interface AttachmentDao {
    @Upsert suspend fun upsert(e: AttachmentEntity)

    @Query("SELECT * FROM attachment WHERE owner_type = :type AND owner_id = :id AND deleted_at IS NULL ORDER BY created_at")
    fun observeFor(type: String, id: String): Flow<List<AttachmentEntity>>

    @Query("SELECT * FROM attachment WHERE id = :id")
    suspend fun get(id: String): AttachmentEntity?

    /** Every file kept with one kind of item (e.g. all transaction receipts), newest first. */
    @Query("SELECT * FROM attachment WHERE owner_type = :type AND deleted_at IS NULL ORDER BY created_at DESC")
    fun observeByType(type: String): Flow<List<AttachmentEntity>>

    @Query("DELETE FROM attachment WHERE id = :id")
    suspend fun delete(id: String)

    @Query("UPDATE attachment SET ocr_text = :text WHERE id = :id")
    suspend fun setOcr(id: String, text: String)

    @Query("SELECT * FROM attachment WHERE deleted_at IS NULL AND ocr_text != ''")
    suspend fun withText(): List<AttachmentEntity>
}

@Dao
interface SearchDao {
    @Upsert suspend fun upsert(e: SearchEntryEntity)

    @Query("DELETE FROM search_entry WHERE entity_type = :type AND entity_id = :id")
    suspend fun delete(type: String, id: String)

    @Query("SELECT * FROM search_entry WHERE text LIKE '%' || :q || '%' ORDER BY updated_at DESC LIMIT :limit")
    suspend fun search(q: String, limit: Int): List<SearchEntryEntity>

    @Query("SELECT COUNT(*) FROM search_entry")
    suspend fun count(): Int

    @Query("DELETE FROM search_entry")
    suspend fun clear()
}
