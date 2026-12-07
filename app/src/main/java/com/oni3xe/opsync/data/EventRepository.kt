package com.oni3xe.opsync.data

import android.util.Log
import com.oni3xe.opsync.calendar.CalendarMapping
import com.oni3xe.opsync.calendar.SystemCalendar
import com.oni3xe.opsync.calendar.SystemCalendarInfo
import androidx.room.withTransaction
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Room is the app's source of truth for the UI. SYSTEM events are written through to
 * CalendarContract right away; if that write fails the row stays `dirty` and is retried on the
 * next refresh. [refresh] pulls system-calendar changes back into Room.
 *
 * Every write path runs NonCancellable: a system insert must always be followed by the Room save
 * that records its id, or the next retry would insert a duplicate. Call these off the main thread.
 */
class EventRepository(private val db: OpSyncDb, private val system: SystemCalendar, private val prefs: Prefs) {
    private val events = db.events()
    private val cals = db.calendars()
    private val lock = Mutex()

    val visibleEvents = events.observeVisible()
    val calendars = cals.observeAll()

    suspend fun byId(id: Long) = events.byId(id)

    /** Room id of the row with this iCalendar UID, or 0 when it has not been stored. */
    suspend fun idForUid(uid: String): Long = events.byUid(uid)?.id ?: 0L

    /**
     * Null when OpSync may write to [calendarId] (null = local-only), else the reason it may not:
     * the calendar is unknown, sync is off for it, or it is read-only (access level below CONTRIBUTOR).
     */
    private suspend fun writeBlock(calendarId: Long?): String? {
        if (calendarId == null) return null
        val c = cals.all().firstOrNull { it.calendarId == calendarId } ?: return SYNC_OFF
        return when {
            !c.syncEnabled -> SYNC_OFF
            !c.writable -> READ_ONLY
            else -> null
        }
    }

    /**
     * After a restore or device transfer, system ids belong to another device: detach every event
     * (local-only, no system mapping, flagged `restored` with its origin calendar key, `dirty` kept).
     * Deletes of phone-origin rows are kept as markers and applied on opt-in; pure local tombstones
     * are dropped. Sync opt-ins are cleared. On a later opt-in, refresh relinks restored copies and
     * deletes phone events that match a delete marker (see RestorePolicy).
     *
     * Returns false while the restore is still pending (detach failed): callers must then skip every
     * system calendar read and write. Local Room saves still work.
     */
    private suspend fun handleRestoreIfNeeded(): Boolean {
        if (!prefs.restorePending) return true
        return try {
            detachAllForRestore()
            prefs.restorePending = false
            true
        } catch (e: Exception) {
            // Keep the marker and retry on the next operation; never crash.
            Log.w(TAG, "restore detach failed", e)
            false
        }
    }

    private suspend fun detachAllForRestore() {
        db.withTransaction {
            val keys = cals.all().associate { it.calendarId to RestorePolicy.calendarKey(it.accountName, it.displayName) }
            for (e in events.all()) {
                val detached = RestorePolicy.detach(e, e.systemCalendarId?.let { keys[it] })
                when {
                    detached == null -> events.delete(e.id)
                    detached != e -> events.update(detached)
                }
            }
            cals.disableAllSync()
        }
    }

    /** Validates, normalises and stores [input]. [targetCalendarId] = null keeps it local-only. */
    suspend fun save(input: Event, targetCalendarId: Long?): List<String> = withContext(NonCancellable) {
        lock.withLock {
            val systemOk = handleRestoreIfNeeded()
            val e = EventValidation.normalizeAllDay(input)
            val errors = EventValidation.validate(e)
            if (errors.isNotEmpty()) return@withLock errors
            val old = if (e.id != 0L) events.byId(e.id) else null
            // Importance and countdown stay in Room. A flag-only save does not write the system calendar
            // and does not move the event onto another calendar.
            val requestedCal = old?.systemCalendarId ?: targetCalendarId
            if (old != null && !IcsImport.visibleDiffers(old, e) && requestedCal == old.systemCalendarId) {
                events.update(old.copy(importance = e.importance, countdown = e.countdown))
                return@withLock emptyList()
            }
            val calId = old?.systemCalendarId ?: e.systemCalendarId ?: targetCalendarId
            writeBlock(calId)?.let { return@withLock listOf(it) }
            var next = e.copy(
                lastModified = System.currentTimeMillis(),
                sequence = if (old != null) old.sequence + 1 else e.sequence,
                needsReview = false, // saved by the user = reviewed
                importSource = old?.importSource ?: e.importSource,
                handEdited = IcsImport.handEditedAfterSave(old, e, targetCalendarId),
                dirty = RestorePolicy.dirtyOnSave(old, e),
            )
            if (calId != null) {
                next = next.copy(source = EventSource.SYSTEM, systemCalendarId = calId, systemEventId = old?.systemEventId ?: e.systemEventId)
                // Restore pending: Room only; the edit stays dirty and is handled by the detach.
                next = if (systemOk) writeToSystem(next) else next.copy(dirty = true)
            }
            if (old == null) events.insert(next.copy(id = 0)) else events.update(next)
            emptyList()
        }
    }

    /** Returns problems; empty means deleted (or tombstoned for retry). */
    suspend fun delete(e: Event): List<String> = withContext(NonCancellable) {
        lock.withLock {
            val systemOk = handleRestoreIfNeeded()
            // Re-read: detach may have cleared system ids that belong to the old device.
            val current = events.byId(e.id) ?: return@withLock emptyList()
            // While a restore is pending, or the row is a restored copy, do not call system.delete
            // with the old device's event id. Keep a marker and delete the phone event on opt-in.
            if (!systemOk || current.restored) {
                val origin = current.originCalendar ?: current.systemCalendarId?.let { id ->
                    cals.all().firstOrNull { it.calendarId == id }
                        ?.let { RestorePolicy.calendarKey(it.accountName, it.displayName) }
                }
                val marker = RestorePolicy.markDeleted(current, origin)
                if (marker == null) events.delete(current.id)
                else events.update(marker.copy(lastModified = System.currentTimeMillis()))
                return@withLock emptyList()
            }
            writeBlock(current.systemCalendarId)?.let { return@withLock listOf(it) }
            if (current.systemEventId != null && !system.delete(current.systemEventId)) {
                events.update(current.copy(deleted = true, dirty = true, lastModified = System.currentTimeMillis()))
            } else {
                events.delete(current.id)
            }
            emptyList()
        }
    }

    /** Preview an .ics against the current rows. Does not write. */
    suspend fun planImport(calendar: IcsParser.Calendar): IcsImport.Plan = lock.withLock {
        IcsImport.plan(calendar, events.all())
    }

    /**
     * Applies [calendar] in one Room transaction. Re-plans under the lock so a save that landed
     * after the preview cannot be overwritten by a stale decision. System-linked updates and
     * cancels are marked dirty and pushed with the existing write-through path.
     */
    suspend fun commitImport(calendar: IcsParser.Calendar): IcsImport.Plan = withContext(NonCancellable) {
        lock.withLock {
            val plan = IcsImport.plan(calendar, events.all())
            db.withTransaction {
                for (c in plan.changes) {
                    when (c.action) {
                        IcsImport.Action.SKIP -> if (c.flagReview) {
                            events.byUid(c.uid)?.let { if (!it.needsReview) events.update(it.copy(needsReview = true)) }
                        }
                        IcsImport.Action.INSERT -> c.row?.let { events.insert(it.copy(id = 0)) }
                        IcsImport.Action.UPDATE -> c.row?.let { events.update(it) }
                        IcsImport.Action.CANCEL -> {
                            val e = events.byUid(c.uid) ?: continue
                            if (e.importSource != plan.source) continue
                            if (e.systemEventId != null || e.systemCalendarId != null) {
                                events.update(e.copy(deleted = true, dirty = true, lastModified = System.currentTimeMillis()))
                            } else {
                                events.delete(e.id)
                            }
                        }
                    }
                }
            }
            pushDirty()
            plan
        }
    }

    /** Opt a calendar in or out of sync. Turning it off only hides it; nothing is deleted anywhere. */
    suspend fun setSyncEnabled(calendarId: Long, enabled: Boolean) {
        cals.setSyncEnabled(calendarId, enabled)
        refresh()
    }

    /**
     * Re-reads the system calendar and reconciles it into Room. No-op without permission, and
     * skipped entirely when a provider query fails (a failure is never treated as "empty").
     * Any unexpected error is logged and that refresh is skipped; it never crashes the app.
     */
    suspend fun refresh() = withContext(NonCancellable) {
        lock.withLock {
            try {
                reconcile()
            } catch (e: Exception) {
                Log.w(TAG, "refresh skipped", e)
            }
        }
    }

    private suspend fun reconcile() {
        run {
            if (!handleRestoreIfNeeded()) return // restore pending: no system reads or writes
            if (!system.hasPermission()) return
            val sysCals = system.calendars() ?: return
            val known = cals.all().associateBy { it.calendarId }
            cals.upsert(sysCals.map {
                CalendarChoice(it.id, it.name, it.account, it.writable, syncEnabled = known[it.id]?.syncEnabled ?: false)
            })
            cals.deleteNotIn(sysCals.map { it.id })

            pushDirty()
            adoptOrphans(sysCals)

            val synced = cals.all().filter { it.syncEnabled }
            val syncedIds = synced.map { it.calendarId }.toSet()
            val keyById = synced.associate { it.calendarId to RestorePolicy.calendarKey(it.accountName, it.displayName) }
            val rows = system.events(syncedIds) ?: return
            val local = events.systemEvents().filter { it.systemEventId != null }.associateBy { it.systemEventId!! }
            val restored = events.restored().toMutableList()
            val deleteMarkers = events.deleteMarkers().toMutableList()
            for (row in rows) {
                val linked = local[row.id]
                if (linked != null) {
                    if (linked.dirty) continue
                    val mapped = CalendarMapping.fromRow(row, linked)
                    if (!CalendarMapping.sameContent(linked, mapped)) events.update(mapped)
                    continue
                }
                val phone = CalendarMapping.fromRow(row, null)
                val calKey = keyById[row.calendarId]
                // A delete made while the restore was pending: remove the phone event, don't re-import it.
                val marker = RestorePolicy.matchingDelete(row.uid2445, phone, deleteMarkers, calKey)
                if (marker != null) {
                    deleteMarkers.removeAll { it.id == marker.id }
                    val writable = synced.firstOrNull { it.calendarId == row.calendarId }?.writable == true
                    if (writable && system.delete(row.id)) events.delete(marker.id)
                    continue
                }
                // Relink a restored copy from this same phone calendar instead of duplicating it:
                // first by UID_2445, then by content.
                val byUid = row.uid2445?.takeIf { it.isNotBlank() }?.let { events.byUid(it) }
                    ?.takeIf { RestorePolicy.uidRelinkAllowed(it, calKey) }
                val candidate = byUid ?: RestorePolicy.findMatch(phone, restored, calKey)
                if (candidate != null) {
                    // Phone wins for clean copies (its content, local id/UID); dirty copies keep local and write back.
                    events.update(RestorePolicy.relink(candidate, CalendarMapping.fromRow(row, candidate)))
                    restored.removeAll { it.id == candidate.id }
                } else {
                    insertImported(phone, row.id)
                }
            }
            // Restored copies from a calendar that was just reconciled but matched nothing:
            // clean ones are dropped; dirty ones stay local-only, flagged for review, never pushed.
            // Unmatched delete markers for that calendar are dropped too: the phone event is already gone.
            val reconciledKeys = keyById.values.toSet()
            for (m in deleteMarkers) {
                if (m.originCalendar in reconciledKeys) events.delete(m.id)
            }
            for (e in restored) {
                if (e.originCalendar !in reconciledKeys) continue
                val kept = RestorePolicy.unmatched(e)
                if (kept == null) events.delete(e.id) else events.update(kept)
            }
            // Gone from the system (or its calendar was removed): drop the clean local mirror.
            // Dirty rows were already adopted (local-only) or still belong to a writable calendar.
            val seen = rows.map { it.id }.toSet()
            val existingCals = sysCals.map { it.id }.toSet()
            for (e in local.values) {
                if (e.dirty) continue
                val calGone = e.systemCalendarId !in existingCals
                val isSynced = e.systemCalendarId in syncedIds
                if (calGone || (isSynced && e.systemEventId !in seen)) events.delete(e.id)
            }
        }
    }

    private suspend fun insertImported(e: Event, systemEventId: Long) {
        // Another row already owns this UID (e.g. a copied event): keep both, with a fresh unique UID.
        val uid = if (events.byUid(e.uid) != null) CalendarMapping.fallbackUid(systemEventId) else e.uid
        events.insert(e.copy(uid = uid))
    }

    /**
     * A dirty edit whose calendar disappeared, or is still on the phone but not writable, cannot
     * be written back. Keep the edit as a local-only row instead of skipping it forever.
     */
    private suspend fun adoptOrphans(sysCals: List<SystemCalendarInfo>) {
        val byId = sysCals.associateBy { it.id }
        for (e in events.dirty()) {
            val id = e.systemCalendarId ?: continue
            val cal = byId[id]
            when (OrphanPolicy.decide(e, calendarPresent = cal != null, calendarWritable = cal?.writable == true)) {
                OrphanPolicy.Decision.KEEP -> Unit
                OrphanPolicy.Decision.DROP -> events.delete(e.id)
                OrphanPolicy.Decision.DETACH -> events.update(OrphanPolicy.detach(e))
            }
        }
    }

    private suspend fun pushDirty() {
        for (e in events.dirty()) {
            if (e.deleted) {
                // Restore delete markers have no system id until opt-in finds the phone event.
                if (e.restored && e.systemEventId == null) continue
                if (e.systemEventId == null) events.delete(e.id)
                else if (writeBlock(e.systemCalendarId) == null && system.delete(e.systemEventId)) events.delete(e.id)
            } else if (e.systemCalendarId != null && writeBlock(e.systemCalendarId) == null) {
                events.update(writeToSystem(e))
            }
        }
    }

    /**
     * Inserts or updates the CalendarContract row; marks the event dirty when that fails.
     * Before inserting, an existing row with the same UID_2445 is reused (updated) so a retry after
     * an interrupted save can never create a duplicate. UID_2445 is only written on insert.
     */
    private fun writeToSystem(e: Event): Event {
        val calId = e.systemCalendarId ?: return e
        if (e.systemEventId != null) {
            return e.copy(dirty = !system.update(e.systemEventId, CalendarMapping.toValues(e, calId, forInsert = false)))
        }
        val existingId = system.findIdByUid(e.uid, calId).getOrElse { return e.copy(dirty = true) }
        if (existingId != null) {
            val ok = system.update(existingId, CalendarMapping.toValues(e, calId, forInsert = false))
            return e.copy(systemEventId = existingId, dirty = !ok)
        }
        val id = system.insert(CalendarMapping.toValues(e, calId, forInsert = true))
        return e.copy(systemEventId = id, dirty = id == null)
    }

    companion object {
        const val READ_ONLY = "This calendar is read-only"
        const val SYNC_OFF = "Sync is off for this calendar"
        private const val TAG = "OpSync"
    }
}
