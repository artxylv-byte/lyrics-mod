package com.artlyrics.render;

import com.artlyrics.Artlyrics;
import com.artlyrics.lyrics.LyricLine;
import com.artlyrics.lyrics.Lyrics;

/** The song's "beat" as Artlyrics sees it: a kick every time a word is sung, fading over a fifth of a second. */
public final class Beat {
	private static long workedOutNanos;
	private static float pulse;

	private Beat() {
	}

	/** 1 just as a word is sung, fading towards 0; 0 when nothing is being sung. Cheap to call often. */
	public static float pulse() {
		long now = System.nanoTime();
		if (now - workedOutNanos < 4_000_000L) {
			return pulse; // worked out already this frame
		}
		workedOutNanos = now;
		pulse = 0f;
		Artlyrics mod = Artlyrics.get();
		if (mod == null || mod.tracker().track() == null || !mod.tracker().track().playing()) {
			return pulse;
		}
		Lyrics lyrics = mod.lyrics().lyrics();
		if (lyrics == null) {
			return pulse;
		}
		long t = mod.lyricsTimeMs();
		int index = lyrics.lineIndexAt(t);
		if (index < 0) {
			return pulse;
		}
		LyricLine line = lyrics.lines().get(index);
		int word = line.wordIndexAt(t);
		long start = word >= 0 ? line.words().get(word).startMs() : line.startMs();
		long age = t - start;
		if (age >= 0 && age < 1500) {
			pulse = (float) Math.exp(-age / 200.0);
		}
		return pulse;
	}
}
