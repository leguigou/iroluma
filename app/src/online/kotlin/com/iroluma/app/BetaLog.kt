package com.iroluma.app

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import kotlinx.serialization.json.*
import java.io.File
import java.io.IOException
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Journal technique et pannes d'un bêta-testeur, sur le téléphone seulement : rien ici ne connaît le réseau.
 * Une panne est un fichier de [errors], qui attend le prochain envoi.
 */
internal class BetaLog(private val folder: File, private val version: String, private val clock: () -> Long) {
    private val errors = File(folder, "errors")
    private val lines = ArrayDeque<String>()
    private val file = File(folder, "journal.txt")
    /** Les dernières lignes avant la fermeture précédente : elles racontent ce qui a précédé une panne. */
    private var before = ""
    private val stamp = SimpleDateFormat("HH:mm:ss", Locale.ROOT)
    private var chained: Thread.UncaughtExceptionHandler? = null
    private var mine: Thread.UncaughtExceptionHandler? = null

    fun start() = synchronized(lines) { before = try { if (file.isFile) file.readText().takeLast(MAX_JOURNAL) else "" } catch (e: IOException) { "" }; lines.clear(); file.delete() }

    /** Écrit aussi sur le disque : après un blocage ou une panne du moteur, la mémoire est perdue. */
    fun note(line: String) { synchronized(lines) {
        val l = "${stamp.format(Date(clock()))} ${line.take(160)}"
        lines.addLast(l); if (lines.size > MAX_LINES) lines.removeFirst()
        try { folder.mkdirs(); if (file.length() > 4 * MAX_JOURNAL) file.writeText(lines.joinToString("\n", postfix = "\n")) else file.appendText(l + "\n") } catch (e: IOException) { /* Le journal est un plus : l'application continue sans lui. */ }
    } }

    fun add(kind: String, title: String, detail: String, at: Long = clock(), journal: String = synchronized(lines) { lines.joinToString("\n") }) {
        try {
            errors.mkdirs(); val waiting = errors.list().orEmpty().size
            // Une panne répétée cent fois n'apprend rien de plus, et ne doit pas remplir le téléphone.
            if (waiting >= MAX_WAITING) return
            val id = newId()
            File(errors, "$id.json").writeText(buildJsonObject {
                put("id", id); put("at", at / 1000); put("kind", kind); put("title", cleaned(title).take(200)); put("detail", cleaned(detail).take(MAX_DETAIL)); put("journal", journal.takeLast(MAX_JOURNAL)); put("version", version)
            }.toString())
        } catch (e: IOException) { /* Téléphone plein : la panne n'est pas notée. */ }
    }

    /** Fermeture brutale : la panne est écrite, puis Android fait son travail habituel. */
    fun catchCrashes() {
        if (mine != null) return
        val usual = Thread.getDefaultUncaughtExceptionHandler(); chained = usual
        mine = Thread.UncaughtExceptionHandler { t, e ->
            // Le test a pu se terminer entre-temps ; et rien ne doit masquer la première panne.
            try { if (mine != null) crash(t.name, e) } catch (again: Throwable) { /* Android reprend la main. */ }
            usual?.uncaughtException(t, e)
        }.also(Thread::setDefaultUncaughtExceptionHandler)
    }
    fun crash(thread: String, e: Throwable) = add("crash", "${e.javaClass.simpleName} : ${e.message.orEmpty()}".trimEnd(' ', ':'), "$thread\n" + e.stackTraceToString())
    fun release() { if (mine != null && Thread.getDefaultUncaughtExceptionHandler() === mine) Thread.setDefaultUncaughtExceptionHandler(chained); mine = null }

    /** Application figée, moteur tombé, mémoire épuisée : Android ne le dit qu'à l'ouverture suivante, et depuis Android 11. */
    fun exits(app: Context, since: Long): Long {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return since
        val all = try { app.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 10) } catch (e: RuntimeException) { return since }
        for (x in all.filter { it.timestamp > since }) {
            val kind = when (x.reason) {
                ApplicationExitInfo.REASON_ANR -> "freeze"
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "native"
                // En arrière-plan, Android ferme les applications pour faire de la place : ce n'est pas une panne.
                ApplicationExitInfo.REASON_LOW_MEMORY -> if (x.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE) "memory" else null
                else -> null
            } ?: continue
            val trace = if (kind == "freeze") try { x.traceInputStream?.bufferedReader()?.use { r -> r.readText().let { t -> t.substring(t.indexOf("\"main\"").coerceAtLeast(0)) } } } catch (e: IOException) { null } else null
            add(kind, x.description?.takeIf { it.isNotBlank() } ?: kind, trace.orEmpty(), x.timestamp, before)
        }
        return all.maxOfOrNull { it.timestamp }?.coerceAtLeast(since) ?: since
    }

    /** Avertissements que l'application et ses bibliothèques ont écrits pour elle-même. Android n'en montre pas d'autres. */
    fun system(): String = try {
        val p = ProcessBuilder("logcat", "-d", "-t", "120", "-v", "time", "*:W").redirectErrorStream(true).start()
        p.inputStream.bufferedReader().use { it.readText() }
    } catch (e: IOException) { "" }

    companion object {
        const val MAX_DETAIL = 12_000; const val MAX_JOURNAL = 8000; const val MAX_LINES = 150; const val MAX_WAITING = 20
        private val private = Regex("""(content|file|https?)://\S+|/(storage|sdcard|data)/\S+""")
        /** Ni adresse, ni nom de fichier : un journal parle de l'application, pas des images. */
        fun cleaned(text: String) = private.replace(text, "…")
        fun newId() = ByteArray(16).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
    }
}
