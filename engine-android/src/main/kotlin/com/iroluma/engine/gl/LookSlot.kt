package com.iroluma.engine.gl

import com.iroluma.core.look.LutBaker
import com.iroluma.core.look.ResolvedLook
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.IntBuffer
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

/** Look prêt pour le GPU : la LUT est cuite hors du fil GL, qui ne fait que l'envoyer. */
class PreparedLook(val look: ResolvedLook, val lut: IntBuffer, val size: Int)

/** Dernier look demandé. Les demandes intermédiaires d'un glissement rapide sont ignorées. */
class LookSlot {
    @Volatile var current: PreparedLook? = null
        private set
    private val wanted = AtomicReference<ResolvedLook?>()

    fun set(look: ResolvedLook, onReady: () -> Unit = {}) {
        if (wanted.getAndSet(look) === null) baker.execute {
            val l = wanted.getAndSet(null) ?: return@execute
            current = prepare(l)
            onReady()
        }
    }

    fun setNow(look: ResolvedLook) { current = prepare(look) }

    private fun prepare(l: ResolvedLook): PreparedLook {
        val cube = LutBaker.bake(l)
        val texels = cube.atlas()
        val buf = ByteBuffer.allocateDirect(texels.size * 4).order(ByteOrder.nativeOrder()).asIntBuffer()
        buf.put(texels).position(0)
        return PreparedLook(l, buf, cube.size)
    }

    private companion object {
        val baker: ExecutorService = Executors.newSingleThreadExecutor { Thread(it, "iroluma-lut").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 } }
    }
}
