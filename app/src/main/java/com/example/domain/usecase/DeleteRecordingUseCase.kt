package com.example.domain.usecase

import com.example.storage.StorageRepository

class DeleteRecordingUseCase(private val storageRepository: StorageRepository) {
    suspend operator fun invoke(filePath: String): Boolean {
        return storageRepository.deleteRecording(filePath)
    }
}
