package com.oni3xe.opsync.data

import com.oni3xe.opsync.calendar.CalendarMapping
import com.oni3xe.opsync.data.Importance
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.CancellationException

/**
 * Tolerant RFC 5545 reader for the Scheduler import contract.
 * VALARM, VTODO, VTIMEZONE and any other component are ignored.
 * A bad VEVENT is skipped. A file with no VCALENDAR or no VEVENT is rejected.
 * Nothing here touches the network or the filesystem.
 */
object IcsParser {
    const val MAX_BYTES = 1_048_576
    const val MAX_EVENTS = 500

    data class Event(
        val uid: String,
        val summary: String,
        val location: String,
        val description: String,
        val startUtc: Long,
        val endUtc: Long,
        val timeZone: String,
        val allDay: Boolean,
        val rrule: String?,
        val sequence: Int,
        /** Later of DTSTAMP and LAST-MODIFIED, when either parsed. Null if both are missing. */
        val revisionUtc: Long?,
        val cancelled: Boolean,
        /** Set only when the file carries X-OPSYNC-IMPORTANCE. */
        val importance: Importance? = null,
        /** Set only when the file carries X-OPSYNC-COUNTDOWN. */
        val countdown: Boolean? = null,
    )

    data class Skip(val uid: String, val title: String, val reason: String)

    data class Calendar(
        val method: String?,
        val name: String?,
        val events: List<Event>,
        val skipped: List<Skip>,
    )

    sealed class Result {
        data class Ok(val calendar: Calendar) : Result()
        data class Rejected(val message: String) : Result()
    }

    fun parse(
        text: String,
        floating: ZoneId,
        byteSize: Int = text.toByteArray(Charsets.UTF_8).size,
        /** Preview dismiss. Checked while unfolding and while reading lines. */
        cancelled: () -> Boolean = { false },
    ): Result {
        if (cancelled()) throw CancellationException("import dismissed")
        if (byteSize > MAX_BYTES) return Result.Rejected("File is larger than 1 MB.")
        val lines = try {
            unfold(text, cancelled)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return Result.Rejected("Could not read that file.")
        }
        var sawCalendar = false
        var veventCount = 0
        var method: String? = null
        var name: String? = null
        val events = mutableListOf<Event>()
        val skipped = mutableListOf<Skip>()
        val stack = ArrayDeque<String>()
        var current: MutableMap<String, Prop>? = null

        fun finish(props: MutableMap<String, Prop>) {
            when (val built = build(props, floating)) {
                is Built.Ok -> events += built.event
                is Built.Skip -> skipped += built.skip
            }
        }

        for ((i, line) in lines.withIndex()) {
            if (i and 255 == 0 && cancelled()) throw CancellationException("import dismissed")
            val prop = split(line) ?: continue
            when (prop.name) {
                "BEGIN" -> {
                    val comp = prop.value.trim().uppercase()
                    when {
                        comp == "VCALENDAR" && stack.isEmpty() -> {
                            sawCalendar = true
                            stack.addLast(comp)
                        }
                        comp == "VEVENT" && stack.lastOrNull() == "VCALENDAR" -> {
                            veventCount++
                            if (veventCount > MAX_EVENTS) {
                                return Result.Rejected("File has more than $MAX_EVENTS events.")
                            }
                            current = mutableMapOf()
                            stack.addLast(comp)
                        }
                        else -> stack.addLast(comp)
                    }
                }
                "END" -> {
                    if (stack.isEmpty()) continue
                    val open = stack.removeLast()
                    val props = current
                    if (open == "VEVENT" && props != null && stack.lastOrNull() == "VCALENDAR") {
                        finish(props)
                        current = null
                    }
                }
                else -> {
                    val props = current
                    when {
                        props != null && stack.lastOrNull() == "VEVENT" -> props[prop.name] = prop
                        stack.lastOrNull() == "VCALENDAR" && props == null -> {
                            if (prop.name == "METHOD") method = prop.value.trim().uppercase().ifBlank { null }
                            if (prop.name == "X-WR-CALNAME") name = unescape(prop.value).trim().ifBlank { null }
                        }
                    }
                }
            }
        }
        // An unclosed VEVENT is still attempted, so a truncated component is skipped instead of crashing.
        current?.let { finish(it) }
        if (!sawCalendar) return Result.Rejected("This file has no VCALENDAR.")
        if (veventCount == 0) return Result.Rejected("This file has no VEVENT.")
        return Result.Ok(Calendar(method, name, events, skipped))
    }

    private class Prop(val name: String, val params: Map<String, String>, val value: String)

    private sealed class Built {
        data class Ok(val event: Event) : Built()
        data class Skip(val skip: IcsParser.Skip) : Built()
    }

    private fun build(props: Map<String, Prop>, floating: ZoneId): Built {
        fun skip(uid: String, title: String, reason: String) = Built.Skip(Skip(uid, title, reason))
        val uidRaw = props["UID"]?.let { unescape(it.value).trim() }.orEmpty()
        val summary = props["SUMMARY"]?.let { unescape(it.value).trim() }.orEmpty()
        val title = summary.ifBlank { "(no title)" }
        if (uidRaw.isEmpty()) return skip("(no uid)", title, "missing UID")
        if (uidRaw.length > IcsImport.MAX_UID) return skip(uidRaw.take(IcsImport.MAX_UID), title, "UID too long")
        val startProp = props["DTSTART"] ?: return skip(uidRaw, title, "missing DTSTART")
        val start = parseWhen(startProp.value, startProp.params, floating) ?: return skip(uidRaw, title, "bad DTSTART")
        val end = when {
            props["DTEND"] != null -> {
                val p = props.getValue("DTEND")
                parseWhen(p.value, p.params, floating) ?: return skip(uidRaw, title, "bad DTEND")
            }
            props["DURATION"] != null -> {
                val ms = CalendarMapping.parseDuration(props.getValue("DURATION").value) ?: return skip(uidRaw, title, "bad DURATION")
                if (ms <= 0) return skip(uidRaw, title, "bad DURATION")
                When(start.utc + ms, start.allDay, start.zone)
            }
            start.allDay -> When(start.utc + 86_400_000L, true, "UTC")
            else -> When(start.utc + 3_600_000L, false, start.zone)
        }
        val endUtc = if (start.allDay && end.utc <= start.utc) start.utc + 86_400_000L else end.utc
        if (!start.allDay && endUtc <= start.utc) return skip(uidRaw, title, "end before start")
        val sequence = when (val raw = props["SEQUENCE"]?.value?.trim()) {
            null, "" -> 0
            else -> raw.toIntOrNull()?.takeIf { it >= 0 } ?: return skip(uidRaw, title, "bad SEQUENCE")
        }
        val rrule = props["RRULE"]?.value?.trim()?.ifBlank { null }
        val stamps = listOfNotNull(props["DTSTAMP"], props["LAST-MODIFIED"]).mapNotNull {
            parseWhen(it.value, it.params, ZoneOffset.UTC)?.utc
        }
        val status = props["STATUS"]?.value?.trim()?.uppercase()
        return Built.Ok(
            Event(
                uid = uidRaw,
                summary = summary,
                location = props["LOCATION"]?.let { unescape(it.value) }.orEmpty(),
                description = props["DESCRIPTION"]?.let { unescape(it.value) }.orEmpty(),
                startUtc = start.utc,
                endUtc = endUtc,
                timeZone = if (start.allDay) "UTC" else start.zone,
                allDay = start.allDay,
                rrule = rrule,
                sequence = sequence,
                revisionUtc = stamps.maxOrNull(),
                cancelled = status == "CANCELLED",
                importance = props["X-OPSYNC-IMPORTANCE"]?.value?.trim()?.let { Importance.parse(it).takeIf { parsed -> parsed.name.equals(it.trim(), true) } },
                countdown = when (props["X-OPSYNC-COUNTDOWN"]?.value?.trim()?.uppercase()) {
                    "TRUE", "1" -> true
                    "FALSE", "0" -> false
                    else -> null
                },
            ),
        )
    }

    private data class When(val utc: Long, val allDay: Boolean, val zone: String)

    private fun parseWhen(raw: String, params: Map<String, String>, floating: ZoneId): When? {
        val value = raw.trim()
        val date = DATE.matchEntire(value)
        val dateTime = DATETIME.matchEntire(value)
        val forceDate = params["VALUE"].equals("DATE", ignoreCase = true)
        return try {
            if (forceDate || (date != null && dateTime == null)) {
                val m = date ?: return null
                val d = LocalDate.of(g(m, 1), g(m, 2), g(m, 3))
                When(d.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), true, "UTC")
            } else {
                val m = dateTime ?: return null
                val ldt = LocalDateTime.of(g(m, 1), g(m, 2), g(m, 3), g(m, 4), g(m, 5), g(m, 6))
                val zone = when {
                    m.groupValues[7] == "Z" -> ZoneOffset.UTC
                    params.containsKey("TZID") -> zoneOf(params.getValue("TZID"))
                    else -> floating
                }
                When(ldt.atZone(zone).toInstant().toEpochMilli(), false, zone.id)
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun g(m: MatchResult, i: Int) = m.groupValues[i].toInt()

    /**
     * Unfolds folded lines in linear time. Each logical line is one StringBuilder; continuation
     * bytes are appended, never copied by string concatenation.
     */
    internal fun unfold(text: String, cancelled: () -> Boolean = { false }): List<String> {
        val source = if (text.startsWith("\uFEFF")) text.substring(1) else text
        val out = ArrayList<String>()
        val current = StringBuilder()
        var open = false
        var start = 0
        var lines = 0
        val n = source.length
        while (start <= n) {
            if ((lines++ and 255) == 0 && cancelled()) throw CancellationException("import dismissed")
            var end = source.indexOf('\n', start).let { if (it < 0) n else it }
            var contentEnd = end
            if (contentEnd > start && source[contentEnd - 1] == '\r') contentEnd--
            if (contentEnd > start) {
                val cont = open && (source[start] == ' ' || source[start] == '\t')
                if (cont) {
                    current.append(source, start + 1, contentEnd)
                } else {
                    if (open) {
                        out.add(current.toString())
                        current.setLength(0)
                    }
                    current.append(source, start, contentEnd)
                    open = true
                }
            }
            if (end == n) break
            start = end + 1
        }
        if (open) out.add(current.toString())
        return out
    }

    /** Windows TZID names Outlook still writes, mapped to IANA. Unknown names are left for ZoneId. */
    private fun zoneOf(tzid: String): ZoneId {
        val iana = WINDOWS_ZONES[tzid] ?: tzid
        return ZoneId.of(iana)
    }

    private val WINDOWS_ZONES = mapOf(
        "Eastern Standard Time" to "America/New_York",
        "Central Standard Time" to "America/Chicago",
        "Mountain Standard Time" to "America/Denver",
        "US Mountain Standard Time" to "America/Phoenix",
        "Pacific Standard Time" to "America/Los_Angeles",
        "Alaskan Standard Time" to "America/Anchorage",
        "Hawaiian Standard Time" to "Pacific/Honolulu",
        "Atlantic Standard Time" to "America/Halifax",
        "Newfoundland Standard Time" to "America/St_Johns",
        "Canada Central Standard Time" to "America/Regina",
        "Central America Standard Time" to "America/Guatemala",
        "SA Pacific Standard Time" to "America/Bogota",
        "E. South America Standard Time" to "America/Sao_Paulo",
        "GMT Standard Time" to "Europe/London",
        "W. Europe Standard Time" to "Europe/Berlin",
        "Romance Standard Time" to "Europe/Paris",
        "Central Europe Standard Time" to "Europe/Budapest",
        "Central European Standard Time" to "Europe/Warsaw",
        "Russian Standard Time" to "Europe/Moscow",
        "India Standard Time" to "Asia/Kolkata",
        "China Standard Time" to "Asia/Shanghai",
        "Tokyo Standard Time" to "Asia/Tokyo",
        "AUS Eastern Standard Time" to "Australia/Sydney",
        "UTC" to "UTC",
    )

    internal fun unescape(s: String): String {
        val out = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            if (s[i] == '\\' && i + 1 < s.length) {
                val n = s[i + 1]
                out.append(if (n == 'n' || n == 'N') '\n' else n)
                i += 2
            } else {
                out.append(s[i])
                i++
            }
        }
        return out.toString()
    }

    private fun split(line: String): Prop? {
        var i = 0
        val name = StringBuilder()
        while (i < line.length && line[i] != ';' && line[i] != ':') name.append(line[i++])
        if (name.isEmpty()) return null
        val params = linkedMapOf<String, String>()
        while (i < line.length && line[i] == ';') {
            i++
            val key = StringBuilder()
            while (i < line.length && line[i] != '=' && line[i] != ';' && line[i] != ':') key.append(line[i++])
            var value = ""
            if (i < line.length && line[i] == '=') {
                i++
                if (i < line.length && line[i] == '"') {
                    i++
                    val v = StringBuilder()
                    while (i < line.length && line[i] != '"') v.append(line[i++])
                    if (i < line.length && line[i] == '"') i++
                    value = v.toString()
                } else {
                    val v = StringBuilder()
                    while (i < line.length && line[i] != ';' && line[i] != ':') v.append(line[i++])
                    value = v.toString()
                }
            }
            if (key.isNotEmpty()) params[key.toString().uppercase()] = value
        }
        if (i >= line.length || line[i] != ':') return null
        return Prop(name.toString().uppercase(), params, line.substring(i + 1))
    }

    private val DATE = Regex("""^(\d{4})(\d{2})(\d{2})$""")
    private val DATETIME = Regex("""^(\d{4})(\d{2})(\d{2})T(\d{2})(\d{2})(\d{2})(Z)?$""")
}
