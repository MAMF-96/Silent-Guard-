package com.example.trigger

enum class EmergencyTriggerAction(
    val title: String,
    val subtitle: String
) {
    BOTH_ALERT_AND_RECORD(
        title = "Both: Silent Alert & Record",
        subtitle = "Dispatches silent emergency alerts while immediately starting background safety recording"
    ),
    RECORD_IMMEDIATELY(
        title = "Start Recording Immediately",
        subtitle = "Instantly starts stealth background video recording with zero audible cues"
    ),
    SILENT_EMERGENCY_ALERT(
        title = "Initiate Silent Emergency Alert",
        subtitle = "Logs incident telemetry, dispatches emergency SMS notifications, and provides silent haptic confirmation"
    )
}
