package org.internethunter.android.profiles

data class ProfileRecord(
    val id: String,
    val name: String,
    val protocol: String,
    val priority: Int,
    val createdAtEpochMs: Long,
)
