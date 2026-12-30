package com.iroluma.core.data

/** Recherche sans accents ni majuscules, mots dans n'importe quel ordre : « epoque date » trouve « Date et affichage d'époque ». */
object Search {
    private const val FROM = "àâäáãçéèêëíìîïñóòôöõúùûüÿ’"
    private const val TO = "aaaaaceeeeiiiinooooouuuuy'"
    fun fold(t: String) = buildString(t.length) {
        for (c in t.lowercase()) when (c) { 'ß' -> append("ss"); 'œ' -> append("oe"); else -> { val i = FROM.indexOf(c); append(if (i >= 0) TO[i] else c) } }
    }
    fun matches(query: String, texts: Iterable<String>): Boolean {
        val words = fold(query).split(' ', '\u3000').filter { it.isNotEmpty() }
        if (words.isEmpty()) return true
        val all = fold(texts.joinToString("\n"))
        return words.all { it in all }
    }
}
