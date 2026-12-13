package com.artlyrics.audio;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Listens for real on this computer while a drum track plays through the speakers. Needs a sound server and a file
 * to play: {@code -Dartlyrics.audioLive=<file.wav>} (it's played with {@code paplay}).
 */
@EnabledIfSystemProperty(named = "artlyrics.audioLive", matches = ".+")
class SystemAudioLiveTest {
	@Test
	void hearsTheDrumsOfWhatsPlaying() throws Exception {
		Path dir = Files.createTempDirectory("artlyrics-audio");
		try (SystemAudio audio = new SystemAudio(dir)) {
			audio.update(true, System.nanoTime());
			Process player = new ProcessBuilder("paplay", System.getProperty("artlyrics.audioLive")).inheritIO().start();
			int before = audio.detector().kicks();
			float maxBass = 0f;
			boolean heard = false;
			long end = System.nanoTime() + 9_000_000_000L;
			while (System.nanoTime() < end) {
				Thread.sleep(20);
				long now = System.nanoTime();
				heard |= audio.detector().hearing(now);
				maxBass = Math.max(maxBass, audio.detector().bass(now));
			}
			player.destroy();
			int kicks = audio.detector().kicks() - before;
			System.out.println("[audio live] heard=" + heard + " kicks=" + kicks + " maxBass=" + maxBass
					+ " bpm=" + audio.detector().bpm() + " problem=" + audio.problem());
			assertTrue(heard, "should hear the music: " + audio.problem());
			// About 2 a second for the 8 seconds after it settles in.
			assertTrue(kicks >= 12, "kicks: " + kicks);
			assertTrue(maxBass > 0.6f, "bass: " + maxBass);
		}
	}
}
