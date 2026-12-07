package com.xguard.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.xguard.app.domain.model.AlarmStatus
import com.xguard.app.domain.model.EmailStatus
import com.xguard.app.domain.model.IntrusionEvent
import com.xguard.app.domain.model.PhotoStatus

@Entity(
    tableName = "intrusion_events",
    indices = [Index(value = ["timestamp"])],
)
data class IntrusionEventEntity(
    @PrimaryKey
    val id: String,
    val timestamp: Long,
    val failedAttempts: Int,
    val unlockedAfterTimestamp: Long? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val locationAccuracy: Float? = null,
    val locationTimestamp: Long? = null,
    val locationSource: String? = null,
    val photoPath: String? = null,
    val photoStatus: String,
    val alarmStatus: String,
    val emailStatus: String,
)

fun IntrusionEventEntity.toDomain(): IntrusionEvent = IntrusionEvent(
    id = id,
    timestamp = timestamp,
    failedAttempts = failedAttempts,
    unlockedAfterTimestamp = unlockedAfterTimestamp,
    latitude = latitude,
    longitude = longitude,
    locationAccuracy = locationAccuracy,
    locationTimestamp = locationTimestamp,
    locationSource = locationSource,
    photoPath = photoPath,
    photoStatus = photoStatus.toEnumOrDefault(PhotoStatus.NOT_ENABLED),
    alarmStatus = alarmStatus.toEnumOrDefault(AlarmStatus.FAILED),
    emailStatus = emailStatus.toEnumOrDefault(EmailStatus.NOT_CONFIGURED),
)

fun IntrusionEvent.toEntity(): IntrusionEventEntity = IntrusionEventEntity(
    id = id,
    timestamp = timestamp,
    failedAttempts = failedAttempts,
    unlockedAfterTimestamp = unlockedAfterTimestamp,
    latitude = latitude,
    longitude = longitude,
    locationAccuracy = locationAccuracy,
    locationTimestamp = locationTimestamp,
    locationSource = locationSource,
    photoPath = photoPath,
    photoStatus = photoStatus.name,
    alarmStatus = alarmStatus.name,
    emailStatus = emailStatus.name,
)

private inline fun <reified T : Enum<T>> String.toEnumOrDefault(default: T): T =
    enumValues<T>().firstOrNull { it.name == this } ?: default
