package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TunnelDao {
    @Query("SELECT * FROM tunnel_profiles ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<TunnelProfile>>

    @Query("SELECT * FROM tunnel_profiles WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): TunnelProfile?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(profile: TunnelProfile): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(profiles: List<TunnelProfile>)

    @Update
    suspend fun update(profile: TunnelProfile)

    @Query("UPDATE tunnel_profiles SET lastPingMs = :pingMs, lastTestedAt = :testedAt WHERE id = :id")
    suspend fun updatePing(id: Long, pingMs: Int?, testedAt: Long)

    @Query("DELETE FROM tunnel_profiles WHERE id = :id")
    suspend fun deleteById(id: Long)
}
