package com.musmusik.app

import android.content.Context

/**
 * Resolves the AcoustID application key without ever committing it.
 *
 * Lookup order:
 *  1. runtime value stored in app preferences (Settings screen / restore);
 *  2. BuildConfig.ACOUSTID_KEY injected from an untracked Gradle property,
 *     local.properties (gitignored) or the CI ACOUSTID_API_KEY secret.
 */
object AcoustIdConfig {
    const val PREF_KEY = "acoustid_api_key"

    fun resolve(context: Context): String {
        val fromPrefs = try {
            context.getSharedPreferences("musmusik", Context.MODE_PRIVATE)
                .getString(PREF_KEY, "").orEmpty().trim()
        } catch (_: Exception) {
            ""
        }
        if (fromPrefs.isNotBlank()) return fromPrefs
        return try {
            val cls = Class.forName("com.musmusik.app.BuildConfig")
            (cls.getField("ACOUSTID_KEY").get(null) as? String).orEmpty().trim()
        } catch (_: Throwable) {
            ""
        }
    }
}
