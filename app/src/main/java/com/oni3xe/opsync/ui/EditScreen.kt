package com.oni3xe.opsync.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.oni3xe.chromekit.HudDock
import com.oni3xe.chromekit.HudDockEnd
import com.oni3xe.chromekit.HudEditDock
import com.oni3xe.chromekit.HudForm
import com.oni3xe.chromekit.HudFormRow
import com.oni3xe.chromekit.rememberHudBackGuard
import com.oni3xe.chromekit.theme.ChromekitToggleRow
import com.oni3xe.chromekit.theme.CybrTheme
import com.oni3xe.opsync.data.Event
import com.oni3xe.opsync.data.Importance
import java.time.ZoneId
import java.util.UUID

@Composable
fun EditScreen(vm: MainViewModel, id: Long, granted: Boolean, onDone: () -> Unit) {
    val t = CybrTheme.tokens
    var loaded by remember { mutableStateOf<Event?>(null) }
    var ready by remember { mutableStateOf(id == 0L) }
    LaunchedEffect(id) {
        if (id != 0L) {
            loaded = vm.repo.byId(id)
            ready = true
        }
    }
    if (!ready) {
        val back = rememberHudBackGuard(dirty = false, onBack = onDone)
        HudShell(status = "EDIT", bottom = {
            HudDock(HudDockEnd.Back(back), windowInsets = WindowInsets(0.dp))
        }) {}
        return
    }
    val base = loaded
    val zone0 = base?.timeZone ?: ZoneId.systemDefault().id
    val now = System.currentTimeMillis()
    val start0 = base?.startUtc ?: (now / 3_600_000L + 1) * 3_600_000L
    val end0 = base?.endUtc ?: (start0 + 3_600_000L)
    val allDay0 = base?.allDay ?: false

    var savedId by rememberSaveable { mutableLongStateOf(base?.id ?: 0L) }
    val uid = rememberSaveable { base?.uid ?: UUID.randomUUID().toString() }
    var title by rememberSaveable { mutableStateOf(base?.title.orEmpty()) }
    var location by rememberSaveable { mutableStateOf(base?.location.orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(base?.notes.orEmpty()) }
    var allDay by rememberSaveable { mutableStateOf(allDay0) }
    var zone by rememberSaveable { mutableStateOf(if (allDay0) ZoneId.systemDefault().id else zone0) }
    var startDate by rememberSaveable { mutableStateOf(FormMath.dateText(start0, zone0, allDay0, false)) }
    var startTime by rememberSaveable { mutableStateOf(FormMath.timeText(start0, zone0)) }
    var endDate by rememberSaveable { mutableStateOf(FormMath.dateText(end0, zone0, allDay0, true)) }
    var endTime by rememberSaveable { mutableStateOf(FormMath.timeText(end0, zone0)) }
    var rrule by rememberSaveable { mutableStateOf(base?.rrule.orEmpty()) }
    var target by rememberSaveable { mutableLongStateOf(base?.systemCalendarId ?: -1L) }
    var importanceName by rememberSaveable { mutableStateOf((base?.importance ?: Importance.NORMAL).name) }
    var errors by remember { mutableStateOf(emptyList<String>()) }
    val draft = EventDraft(
        title, location, notes, allDay, zone, startDate, startTime, endDate, endTime, rrule, target, importanceName,
    )
    var cleanKey by rememberSaveable { mutableStateOf(draft.key()) }
    val dirty = draft.key() != cleanKey
    val cals by vm.calendars.collectAsStateWithLifecycle()
    val writable = cals.filter { it.writable && it.syncEnabled }
    val baseCal = base?.systemCalendarId?.let { cid -> cals.firstOrNull { it.calendarId == cid } }
    val readOnly = base?.systemCalendarId != null && (baseCal == null || !baseCal.writable || !baseCal.syncEnabled)
    val editable = !readOnly
    val importance = Importance.parse(importanceName)

    fun save() {
        val tz = if (allDay) ZoneId.systemDefault().id else zone.trim()
        val s = FormMath.toMillis(startDate, startTime, tz, allDay, isEnd = false)
        val e = FormMath.toMillis(endDate, endTime, tz, allDay, isEnd = true)
        if (s == null || e == null) {
            errors = listOf("Check the dates, times and time zone")
            return
        }
        val next = (base ?: Event(title = "", startUtc = s, endUtc = e, timeZone = tz)).copy(
            id = savedId,
            uid = uid,
            title = title.trim(),
            location = location.trim(),
            notes = notes,
            startUtc = s,
            endUtc = e,
            timeZone = if (allDay) "UTC" else tz,
            allDay = allDay,
            rrule = rrule.trim().ifBlank { null },
            importance = importance,
            // The countdown screen is gone. Keep the stored bit so a save does not clear it.
            countdown = base?.countdown ?: false,
        )
        val snapshot = draft.key()
        vm.save(next, target.takeIf { it != -1L }) { errs, newId ->
            if (errs.isEmpty()) {
                savedId = newId
                cleanKey = snapshot
                errors = emptyList()
            } else {
                errors = errs
            }
        }
    }

    val status = if (savedId == 0L) "NEW" else if (readOnly) "READ ONLY" else "EDIT"
    val back = rememberHudBackGuard(dirty, onDone)
    HudShell(
        status = status,
        bottom = {
            HudEditDock(
                onSave = { save() },
                back = back,
                onDelete = if (savedId != 0L && editable) {
                    {
                        val event = (base ?: Event(
                            title = title,
                            startUtc = 0L,
                            endUtc = 1L,
                            timeZone = "UTC",
                        )).copy(id = savedId, uid = uid)
                        vm.delete(event) { errs -> if (errs.isEmpty()) onDone() else errors = errs }
                    }
                } else {
                    null
                },
                saveEnabled = editable || dirty,
                windowInsets = WindowInsets(0.dp),
            )
        },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(t.spacing.gutter)
                .testTag("event-form"),
        ) {
            HudForm {
                HudFormRow("Title") { OpsyncField(title, { title = it }, enabled = editable, tag = "title") }
                HudFormRow("Location") { OpsyncField(location, { location = it }, enabled = editable, tag = "location") }
                HudFormRow("Notes", labelTop = true) {
                    OpsyncField(notes, { notes = it }, enabled = editable, tag = "notes", minLines = 3, maxLines = 6)
                }
                ChromekitToggleRow("All day", allDay) { if (editable) allDay = it }
                HudFormRow("Start") { DateField(startDate, { startDate = it }, enabled = editable, tag = "startDate") }
                if (!allDay) HudFormRow("Time") { TimeField(startTime, { startTime = it }, enabled = editable, tag = "startTime") }
                HudFormRow("End") { DateField(endDate, { endDate = it }, enabled = editable, tag = "endDate") }
                if (!allDay) HudFormRow("Time") { TimeField(endTime, { endTime = it }, enabled = editable, tag = "endTime") }
                if (!allDay) HudFormRow("Zone") { OpsyncField(zone, { zone = it }, enabled = editable, tag = "zone") }
                HudFormRow("Rrule") {
                    OpsyncField(rrule, { rrule = it }, enabled = editable, placeholder = "FREQ=WEEKLY;BYDAY=MO", tag = "rrule")
                }
            }
            Text("FLAG", style = t.type.section, color = t.colors.textMuted, modifier = Modifier.padding(top = t.spacing.m))
            Importance.entries.forEach { flag ->
                ChromekitToggleRow(flag.name.lowercase().replaceFirstChar { it.uppercase() }, importance == flag) {
                    importanceName = flag.name
                }
            }
            Text("CALENDAR", style = t.type.section, color = t.colors.textMuted, modifier = Modifier.padding(top = t.spacing.m))
            if (base?.systemCalendarId != null) {
                Text(
                    baseCal?.displayName ?: "System calendar",
                    style = t.type.body,
                    color = t.colors.text,
                    maxLines = 1,
                    softWrap = false,
                )
                if (readOnly) {
                    Text(
                        "This calendar is read-only or not synced. OniTracker can show this event but not change it.",
                        style = t.type.caption,
                        color = t.colors.textMuted,
                    )
                }
            } else {
                ChromekitToggleRow("Local only (this device)", target == -1L) { target = -1L }
                if (granted) writable.forEach { c ->
                    ChromekitToggleRow("${c.displayName} (${c.accountName})", target == c.calendarId) { target = c.calendarId }
                }
            }
            errors.forEach { Bang(it) }
        }
    }
}
