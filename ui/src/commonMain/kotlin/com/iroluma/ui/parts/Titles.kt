package com.iroluma.ui.parts

import com.iroluma.core.look.Finder
import com.iroluma.ui.res.*
import org.jetbrains.compose.resources.StringResource

val Finder.title: StringResource
    get() = when (this) {
        Finder.NONE -> Res.string.finder_none
        Finder.REFLEX_82 -> Res.string.finder_reflex_82
        Finder.RANGEFINDER_84 -> Res.string.finder_rangefinder_84
        Finder.REFLEX_76 -> Res.string.finder_reflex_76
        Finder.AUTOFOCUS_94 -> Res.string.finder_autofocus_94
        Finder.MEDIUM_57 -> Res.string.finder_medium_57
        Finder.INSTANT_77 -> Res.string.finder_instant_77
    }
