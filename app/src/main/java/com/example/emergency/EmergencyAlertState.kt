package com.example.emergency

sealed interface EmergencyAlertState {
    data object Idle : EmergencyAlertState

    data class Triggered(
        val incidentId: String,
        val timestampMs: Long,
        val triggerSource: String,
        val batteryPct: Int,
        val contactsNotifiedCount: Int,
        val smsDispatched: Boolean,
        val recordingInitiated: Boolean,
        val summary: String
    ) : EmergencyAlertState

    data class Dismissed(
        val incidentId: String,
        val dismissalTimestampMs: Long
    ) : EmergencyAlertState
}
