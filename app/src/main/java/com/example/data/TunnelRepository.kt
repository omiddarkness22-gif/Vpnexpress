package com.example.data

import kotlinx.coroutines.flow.Flow

class TunnelRepository(private val dao: TunnelDao) {
    val profiles: Flow<List<TunnelProfile>> = dao.observeAll()

    suspend fun getById(id: Long): TunnelProfile? = dao.getById(id)

    suspend fun save(profile: TunnelProfile): Long {
        return if (profile.id == 0L) {
            dao.insert(profile)
        } else {
            dao.update(profile)
            profile.id
        }
    }

    suspend fun saveAll(profiles: List<TunnelProfile>) = dao.insertAll(profiles)

    suspend fun updatePing(id: Long, pingMs: Int?) {
        dao.updatePing(id, pingMs, System.currentTimeMillis())
    }

    suspend fun delete(id: Long) = dao.deleteById(id)
}
