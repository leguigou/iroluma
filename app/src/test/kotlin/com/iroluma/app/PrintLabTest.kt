package com.iroluma.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.iroluma.core.look.PrintFrame
import com.iroluma.core.look.PrintLayout
import com.iroluma.engine.media.PoseRoll
import com.iroluma.engine.media.PrintLab
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.test.*

/** Les feuilles et les poses réunies, avec le vrai moteur de dessin d'Android. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class PrintLabTest {
    private fun plain(color: Int, w: Int = 600, h: Int = 800) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
    private fun near(expected: Int, seen: Int, what: String, by: Int = 8) = assertTrue(
        abs(Color.red(expected) - Color.red(seen)) <= by && abs(Color.green(expected) - Color.green(seen)) <= by && abs(Color.blue(expected) - Color.blue(seen)) <= by, "$what : ${Integer.toHexString(seen)} au lieu de ${Integer.toHexString(expected)}")
    private val colors = listOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW)

    /** Chaque pose est à sa place, dans l'ordre, et le papier l'entoure. */
    @Test fun everySheetShowsItsPosesInOrder() {
        for (f in PrintFrame.entries.filter { it.paper && it != PrintFrame.CARD }) {
            val sheet = PrintLab.compose(f, 600, 800, List(f.shots) { 1_760_000_000_000 + it * 86_400_000L }) { plain(colors[it]) }
            val l = PrintLayout.of(f, 600f, 800f); assertEquals(l.ratio, sheet.width.toFloat() / sheet.height, .01f, f.name)
            l.cells.forEachIndexed { i, c -> near(colors[i % f.shots], sheet.getPixel((c.x + c.w / 2).toInt(), (c.y + c.h * .4f).toInt()), "$f pose $i") }
            near(l.paper.toInt(), sheet.getPixel(sheet.width / 2, 1), "$f papier")
        }
    }

    /** La lumière des deux poses s'ajoute sans jamais s'annuler. */
    @Test fun doubleExposureAddsLight() {
        val out = PrintLab.compose(PrintFrame.DOUBLE, 600, 800) { plain(if (it == 0) Color.RED else Color.BLUE) }; val p = out.getPixel(300, 400)
        assertTrue(Color.red(p) > 190 && Color.blue(p) > 190 && Color.green(p) < 8, Integer.toHexString(p)); assertEquals(600 to 800, out.width to out.height)
        near(Color.BLACK, PrintLab.compose(PrintFrame.DOUBLE, 600, 800) { plain(Color.BLACK) }.getPixel(9, 9), "noir sur noir")
    }

    /** Rouge à gauche, cyan à droite : le fond calé ne se dédouble pas, le sujet proche garde son écart. */
    @Test fun stereoSeparatesTheTwoEyes() {
        val noise = java.util.Random(4); val dots = List(220) { Triple(noise.nextFloat(), noise.nextFloat(), 40 + noise.nextInt(170)) }
        // Le téléphone s'est décalé : le fond glisse de douze points et descend de neuf, le sujet proche glisse davantage.
        fun view(right: Boolean) = plain(Color.rgb(120, 120, 120)).also { b -> Canvas(b).apply {
            val p = Paint(); val dx = if (right) -12f else 0f; val dy = if (right) 9f else 0f
            for ((x, y, g) in dots) { p.color = Color.rgb(g, g, g); drawRect(x * 640 - 20 + dx, y * 840 - 20 + dy, x * 640 + 20 + dx, y * 840 + 20 + dy, p) }
            p.color = Color.WHITE; val near = if (right) -30f else 0f; drawRect(270 + near, 380 + dy, 330 + near, 440 + dy, p)
        } }
        val out = PrintLab.compose(PrintFrame.STEREO, 600, 800) { view(it == 1) }
        var gap = 0L; var n = 0
        for (y in 20 until out.height - 20 step 5) for (x in 20 until out.width - 20 step 5) if (abs(x - out.width / 2) > 90 || abs(y - out.height / 2) > 70) { val c = out.getPixel(x, y); gap += abs(Color.red(c) - Color.green(c)); n++ }
        assertTrue(gap / n.toFloat() < 6f, "fond dédoublé : ${gap / n.toFloat()}")
        var fringe = 0; for (x in out.width / 2 - 90 until out.width / 2 + 90) { val c = out.getPixel(x, out.height / 2 + 8); if (abs(Color.red(c) - Color.green(c)) > 60) fringe++ }
        assertTrue(fringe > 10, "le sujet proche a perdu son relief : $fringe")
    }

    /** Les poses attendent sur le téléphone, chaque pellicule a les siennes. */
    @Test fun posesWaitForTheOthers() {
        val app = RuntimeEnvironment.getApplication(); val roll = PoseRoll(app, PrintFrame.HALF); val other = PoseRoll(app, PrintFrame.DOUBLE)
        roll.add(plain(Color.RED), 1000); assertFalse(roll.full); assertTrue(other.list().isEmpty())
        val again = PoseRoll(app, PrintFrame.HALF); again.add(plain(Color.BLUE), 2000); assertTrue(again.full)
        val sheet = again.sheet(com.iroluma.core.look.DateOrder.YMD); val l = PrintLayout.of(PrintFrame.HALF, 600f, 800f)
        near(Color.RED, sheet.getPixel((l.cells[0].x + 300).toInt(), sheet.height / 2), "première pose"); near(Color.BLUE, sheet.getPixel((l.cells[1].x + 300).toInt(), sheet.height / 2), "seconde pose")
        again.removeLast(); assertEquals(1, roll.list().size); roll.clear(); assertTrue(roll.list().isEmpty())
    }

    /** Chaque modèle du site : les photos dans les fenêtres, dans l'ordre, et le dessin autour. */
    @Test fun illustratedCardsHoldTheirPhotos() {
        val app = RuntimeEnvironment.getApplication(); val folder = PrintLab.artFolder(app).apply { mkdirs() }
        for (s in DEMO_SEASONS.seasons) {
            val card = s.film.localized("en").cards.single(); val name = card.art!!.get(""); java.io.File("../site/assets/modeles/$name").copyTo(java.io.File(folder, name), true)
            val asked = mutableListOf<Int>(); val out = PrintLab.print(app, com.iroluma.core.look.Print(PrintFrame.CARD, card, s.film.id), 600, 800) { asked += it; plain(colors[it]) }
            assertEquals((0 until card.shots).toList(), asked, s.film.id); assertEquals(card.width.toFloat() / card.height, out.width.toFloat() / out.height, .01f, s.film.id)
            card.cells.forEachIndexed { i, c -> near(colors[i], out.getPixel(((c.x + c.w / 2) * card.scale).toInt(), ((c.y + c.h / 2) * card.scale).toInt()), "${s.film.id} photo $i") }
            // Le tour vient du dessin : aucune couleur de photo n'y déborde.
            for (x in 0 until out.width step 40) { val p = out.getPixel(x, 2); assertTrue(p !in colors, "${s.film.id} bord") }
            java.io.File("build/screens").mkdirs(); java.io.File("build/screens/carte-${s.film.id}.jpg").outputStream().use { Bitmap.createScaledBitmap(out, out.width / 5, out.height / 5, true).compress(Bitmap.CompressFormat.JPEG, 85, it) }
        }
        assertFailsWith<java.io.IOException> { val c = DEMO_SEASONS.seasons[1].film.localized("fr").cards.single(); PrintLab.print(app, com.iroluma.core.look.Print(PrintFrame.CARD, c.copy(art = com.iroluma.core.model.LocalizedText(mapOf("en" to "absent.webp")))), 600, 800) { plain(Color.RED) } }
    }

    @Test fun aCardCanSitUnderItsPhotos() {
        val c = com.iroluma.core.look.FilmCard(com.iroluma.core.model.AspectFormat.R1_1, 600, 600, listOf(com.iroluma.core.look.CardCell(100f, 100f, 400f, 400f, 60f)), above = false, paper = "#0000FF")
        val out = PrintLab.card(c, null) { plain(Color.RED) }; val k = c.scale
        near(Color.RED, out.getPixel((300 * k).toInt(), (300 * k).toInt()), "photo"); near(Color.BLUE, out.getPixel((104 * k).toInt(), (104 * k).toInt()), "coin arrondi"); near(Color.BLUE, out.getPixel((50 * k).toInt(), (300 * k).toInt()), "papier")
    }
}
