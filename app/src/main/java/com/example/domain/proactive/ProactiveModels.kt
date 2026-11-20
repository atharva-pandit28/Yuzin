package com.example.domain.proactive

import com.example.data.model.ProactiveFollowUp
import com.example.data.model.ScheduledReminder
import com.example.data.model.UserTask

data class ProactiveCheckIn(
    val title: String,
    val question: String,
    val relatedTaskTitle: String? = null,
    val relatedProjectTitle: String? = null,
    val followUpId: Long? = null,
    val timestamp: Long = System.currentTimeMillis()
)

data class DailySummary(
    val title: String,
    val dateFormatted: String,
    val reminders: List<ScheduledReminder>,
    val tasks: List<UserTask>,
    val calendarEvents: List<String>,
    val summaryBody: String,
    val followUps: List<ProactiveFollowUp> = emptyList(),
    val approvedPlans: List<String> = emptyList(),
    val timestamp: Long = System.currentTimeMillis()
)

data class ProactiveScheduleRequest(
    val title: String,
    val dueTimeEpochMillis: Long,
    val isAmbiguous: Boolean = false,
    val confirmationPrompt: String? = null,
    val recurrenceRule: String = "NONE",
    val isDailySummaryConfig: Boolean = false,
    val summaryHour: Int? = null,
    val summaryMinute: Int? = null,
    val isCheckInConfig: Boolean = false,
    val checkInHour: Int? = null,
    val checkInMinute: Int? = null,
    val targetDateMillis: Long? = null,
    val isPastTime: Boolean = false,
    val ambiguityReason: String = ""
)
