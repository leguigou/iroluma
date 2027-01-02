package com.iroluma.app

import com.iroluma.core.data.Site
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

// Les deux seules façons de joindre iroluma.deloffre.fr : lire un fichier de /apk/, ou poser une question en JSON.
private const val BASE = Site.URL + "/apk/"

internal fun openHttps(name: String): InputStream = openHttps(name, null)
/** [trial] : code du mode essai, seul ajout possible à une demande. */
internal fun openHttps(name: String, trial: String?): InputStream {
    val c = URL(BASE + name).openConnection() as HttpsURLConnection
    // Aucune redirection : le fichier vient de ce site ou n'est pas pris.
    c.instanceFollowRedirects = false; c.connectTimeout = 10_000; c.readTimeout = 20_000; c.useCaches = false
    c.setRequestProperty("User-Agent", "IROLUMA"); if (trial != null) c.setRequestProperty("X-Iroluma-Trial", trial)
    if (c.responseCode != 200) { c.disconnect(); if (c.responseCode == 404 && name.endsWith(".json")) return "".byteInputStream(); if (c.responseCode == 403) throw RefusedBySite(); throw IOException("HTTP ${c.responseCode}") }
    return c.inputStream
}

internal fun InputStream.readAtMost(max: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream(); val b = ByteArray(8192)
    while (out.size() <= max) { val n = read(b); if (n < 0) return out.toByteArray(); out.write(b, 0, n) }
    throw IOException("Réponse trop longue")
}

/** Une demande au site : (statut, réponse si elle est acceptée). Rien n'est envoyé d'autre que [json]. */
internal fun postSite(path: String, json: String): Pair<Int, String> {
    val c = URL(Site.URL + path).openConnection() as HttpsURLConnection
    try {
        c.instanceFollowRedirects = false; c.connectTimeout = 10_000; c.readTimeout = 20_000; c.useCaches = false
        c.requestMethod = "POST"; c.doOutput = true
        c.setRequestProperty("User-Agent", "IROLUMA"); c.setRequestProperty("Content-Type", "application/json")
        val data = json.toByteArray(); c.setFixedLengthStreamingMode(data.size); c.outputStream.use { it.write(data) }
        val status = c.responseCode
        return status to if (status == 200) c.inputStream.use { s -> s.readAtMost(4096).decodeToString() } else ""
    } finally { c.disconnect() }
}

/** Le site répond, et refuse. */
internal class RefusedBySite : IOException("HTTP 403")

/** Dessin d'un cadre, pris sur le site. Son nom est son empreinte : un fichier altéré est refusé. */
internal fun ((String) -> InputStream).drawing(name: String, size: Long): ByteArray {
    val data = invoke("films/$name").use { it.readAtMost(size.toInt()) }
    if (MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) } != name.substringBefore('.')) throw IOException("empreinte différente")
    return data
}

/** Écrit à part puis renomme : un fichier coupé en plein milieu n'est jamais pris pour bon. */
internal fun File.replaceWith(data: ByteArray) { val part = File("$path.part"); part.writeBytes(data); if (!part.renameTo(this)) { part.delete(); throw IOException("écriture refusée") } }
