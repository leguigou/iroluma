package com.iroluma.core.data

import com.iroluma.core.look.Recipe
import kotlinx.serialization.Serializable

/** Projets emportés dans une sauvegarde. */
enum class BackupScope { NONE, FAVORITES, ALL }

data class BackupChoice(val preferences: Boolean = true, val collection: Boolean = true, val projects: BackupScope = BackupScope.NONE, val originals: Boolean = true)

/** Ce que la personne a créé ou reçu. À la restauration, il s'ajoute à ce qui est déjà là. */
@Serializable
data class Collection(
    val recipes: List<Recipe> = emptyList(),
    val luts: List<LutRef> = emptyList(),
    val bodies: List<String> = emptyList(),
    val overlays: List<String> = emptyList(),
    val favoriteProfiles: Set<String> = emptySet(),
) { val size get() = recipes.size + bodies.size + overlays.size }

/** Un projet : une prise, sa pellicule et ses réglages. [file] et [originalFile] sont ses fichiers dans l'archive. */
@Serializable
data class BackupItem(val entry: MediaEntry, val file: String, val originalFile: String? = null) {
    val bytes get() = entry.sizeBytes + if (originalFile != null) entry.originalBytes else 0
}

/**
 * Sommaire d'une sauvegarde, premier fichier de l'archive. Les droits Premium, les codes et le parrainage n'y sont jamais :
 * ils tiennent à un téléphone, et une sauvegarde peut se prêter.
 */
@Serializable
data class BackupManifest(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val createdAt: Long,
    val app: String = "",
    val preferences: AppSettings? = null,
    val collection: Collection? = null,
    /** LUT dont les projets ou les recettes ont besoin. */
    val luts: List<LutRef> = emptyList(),
    val items: List<BackupItem> = emptyList(),
) {
    val bytes get() = items.sumOf { it.bytes }

    companion object {
        const val FORMAT = "iroluma-backup"; const val VERSION = 1
        const val FILE = "sommaire.json"; const val MAX_BYTES = 8_000_000
        fun lutFile(id: String) = "luts/$id.cube"

        /** `null` si ce n'est pas une sauvegarde, ou si une version plus récente l'a écrite ([newer]). */
        fun read(text: String): BackupManifest? = if (header(text)?.let { it.version <= VERSION } != true) null else decode { IrolumaJson.decodeFromString(serializer(), text) }?.safe()
        /** Le sommaire se reconnaît, mais son contenu dépasse ce que cette version connaît. */
        fun newer(text: String) = header(text) != null && read(text) == null
        fun write(m: BackupManifest) = IrolumaJson.encodeToString(serializer(), m)
        private fun header(text: String) = decode { IrolumaJson.decodeFromString(Header.serializer(), text) }?.takeIf { it.format == FORMAT }
        private fun <T> decode(read: () -> T): T? = try { read() } catch (e: IllegalArgumentException) { null }
        /** L'identifiant d'une LUT devient un nom de fichier : rien d'autre que des lettres et des chiffres. */
        private val SAFE = Regex("[A-Za-z0-9_-]{1,40}")
        private fun BackupManifest.safe() = copy(luts = luts.filter { SAFE.matches(it.id) }, collection = collection?.copy(luts = collection.luts.filter { SAFE.matches(it.id) }))
    }
}

@Serializable
private data class Header(val format: String = "", val version: Int = 0)

object Backup {
    fun plan(now: Long, app: String, s: AppSettings, library: Library, choice: BackupChoice): BackupManifest {
        val chosen = when (choice.projects) { BackupScope.NONE -> emptyList(); BackupScope.ALL -> library.entries; BackupScope.FAVORITES -> family(library, library.entries.filter { it.favorite }) }
        return manifest(now, app, s, chosen, choice)
    }

    /** Un seul projet, avec l'original et les versions qui en viennent. */
    fun plan(now: Long, app: String, s: AppSettings, library: Library, id: String, originals: Boolean) =
        manifest(now, app, s, family(library, library.entries.filter { it.id == id }), BackupChoice(false, false, originals = originals))

    private fun manifest(now: Long, app: String, s: AppSettings, chosen: List<MediaEntry>, choice: BackupChoice): BackupManifest {
        val developed = chosen.filter { it.kind == MediaKind.DEVELOPED }.mapNotNull { it.sourceId }.toSet()
        // Une prise jamais développée est son propre projet : elle part même sans les originaux.
        val kept = if (choice.originals) chosen else chosen.filterNot { it.kind == MediaKind.ORIGINAL && it.id in developed }.map { it.copy(original = null, originalBytes = 0) }
        val items = kept.sortedBy { it.createdAt }.mapIndexed { i, e ->
            val n = "${i + 1}".padStart(4, '0')
            // Une vidéo importée arrive avec son fichier : sur l'autre téléphone, elle appartient à IROLUMA.
            BackupItem(e.copy(kind = if (e.kind == MediaKind.IMPORTED) MediaKind.ORIGINAL else e.kind, pending = false), "projets/$n" + if (e.photo) ".jpg" else ".mp4", e.original?.let { "projets/$n-original.jpg" })
        }
        val used = kept.mapNotNull { it.adjustments?.lutId }.toSet()
        return BackupManifest(
            createdAt = now, app = app, items = items,
            // Ce qui est rangé à part ne voyage pas en double, ni à l'insu de la personne.
            preferences = s.takeIf { choice.preferences }?.copy(recipes = emptyList(), luts = emptyList(), bodies = emptyList(), overlays = emptyList(), favoriteProfiles = emptySet()),
            collection = if (choice.collection) Collection(s.recipes, s.luts, s.bodies, s.overlays, s.favoriteProfiles) else null,
            luts = s.luts.filter { choice.collection || it.id in used },
        )
    }

    /** Les prises choisies, leur original et les autres développements de cet original. */
    private fun family(l: Library, chosen: List<MediaEntry>): List<MediaEntry> {
        val roots = chosen.map { it.sourceId ?: it.id }.toSet() + chosen.map { it.id }
        return l.entries.filter { it.id in roots || it.sourceId in roots }
    }

    /** Ajoute recettes, boîtiers et modèles. Rien de ce qui est là n'est remplacé ni compté deux fois. */
    fun merge(s: AppSettings, c: Collection, newId: (Int) -> String): AppSettings {
        val recipes = s.recipes.toMutableList()
        c.recipes.forEachIndexed { i, r ->
            if (recipes.any { it.copy(id = "") == r.copy(id = "") }) return@forEachIndexed
            // Même recette modifiée depuis : les deux versions restent.
            recipes += if (recipes.any { it.id == r.id }) r.copy(id = newId(i)) else r
        }
        fun <T> union(a: List<String>, b: List<String>, max: Int, read: (String) -> T?) = b.fold(a) { l, x -> if (x in l || l.size >= max || read(x) == null) l else l + x }
        return s.copy(
            recipes = recipes, luts = withLuts(s, c.luts).luts,
            bodies = union(s.bodies, c.bodies, BodyCode.MAX, BodyCode::decode), overlays = union(s.overlays, c.overlays, OverlayCode.MAX, OverlayCode::decode),
            favoriteProfiles = s.favoriteProfiles + c.favoriteProfiles,
        )
    }

    fun withLuts(s: AppSettings, luts: List<LutRef>) = s.copy(luts = s.luts + luts.filter { l -> s.luts.none { it.id == l.id } }.distinctBy { it.id })

    /** Reprend les préférences sauvegardées. Ce qui dépend du téléphone, comme le choix de la caméra physique, reste à lui. */
    fun prefer(s: AppSettings, saved: AppSettings): AppSettings {
        val p = saved.migrated()
        return p.copy(
            capture = p.capture.copy(lensId = s.capture.lensId.takeIf { p.capture.facing == s.capture.facing }), lastShot = s.lastShot,
            recipes = s.recipes, luts = s.luts, bodies = s.bodies, overlays = s.overlays, favoriteProfiles = s.favoriteProfiles, known = s.known,
            recipeId = p.recipeId?.takeIf { id -> s.recipes.any { it.id == id } },
        )
    }

    /** Projets à écrire : ceux qui sont déjà là sont passés, ce qui permet de reprendre une restauration interrompue. */
    fun missing(m: BackupManifest, library: Library, newId: (Int) -> String): List<BackupItem> {
        val here = library.entries.associateBy { it.id }; val renamed = HashMap<String, String>()
        val add = m.items.filterNot { i -> here[i.entry.id]?.let { same(it, i.entry) } == true }
        add.forEachIndexed { n, i -> if (i.entry.id in here) renamed[i.entry.id] = newId(n) }
        return add.map { i -> i.copy(entry = i.entry.copy(id = renamed[i.entry.id] ?: i.entry.id, sourceId = i.entry.sourceId?.let { renamed[it] ?: it })) }
    }
    private fun same(a: MediaEntry, b: MediaEntry) = a.createdAt == b.createdAt && a.photo == b.photo && a.width == b.width && a.height == b.height && a.durationMs == b.durationMs
}

/** Lecture d'une sauvegarde choisie. */
sealed interface BackupRead {
    /** [complete] : faux si le fichier s'arrête avant la fin de ce que son sommaire annonce. */
    data class Ok(val manifest: BackupManifest, val complete: Boolean) : BackupRead
    data object Newer : BackupRead
    data object Unreadable : BackupRead
}

enum class BackupEnd { DONE, NO_SPACE, FAILED }

/** [missing] : projets dont le fichier n'existe plus ou n'a pas pu être lu. */
data class BackupResult(val end: BackupEnd, val count: Int = 0, val missing: Int = 0)

/** Archives de sauvegarde. Rien ne part ailleurs que là où la personne l'envoie. */
interface BackupVault {
    /** Demande où ranger le fichier, puis l'écrit. `null` : la personne a renoncé. */
    suspend fun save(m: BackupManifest, name: String, progress: (Float) -> Unit): BackupResult?
    /** Prépare le fichier puis ouvre le partage du téléphone. */
    suspend fun send(m: BackupManifest, name: String, progress: (Float) -> Unit): BackupResult
    /** Adresse du fichier choisi. `null` : la personne a renoncé. */
    suspend fun pick(): String?
    suspend fun read(uri: String): BackupRead
    /** Écrit les projets [items] dans la galerie, un par un ; [added] range chacun aussitôt. Une interruption ne perd que celui en cours. */
    suspend fun restore(uri: String, items: List<BackupItem>, luts: List<LutRef>, progress: (Float) -> Unit, added: suspend (MediaEntry) -> Unit): BackupResult
}
