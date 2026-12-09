package com.artlyrics.render;

import com.artlyrics.lyrics.LrcParser;
import com.artlyrics.lyrics.Lyrics;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CountdownTest {
	@Test
	void dotsOnlyCountDownToALineAfterALongBreak() throws Exception {
		Lyrics demo;
		try (InputStream in = CountdownTest.class.getResourceAsStream("/artlyrics/demo.lrc")) {
			demo = LrcParser.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8), 44_000, "demo");
		}
		int outro = demo.lines().size() - 2; // "And when it ends..." after the instrumental break
		assertEquals(-1, SkyLyricsRenderer.nextAfterBreak(demo, 33_000), "too early in the break");
		assertEquals(outro, SkyLyricsRenderer.nextAfterBreak(demo, 36_500));
		assertEquals(outro, SkyLyricsRenderer.nextAfterBreak(demo, 38_300));
		assertEquals(-1, SkyLyricsRenderer.nextAfterBreak(demo, 39_000), "the line has started");
		// Lines that follow each other closely get no countdown.
		assertEquals(-1, SkyLyricsRenderer.nextAfterBreak(demo, 3_500));
	}
}
