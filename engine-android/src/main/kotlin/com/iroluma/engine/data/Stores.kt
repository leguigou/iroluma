package com.iroluma.engine.data

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.okio.OkioSerializer
import androidx.datastore.core.okio.OkioStorage
import com.iroluma.core.data.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import okio.BufferedSink
import okio.BufferedSource
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import java.io.File
import java.io.FileNotFoundException

private class JsonSerializer<T>(private val serializer: KSerializer<T>, override val defaultValue: T) : OkioSerializer<T> {
    override suspend fun readFrom(source: BufferedSource): T = try {
        IrolumaJson.decodeFromString(serializer, source.readUtf8())
    } catch (e: SerializationException) { throw CorruptionException("JSON illisible", e) }
    override suspend fun writeTo(t: T, sink: BufferedSink) { sink.writeUtf8(IrolumaJson.encodeToString(serializer, t)) }
}

private fun <T> store(app: Context, name: String, serializer: KSerializer<T>, default: T, scope: CoroutineScope): DataStore<T> =
    DataStoreFactory.create(
        storage = OkioStorage(FileSystem.SYSTEM, JsonSerializer(serializer, default), producePath = { File(app.filesDir, name).toOkioPath() }),
        corruptionHandler = ReplaceFileCorruptionHandler { Log.w("IrolumaStore", "$name réinitialisé", it); default },
        scope = scope,
    )

class AndroidSettingsRepository(app: Context, scope: CoroutineScope) : SettingsRepository {
    private val store = store(app, "settings.json", AppSettings.serializer(), AppSettings(), scope)
    override val settings: Flow<AppSettings> = store.data
    override suspend fun update(transform: (AppSettings) -> AppSettings) { store.updateData { transform(it) } }
}

class AndroidMediaRepository(private val app: Context, scope: CoroutineScope) : MediaRepository {
    private val store = store(app, "library.json", Library.serializer(), Library(), scope)
    override val library: Flow<Library> = store.data

    override suspend fun add(entry: MediaEntry) { store.updateData { l -> l.copy(entries = l.entries.filter { it.uri != entry.uri } + entry) } }
    override suspend fun update(id: String, transform: (MediaEntry) -> MediaEntry) { store.updateData { l -> l.copy(entries = l.entries.map { if (it.id == id) transform(it) else it }) } }

    override suspend fun edit(transform: (Library) -> Library) { store.updateData { transform(it) } }

    override suspend fun deleteOriginal(id: String): Boolean {
        val u = store.data.first().entries.firstOrNull { it.id == id }?.original ?: return true
        val ok = withContext(Dispatchers.IO) { try { app.contentResolver.delete(Uri.parse(u), null, null) > 0 || !exists(u) } catch (x: SecurityException) { false } }
        if (ok) update(id) { it.copy(original = null, originalBytes = 0) }
        return ok
    }

    override suspend fun delete(id: String): Boolean {
        val e = store.data.first().entries.firstOrNull { it.id == id } ?: return true
        // Une vidéo importée n'appartient pas à l'application : on oublie sa référence, sans toucher au fichier.
        val ok = e.kind == MediaKind.IMPORTED || withContext(Dispatchers.IO) {
            try { app.contentResolver.delete(Uri.parse(e.uri), null, null) > 0 || !exists(e.uri) } catch (x: SecurityException) { false }
        }
        if (ok) store.updateData { l -> l.copy(entries = l.entries.filter { it.id != id }, jobs = l.jobs.filter { it.sourceId != id }) }
        return ok
    }

    override suspend fun prune() {
        val all = store.data.first().entries
        val gone = withContext(Dispatchers.IO) { all.filter { !exists(it.uri) }.map { it.id }.toSet() }
        val lone = withContext(Dispatchers.IO) { all.filter { it.id !in gone && it.original?.let(::exists) == false }.map { it.id }.toSet() }
        if (gone.isNotEmpty() || lone.isNotEmpty()) store.updateData { l ->
            l.copy(entries = l.entries.filter { it.id !in gone }.map { if (it.id in lone) it.copy(original = null, originalBytes = 0) else it }, jobs = l.jobs.filter { it.sourceId !in gone })
        }
    }

    /** Seule une absence certaine compte : un accès refusé ne doit pas effacer l'entrée. */
    private fun exists(uri: String): Boolean = try {
        app.contentResolver.openFileDescriptor(Uri.parse(uri), "r")?.use { true } ?: false
    } catch (e: FileNotFoundException) { false } catch (e: Exception) { true }
}
