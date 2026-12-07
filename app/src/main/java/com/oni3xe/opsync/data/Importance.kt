package com.oni3xe.opsync.data

/**
 * Local importance of an event or a task. Stored as the enum name.
 * Normal is the default and draws no flag. Higher ordinals outrank lower ones.
 */
enum class Importance {
    NORMAL,
    SPECIAL,
    IMPORTANT,
    CRITICAL,
    ;

    /** Flag drawn beside an item. Normal has none. */
    fun flag(): String? = when (this) {
        NORMAL -> null
        SPECIAL -> "SPECIAL"
        IMPORTANT -> "IMPORTANT"
        CRITICAL -> "CRITICAL"
    }

    companion object {
        fun parse(raw: String?): Importance = entries.firstOrNull { it.name == raw?.trim()?.uppercase() } ?: NORMAL

        /** Highest importance in the list, or [NORMAL] when it is empty. */
        fun highest(values: Iterable<Importance>): Importance = values.maxOrNull() ?: NORMAL
    }
}
