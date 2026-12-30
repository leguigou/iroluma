package com.iroluma.core

import com.iroluma.core.data.*
import com.iroluma.core.look.*
import com.iroluma.core.model.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class DevelopQueueTest {
    private class Busy : Exception()
    private class Broken : Exception()
    private val look = LookResolver.resolve(FilmProfile(id = "x", name = "X", description = LocalizedText(mapOf("en" to "x")), cartridge = Cartridge("#000", "#FFF")), LookAdjustments())
    private fun entry(id: String) = MediaEntry(id, "file:$id", 0, 1000, 1, 640, 480, MediaKind.ORIGINAL)
    private fun request(id: String) = ExportRequest(entry(id), look)
    private fun ends(l: List<ExportState>) = l.map { when (it) { is ExportState.Done -> it.entry.id; is ExportState.Failed -> "échec ${it.sourceId}"; else -> "?" } }

    private fun TestScope.queue(develop: suspend (ExportRequest) -> MediaEntry): Pair<DevelopQueue, List<ExportState>> {
        val q = DevelopQueue(backgroundScope, { it is Busy }) { r, _ -> develop(r) }
        val seen = mutableListOf<ExportState>()
        backgroundScope.launch { q.results.toList(seen) }
        return q to seen
    }

    @Test fun takesAreDevelopedOneAfterTheOther() = runTest {
        var active = 0; var most = 0
        val (q, seen) = queue { active++; most = maxOf(most, active); delay(100); active--; entry("dev-" + it.source.id) }
        q.start(request("a")); q.start(request("b")); q.start(request("c"))
        assertEquals(ExportState.Running("a", 0f), q.state.value)
        advanceTimeBy(1000)
        assertEquals(1, most); assertEquals(listOf("dev-a", "dev-b", "dev-c"), ends(seen))
    }

    @Test fun busyEncoderIsTriedAgain() = runTest {
        var tries = 0
        val (q, seen) = queue { if (++tries < 3) throw Busy(); entry("ok") }
        q.start(request("a")); advanceTimeBy(20_000)
        assertEquals(3, tries); assertEquals(listOf("ok"), ends(seen))
    }

    @Test fun failureIsAnnouncedOnceAndNextTakeContinues() = runTest {
        var tries = 0
        val (q, seen) = queue { if (it.source.id == "b") entry("ok") else { tries++; if (it.source.id == "a") throw Broken() else throw Busy() } }
        q.start(request("a")); q.start(request("b")); advanceTimeBy(20_000)
        assertEquals(1, tries); assertEquals(listOf("échec a", "ok"), ends(seen))
        tries = 0; q.start(request("c")); advanceTimeBy(20_000)
        assertEquals(3, tries); assertEquals("échec c", ends(seen).last())
    }

    @Test fun cancelStopsOnlyTheCurrentTake() = runTest {
        val (q, seen) = queue { delay(100); entry("dev-" + it.source.id) }
        q.start(request("a")); q.start(request("b")); advanceTimeBy(50)
        q.cancel(); advanceTimeBy(1000)
        assertEquals(listOf("dev-b"), ends(seen))
        q.start(request("c")); advanceTimeBy(50); q.cancel(); runCurrent()
        assertEquals(ExportState.Idle, q.state.value)
    }
}
