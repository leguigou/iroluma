package com.iroluma.core.data

import com.iroluma.core.look.FilmProfile
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.*

/** Cadre remis aux testeurs à la fin d'une période. Il reste sur le téléphone. */
class Gift(val film: FilmProfile, /** Dessins et leur taille en octets. */ val files: Map<String, Long>) {
    companion object {
        const val MAX_BYTES = 64 * 1024
        private val ID = Regex("ev-[a-z0-9-]{1,40}")

        /** `null` : réponse illisible, incomplète, ou qui demande une application plus récente. */
        fun parse(json: String): Gift? = try {
            val root = IrolumaJson.parseToJsonElement(json).jsonObject
            val film = Content.parseProfile(root.getValue("film").toString())
            val files = root.getValue("files").jsonObject.mapValues { it.value.jsonPrimitive.long }
            val art = film.cartridge.art?.values?.values.orEmpty() + film.cards.flatMap { it.art?.values?.values.orEmpty() }
            val drawn = art.all { SeasonCatalog.FILE.matches(it) && (files[it] ?: 0) in 1..SeasonCatalog.MAX_FILE_BYTES }
            if (root.getValue("schema").jsonPrimitive.int == 1 && film.isFrame && ID.matches(film.id) && drawn) Gift(film, files) else null
        } catch (e: ContentException) { null } catch (e: SerializationException) { null } catch (e: IllegalArgumentException) { null } catch (e: NoSuchElementException) { null }
    }
}
