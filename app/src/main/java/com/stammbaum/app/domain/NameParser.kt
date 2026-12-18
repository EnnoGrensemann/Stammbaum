package com.stammbaum.app.domain

data class ParsedName(
    val firstName: String,
    val lastName: String,
    val birthName: String? = null
)

object NameParser {
    private val surnameParticles = setOf(
        "von", "vom", "van", "de", "del", "der", "den", "zu", "zum", "zur", "ten", "ter"
    )

    fun parseFullName(raw: String): ParsedName {
        val trimmed = raw.trim().replace(Regex("""\s+"""), " ")
        if (trimmed.isEmpty()) return ParsedName("", "", null)

        // Check for optional "geb. <Geburtsname>" or "(geb. <Geburtsname>)"
        val gebRegex = Regex("""\s*\(?\bgeb\.?\s+([^)]+)\)?\s*$""", RegexOption.IGNORE_CASE)
        val gebMatch = gebRegex.find(trimmed)
        val birthName = gebMatch?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
        val mainPart = if (gebMatch != null) {
            trimmed.removeRange(gebMatch.range).trim()
        } else {
            trimmed
        }

        val tokens = mainPart.split(" ").filter { it.isNotBlank() }
        if (tokens.isEmpty()) return ParsedName("", "", birthName)
        if (tokens.size == 1) return ParsedName(tokens[0], "", birthName)

        // Group trailing surname particles (e.g. "von der Berg", "van Dijk")
        var surnameStartIndex = tokens.lastIndex
        while (surnameStartIndex > 1 && tokens[surnameStartIndex - 1].lowercase() in surnameParticles) {
            surnameStartIndex--
        }

        val firstName = tokens.subList(0, surnameStartIndex).joinToString(" ")
        val lastName = tokens.subList(surnameStartIndex, tokens.size).joinToString(" ")
        return ParsedName(firstName, lastName, birthName)
    }

    fun formatSingleField(firstName: String, lastName: String, birthName: String?): String {
        val base = listOf(firstName.trim(), lastName.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" ")
        return if (!birthName.isNullOrBlank()) {
            "$base geb. ${birthName.trim()}".trim()
        } else {
            base
        }
    }
}
