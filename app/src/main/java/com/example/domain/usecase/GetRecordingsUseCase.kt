package com.example.domain.usecase

import com.example.storage.RecordingSegment
import com.example.storage.StorageRepository
import com.example.storage.StorageStatus

class GetRecordingsUseCase(private val storageRepository: StorageRepository) {
    suspend fun getRecordings(): List<RecordingSegment> {
        return storageRepository.getAllRecordings()
    }

    suspend fun getStorageStatus(): StorageStatus {
        return storageRepository.getStorageStatus()
    }
}
