package com.oni3xe.opsync.ui.panels

/**
 * Page tabs, left to right. Calendar views, then Tasks.
 * [OpSyncTabs] draws them with HudNavTabs and appends Settings at the far right.
 */
enum class PanelId { TIMELINE, DAILY, MONTHLY, TASKS }

data class PanelSpec(val id: PanelId, val label: String, val shortLabel: String)

object Panels {
    val specs: List<PanelSpec> = listOf(
        PanelSpec(PanelId.TIMELINE, "Timeline", "TML"),
        PanelSpec(PanelId.DAILY, "Daily", "DAY"),
        PanelSpec(PanelId.MONTHLY, "Monthly", "MON"),
        PanelSpec(PanelId.TASKS, "Tasks", "TASKS"),
    )

    fun fromName(name: String): PanelId = specs.firstOrNull { it.id.name == name }?.id ?: PanelId.TIMELINE
}
