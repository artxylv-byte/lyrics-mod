package com.artlyrics.audio;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BeatDetectorTest {
	private static final int RATE = 12_000;

	/** Feeds {@code seconds} of a made-up song through the meter, counting kicks and noting bass on and off the beat. */
	private static final class Song {
		long nanos;
		int kicks;
		float bassOnBeat;
		float bassOffBeat;
		float bassMax;
		boolean hearing;
		float bpm;
	}

	private static Song play(float bpm, float kickAmp, float bassLineAmp, float voiceAmp, float seconds) {
		return play(bpm, kickAmp, bassLineAmp, voiceAmp, 0.05f, seconds);
	}

	private static Song play(float bpm, float kickAmp, float bassLineAmp, float voiceAmp, float hatsAmp, float seconds) {
		Song song = new Song();
		BeatDetector detector = new BeatDetector(() -> song.nanos);
		BassMeter meter = new BassMeter(RATE, detector);
		Random noise = new Random(7);
		double beatS = bpm > 0 ? 60.0 / bpm : Double.MAX_VALUE;
		int samples = Math.round(seconds * RATE);
		double lastNoise = 0;
		for (int i = 0; i < samples; i++) {
			double t = i / (double) RATE;
			song.nanos = (long) (t * 1e9);
			double sinceBeat = t % beatS;
			// A kick drum: a low thump dropping in pitch, gone in 150 ms.
			double kick = sinceBeat < 0.15 ? Math.sin(2 * Math.PI * (55 + 60 * Math.exp(-sinceBeat * 30)) * sinceBeat) * Math.exp(-sinceBeat * 18) : 0;
			double bassLine = Math.sin(2 * Math.PI * 82 * t);
			double voice = Math.sin(2 * Math.PI * 440 * t) * (0.6 + 0.4 * Math.sin(t * 3));
			// Hi-hats: hiss with the low end taken out, as cymbals have.
			double n = noise.nextDouble() * 2 - 1;
			double hats = (n - lastNoise) * 0.5 * hatsAmp;
			lastNoise = n;
			meter.feed((float) (kick * kickAmp + bassLine * bassLineAmp + voice * voiceAmp + hats));
			if (t > 2 && i % 120 == 0) {
				song.bassMax = Math.max(song.bassMax, detector.bass(song.nanos));
				if (sinceBeat > 0.02 && sinceBeat < 0.06) {
					song.bassOnBeat = Math.max(song.bassOnBeat, detector.bass(song.nanos));
				} else if (sinceBeat > beatS * 0.6 && sinceBeat < beatS * 0.9) {
					song.bassOffBeat = Math.max(song.bassOffBeat, detector.bass(song.nanos));
				}
			}
		}
		song.kicks = detector.kicks();
		song.hearing = detector.hearing(song.nanos);
		song.bpm = detector.bpm();
		return song;
	}

	@Test
	void findsTheKicksOfAFourOnTheFloorSong() {
		Song song = play(120, 0.8f, 0f, 0.25f, 8f);
		// 16 beats in 8 seconds; the very first may go by before the meter has a feel for the song.
		assertTrue(song.kicks >= 14 && song.kicks <= 17, "kicks: " + song.kicks);
		assertTrue(song.bassOnBeat > 0.6f, "bass on the beat: " + song.bassOnBeat);
		assertTrue(song.bassOffBeat < 0.35f, "bass between beats: " + song.bassOffBeat);
		assertTrue(song.hearing);
		assertEquals(120f, song.bpm, 6f);
	}

	@Test
	void aSingerAloneIsNotABeat() {
		Song song = play(0, 0f, 0f, 0.5f, 6f);
		assertEquals(0, song.kicks);
		assertTrue(song.bassMax < 0.5f, "bass: " + song.bassMax);
	}

	@Test
	void aSteadyBassLineIsStrongButDoesNotKick() {
		Song song = play(0, 0f, 0.5f, 0.2f, 6f);
		assertTrue(song.kicks <= 1, "kicks: " + song.kicks);
		assertTrue(song.bassMax > 0.8f, "bass: " + song.bassMax);
	}

	@Test
	void silenceIsNotHeard() {
		Song song = play(0, 0f, 0f, 0f, 0f, 3f);
		assertEquals(0, song.kicks);
		org.junit.jupiter.api.Assertions.assertFalse(song.hearing);
	}
}
