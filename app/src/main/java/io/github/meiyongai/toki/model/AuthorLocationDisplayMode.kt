package io.github.meiyongai.toki.model

internal enum class AuthorLocationDisplayMode {
    CODE_FLAG,
    ONLY_FLAG;

    companion object {
        const val KEY = "author_location_display_mode"

        fun fromStored(value: String?): AuthorLocationDisplayMode =
            entries.firstOrNull { it.name == value } ?: CODE_FLAG
    }
}
