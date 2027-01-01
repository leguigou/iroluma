package com.iroluma.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.iroluma.ui.camera.CameraScreen
import com.iroluma.ui.design.*
import com.iroluma.ui.screens.*
import com.iroluma.ui.state.AppModel
import com.iroluma.ui.state.Screen

/** Force la langue des ressources. `null` = langue du système. */
expect object AppLocale {
    @Composable infix fun provides(language: String?): ProvidedValue<*>
}

@Composable
fun IrolumaApp(model: AppModel) {
    val settings by model.settings.collectAsState()
    val fonts = rememberFonts()
    val s = settings
    val skins = rememberSkins(remember(s?.bodies) { model.content.themes + s?.customBodies.orEmpty().map { it.theme } })
    if (s == null || skins.isEmpty()) {
        // Quelques images au plus, le temps de décoder les textures.
        Box(Modifier.fillMaxSize().background(Color(0xFF0B0B0C)), Alignment.Center) { IrolumaLogo(Color(0xFFF1F0EE)) }
        return
    }
    CompositionLocalProvider(AppLocale provides s.language) {
        key(s.language) {
            val motion = s.animations && !model.platform.reduceMotion
            CompositionLocalProvider(LocalFonts provides fonts, LocalSkin provides (skins[s.themeId] ?: skins.getValue(com.iroluma.core.data.Entitlements.FREE_THEME)), LocalMotion provides motion, LocalSeasonArt provides model.platform::seasonArt) {
                val screen by model.screen.collectAsState()
                Box(Modifier.fillMaxSize().background(Color(0xFF0B0B0C))) {
                    AnimatedContent(screen, transitionSpec = {
                        val d = if (motion) 220 else 0
                        fadeIn(tween(d)) togetherWith fadeOut(tween(d))
                    }, contentKey = { it::class }, label = "screen") { target ->
                        when (target) {
                            Screen.Camera -> CameraScreen(model, s, skins)
                            Screen.Settings -> SettingsScreen(model, s)
                            Screen.Gallery -> GalleryScreen(model)
                            is Screen.Player -> PlayerScreen(model, target.id)
                            is Screen.Develop -> DevelopScreen(model, s, target.id)
                            is Screen.RecipeCard -> RecipeScreen(model, s, skins, target.id)
                            Screen.RecipeReceived -> ReceivedRecipeScreen(model, s, skins)
                            is Screen.Body -> BodyScreen(model, s, target.id)
                            Screen.BodyAdd -> BodyAddScreen(model)
                            Screen.Films -> FilmsScreen(model, s)
                            Screen.Frames -> FramesScreen(model, s)
                            Screen.RecipeImport -> ImportRecipeScreen(model)
                            Screen.Display -> DisplayScreen(model, s)
                            is Screen.OverlayCard -> OverlayCardScreen(model, s, target.id)
                            Screen.OverlayAdd -> OverlayAddScreen(model)
                            Screen.Cache -> CacheScreen(model)
                            Screen.Backup -> BackupScreen(model, s)
                            Screen.Restore -> RestoreScreen(model)
                            Screen.Premium -> PremiumScreen(model)
                            Screen.Referral -> ReferralScreen(model)
                            is Screen.Invite -> InviteScreen(model, target.code)
                            Screen.Rescue -> RescueScreen(model)
                            Screen.Guest -> GuestScreen(model)
                            Screen.Recover -> RecoverScreen(model)
                            is Screen.SponsorMove -> SponsorMoveScreen(model, target.key)
                            is Screen.BetaJoin -> BetaJoinScreen(model, target.code)
                            Screen.Beta -> BetaScreen(model)
                            is Screen.BetaGift -> BetaGiftScreen(model, target.frameId)
                            Screen.Report -> ReportScreen(model)
                            Screen.Privacy -> PrivacyScreen(model)
                            Screen.Licenses -> LicensesScreen(model)
                        }
                    }
                }
            }
        }
    }
}
