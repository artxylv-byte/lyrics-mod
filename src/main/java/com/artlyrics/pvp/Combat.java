package com.artlyrics.pvp;

import com.artlyrics.config.ArtlyricsConfig;

/**
 * Keeps track of fighting: hits you give and take. A fight starts with the first hit and lasts until a few seconds
 * pass without one ({@link ArtlyricsConfig#fightSeconds}).
 */
public final class Combat {
	/** How long a fight takes to fade in and out, in seconds. */
	private static final float FADE_IN_S = 0.3f;
	private static final float FADE_OUT_S = 1.2f;

	private long lastEventNanos;
	private long fightStartNanos;
	private int falls;
	private long lastFallNanos;

	/** You hit something. {@code player} is whether it was another player. */
	public synchronized void attacked(boolean player, ArtlyricsConfig config, long now) {
		event(config, now);
		boolean counts = switch (config.hitFall) {
			case OFF -> false;
			case PLAYERS -> player;
			case ANYONE -> true;
		};
		// Fast clicking doesn't shatter the line again before its letters have had a moment to fall.
		if (counts && (lastFallNanos == 0 || now - lastFallNanos > 350_000_000L)) {
			falls++;
			lastFallNanos = now;
		}
	}

	/** Something hit you. */
	public synchronized void hurt(ArtlyricsConfig config, long now) {
		event(config, now);
	}

	private void event(ArtlyricsConfig config, long now) {
		if (!inFight(config, now)) {
			fightStartNanos = now;
		}
		lastEventNanos = now;
	}

	/** Counts the hits that should knock the lyrics down; it goes up by one per such hit. */
	public synchronized int falls() {
		return falls;
	}

	public synchronized boolean inFight(ArtlyricsConfig config, long now) {
		return lastEventNanos != 0 && now - lastEventNanos < (long) (config.fightSeconds * 1e9);
	}

	/** 0 out of a fight, 1 in one, easing in and out at the edges. */
	public synchronized float fightAmount(ArtlyricsConfig config, long now) {
		if (lastEventNanos == 0) {
			return 0f;
		}
		float sinceStart = (now - fightStartNanos) / 1e9f;
		float sinceLast = (now - lastEventNanos) / 1e9f;
		float in = clamp01(sinceStart / FADE_IN_S);
		float out = 1f - clamp01((sinceLast - config.fightSeconds) / FADE_OUT_S);
		float t = Math.min(in, out);
		return t * t * (3f - 2f * t);
	}

	private static float clamp01(float v) {
		return v < 0f ? 0f : Math.min(1f, v);
	}
}
