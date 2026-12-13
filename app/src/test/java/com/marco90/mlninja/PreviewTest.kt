package com.marco90.mlninja

import android.graphics.Bitmap
import android.graphics.Canvas
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Disegna tutta la frutta (intera e interno) in un'immagine, per controllarla senza telefono. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PreviewTest {
    @Test
    fun disegnaFrutta() {
        val r = 80f
        val cell = 260
        val sheet = Bitmap.createBitmap(cell * Kind.values().size, cell + 180, Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet)
        c.drawColor(0xFF4A2714.toInt())
        Kind.values().forEachIndexed { i, kind ->
            val s = sprite(kind, r)
            val x = i * cell + cell / 2f
            c.drawBitmap(s, x - s.width / 2f, cell / 2f - s.height / 2f + 10, null)
            if (kind != Kind.BOMB) c.drawBitmap(face(kind, r), x - r, cell + 0f, null)
        }
        File("build").mkdirs()
        File("build/frutta.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
