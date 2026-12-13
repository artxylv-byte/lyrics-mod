package com.artlyrics.render;

import com.artlyrics.Artlyrics;
import com.artlyrics.audio.BeatDetector;
import com.artlyrics.audio.SystemAudio;
import com.artlyrics.lyrics.LyricLine;
import com.artlyrics.lyrics.Lyrics;

/**
 * The song's bass and beat as Artlyrics feels them. While it can hear the music ({@link SystemAudio}) they come
 * from the sound itself: the strength of the bass and a kick on every drum hit. Otherwise they come from the
 * lyrics: a kick every time a word is sung.
 */
public final class Beat {
	private static long wordsNanos;
	private static float wordPulse;
	private static float wordBass;
	/** Set by the screenshot tests: a fixed {kick, bass} instead of the music's. */
	private static volatile float[] fixed;

	private Beat() {
	}

	/** 1 just as a drum hits (or, from the lyrics, a word is sung), fading towards 0. Cheap to call often. */
	public static float kick() {
		float[] f = fixed;
		if (f != null) {
			return f[0];
		}
		BeatDetector heard = heard();
		return heard != null ? heard.kick(System.nanoTime()) : words();
	}

	/** Same as {@link #kick()}. */
	public static float pulse() {
		return kick();
	}

	/** How strong the bass is now, 0 to 1 (from the lyrics: swelling with the singing). */
	public static float bass() {
		float[] f = fixed;
		if (f != null) {
			return f[1];
		}
		BeatDetector heard = heard();
		if (heard != null) {
			return heard.bass(System.nanoTime());
		}
		words();
		return wordBass;
	}

	/** For screenshot tests: holds the beat at {@code kick} and {@code bass}; null lets the music lead again. */
	public static void fixForTests(float[] kickAndBass) {
		fixed = kickAndBass;
	}

	/** Whether the beat comes from the music itself right now (not from the lyrics). */
	public static boolean hearing() {
		return heard() != null;
	}

	/** The detector, while it's hearing music. */
	private static BeatDetector heard() {
		Artlyrics mod = Artlyrics.get();
		if (mod == null || mod.audio() == null || !mod.config().beatListen) {
			return null;
		}
		BeatDetector d = mod.audio().detector();
		return d.hearing(System.nanoTime()) ? d : null;
	}

	/** The beat from the lyrics: a kick each time a word is sung, fading over a fifth of a second. */
	private static float words() {
		long now = System.nanoTime();
		if (now - wordsNanos < 4_000_000L) {
			return wordPulse; // worked out already this frame
		}
		float dt = wordsNanos == 0 ? 0f : Math.min(0.1f, (now - wordsNanos) / 1e9f);
		wordsNanos = now;
		wordPulse = 0f;
		Artlyrics mod = Artlyrics.get();
		if (mod != null && mod.tracker().track() != null && mod.tracker().track().playing()) {
			Lyrics lyrics = mod.lyrics().lyrics();
			if (lyrics != null) {
				long t = mod.lyricsTimeMs();
				int index = lyrics.lineIndexAt(t);
				if (index >= 0) {
					LyricLine line = lyrics.lines().get(index);
					int word = line.wordIndexAt(t);
					long start = word >= 0 ? line.words().get(word).startMs() : line.startMs();
					long age = t - start;
					if (age >= 0 && age < 1500) {
						wordPulse = (float) Math.exp(-age / 200.0);
					}
				}
			}
		}
		// The "bass" follows the singing: up with each word, settling between them.
		float target = 0.25f + 0.6f * wordPulse;
		if (wordPulse == 0f) {
			target = 0f;
		}
		wordBass += (target - wordBass) * Math.min(1f, dt * (target > wordBass ? 14f : 3f));
		return wordPulse;
	}
}
