package com.iroluma.ui.state

import com.iroluma.core.camera.*
import com.iroluma.core.data.*
import com.iroluma.core.look.*
import com.iroluma.core.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** Recettes : enregistrées, modifiées, reçues, partagées. */
class RecipeBook internal constructor(private val app: AppModel, private val scope: CoroutineScope) {
    fun selectRecipe(r: Recipe): Boolean {
        if (app.content.knows(r.profileId) && !app.content.available(r.profileId)) { app.say(Notice.FILM_ENDED); return false }
        if (Entitlements.needsPremium(r, app.content) && !app.requirePremium()) return false
        val ended = r.frameId?.takeUnless(app.content::available) != null
        val lens = r.lens?.let { app.content.lens(it.id) }
        if (lens != null && app.films.formatLocked(lens) || app.films.modeLocked(r.profileId) || app.films.frameLocked(app.content.frameOf(r)?.id)) { app.say(Notice.LOCKED); return false }
        app.click(); app.edit { app.content.withRecipe(it, if (ended) r.copy(frameId = null) else r, lens) }
        if (ended) app.say(Notice.FRAME_ENDED)
        return true
    }
    /** Ouvert à tous : une recette partagée fait connaître l'application. */
    fun saveRecipe(name: (Int) -> String) {
        val now = app.platform.nowMs()
        app.edit { s ->
            // On enregistre le rendu visible, pas des réglages Premium restés en mémoire.
            val on = Entitlements.enforce(s, app.content, app.premium.value.premium)
            // Deux appuis de suite n'écrasent rien : chaque recette a son numéro.
            val n = generateSequence(1) { it + 1 }.first { i -> s.recipes.none { it.name == name(i) } }
            s.copy(recipes = s.recipes + Recipe("r$now", name(n), on.profileId, on.adjustments, on.lens, now, on.frameId), recipeId = "r$now")
        }
        // La fiche s'ouvre aussitôt : c'est là qu'on nomme et qu'on partage. Jamais par-dessus une prise en cours.
        if (app.engine.value.recording.isBusy) app.say(Notice.RECIPE_SAVED) else app.open(Screen.RecipeCard("r$now"))
    }
    /** Remplace les valeurs de la recette chargée par celles du viseur. */
    fun updateRecipe() {
        app.click()
        app.edit { s ->
            val on = Entitlements.enforce(s, app.content, app.premium.value.premium)
            s.copy(recipes = s.recipes.map { if (it.id == s.recipeId) it.copy(adjustments = on.adjustments, lens = on.lens, frameId = on.frameId) else it })
        }
        app.say(Notice.RECIPE_SAVED)
    }
    fun revertRecipe() { app.settings.value?.recipe?.let(::selectRecipe) }
    fun renameRecipe(id: String, name: String) = app.edit { s -> s.copy(recipes = s.recipes.map { if (it.id == id) it.copy(name = name) else it }) }

    // --- Recettes reçues
    private val _received = MutableStateFlow<SharedRecipe?>(null)
    val received: StateFlow<SharedRecipe?> = _received
    /** Montre une recette reçue, sans la charger. */
    internal fun offer(r: SharedRecipe) {
        _received.value = r; app.closePanel()
        app.restack { st -> st.filterNot { it == Screen.RecipeReceived || it == Screen.RecipeImport } + Screen.RecipeReceived }
    }
    /** Une recette qui emploie des éléments Premium ne s'installe pas sans eux. */
    fun locked(r: SharedRecipe) = !app.premium.value.premium && (r.lut != null || Entitlements.needsPremium(Recipe("", r.name, r.filmId, r.adjustments, r.lens, frameId = r.frameId), app.content))
    fun importRecipe(image: Boolean) { scope.launch { app.platform.pickRecipe(image)?.let(app.codes::receive) } }

    /** Range la recette reçue, puis la charge si les droits le permettent. */
    fun keepReceived() {
        val r = _received.value ?: return
        val recipe = Recipe("r${app.platform.nowMs()}", r.name, r.filmId, r.adjustments, r.lens, frameId = r.frameId)
        if (locked(r) && !app.requirePremium()) return
        scope.launch {
            var kept = recipe
            r.lut?.let { l ->
                val id = "lut${app.platform.nowMs()}"
                app.platform.saveLut(id, l.cube)
                app.platform.settings.update { it.copy(luts = it.luts + LutRef(id, l.name)) }
                kept = recipe.copy(adjustments = recipe.adjustments.copy(lutId = id))
            }
            app.platform.settings.update { s ->
                s.recipes.firstOrNull { it.copy(id = kept.id, createdAt = kept.createdAt) == kept }?.let { kept = it; s } ?: s.copy(recipes = s.recipes + kept)
            }
            _received.value = null
            app.toCamera(); selectRecipe(kept)
        }
    }
    suspend fun recipeFile(r: Recipe): String {
        val lut = r.adjustments.lutId?.let { id -> app.platform.readLut(id)?.let { LutText(app.settings.value?.luts?.firstOrNull { it.id == id }?.name ?: "LUT", it) } }
        return RecipeFile.write(r, lut)
    }
    fun deleteRecipe(id: String) = app.edit { s -> s.copy(recipes = s.recipes.filter { it.id != id }, recipeId = s.recipeId.takeIf { it != id }) }
}
