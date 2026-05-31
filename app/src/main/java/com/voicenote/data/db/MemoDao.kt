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

    @Query("SELECT * FROM memos ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<MemoEntity>>

    @Query("SELECT * FROM memos WHERE id = :id")
    fun observeById(id: Long): Flow<MemoEntity?>

    @Query("SELECT * FROM memos WHERE category = :category ORDER BY createdAt DESC")
    fun observeByCategory(category: String): Flow<List<MemoEntity>>

    @Query(
        "SELECT * FROM memos WHERE originalText LIKE '%' || :q || '%' " +
        "OR keywords_json LIKE '%' || :q || '%' ORDER BY createdAt DESC"
    )
    fun search(q: String): Flow<List<MemoEntity>>
}
