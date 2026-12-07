package com.oni3xe.opsync.data

/**
 * A colour the user can assign, resolved from chromekit at draw time.
 * Theme ids are that theme's primary accent (`colors.red` in themes.json).
 * [GOLD], [GREEN], [CYAN] and [ERROR] are the fixed KATANA tokens of those names.
 * There is no free hex entry.
 */
enum class AccentId {
    KATANA,
    PHANTOM,
    EMBER,
    ICEBREAKER,
    SAKURA,
    MATRIX,
    NEON,
    SODIUM,
    GHOST,
    NOMAD,
    CHOPPER,
    GOLD,
    GREEN,
    CYAN,
    ERROR,
    ;

    /** chromekit theme id whose primary accent this swatch uses, or null for a fixed token. */
    fun themeId(): String? = when (this) {
        KATANA -> "red"
        PHANTOM -> "purple"
        EMBER -> "orange"
        ICEBREAKER -> "blue"
        SAKURA -> "pink"
        MATRIX -> "green"
        NEON -> "cyan"
        SODIUM -> "amber"
        GHOST -> "monochrome"
        NOMAD -> "mocha"
        CHOPPER -> "noir"
        GOLD, GREEN, CYAN, ERROR -> null
    }

    companion object {
        fun parse(raw: String?, fallback: AccentId): AccentId =
            entries.firstOrNull { it.name == raw?.trim()?.uppercase() } ?: fallback
    }
}

/**
 * Defaults pending no further owner change:
 * special is PHANTOM's primary (purple), important is the fixed gold token,
 * critical is CHOPPER's primary (deep red), the timeline now-line is the fixed cyan token.
 */
object AccentDefaults {
    val nowLine = AccentId.CYAN
    val special = AccentId.PHANTOM
    val important = AccentId.GOLD
    val critical = AccentId.CHOPPER
}

/**
 * A launcher push. Theme, glass, shadow, and wallpaper only.
 * There is no field for flag colours or the now-line colour, so a push cannot carry them.
 */
data class LauncherPush(
    val themeId: String,
    val glass: Boolean,
    val shadow: Boolean,
    val wallpaperUri: String?,
    val background: String? = null,
    val blurStyle: String? = null,
)

object AccentPolicy {
    /**
     * Applies a launcher push. The push is accepted for theme/glass/shadow/wallpaper elsewhere.
     * [local] is returned unchanged: flag colours and the now-line colour stay on this device.
     */
    fun afterLauncherPush(local: AccentChoices, push: LauncherPush?): AccentChoices {
        // Theme, glass, shadow, wallpaper, background, and blur style are applied by chromekit.
        // This push has no flag or now-line colour to copy.
        val themeOnly = push?.themeId
        val backgroundOnly = push?.background
        val blurOnly = push?.blurStyle
        return if (themeOnly == null && backgroundOnly == null && blurOnly == null) local else local
    }
}

data class AccentChoices(
    val nowLine: AccentId = AccentDefaults.nowLine,
    val special: AccentId = AccentDefaults.special,
    val important: AccentId = AccentDefaults.important,
    val critical: AccentId = AccentDefaults.critical,
) {
    /** Null for [Importance.NORMAL]: that item keeps the theme's own default colour. */
    fun idFor(importance: Importance): AccentId? = when (importance) {
        Importance.NORMAL -> null
        Importance.SPECIAL -> special
        Importance.IMPORTANT -> important
        Importance.CRITICAL -> critical
    }
}
