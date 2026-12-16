package com.example.snowoverlay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/** Свои картинки-частицы: лежат в папке приложения, до MAX штук. */
object Particles {
    const val MAX = 12

    fun dir(ctx: Context): File = File(ctx.filesDir, "particles").apply { mkdirs() }

    fun files(ctx: Context): List<File> =
        (dir(ctx).listFiles() ?: emptyArray<File>()).filter { it.extension == "png" }.sortedBy { it.name }

    fun load(ctx: Context): List<Bitmap> = files(ctx).mapNotNull {
        try {
            BitmapFactory.decodeFile(it.path)
        } catch (e: Exception) {
            null
        }
    }
}
