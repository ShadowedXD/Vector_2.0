package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "study_sessions")
data class StudySessionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val date: Long,
    val durationMinutes: Int,
    val modeType: String,
    val subjectTag: String,
    val completed: Boolean,
    val cloudId: String = "",
    val platform: String = "ANDROID"
)
