package xyz.jupp.discord.utils;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NameFilterTest {

    /** Ein Treffer beim Beitritt heißt Kick: Diese Namen müssen durchkommen. */
    @ParameterizedTest
    @ValueSource(strings = {
            // vom ursprünglichen Filter fälschlich gekickt
            "Thore", "Thor Erik", "Shore", "Arthur Ernst", "Thure", "Grapefruit", "Trapez", "Therapeut", "therapist",
            "Sara Peters", "Laura Petersen", "Nudel", "Jonathan Ude", "Rene Gerber", "Lene Gerlach", "Scunthorpe",
            "Nigar Jamal", "Negar", "Leslie Hore-Belisha", "Cuntz", "Hu Ren",
            // Wortgrenzen und zusammengeschriebene Benutzernamen
            "Arnold Schwarzenegger", "N. Egger", "stefaneggers", "KoenigGaming", "koeniggaming", "koeniggerhard",
            "KoenigGerhard", "StefanEggers", "Hennig Gerber", "Snigger", "niggardly", "Ruth Itler", "J. R. R. Tolkien",
            // Zahlen, keine Buchstaben
            "Thor3", "Hu5re", "xX_Gamer_2005_Xx", "Jupp", "", "   ", "123", "😀", "---",
            // kein Schimpfwort
            "Schwul und stolz", "NudelKönig", "Nude"
    })
    void harmlessNamesPass(String name) {
        assertTrue(NameFilter.findBadWord(name).isEmpty(), () -> name + " -> " + NameFilter.findBadWord(name));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Hure", "hure123", "Huren", "xXHureXx", "Hurensohn", "Hurensöhne", "HurenSohn", "whore", "BigCunt", "rape",
            "Fotze", "Fotzen", "Schwuchtel", "faggot", "Neger", "nigger", "niggers", "xxnigger", "NiggaKing", "mynigga1",
            "Hitler", "h1tler", "AdolfHitler88", "adolfhitler", "Sieg Heil", "siegheil88", "holocaust", "Judensau",
            "Vergewaltiger", "Kinderficker", "Kinderschänder", "Hurrensohn", "Missgeburt",
            // Groß- und Kleinschreibung gemischt
            "HITLERxd", "HiTlEr", "NiGgEr", "FoTzE", "hUrE",
            // einfache Umgehungen
            "H i t l e r", "H.i.t.l.e.r", "N i g g e r", "Hi\u200Btler", "ＨＩＴＬＥＲ"
    })
    void badNamesAreFound(String name) {
        assertTrue(NameFilter.findBadWord(name).isPresent(), name);
    }

    @Test
    void reportsTheMatchedWord() {
        assertEquals("hurensohn", NameFilter.findBadWord("Hurensohn").orElseThrow());
        assertEquals("hitler", NameFilter.findBadWord("H i t l e r").orElseThrow());
    }

    @Test
    void fallbackNicknameIsTheOldOneIfClean() {
        assertEquals("Thore", NameFilter.fallbackNickname("Thore", "thore_99"));
    }

    @Test
    void fallbackNicknameShowsTheAccountNameIfOldOneIsMissingOrBad() {
        assertNull(NameFilter.fallbackNickname(null, "thore_99"));
        assertNull(NameFilter.fallbackNickname("Hurensohn", "thore_99"));
    }

    @Test
    void fallbackNicknameIsNeutralIfAccountNameIsBadToo() {
        assertEquals(NameFilter.NEUTRAL_NICKNAME, NameFilter.fallbackNickname(null, "Hitler"));
        assertEquals(NameFilter.NEUTRAL_NICKNAME, NameFilter.fallbackNickname("Hure", "Hitler"));
    }
}
