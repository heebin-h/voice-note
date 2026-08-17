package com.voicenote.data.db

import androidx.room.*
import com.voicenote.data.model.MemoEntity
import kotlinx.coroutines.flow.Flow

/** 스펙 §4.3. 쓰기는 suspend, 읽기는 Flow. */
@Dao
interface MemoDao {
    @Insert suspend fun insert(memo: MemoEntity): Long
    @Update suspend fun update(memo: MemoEntity)
    @Delete suspend fun delete(memo: MemoEntity)

    @Query("DELETE FROM memos WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE memos SET pinned = :pinned, updatedAt = :now WHERE id = :id")
    suspend fun setPinned(id: Long, pinned: Boolean, now: Long)

    /** 핀 우선, 그 다음 최신순. v0.2부터 기본 정렬을 이 함수로 통일. */
    @Query("SELECT * FROM memos ORDER BY pinned DESC, createdAt DESC")
    fun observeAll(): Flow<List<MemoEntity>>

    @Query("SELECT * FROM memos WHERE id = :id")
    fun observeById(id: Long): Flow<MemoEntity?>

    @Query("SELECT * FROM memos WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): MemoEntity?

    @Query("SELECT * FROM memos WHERE category = :category ORDER BY pinned DESC, createdAt DESC")
    fun observeByCategory(category: String): Flow<List<MemoEntity>>

    @Query(
        "SELECT * FROM memos WHERE originalText LIKE '%' || :q || '%' " +
        "OR keywords_json LIKE '%' || :q || '%' ORDER BY pinned DESC, createdAt DESC"
    )
    fun search(q: String): Flow<List<MemoEntity>>
}
