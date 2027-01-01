package com.iroluma.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.iroluma.core.data.*
import com.iroluma.ui.design.LocalFonts
import com.iroluma.ui.design.LocalSkin
import com.iroluma.ui.parts.*
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import com.iroluma.ui.state.Backups
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

/** Emporter ses préférences, ses recettes et ses projets dans un fichier, ou les envoyer vers un autre téléphone. */
@Composable
fun BackupScreen(model: AppModel, s: AppSettings) {
    val library by model.library.collectAsState(); val work by model.backups.work.collectAsState(); val report by model.backups.report.collectAsState()
    var choice by remember { mutableStateOf(BackupChoice(projects = if (library.isEmpty()) BackupScope.NONE else BackupScope.ALL)) }
    val plan = remember(choice, library, s) { model.backups.plan(s, library, choice) }
    val whole = remember(choice, library, s) { model.backups.plan(s, library, choice.copy(originals = true)) }
    val empty = plan.preferences == null && plan.collection == null && plan.items.isEmpty()
    BackupPage(model, stringResource(Res.string.bk_title)) {
        work?.let { Working(model, it) } ?: run {
            report?.let { Outcome(it) }
            Group(stringResource(Res.string.bk_take)) {
                Switch(model, stringResource(Res.string.bk_preferences), choice.preferences) { choice = choice.copy(preferences = it) }
                Switch(model, stringResource(Res.string.bk_collection), choice.collection) { choice = choice.copy(collection = it) }
                Choice(model, stringResource(Res.string.bk_projects), listOf(stringResource(Res.string.bk_none), stringResource(Res.string.g_favorites), stringResource(Res.string.g_all)), choice.projects.ordinal) { choice = choice.copy(projects = BackupScope.entries[it]) }
                Note(stringResource(Res.string.bk_projects_help))
                if (whole.items.size > plan.items.size || whole.bytes > plan.bytes || whole.items.any { it.originalFile != null || it.entry.sourceId != null }) {
                    Switch(model, stringResource(Res.string.bk_originals), choice.originals) { choice = choice.copy(originals = it) }
                    if (!choice.originals) Note(stringResource(Res.string.bk_originals_off))
                }
                Note(stringResource(Res.string.bk_weight, "${plan.items.size}", formatBytes(plan.bytes)))
            }
            MetalButton(stringResource(Res.string.bk_save), WIDE, enabled = !empty) { model.backups.save(plan) }
            MetalButton(stringResource(Res.string.bk_send), WIDE, enabled = !empty) { model.backups.send(plan) }
            Help(stringResource(Res.string.bk_send_help)); Help(stringResource(Res.string.bk_safe))
            Group(stringResource(Res.string.bk_restore)) { Link(stringResource(Res.string.bk_open), "") { model.backups.pick() } }
        }
    }
}

/** Contenu d'une sauvegarde ouverte, avant d'y toucher. */
@Composable
fun RestoreScreen(model: AppModel) {
    val incoming by model.backups.incoming.collectAsState(); val library by model.library.collectAsState()
    val work by model.backups.work.collectAsState(); val report by model.backups.report.collectAsState()
    val ok = incoming?.read as? BackupRead.Ok
    BackupPage(model, stringResource(Res.string.bk_restore)) {
        val w = work; val r = report
        when {
            w != null -> Working(model, w)
            r != null -> {
                Outcome(r)
                if (r.restored && r.result.end == BackupEnd.DONE) MetalButton(stringResource(Res.string.gallery_title), WIDE) { model.toCamera(); model.gallery.openGallery() }
                else MetalButton(stringResource(Res.string.bk_again), WIDE) { model.click(); incoming?.uri?.let(model.backups::open) }
            }
            incoming?.read == null -> Help(stringResource(Res.string.bk_reading))
            ok == null -> {
                Help(stringResource(if (incoming?.read == BackupRead.Newer) Res.string.bk_newer else Res.string.bk_unreadable))
                MetalButton(stringResource(Res.string.bk_open), WIDE) { model.backups.pick() }
            }
            else -> {
                val m = ok.manifest; val add = remember(m, library) { model.backups.missing(m, library) }
                // Un téléphone déjà réglé ne change pas de préférences sans qu'on le demande.
                var preferences by remember(m) { mutableStateOf(m.preferences != null && library.isEmpty()) }
                var collection by remember(m) { mutableStateOf(m.collection != null) }; var projects by remember(m) { mutableStateOf(m.items.isNotEmpty()) }
                if (!ok.complete) Help(stringResource(Res.string.bk_incomplete), true)
                Group(stringResource(Res.string.bk_of, model.platform.formatDate(m.createdAt))) {
                    if (m.preferences != null) { Switch(model, stringResource(Res.string.bk_preferences), preferences) { preferences = it }; Note(stringResource(Res.string.bk_replaces)) }
                    m.collection?.let { c -> Switch(model, stringResource(Res.string.bk_collection) + " (${c.size})", collection) { collection = it } }
                    if (m.items.isNotEmpty()) {
                        Switch(model, stringResource(Res.string.bk_projects) + " (${m.items.size})", projects) { projects = it }
                        if (add.size < m.items.size) Note(stringResource(Res.string.bk_already, "${m.items.size - add.size}"))
                        Note(stringResource(Res.string.bk_weight, "${add.size}", formatBytes(add.sumOf { it.bytes })))
                    }
                }
                Help(stringResource(Res.string.bk_adds))
                MetalButton(stringResource(Res.string.bk_restore), WIDE, enabled = preferences || collection || projects && add.isNotEmpty()) { model.backups.restore(preferences, collection, projects) }
            }
        }
    }
}

private val WIDE = Modifier.widthIn(max = 620.dp).fillMaxWidth()

@Composable
private fun BackupPage(model: AppModel, title: String, content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize()) {
    Page(model, title) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).padding(14.dp),
            Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally, content,
        )
    }
    NoticeBar(model, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 24.dp))
}

@Composable
private fun Help(text: String, alert: Boolean = false) { val skin = LocalSkin.current; BasicText(text, WIDE.padding(horizontal = 6.dp), style = LocalFonts.current.label.copy(color = if (alert) skin.active else skin.text)) }

@Composable
private fun Working(model: AppModel, w: Backups.Work) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current; val done = (w.progress * 1000).roundToInt().toLong()
    Plate {
        BasicText(stringResource(if (w.restoring) Res.string.bk_restoring else Res.string.bk_saving), Modifier.semantics { heading() }, style = fonts.body.copy(color = skin.text))
        BasicText("${done / 10} %", Modifier.padding(vertical = 8.dp), style = fonts.title.copy(color = skin.text))
        Bar(skin.active to done, Color.Transparent to 1000 - done)
        BasicText(stringResource(Res.string.bk_stay), Modifier.padding(bottom = 12.dp), style = fonts.label.copy(color = skin.textMuted))
        MetalButton(stringResource(Res.string.cancel), Modifier.fillMaxWidth()) { model.backups.cancel() }
    }
}

@Composable
private fun Outcome(r: Backups.Report) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current; val x = r.result
    Plate {
        BasicText(when (x.end) {
            BackupEnd.DONE -> stringResource(if (r.restored) Res.string.bk_restored else Res.string.bk_saved, "${x.count}")
            BackupEnd.NO_SPACE -> stringResource(Res.string.err_space)
            BackupEnd.FAILED -> stringResource(if (r.restored) Res.string.bk_restore_failed else Res.string.bk_save_failed)
        }, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = fonts.body.copy(color = skin.text))
        if (x.missing > 0 && x.end == BackupEnd.DONE) BasicText(stringResource(Res.string.bk_missing, "${x.missing}"), Modifier.padding(top = 8.dp), style = fonts.label.copy(color = skin.active))
    }
}
