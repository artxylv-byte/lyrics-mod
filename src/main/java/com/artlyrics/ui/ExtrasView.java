package com.artlyrics.ui;

import com.artlyrics.config.ArtlyricsConfig;
import com.artlyrics.config.ArtlyricsConfig.TextFont;
import com.artlyrics.config.Palette;
import com.artlyrics.cover.CoverImage;
import com.artlyrics.nowplaying.NowPlaying;
import com.artlyrics.render.Easing;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Extras on the HUD: a pop-up when a new song starts (cover, title, artist), and a soft glow around the edges of the
 * screen in the song's colors that brightens with every sung word.
 */
public final class ExtrasView {
	private static final TextFont FONT = TextFont.SOFT;
	private static final long TOAST_NANOS = 4_500_000_000L;
	private static final float IN_S = 0.4f;
	private static final float OUT_S = 0.6f;
	private static final int TOAST_H = 34;

	private @Nullable String lastKey;
	private @Nullable NowPlaying toastTrack;
	private long toastStart;
	private float glow;
	private float shownBeat;
	private long lastNanos;
	private boolean hasFrame;
	private float dt;

	private void tick(long now) {
		dt = hasFrame ? Math.min(0.25f, (now - lastNanos) / 1e9f) : 0f;
		lastNanos = now;
		hasFrame = true;
	}

	/** The next frame treats the song playing as new, so its pop-up shows. */
	public void forgetSong() {
		lastKey = null;
	}

	/** Draws the extras; {@code beat} is 1 as a word is sung, fading to 0. */
	public void drawHud(Canvas c, UiHost host, float beat, long now) {
		tick(now);
		ArtlyricsConfig config = host.config();
		NowPlaying track = host.track();

		boolean glowOn = config.ambientGlow && config.enabled && track != null && track.playing();
		glow += ((glowOn ? 1f : 0f) - glow) * Easing.approach(dt, 2.5f);
		// Quick to brighten, slow to fade, like a light thrown by the music.
		float rate = beat > shownBeat ? 30f : 5f;
		shownBeat += (beat - shownBeat) * Easing.approach(dt, rate);
		if (glow > 0.01f) {
			drawGlow(c, config, shownBeat, now);
		}

		if (track != null && !track.title().isBlank()) {
			String key = track.title() + '\u0000' + track.artist();
			if (!key.equals(lastKey)) {
				lastKey = key;
				if (config.songToast && config.enabled) {
					toastTrack = track;
					toastStart = now;
				}
			}
		}
		if (toastTrack != null) {
			long age = now - toastStart;
			if (age > TOAST_NANOS || !config.songToast) {
				toastTrack = null;
			} else {
				drawToast(c, host, toastTrack, age);
			}
		}
	}

	/** The glow around the screen's edges: the palette's start color on the left, its end on the right. */
	private void drawGlow(Canvas c, ArtlyricsConfig config, float beat, long now) {
		Palette palette = config.palette();
		double seconds = now / 1e9;
		int sw = c.width();
		int sh = c.height();
		float strength = config.ambientStrength * glow;
		int thick = Math.max(8, Math.round(Math.min(sw, sh) * (0.1f + 0.05f * beat)));
		float edge = strength * (0.2f + 0.35f * beat);
		int left = palette.colorAt(0f, seconds);
		int right = palette.colorAt(1f, seconds);
		int middle = palette.colorAt(0.5f, seconds);
		int steps = 12;
		for (int i = 0; i < steps; i++) {
			float t = i / (float) steps;
			float a = edge * (1f - t) * (1f - t);
			int x0 = Math.round(thick * t);
			int x1 = Math.round(thick * (i + 1) / (float) steps);
			c.fill(x0, 0, x1, sh, Draw.withAlpha(left, a));
			c.fill(sw - x1, 0, sw - x0, sh, Draw.withAlpha(right, a));
		}
		int band = Math.round(thick * 0.8f);
		c.gradientV(0, 0, sw, band, Draw.withAlpha(middle, edge * 0.7f), Draw.withAlpha(middle, 0f));
		c.gradientV(0, sh - band, sw, sh, Draw.withAlpha(middle, 0f), Draw.withAlpha(middle, edge * 0.7f));
	}

	/** "Now playing": slides down from the top (or up above the hotbar when the card sits at the top) and away. */
	private void drawToast(Canvas c, UiHost host, NowPlaying track, long ageNanos) {
		ArtlyricsConfig config = host.config();
		float age = ageNanos / 1e9f;
		float in = Easing.outCubic(Easing.clamp01(age / IN_S));
		float out = 1f - Easing.inOutSine(Easing.clamp01((age - (TOAST_NANOS / 1e9f - OUT_S)) / OUT_S));
		float a = Math.min(in, out);
		if (a <= 0.01f) {
			return;
		}
		Theme.apply(config.menuTheme);
		Palette palette = config.palette();
		int accent = Theme.accent(palette.from());
		String label = host.tr("artlyrics.toast.now_playing").toUpperCase(Locale.ROOT);
		String title = track.title();
		String artist = track.artist();
		int textW = Math.max(c.textWidth(title, FONT), c.textWidth(artist, FONT));
		int w = Math.max(150, Math.min(230, textW + 46));
		int sw = c.width();
		int sh = c.height();
		// At the top unless the song card is in the way there (at the top centre, or a narrow screen).
		float cardW = SongCardView.width(config) * config.cardScale + 12f;
		boolean cardOnTop = config.songCard && config.cardCorner != ArtlyricsConfig.CardCorner.BOTTOM_LEFT
				&& config.cardCorner != ArtlyricsConfig.CardCorner.BOTTOM_RIGHT;
		boolean atBottom = cardOnTop && (config.cardCorner == ArtlyricsConfig.CardCorner.TOP_CENTER || c.width() < 2 * cardW + w);
		int x = (sw - w) / 2;
		float slide = (1f - a) * 12f;
		int y = Math.round(atBottom ? sh - TOAST_H - 54 + slide : 6 - slide);

		float alpha = c.alpha();
		c.setAlpha(alpha * a);
		Draw.roundRect(c, x, y, x + w, y + TOAST_H, 8, Draw.withAlpha(Theme.CARD_BG, Math.max(0.8f, config.cardOpacity)));
		Draw.roundOutline(c, x, y, x + w, y + TOAST_H, 8, Draw.withAlpha(accent & 0xFFFFFF, 0.45f));
		double seconds = ageNanos / 1e9;
		int art = 24;
		int ax = x + 5;
		int ay = y + 5;
		c.gradientV(ax, ay, ax + art, ay + art, 0xFF000000 | palette.colorAt(0f, seconds), 0xFF000000 | palette.colorAt(1f, seconds));
		c.icon("note", ax + (art - 10) / 2, ay + (art - 10) / 2, 0xF0FFFFFF);
		CoverImage cover = config.cardCover ? host.cover() : null;
		if (cover != null) {
			c.cover(cover, 0L, ax, ay, art);
		}
		int tx = ax + art + 6;
		int tw = x + w - 6 - tx;
		c.push();
		c.translate(tx, ay);
		c.scale(0.7f);
		c.text(label, FONT, 0, 0, accent, false);
		c.pop();
		c.text(Draw.ellipsize(c, title, FONT, tw), FONT, tx, ay + 7, Theme.TEXT, false);
		if (!artist.isBlank()) {
			c.text(Draw.ellipsize(c, artist, FONT, tw), FONT, tx, ay + 17, Theme.MUTED, false);
		}
		c.setAlpha(alpha);
	}
}
