package com.iroluma.core.data

/**
 * Adresse du site, écrite ici seulement. Pour en changer : [HOST], l'ancienne dans [FORMER], puis `python3 tools/gen_strings.py`,
 * et côté serveur `docker-compose.yml`. Voir docs/DEPOT-APK.md. Les chemins ne bougent pas.
 */
object Site {
    const val HOST = "iroluma.deloffre.fr"
    /** Adresses précédentes : les QR Codes et les liens déjà partagés se lisent toujours. */
    val FORMER: List<String> = listOf()
    const val URL = "https://$HOST"
    /** Les façons d'ouvrir Premium, expliquées. */
    const val UNLOCK = "$URL/debloquer/"
    /** La même page pour la version d'une boutique : ni autre achat que le sien, ni fichier à installer. */
    const val UNLOCK_STORE = "$UNLOCK?magasin"
    /** Politique de confidentialité, aussi déclarée dans la Play Console. */
    const val PRIVACY = "$URL/confidentialite/"

    /** Ce qui suit l'adresse du site, ou `null` si [text] mène ailleurs. */
    fun path(text: String, former: List<String> = FORMER): String? = (listOf(HOST) + former).firstNotNullOfOrNull { h -> "https://$h/".takeIf(text::startsWith)?.let { text.substring(it.length - 1) } }
}
