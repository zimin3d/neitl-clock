package com.neitl.clock.data

data class AlarmItem(
    val id: Int,
    val hour: Int,
    val minute: Int,
    val repeatDays: Set<Int> = emptySet(), // ISO 1=Mon .. 7=Sun
    val label: String = "",
    val enabled: Boolean = true
)

data class LapEntry(
    val index: Int,
    val lapMillis: Long,
    val totalMillis: Long
)
