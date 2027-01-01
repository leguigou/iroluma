package com.iroluma.core

import java.io.File
import kotlin.test.*

/**
 * Les règles de ARCHITECTURE.md, vérifiées. Un échec ici dit où le code quitte sa place : on déplace le code, on n'assouplit pas la règle.
 * Changer une règle demande une entrée dans DECISIONS.md.
 */
class ArchitectureTest {
    private val root = File(System.getProperty("iroluma.root"))
    private class Source(val path: String, text: String) {
        val lines = text.trimEnd().count { it == '\n' } + 1
        val pkg = Regex("^package (\\S+)", RegexOption.MULTILINE).find(text)?.groupValues?.get(1).orEmpty()
        val imports = Regex("^import (\\S+)", RegexOption.MULTILINE).findAll(text).map { it.groupValues[1] }.toList()
        /** Sans commentaires : une phrase peut citer une classe sans en dépendre. */
        val code = text.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "").replace(Regex("(?<!:)//[^\\n]*"), "")
    }
    private fun sources(dir: String, ext: String = "kt") = File(root, dir).walkTopDown().filter { it.extension == ext && "__pycache__" !in it.path }
        .map { Source(it.relativeTo(root).path, it.readText()) }.sortedBy { it.path }.toList().also { check(it.isNotEmpty()) { dir } }
    private fun none(rule: String, found: List<String>) = assertTrue(found.isEmpty(), "$rule\n" + found.joinToString("\n"))

    private val core = sources("core/src/commonMain"); private val ui = sources("ui/src"); private val engine = sources("engine-android/src"); private val app = sources("app/src")

    @Test fun modulesKeepTheirPlace() {
        fun ban(rule: String, files: List<Source>, vararg prefixes: String) = none(rule, files.flatMap { f -> prefixes.filter { p -> Regex("(?<![\\w.])" + Regex.escape(p)).containsMatchIn(f.code) }.map { "${f.path} : $it" } })
        ban("core ne connaît ni Android, ni Compose, ni les autres modules", core, "android.", "androidx.", "org.jetbrains.compose", "com.iroluma.ui", "com.iroluma.engine", "com.iroluma.app")
        ban("ui ne connaît ni la caméra, ni l'encodeur, ni l'application", ui, "androidx.camera", "androidx.media3", "android.opengl", "com.iroluma.engine", "com.iroluma.app")
        ban("l'interface partagée ne connaît pas Android", ui.filter { "commonMain" in it.path }, "android.", "java.")
        ban("le moteur ne connaît pas l'interface", engine, "com.iroluma.ui", "com.iroluma.app", "androidx.compose")
    }

    /** De bas en haut : un dossier n'utilise que ceux qui le précèdent. C'est ce qui interdit les boucles. */
    @Test fun layersOnlyLookDown() {
        layers("com.iroluma.core", core, listOf("model", "look", "render", "camera", "data"))
        layers("com.iroluma.engine", engine, listOf("gl", "data", "media", "camera"))
        layers("com.iroluma.ui", ui, listOf("state", "design", "parts", "camera", "screens"), apart = setOf("camera" to "screens", "state" to "design"))
    }
    private fun layers(base: String, files: List<Source>, order: List<String>, apart: Set<Pair<String, String>> = emptySet()) {
        none("Ordre de $base : ${order.joinToString(" < ")}", files.filter { it.pkg.startsWith("$base.") }.flatMap { f ->
            val own = f.pkg.removePrefix("$base.").substringBefore('.'); assertTrue(own in order, "${f.path} : dossier « $own » à ajouter ici et dans ARCHITECTURE.md")
            order.filter { it != own && Regex(Regex.escape("$base.$it") + "\\b").containsMatchIn(f.code) && (order.indexOf(it) > order.indexOf(own) || (it to own) in apart) }.map { "${f.path} utilise $it" }
        })
    }

    /** Hors ligne : seule la version du site parle au réseau. La facturation de Google Play passe par son service. */
    @Test fun networkStaysInTheSiteFlavour() = none("Réseau hors de app/src/site", (core + ui + engine + app).filter { "/site/" !in it.path && "Test/" !in it.path && "/test/" !in it.path }
        .filter { Regex("java\\.net\\.(?!URI\\b|URLDecoder|URLEncoder)|HttpURLConnection|okhttp|openConnection|WebView").containsMatchIn(it.code) }.map { it.path })

    /** Un fichier trop long a plusieurs métiers. Les plafonds des anciens ne font que baisser. */
    @Test fun filesStayReadable() {
        val known = mapOf("AndroidCameraEngine.kt" to 805, "Shaders.kt" to 515, "Osd.kt" to 425, "AndroidPlatform.kt" to 385, "FilmRenderer.kt" to 335)
        val main = (core + ui + engine + app).filter { "est/" !in it.path }
        none("Plus de $LIMIT lignes : en sortir une partie dans un fichier voisin", main.filter { it.lines > (known[File(it.path).name] ?: LIMIT) }.map { "${it.path} : ${it.lines}" })
        none("Plafond devenu inutile : le baisser ou le retirer", known.filter { (name, max) -> main.first { it.path.endsWith("/$name") }.lines.let { it <= LIMIT || it < max - 40 } }.map { "${it.key} : ${it.value}" })
        none("Plus de 460 lignes dans server/", sources("server", "py").filter { it.lines > 460 && !it.path.endsWith("qrcodegen.py") && !it.path.endsWith("test_app.py") }.map { "${it.path} : ${it.lines}" })
    }

    /** Une fonction par classe de `state/` : le noyau ne regrossit pas. */
    @Test fun theModelStaysSmall() = assertTrue(ui.first { it.path.endsWith("state/AppModel.kt") }.lines <= 180, "AppModel.kt : une fonction nouvelle a sa propre classe dans state/")

    @Test fun serverDataKnowsNothingOfTheWeb() {
        val py = sources("server", "py").associateBy { File(it.path).nameWithoutExtension }
        fun uses(name: String) = Regex("^\\s*(?:from|import) (\\w+)", RegexOption.MULTILINE).findAll(py.getValue(name).code).map { it.groupValues[1] }.toSet()
        val data = listOf("unlocks", "referral", "films", "film_doc", "beta", "tickets")
        none("Données et règles : ni HTTP, ni HTML, ni configuration", data.flatMap { n -> uses(n).filter { it in setOf("http", "html", "config", "store", "base", "app") || it.startsWith("routes_") }.map { "$n.py : $it" } })
        none("Une partie ne connaît que l'administration commune", py.keys.filter { it.startsWith("routes_") }.flatMap { n -> uses(n).filter { it == "app" || it.startsWith("routes_") && it != "routes_admin" }.map { "$n.py : $it" } })
    }

    /** Le guide est lu en premier par qui modifie le code : tout ce qu'on peut y chercher y est nommé. */
    @Test fun theGuideNamesEverything() {
        val guide = File(root, "ARCHITECTURE.md").readText()
        val files = ui.filter { "/state/" in it.path || "/parts/" in it.path || "/camera/" in it.path || "/design/" in it.path } + core + engine + app.filter { "/main/" in it.path || "/site/" in it.path }
        none("À ajouter dans ARCHITECTURE.md", (files.map { File(it.path).nameWithoutExtension.substringBefore('.') } + sources("server", "py").map { File(it.path).name }).distinct().filter { !Regex("\\b" + Regex.escape(it) + "\\b").containsMatchIn(guide) })
    }

    private companion object { const val LIMIT = 300 }
}
