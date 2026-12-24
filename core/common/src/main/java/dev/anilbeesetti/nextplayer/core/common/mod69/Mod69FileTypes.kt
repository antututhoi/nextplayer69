package dev.anilbeesetti.nextplayer.core.common.mod69

import android.content.Context

/** 69 mod: file types you added to the list yourself (cloud folders and hidden folders). */
object Mod69FileTypes {
    private const val PREFS = "mod69_library"
    private const val KEY = "extra_types"

    @Volatile private var cached: Set<String>? = null

    fun extra(context: Context): Set<String> = cached ?: parse(
        text = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "").orEmpty(),
    ).also { cached = it }

    fun setExtra(context: Context, text: String) {
        cached = parse(text = text)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, text.trim()).apply()
    }

    private fun parse(text: String): Set<String> =
        text.lowercase().split(' ', ',', ';').map { it.trim().removePrefix(".") }.filter { it.isNotEmpty() }.toSet()
}
