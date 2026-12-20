package app.infra.remote.ui.add

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NameSuggestTest {

    @Test
    fun brandDefault() {
        assertEquals("Samsung TV", NameSuggest.brandDefault("Samsung", "TV"))
        assertEquals("Gree AC", NameSuggest.brandDefault("Gree", "AC"))
        assertEquals("Bang & Olufsen Soundbar", NameSuggest.brandDefault("  Bang &  Olufsen ", "Soundbar"))
        // No "TV TV" when the brand name already carries the type.
        assertEquals("Amazon Fire TV", NameSuggest.brandDefault("Amazon Fire TV", "TV"))
        assertEquals("TV", NameSuggest.brandDefault("TV", "TV"))
        assertEquals("TV", NameSuggest.brandDefault("", "TV"))
    }

    @Test
    fun roomNames() {
        assertEquals("Living room TV", NameSuggest.room("Living room", "TV"))
        assertEquals("Kids’ room AC", NameSuggest.room("Kids’ room", "AC"))
        assertTrue(NameSuggest.matchesRoom(" Living room  TV ", "Living room", "TV"))
        assertFalse(NameSuggest.matchesRoom("Living room TV 2", "Living room", "TV"))
    }

    @Test
    fun tidy() {
        assertEquals("", NameSuggest.tidy("   "))
        assertEquals("My TV", NameSuggest.tidy(" My \t TV "))
    }
}
