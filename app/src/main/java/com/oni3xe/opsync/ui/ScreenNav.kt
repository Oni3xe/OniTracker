package com.oni3xe.opsync.ui

import com.oni3xe.chromekit.HUD_NAV_LABELLED_MAX
import com.oni3xe.chromekit.HudDockSlot
import com.oni3xe.chromekit.hudDockSlots
import com.oni3xe.chromekit.requireHudDockCount
import com.oni3xe.chromekit.requireNoCancel
import com.oni3xe.chromekit.requireNotReserved
import com.oni3xe.opsync.ui.panels.Panels

/**
 * Dock slots for every screen. The order is [hudDockSlots]: far right is Back or More, two
 * buttons put the primary on the left, three put the secondary on the left and the primary in
 * the center. Settings is a tab (five tabs total, so the icon face), never a dock button.
 *
 * Import preview Commit and Cancel are the in-window exception from layout standard v2. They
 * are not dock labels. Cancel does not appear on a dock.
 */
object ScreenNav {
    data class Dock(
        val end: String,
        val primary: String? = null,
        val secondary: String? = null,
    ) {
        val labels: List<String> = hudDockSlots(primary != null, secondary != null).map { slot ->
            when (slot) {
                HudDockSlot.Secondary -> secondary!!
                HudDockSlot.Primary -> primary!!
                HudDockSlot.End -> end
            }
        }.also { names ->
            requireHudDockCount(names.size)
            listOfNotNull(primary, secondary).forEach {
                requireNoCancel(it)
                requireNotReserved(it)
            }
        }
    }

    /** Timeline, daily, monthly, tasks, and the Settings tab share this dock. */
    val main = Dock(end = "More", primary = "Create", secondary = "Search")

    /** Search is its own screen. The query is not an edit, so Back leaves at once. */
    val search = Dock(end = "Back", primary = "Create")

    val eventNew = Dock(end = "Back", primary = "Save")
    val eventEdit = Dock(end = "Back", primary = "Save", secondary = "Delete")
    val taskNew = Dock(end = "Back", primary = "Save")
    val taskEdit = Dock(end = "Back", primary = "Save", secondary = "Delete")

    /** Every import state. Commit and Cancel sit in the preview window, not here. */
    val import = Dock(end = "Back")

    val syncDenied = Dock(end = "Back", primary = "Setup", secondary = "Retry")
    val syncGranted = Dock(end = "Back")

    val screens: List<Dock> = listOf(
        main, search, eventNew, eventEdit, taskNew, taskEdit, import, syncDenied, syncGranted,
    )

    /** In-window exception: the import preview's commit and cancel. */
    val importPreview = listOf("Commit", "Cancel")

    /** More menu on the main dock, top to bottom. The kit draws the popup. */
    val moreMenu = listOf("Import", "Export", "Sync")

    /** Page tabs, left to right. HudNavTabs appends Settings at the far right. */
    val pageTabs = Panels.specs.map { it.shortLabel }
    val pageTabNames = Panels.specs.map { it.label }

    /** Five tabs total (four pages plus Settings), so Settings is the 48dp icon tab. */
    val settingsIsIcon: Boolean = pageTabs.size + 1 > HUD_NAV_LABELLED_MAX
}

/** A saved editor snapshot. The page is dirty when the draft differs from the last load or save. */
data class EventDraft(
    val title: String,
    val location: String,
    val notes: String,
    val allDay: Boolean,
    val zone: String,
    val startDate: String,
    val startTime: String,
    val endDate: String,
    val endTime: String,
    val rrule: String,
    val calendarId: Long,
    val importance: String,
)

data class TaskDraft(
    val title: String,
    val notes: String,
    val due: String,
    val importance: String,
)

/** Saveable snapshot of every field. Editors compare it to the last load or save. */
internal fun EventDraft.key(): String = listOf(
    title, location, notes, allDay.toString(), zone, startDate, startTime, endDate, endTime, rrule,
    calendarId.toString(), importance,
).joinToString("\u0001")

internal fun TaskDraft.key(): String = listOf(title, notes, due, importance).joinToString("\u0001")

fun eventDirty(current: EventDraft, saved: EventDraft): Boolean = current.key() != saved.key()

fun taskDirty(current: TaskDraft, saved: TaskDraft): Boolean = current.key() != saved.key()
