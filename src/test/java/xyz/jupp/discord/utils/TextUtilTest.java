package xyz.jupp.discord.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TextUtilTest {

    @Test
    void shortensWithoutSplittingEmojis() {
        assertEquals("kurz", TextUtil.shorten("kurz", 4));
        assertEquals("lan…", TextUtil.shorten("langer Text", 4));
        assertEquals("ab…", TextUtil.shorten("ab😀cd", 4));
        assertEquals("ab😀…", TextUtil.shorten("ab😀cd", 5));
    }
}
