package com.musmusik.app

/**
 * Compiles a pattern defensively so a platform regex quirk can never make a
 * Kotlin object/class fail during static initialization with
 * ExceptionInInitializerError. If the pattern cannot be compiled on the current
 * runtime, a never-matching expression is returned and the failure is reported
 * to stderr instead of crashing the whole metadata pipeline.
 */
internal fun safeRegex(pattern: String): Regex {
    return try {
        Regex(pattern)
    } catch (t: Throwable) {
        System.err.println(
            "MusMusik RegexCompat: failed to compile pattern (${t.javaClass.simpleName}: ${t.message}); using never-match fallback"
        )
        try {
            Regex("\\b\\B")
        } catch (t2: Throwable) {
            System.err.println(
                "MusMusik RegexCompat: fallback regex failed (${t2.javaClass.simpleName}: ${t2.message})"
            )
            throw IllegalStateException("Regex engine is unavailable", t2)
        }
    }
}
