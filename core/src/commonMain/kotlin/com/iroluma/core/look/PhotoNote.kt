package com.iroluma.core.look

/**
 * Ce qu'une photo développée dit d'elle-même, dans ses informations (EXIF). [text] se lit dans n'importe quel logiciel.
 * Écrit et relu par `PhotoNotes`.
 */
data class PhotoNote(val film: String, val lens: String, val text: String)
