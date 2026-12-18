package com.stammbaum.app

import com.google.common.truth.Truth.assertThat
import com.stammbaum.app.data.model.FlexibleDate
import org.junit.Test

class FlexibleDateTest {

    @Test
    fun parseFullGermanDate() {
        val date = FlexibleDate.parse("14.05.1952")
        assertThat(date).isEqualTo(FlexibleDate(14, 5, 1952, false))
        assertThat(date?.formatDisplay()).isEqualTo("14.05.1952")
    }

    @Test
    fun parseYearOnlyWithApproximate() {
        val date = FlexibleDate.parse("ca. 1890")
        assertThat(date).isEqualTo(FlexibleDate(null, null, 1890, true))
        assertThat(date?.formatDisplay()).isEqualTo("ca. 1890")
    }

    @Test
    fun parseMonthAndYear() {
        val date = FlexibleDate.parse("07.1985", forceApproximate = true)
        assertThat(date).isEqualTo(FlexibleDate(null, 7, 1985, true))
        assertThat(date?.formatDisplay()).isEqualTo("ca. 07.1985")
    }

    @Test
    fun parseBlankReturnsNull() {
        assertThat(FlexibleDate.parse("   ")).isNull()
        assertThat(FlexibleDate.parse("invalid")).isNull()
    }
}
