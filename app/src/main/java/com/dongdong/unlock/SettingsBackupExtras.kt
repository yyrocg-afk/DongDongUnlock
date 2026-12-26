package com.dongdong.unlock

/**
 * 2.0.0 (ID-139): the parts of a backup that live outside the three settings groups — input
 * mapping and onboarding status, language, theme, diagnostics and favourites.
 *
 * Kept free of android.* and org.json so export → restore merge rules are plain Kotlin and
 * unit-tested. A null field means "not carried by the backup (or garbage, per parse)": restore
 * leaves the device's current value alone, so 1.9.9 backups stay compatible and never clear
 * existing data.
 */
internal data class BackupInput(
    val onboardingDone: Boolean? = null,
    val swapAb: Boolean? = null,
    val keys: Map<String, Int>? = null,
)

internal data class BackupExtras(
    val input: BackupInput? = null,
    val language: String? = null,
    val theme: String? = null,
    val diagnosticsLogEnabled: Boolean? = null,
    val favorites: List<String>? = null,
)

internal object SettingsBackupExtras {
    private val LANGUAGES = setOf("system", "zh", "en")
    private val THEMES = setOf("system", "light", "dark")

    fun normalizeLanguage(raw: String?): String? = raw?.takeIf { it in LANGUAGES }

    fun normalizeTheme(raw: String?): String? = raw?.takeIf { it in THEMES }

    /** Keeps raw stored key codes (never the swapped [KeyMapping.load] view). Invalid codes keep current. */
    fun mergeInput(current: BackupInput, backup: BackupInput?): BackupInput {
        if (backup == null) return current
        val currentKeys = KeyMapping.rawKeys(current.keys.orEmpty())
        val mergedKeys = if (backup.keys == null) {
            currentKeys
        } else {
            KeyMapping.roles.associateWith { role ->
                val candidate = backup.keys[role]
                if (candidate != null && candidate > 0) candidate else currentKeys.getValue(role)
            }
        }
        return BackupInput(
            onboardingDone = backup.onboardingDone ?: current.onboardingDone,
            swapAb = backup.swapAb ?: current.swapAb,
            keys = mergedKeys,
        )
    }

    /**
     * Missing or invalid entries leave [current] alone. An empty favourites list is a real value:
     * it replaces the set, i.e. clears the favourites.
     */
    fun merge(current: BackupExtras, backup: BackupExtras?): BackupExtras {
        if (backup == null) return current
        return BackupExtras(
            input = backup.input?.let { mergeInput(current.input ?: BackupInput(), it) } ?: current.input,
            language = normalizeLanguage(backup.language) ?: current.language,
            theme = normalizeTheme(backup.theme) ?: current.theme,
            diagnosticsLogEnabled = backup.diagnosticsLogEnabled ?: current.diagnosticsLogEnabled,
            favorites = backup.favorites ?: current.favorites,
        )
    }
}
