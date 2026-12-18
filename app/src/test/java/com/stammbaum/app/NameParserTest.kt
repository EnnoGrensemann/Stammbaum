package com.stammbaum.app

import com.google.common.truth.Truth.assertThat
import com.stammbaum.app.domain.NameParser
import com.stammbaum.app.domain.ParsedName
import org.junit.Test

class NameParserTest {

    @Test
    fun parsesSimpleFullName() {
        assertThat(NameParser.parseFullName("Anna Müller"))
            .isEqualTo(ParsedName("Anna", "Müller", null))
    }

    @Test
    fun parsesMultipleFirstNamesAndBirthName() {
        assertThat(NameParser.parseFullName("Tomke Maria Grensemann geb. Müller"))
            .isEqualTo(ParsedName("Tomke Maria", "Grensemann", "Müller"))
    }

    @Test
    fun parsesSurnameParticles() {
        assertThat(NameParser.parseFullName("Max von der Berg"))
            .isEqualTo(ParsedName("Max", "von der Berg", null))
    }

    @Test
    fun parsesSingleWordAsFirstName() {
        assertThat(NameParser.parseFullName("Enno"))
            .isEqualTo(ParsedName("Enno", "", null))
    }
}
