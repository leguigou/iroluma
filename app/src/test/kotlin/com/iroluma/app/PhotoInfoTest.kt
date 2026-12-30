package com.iroluma.app

import com.iroluma.core.look.PhotoNote
import com.iroluma.engine.media.PhotoLab
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class PhotoInfoTest {
    /** Une photo IROLUMA rouverte dans l'application redonne sa recette. */
    @Test fun photoFileGivesItsRecipeBack() {
        val c = org.robolectric.RuntimeEnvironment.getApplication(); val link = "https://iroluma.deloffre.fr/r/#v=1&n=Zo%C3%A9&f=jade-400&g=32"
        val f = java.io.File(c.cacheDir, "p.jpg"); f.outputStream().use { android.graphics.Bitmap.createBitmap(64, 48, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
        PhotoLab.describe(c, f, 1_700_000_000_000, PhotoNote("Jade 400", "Prime", "Taken with IROLUMA\nRecipe: $link"))
        val x = androidx.exifinterface.media.ExifInterface(f)
        assertEquals("IROLUMA", x.getAttribute("Make")); assertEquals("Jade 400", x.getAttribute("Model")); assertTrue(x.getAttribute("Software")!!.startsWith("IROLUMA")); assertTrue(x.getAttribute("DateTimeOriginal")!!.startsWith("2023:11:1"))
        assertEquals(link, Recipes.read(c, android.net.Uri.fromFile(f)))
    }
}
