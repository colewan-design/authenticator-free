package com.example.authenticator.domain.model

/** Colour and icon choices for account avatars. Brand logos are intentionally not bundled. */
object AccountAppearance {
    /** Saturated tones that keep white glyphs legible (≥ 3:1 for large text). */
    val COLORS: List<String> = listOf(
        "#00796B", // teal
        "#2E7D32", // green
        "#1565C0", // blue
        "#283593", // indigo
        "#6A1B9A", // purple
        "#AD1457", // pink
        "#C62828", // red
        "#D84315", // deep orange
        "#5D4037", // brown
        "#455A64", // blue grey
    )

    const val DEFAULT_ICON = "letter"

    /** Generic, brand-neutral icon keys. Rendering lives in the UI layer. */
    val ICONS: List<String> = listOf(
        DEFAULT_ICON, "key", "shield", "work", "mail", "code", "chat", "cloud",
        "shopping", "bank", "game", "school", "person", "public", "home", "phone",
    )

    fun defaultColorFor(seed: String): String {
        val normalized = seed.trim().lowercase()
        if (normalized.isEmpty()) return COLORS.first()
        return COLORS[Math.floorMod(normalized.hashCode(), COLORS.size)]
    }

    fun isValidColor(value: String): Boolean = Regex("^#[0-9A-Fa-f]{6}$").matches(value)

    /** A generic icon key or a bundled brand logo (`brand:<key>`). */
    fun isValidIcon(value: String): Boolean = value in ICONS || Regex("^brand:[a-z0-9]{1,32}$").matches(value)
}
