package com.iroluma.ui.state

/** Tiroirs du viseur. */
enum class Panel { NONE, QUICK, FILMS, FRAMES, LENSES, BODY, FINDER, LOOK }

/** Options d'une pellicule, ou d'une recette si [recipeId] est donné. */
data class FilmMenu(val filmId: String, val recipeId: String? = null)

/** Écrans, empilés par-dessus le viseur. `App.kt` associe chacun à son composant. */
sealed interface Screen {
    data object Camera : Screen
    data object Settings : Screen
    data object Gallery : Screen
    data class Player(val id: String) : Screen
    data class Develop(val id: String) : Screen
    data class RecipeCard(val id: String) : Screen
    data object RecipeReceived : Screen
    data object RecipeImport : Screen
    data object Films : Screen
    data object Frames : Screen
    /** Boîtier reçu, ou installé s'il a un identifiant. */
    data class Body(val id: String?) : Screen
    data object BodyAdd : Screen
    data object Display : Screen
    /** Modèle d'incrustation reçu, ou enregistré s'il a un identifiant. */
    data class OverlayCard(val id: String?) : Screen
    data object OverlayAdd : Screen
    data object Cache : Screen
    data object Backup : Screen
    /** Sauvegarde ouverte, à restaurer. */
    data object Restore : Screen
    data object Premium : Screen
    data object Referral : Screen
    /** Invitation reçue, à accepter. */
    data class Invite(val code: String) : Screen
    /** Clé d'un parrain, à reprendre sur ce téléphone. */
    data class SponsorMove(val key: String) : Screen
    /** Le QR Code de secours, à montrer au nouveau téléphone. */
    data object Rescue : Screen
    data object Recover : Screen
    /** « J'ai une invitation » : la filmer ou la coller. */
    data object Guest : Screen
    /** QR Code de bêta-testeur filmé : l'accord avant tout. */
    data class BetaJoin(val code: String) : Screen
    data object Beta : Screen
    /** Le cadre remis au testeur à la fin de la période. */
    data class BetaGift(val frameId: String) : Screen
    /** « Signaler » : un type, un objet, un message. */
    data object Report : Screen
    data object Privacy : Screen
    data object Licenses : Screen
}

/** Messages brefs affichés dans le viseur ; le texte est résolu par l'interface. */
enum class Notice { BETA_ON, BETA_ENDED, BETA_GIFT, REPORT_SENT, REPORT_KEPT, TRIAL_ON, FILM_ENDED, FRAME_ENDED, UNSUPPORTED, WIDE_REFUSED, SAVED, NO_SPACE, INTERRUPTED, TOO_SHORT, FAILED, EXPORT_FAILED, LUT_ERROR, IMPORT_ERROR, HEAT, UNLOCKED, UNLOCK_USED, UNLOCK_UNKNOWN, UNLOCK_OFFLINE, AUDIO_LOST, MIC_DENIED, RECIPE_SAVED, LOCKED, DELETE_FAILED, UP_TO_DATE, RECIPE_UNREADABLE, RECIPE_NEWER, IMAGE_SAVED, BODIES_FULL, OVERLAYS_FULL, CACHE_CLEARED, CACHE_IN_USE, SWITCH_REFUSED, PHOTO_ONLY, FLASH_OFF, FLASH_AUTO, FLASH_ON, FLASH_MANUAL, LAMP_OFF, LAMP_ON, INVITED, GUEST_TAKE, GIFT, FRIEND, TIER_REACHED, BE_SPONSOR, SPONSOR_MOVED, ORIGINALS_DELETED, PUBLISH_FAILED }


