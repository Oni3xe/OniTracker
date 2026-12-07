package com.oni3xe.opsync

import com.oni3xe.opsync.data.AccentChoices
import com.oni3xe.opsync.data.AccentDefaults
import com.oni3xe.opsync.data.AccentId
import com.oni3xe.opsync.data.AccentPolicy
import com.oni3xe.opsync.data.LauncherPush
import com.oni3xe.opsync.data.Event
import com.oni3xe.opsync.data.EventQuery
import com.oni3xe.opsync.data.Importance
import com.oni3xe.opsync.data.Task
import com.oni3xe.opsync.data.TaskBoard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class FlagCountdownSearchTaskTest {
    private fun at(text: String): Long = LocalDateTime.parse(text).toInstant(ZoneOffset.UTC).toEpochMilli()

    @Test fun normalHasNoFlagAndCriticalOutranks() {
        assertNull(Importance.NORMAL.flag())
        assertEquals("SPECIAL", Importance.SPECIAL.flag())
        assertEquals("IMPORTANT", Importance.IMPORTANT.flag())
        assertEquals("CRITICAL", Importance.CRITICAL.flag())
        assertEquals(Importance.NORMAL, Importance.parse(null))
        assertEquals(Importance.NORMAL, Importance.parse("nope"))
        assertEquals(
            Importance.CRITICAL,
            Importance.highest(listOf(Importance.NORMAL, Importance.SPECIAL, Importance.CRITICAL, Importance.IMPORTANT)),
        )
    }

    @Test fun defaultAccentsArePhantomGoldChopperCyan() {
        assertEquals(AccentId.PHANTOM, AccentDefaults.special)
        assertEquals(AccentId.GOLD, AccentDefaults.important)
        assertEquals(AccentId.CHOPPER, AccentDefaults.critical)
        assertEquals(AccentId.CYAN, AccentDefaults.nowLine)
        assertEquals("purple", AccentId.PHANTOM.themeId())
        assertEquals("noir", AccentId.CHOPPER.themeId())
        assertNull(AccentId.GOLD.themeId())
    }

    @Test fun openTasksPutADueDateBeforeAnUndatedOne() {
        val later = Task(id = 1, title = "Later", dueUtc = 20)
        val sooner = Task(id = 2, title = "Sooner", dueUtc = 10)
        val none = Task(id = 3, title = "Whenever")
        assertEquals(listOf("Sooner", "Later", "Whenever"), TaskBoard.open(listOf(none, later, sooner)).map { it.title })
    }

    @Test fun launcherPushDoesNotOverrideFlagOrNowLineColours() {
        val local = AccentChoices(
            nowLine = AccentId.NEON,
            special = AccentId.SAKURA,
            important = AccentId.EMBER,
            critical = AccentId.CHOPPER,
        )
        val push = LauncherPush(
            themeId = "purple",
            glass = true,
            shadow = true,
            wallpaperUri = "content://com.oni3xe.cybrlauncher.chromekit.theme/wallpaper/katana",
            background = "import",
            blurStyle = "glass",
        )
        val kept = AccentPolicy.afterLauncherPush(local, push)
        assertEquals(local, kept)
        assertEquals(AccentId.NEON, kept.nowLine)
        assertEquals(AccentId.SAKURA, kept.special)
        assertEquals(AccentId.EMBER, kept.important)
        assertEquals(AccentId.CHOPPER, kept.critical)
        assertEquals(local, AccentPolicy.afterLauncherPush(local, push = null))
    }

    @Test fun searchMatchesTextAndIncludedFlags() {
        val events = listOf(
            event("Standup", 0, Importance.NORMAL, "Lab"),
            event("Launch", 1, Importance.CRITICAL, "Pad"),
            event("Dinner", 2, Importance.SPECIAL, "Home"),
        )
        assertEquals(listOf("Standup", "Dinner"), EventQuery.match(events, " ", setOf(Importance.NORMAL, Importance.SPECIAL)).map { it.title })
        assertEquals(listOf("Launch"), EventQuery.match(events, "pad", Importance.entries.toSet()).map { it.title })
        assertTrue(EventQuery.match(events, "lab", setOf(Importance.CRITICAL)).isEmpty())
    }

    @Test fun completingATaskMovesItToTheDoneList() {
        val open = Task(id = 1, title = "Buy milk", dueUtc = 10)
        val done = Task(id = 2, title = "Sent", completed = true)
        assertEquals(listOf("Buy milk"), TaskBoard.open(listOf(done, open)).map { it.title })
        val flipped = TaskBoard.toggle(open)
        assertTrue(flipped.completed)
        assertEquals(listOf("Buy milk", "Sent"), TaskBoard.done(listOf(done, flipped)).map { it.title }.sorted())
        assertFalse(TaskBoard.toggle(flipped).completed)
        assertEquals(listOf("Title is required"), TaskBoard.validate(Task(title = "  ")))
    }

    private fun event(
        title: String,
        start: Long,
        importance: Importance = Importance.NORMAL,
        location: String = "",
    ) = Event(
        title = title,
        startUtc = start,
        endUtc = start + 3_600_000,
        timeZone = "UTC",
        location = location,
        importance = importance,
    )
}
