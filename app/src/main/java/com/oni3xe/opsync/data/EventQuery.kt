package com.oni3xe.opsync.data

/** Search text plus an include-set of importance flags. An empty query matches every included flag. */
object EventQuery {
    fun match(events: List<Event>, query: String, included: Set<Importance>): List<Event> {
        val q = query.trim().lowercase()
        return events.filter { e ->
            e.importance in included && (
                q.isEmpty() ||
                    e.title.lowercase().contains(q) ||
                    e.location.lowercase().contains(q) ||
                    e.notes.lowercase().contains(q)
                )
        }
    }
}
