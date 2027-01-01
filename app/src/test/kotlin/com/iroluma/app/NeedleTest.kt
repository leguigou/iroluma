package com.iroluma.app

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import com.iroluma.ui.design.needle
import kotlin.math.abs
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** L'aiguille du posemètre glisse entre deux mesures : ni marche, ni arrêt, ni à-coup. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NeedleTest {
    private object Nothing : AbstractApplier<Unit>(Unit) {
        override fun insertBottomUp(index: Int, instance: Unit) = Unit
        override fun insertTopDown(index: Int, instance: Unit) = Unit
        override fun move(from: Int, to: Int, count: Int) = Unit
        override fun remove(index: Int, count: Int) = Unit
        override fun onClear() = Unit
    }

    @Test fun theNeedleGlidesBetweenReadings() {
        val clock = BroadcastFrameClock()
        runBlocking(clock) {
            val ev = mutableStateOf<Float?>(-2f); lateinit var hand: State<Float>; var now = 0L
            val recomposer = Recomposer(coroutineContext); val job = launch(start = CoroutineStart.UNDISPATCHED) { recomposer.runRecomposeAndApplyChanges() }
            Composition(Nothing, recomposer).setContent { hand = needle(ev.value) }
            suspend fun frame(): Float { Snapshot.sendApplyNotifications(); repeat(6) { yield() }; now += 16_666_667; clock.sendFrame(now); repeat(6) { yield() }; return hand.value }
            repeat(5) { frame() }
            val path = mutableListOf(hand.value)
            // La lumière monte régulièrement, mesurée cinq fois par seconde seulement.
            for (step in 1..15) { ev.value = -2f + step * .25f; repeat(12) { path += frame() } }
            val moves = path.zipWithNext { a, b -> b - a }.drop(36); val jolt = moves.zipWithNext { a, b -> abs(b - a) }.max()
            println("aiguille : pas de ${moves.min()} à ${moves.max()}, écart $jolt")
            assertTrue("elle s'arrête entre deux mesures : ${moves.min()}", moves.min() > .012f)
            assertTrue("elle bondit : ${moves.max()}", moves.max() < .032f)
            assertTrue("elle donne des à-coups : $jolt", jolt < .004f)
            repeat(180) { frame() }
            assertEquals(1.75f, hand.value, .01f)
            recomposer.cancel(); job.join()
        }
    }
}
