package com.example.authenticator.domain.usecase

import com.example.authenticator.ui.components.BrandCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CsvAndBrandTest {

    @Test
    fun csvEscapingFollowsRfc4180() {
        assertEquals("plain", Csv.escape("plain"))
        assertEquals("\"a,b\"", Csv.escape("a,b"))
        assertEquals("\"say \"\"hi\"\"\"", Csv.escape("say \"hi\""))
        assertEquals("\"line1\nline2\"", Csv.escape("line1\nline2"))
        assertEquals("", Csv.escape(""))
    }

    @Test
    fun csvNeutralisesSpreadsheetFormulas() {
        assertEquals("'=HYPERLINK(1)", Csv.escape("=HYPERLINK(1)"))
        assertEquals("'+1", Csv.escape("+1"))
        assertEquals("'-2", Csv.escape("-2"))
        assertEquals("'@cmd", Csv.escape("@cmd"))
    }

    @Test
    fun brandMatching() {
        assertEquals("github", BrandCatalog.match("GitHub")?.key)
        assertEquals("github", BrandCatalog.match("github.com")?.key)
        assertEquals("google", BrandCatalog.match("Google Account")?.key)
        assertEquals("x", BrandCatalog.match("Twitter")?.key)
        assertEquals("x", BrandCatalog.match("x")?.key)
        assertEquals("proton", BrandCatalog.match("Proton Mail")?.key)
        assertEquals("laravel", BrandCatalog.match("Laravel Forge")?.key)
        assertNull("single-letter keys never match inside words", BrandCatalog.match("Xbox"))
        assertNull("whole words only", BrandCatalog.match("Otherwise Ltd"))
        assertNull(BrandCatalog.match("Microsoft"))
        assertNull(BrandCatalog.match(""))
    }

    @Test
    fun iconValues() {
        val brand = BrandCatalog.byKey("discord")!!
        assertEquals("brand:discord", BrandCatalog.iconValue(brand))
        assertEquals(brand, BrandCatalog.fromIconValue("brand:discord"))
        assertNull(BrandCatalog.fromIconValue("letter"))
        assertNull(BrandCatalog.fromIconValue("brand:unknown"))
    }
}
