package com.stammbaum.app.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class Gender(val labelDe: String) {
    FEMALE("Weiblich"),
    MALE("Männlich"),
    DIVERSE("Divers"),
    UNSPECIFIED("Keine Angabe")
}

@Serializable
data class FlexibleDate(
    val day: Int? = null,
    val month: Int? = null,
    val year: Int? = null,
    val isApproximate: Boolean = false
) {
    val isEmpty: Boolean
        get() = day == null && month == null && year == null

    fun formatDisplay(): String {
        if (isEmpty) return ""
        val parts = buildString {
            if (day != null && month != null && year != null) {
                append("%02d.%02d.%04d".format(day, month, year))
            } else if (month != null && year != null) {
                append("%02d.%04d".format(month, year))
            } else if (year != null) {
                append("%04d".format(year))
            } else if (day != null && month != null) {
                append("%02d.%02d.".format(day, month))
            }
        }
        return if (isApproximate && parts.isNotEmpty()) "ca. $parts" else parts
    }

    companion object {
        fun parse(raw: String, forceApproximate: Boolean = false): FlexibleDate? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null

            val approxPrefix = trimmed.startsWith("ca.", ignoreCase = true) ||
                trimmed.startsWith("~")
            val cleaned = trimmed
                .removePrefix("ca.")
                .removePrefix("CA.")
                .removePrefix("Ca.")
                .removePrefix("~")
                .trim()

            if (cleaned.isEmpty()) return null

            // ISO YYYY-MM-DD
            val isoMatch = Regex("""^(\d{4})-(\d{1,2})-(\d{1,2})$""").matchEntire(cleaned)
            if (isoMatch != null) {
                val y = isoMatch.groupValues[1].toIntOrNull()
                val m = isoMatch.groupValues[2].toIntOrNull()?.takeIf { it in 1..12 }
                val d = isoMatch.groupValues[3].toIntOrNull()?.takeIf { it in 1..31 }
                if (y != null && m != null && d != null) {
                    return FlexibleDate(d, m, y, approxPrefix || forceApproximate)
                }
            }

            // DD.MM.YYYY
            val dmyMatch = Regex("""^(\d{1,2})\.(\d{1,2})\.(\d{3,4})$""").matchEntire(cleaned)
            if (dmyMatch != null) {
                val d = dmyMatch.groupValues[1].toIntOrNull()?.takeIf { it in 1..31 }
                val m = dmyMatch.groupValues[2].toIntOrNull()?.takeIf { it in 1..12 }
                val y = dmyMatch.groupValues[3].toIntOrNull()
                if (d != null && m != null && y != null) {
                    return FlexibleDate(d, m, y, approxPrefix || forceApproximate)
                }
            }

            // MM.YYYY
            val myMatch = Regex("""^(\d{1,2})\.(\d{3,4})$""").matchEntire(cleaned)
            if (myMatch != null) {
                val m = myMatch.groupValues[1].toIntOrNull()?.takeIf { it in 1..12 }
                val y = myMatch.groupValues[2].toIntOrNull()
                if (m != null && y != null) {
                    return FlexibleDate(null, m, y, approxPrefix || forceApproximate)
                }
            }

            // YYYY
            val yMatch = Regex("""^(\d{3,4})$""").matchEntire(cleaned)
            if (yMatch != null) {
                val y = yMatch.groupValues[1].toIntOrNull()
                if (y != null) {
                    return FlexibleDate(null, null, y, approxPrefix || forceApproximate)
                }
            }

            return null
        }
    }
}

@Serializable
enum class RelationshipType {
    PARENT_CHILD,
    PARTNERSHIP,
    EXTENDED
}

enum class ParentChildSubType(val labelDe: String) {
    BIOLOGICAL("Leiblich"),
    ADOPTIVE("Adoptiv"),
    STEP("Stief"),
    FOSTER("Pflege");

    companion object {
        fun fromName(name: String?): ParentChildSubType =
            entries.firstOrNull { it.name == name } ?: BIOLOGICAL
    }
}

enum class PartnershipSubType(val labelDe: String, val isFormer: Boolean) {
    MARRIED("Verheiratet", false),
    PARTNERSHIP("Partnerschaft", false),
    SEPARATED("Getrennt", true),
    DIVORCED("Geschieden", true),
    WIDOWED("Verwitwet", false);

    companion object {
        fun fromName(name: String?): PartnershipSubType =
            entries.firstOrNull { it.name == name } ?: PARTNERSHIP
    }
}

enum class ExtendedSubType(val labelDe: String) {
    SIBLING("Bruder / Schwester"),
    AUNT_UNCLE("Tante / Onkel"),
    GREAT_AUNT_UNCLE("Großtante / Großonkel"),
    COUSIN("Cousine / Cousin"),
    GRANDPARENT("Großmutter / Großvater"),
    GREAT_GRANDPARENT("Urgroßmutter / Urgroßvater"),
    NIECE_NEPHEW("Nichte / Neffe"),
    CUSTOM("Benutzerdefiniert");

    companion object {
        fun fromName(name: String?): ExtendedSubType =
            entries.firstOrNull { it.name == name } ?: CUSTOM
    }
}

enum class ThemeMode(val labelDe: String) {
    SYSTEM("System"),
    LIGHT("Hell"),
    DARK("Dunkel")
}

enum class CanvasViewMode(val labelDe: String) {
    TREE("Stammbaum"),
    MINDMAP_FOCUS("Fokus"),
    MINDMAP_NETWORK("Netz"),
    MINDMAP_HORIZONTAL("Horizontal")
}
