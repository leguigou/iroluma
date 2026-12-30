package com.iroluma.core.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/**
 * Développe les prises l'une après l'autre. Un encodeur matériel peut refuser de démarrer quand la caméra vient de
 * s'en servir : [retryable] désigne ces refus passagers, retentés avant d'annoncer un échec.
 */
class DevelopQueue(
    scope: CoroutineScope,
    private val retryable: (Exception) -> Boolean,
    private val onError: (Exception) -> Unit = {},
    private val develop: suspend (ExportRequest, progress: (Float) -> Unit) -> MediaEntry,
) : ExportEngine {
    private val _state = MutableStateFlow<ExportState>(ExportState.Idle)
    override val state: StateFlow<ExportState> = _state
    private val finished = Channel<ExportState>(Channel.UNLIMITED)
    override val results: Flow<ExportState> = finished.receiveAsFlow()
    private val waiting = Channel<ExportRequest>(Channel.UNLIMITED)
    private var current: Job? = null

    init {
        scope.launch {
            for (r in waiting) {
                val job = launch { run(r) }
                current = job; job.join(); current = null
            }
        }
    }

    override fun start(request: ExportRequest) {
        if (_state.value !is ExportState.Running) _state.value = ExportState.Running(request.source.id, 0f, request.jobId)
        waiting.trySend(request)
    }

    override fun cancel() { current?.cancel() }

    private suspend fun run(r: ExportRequest) {
        try {
            val end = attempt(r)
            _state.value = end; finished.trySend(end)
        } catch (e: CancellationException) { _state.value = ExportState.Idle; throw e }
    }

    private suspend fun attempt(r: ExportRequest): ExportState {
        for (pause in RETRY_MS + null) {
            _state.value = ExportState.Running(r.source.id, 0f, r.jobId)
            try {
                return ExportState.Done(develop(r) { _state.value = ExportState.Running(r.source.id, it, r.jobId) }, r.jobId)
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                onError(e)
                if (pause == null || !retryable(e)) break
                delay(pause)
            }
        }
        return ExportState.Failed(r.source.id, r.jobId)
    }

    private companion object { val RETRY_MS = listOf<Long?>(1_500, 5_000) }
}
