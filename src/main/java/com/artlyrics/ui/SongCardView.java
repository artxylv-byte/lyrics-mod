package com.artlyrics.ui;

import com.artlyrics.config.ArtlyricsConfig;
import com.artlyrics.config.ArtlyricsConfig.TextFont;
import com.artlyrics.config.Palette;
import com.artlyrics.cover.CoverImage;
import com.artlyrics.holiday.Decorations;
import com.artlyrics.holiday.HolidayFinder;
import com.artlyrics.lyrics.LyricLine;
import com.artlyrics.lyrics.LyricWord;
import com.artlyrics.lyrics.Lyrics;
import com.artlyrics.nowplaying.NowPlaying;
import com.artlyrics.render.Easing;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The "now playing" card: a gradient art tile, title, artist, progress with times and the current lyric line
 * (sung words in the palette, the rest faint). Between lines it can preview the next one. It fades in and out,
 * and its height glides between one and two lyric rows instead of jumping.
 */
public final class SongCardView {
	public static final int WIDTH = 176;
	/** While the layout editor is open it draws the card itself, so the HUD leaves it out. */
	public static volatile boolean hudHidden;
	/** Width of the player style. */
	public static final int PLAYER_WIDTH = 204;
	private static final int PLAYER_ART = 52;
	/** How far the record comes out from behind the cover while playing. */
	private static final int VINYL_OUT = 20;
	private static final int BARS = 20;
	/** Height of the Mini pill. */
	private static final int PILL_H = 20;
	private static final int PILL_ART = 14;
	private static final int PILL_MIN_W = 150;
	private static final int PILL_MAX_W = 250;
	/** Expanded: lines shown after the current one. */
	private static final int NEXT_LINES = 2;
	private static final int MARGIN = 6;
	private static final int PAD = 6;
	private static final int ART = 22;
	private static final int ART_BIG = 34;
	/** Seconds a new cover takes to fade in over the old one. */
	private static final float COVER_FADE_S = 0.35f;
	private static final int ROW = 10;
	private static final int MAX_LYRIC_ROWS = 2;
	private static final TextFont FONT = TextFont.SOFT;

	private float appear;
	private long lastNanos;
	private boolean hasFrame;
	private float dt;
	private @Nullable NowPlaying lastTrack;
	private int lineKey = Integer.MIN_VALUE;
	private long lineChangedNanos;
	private float shownRows = -1;
	private @Nullable CoverImage shownCover;
	private @Nullable CoverImage previousCover;
	private float coverFade = 1f;
	private long coverStartNanos;
	/** Player style: how far the record is out (0..1), its turn in revolutions, and the bars' heights. */
	private float vinylOut;
	private double vinylTurn;
	private final float[] bars = new float[BARS];
	/** Milliseconds since the word being sung started, for the bars to jump on. */
	private long beatAgeMs = Long.MAX_VALUE;
	/** Mini: the pill's width, the highlight under the current word and how far long lines are scrolled. */
	private float pillWidth = -1;
	private float chipX = Float.NaN;
	private float chipW;
	private float pillScroll;
	private List<Piece> pillPieces = List.of();
	private int pillActive = -1;
	/** Expanded: the lines around the current one, and how far the list still has to glide up. */
	private @Nullable String previousLine;
	private final List<String> nextLines = new ArrayList<>();
	private float listScroll;

	// Content measured for the frame being drawn.
	private List<List<Piece>> rows = List.of();
	/** The rows of the line before, fading out while the new one fades in. */
	private List<List<Piece>> previousRows = List.of();
	private @Nullable String status;

	/** A word on the card. {@code state}: 0 not sung yet (or no lyrics), 1 sung, 2 being sung. */
	private record Piece(String text, int width, int color, int state) {
		Piece(String text, int width, int color) {
			this(text, width, color, 0);
		}
	}

	private static final int TAPE_TOP = 62;
	private static final int POLAROID_W = 104;
	private static final int WAVE_W = 196;
	private static final int WAVE_ART = 24;
	private static final int WAVE_H = 16;

	private void tick(long now) {
		dt = hasFrame ? Math.min(0.25f, (now - lastNanos) / 1e9f) : 0f;
		lastNanos = now;
		hasFrame = true;
	}

	/** Draws the card in its corner of the HUD, fading it in and out as music starts and stops. */
	public void drawHud(Canvas c, UiHost host, long now) {
		ArtlyricsConfig config = host.config();
		tick(now);

		NowPlaying track = host.track();
		boolean wanted = track != null && config.enabled && config.songCard;
		appear += ((wanted ? 1f : 0f) - appear) * Easing.approach(dt, 9f);
		if (track != null) {
			lastTrack = track;
		}
		if (appear < 0.01f || lastTrack == null || !config.songCard) {
			return;
		}

		float s = config.cardScale;
		int height = measure(c, host, now, false);
		int w = Math.round(cardWidth(config) * s);
		int h = Math.round(height * s);
		int[] pos = position(config, c.width(), c.height(), w, h);
		int x = pos[0];
		int y = pos[1];
		float eased = Easing.inOutSine(appear);
		boolean top = y + h / 2 < c.height() / 2;

		c.push();
		c.translate(x, y + (1f - eased) * (top ? -6f : 6f));
		c.scale(s);
		float alpha = c.alpha();
		c.setAlpha(alpha * eased * host.hudFade());
		drawCard(c, host, lastTrack, 0, 0, cardWidth(config), height, now);
		c.setAlpha(alpha);
		c.pop();
	}

	/**
	 * Works out what the card shows this frame and returns its height (unscaled GUI pixels). Call once per frame
	 * before {@link #drawCard}. {@code preview} uses its own clock for the settings screen.
	 */
	public int measure(Canvas c, UiHost host, long now, boolean preview) {
		if (preview) {
			tick(now);
		}
		ArtlyricsConfig config = host.config();
		if (config.cardStyle == ArtlyricsConfig.CardStyle.PILL) {
			return measurePill(c, host, now);
		}
		int textWidth = switch (config.cardStyle) {
			case TAPE -> width(config) - 24;
			case POLAROID -> width(config) - 16;
			default -> width(config) - PAD * 2;
		};
		computeContent(c, host, textWidth, now);
		int target = !rows.isEmpty() ? rows.size() : status != null ? 1 : 0;
		shownRows = shownRows < 0 ? target : shownRows + (target - shownRows) * Easing.approach(dt, 10f);
		switch (config.cardStyle) {
			case TAPE -> {
				return TAPE_TOP + Math.round(Math.max(1f, shownRows) * ROW) + 6;
			}
			case POLAROID -> {
				int photo = width(config) - 16;
				return 8 + photo + 5 + 10 + (config.cardArtist ? 9 : 0) + Math.round(shownRows * ROW) + 6;
			}
			case WAVE -> {
				return PAD + WAVE_ART + 4 + WAVE_H + 3 + Math.round(shownRows * ROW) + (shownRows > 0.05f ? PAD - 2 : 2);
			}
			default -> {
			}
		}
		int h = PAD + art(config) + PAD + (config.cardProgress ? ROW : 0);
		if (config.cardStyle == ArtlyricsConfig.CardStyle.PLAYER && !rows.isEmpty()) {
			// Expanded: the line before, the current one and the next ones.
			return h + Math.round((1 + shownRows + nextLines.size()) * ROW) + PAD - 2;
		}
		return h + Math.round(shownRows * ROW) + (shownRows > 0.05f ? PAD - 2 : 0);
	}

	/** Draws the card with its top-left at (x, y), unscaled, using the content from {@link #measure}. */
	public void drawCard(Canvas c, UiHost host, NowPlaying track, int x, int y, int width, int height, long now) {
		ArtlyricsConfig config = host.config();
		switch (config.cardStyle) {
			case PILL -> {
				drawPill(c, host, track, x, y, width, now);
				return;
			}
			case TAPE -> {
				drawTape(c, host, track, x, y, width, height, now);
				return;
			}
			case POLAROID -> {
				drawPolaroid(c, host, track, x, y, width, height, now);
				return;
			}
			case NEON -> {
				drawNeon(c, host, track, x, y, width, height, now);
				return;
			}
			case WAVE -> {
				drawWave(c, host, track, x, y, width, height, now);
				return;
			}
			default -> {
			}
		}
		Palette palette = config.palette();
		int accent = Theme.accent(palette.from());

		Theme.apply(config.menuTheme);
		Draw.roundRect(c, x, y, x + width, y + height, 5, Draw.withAlpha(Theme.CARD_BG, config.cardOpacity));
		Draw.roundOutline(c, x, y, x + width, y + height, 5, Draw.withAlpha(Theme.HIGHLIGHT, 0.07f));
		HolidayFinder.Active holiday = config.holidayDecorations ? host.holiday() : null;
		if (holiday != null) {
			drawDecorations(c, holiday, x, y, width, height, now);
		}

		// Art tile: the song's cover, or a palette gradient with a note while there is none.
		int art = art(config);
		int ax = x + PAD;
		int ay = y + PAD;
		double seconds = now / 1e9;
		boolean player = config.cardStyle == ArtlyricsConfig.CardStyle.PLAYER;
		if (player && config.cardVinyl) {
			drawVinyl(c, track, palette, ax, ay, art, seconds);
		}
		c.gradientV(ax, ay, ax + art, ay + art, 0xFF000000 | palette.colorAt(0f, seconds), 0xFF000000 | palette.colorAt(1f, seconds));
		c.fill(ax, ay, ax + art, ay + art, 0x1A000000);
		if (holiday != null) {
			// The holiday's own symbol instead of the note.
			String glyph = holiday.theme().glyphs()[0];
			c.push();
			c.translate(ax + art / 2f, ay + art / 2f);
			c.scale(art / 14f);
			c.text(glyph, null, -c.textWidth(glyph, null) / 2, -4, 0xF0FFFFFF, false);
			c.pop();
		} else {
			c.icon("note", ax + (art - 10) / 2, ay + (art - 10) / 2, 0xF0FFFFFF);
		}
		drawCover(c, host, config, ax, ay, art, now);

		int tx = ax + art + (player ? (config.cardVinyl ? VINYL_OUT + 8 : 8) : 6);
		int textWidth = x + width - PAD - tx;
		int textTop = player ? ay + 3 : ay + (art - ART) / 2;
		c.text(Draw.ellipsize(c, track.title(), FONT, textWidth), FONT, tx, textTop + 2, Theme.TEXT, false);
		String sub = config.cardArtist ? track.artist() : "";
		if (!track.playing()) {
			sub = sub.isBlank() ? host.tr("artlyrics.card.paused") : sub + "  ·  " + host.tr("artlyrics.card.paused");
		}
		if (!sub.isBlank()) {
			c.text(Draw.ellipsize(c, sub, FONT, textWidth), FONT, tx, textTop + 13, Theme.MUTED, false);
		}
		if (player && config.cardVisualizer) {
			drawBars(c, track, palette, tx, ay + 28, textWidth, art - 28, seconds);
		}

		int cy = ay + art + PAD;
		if (config.cardProgress) {
			drawProgress(c, track, host.positionMs(), x + PAD, cy, width - PAD * 2, accent, palette);
			cy += ROW;
		}
		if (player && !rows.isEmpty()) {
			drawLyricList(c, config, x + PAD, cy, width - PAD * 2, now);
		} else {
			drawLyrics(c, x + PAD, cy, width - PAD * 2, cardFont(config.font), now);
		}
	}

	// ---- Tape, Photo, Neon, Wave ----

	/** The art tile: the cover, or the palette's gradient with a note while there is none. */
	private void drawArt(Canvas c, UiHost host, ArtlyricsConfig config, Palette palette, int x, int y, int size, long now) {
		double seconds = now / 1e9;
		c.gradientV(x, y, x + size, y + size, 0xFF000000 | palette.colorAt(0f, seconds), 0xFF000000 | palette.colorAt(1f, seconds));
		c.push();
		float s = Math.max(1f, size / 22f);
		c.translate(x + size / 2f - 5f * s, y + size / 2f - 5f * s);
		c.scale(s);
		c.icon("note", 0, 0, 0xE0FFFFFF);
		c.pop();
		drawCover(c, host, config, x, y, size, now);
	}

	private static float songProgress(NowPlaying track, long positionMs) {
		return track.durationMs() > 0 ? Easing.clamp01(positionMs / (float) track.durationMs()) : 0f;
	}

	/** A cassette: label with the title, a window with two reels that turn and wind the tape across, lyrics below. */
	private void drawTape(Canvas c, UiHost host, NowPlaying track, int x, int y, int w, int h, long now) {
		ArtlyricsConfig config = host.config();
		Palette palette = config.palette();
		Theme.apply(config.menuTheme);
		if (track.playing()) {
			vinylTurn += dt * 0.8;
		}
		float shell = Math.max(0.55f, config.cardOpacity);
		Draw.roundRect(c, x, y, x + w, y + h, 6, Draw.withAlpha(0x1E1D24, shell));
		Draw.roundOutline(c, x, y, x + w, y + h, 6, Draw.withAlpha(0xFFFFFF, 0.1f));
		// The four screws.
		for (int[] p : new int[][] {{x + 4, y + 4}, {x + w - 4, y + 4}, {x + 4, y + h - 4}, {x + w - 4, y + h - 4}}) {
			Draw.circle(c, p[0], p[1], 1.6f, 0x70FFFFFF);
		}
		// The paper label.
		int lx0 = x + 8;
		int lx1 = x + w - 8;
		int ly0 = y + 6;
		Draw.roundRect(c, lx0, ly0, lx1, ly0 + 31, 3, Draw.withAlpha(0xF1ECDF, Math.max(0.85f, shell)));
		Draw.gradientH(c, lx0, ly0 + 24, lx1, ly0 + 27, 0xFF000000 | palette.from(), 0xFF000000 | palette.to());
		int ink = 0xFF2A2631;
		c.text(Draw.ellipsize(c, track.title(), FONT, lx1 - lx0 - 10), FONT, lx0 + 5, ly0 + 4, ink, false);
		String sub = config.cardArtist ? track.artist() : "";
		if (!track.playing()) {
			sub = sub.isBlank() ? host.tr("artlyrics.card.paused") : sub + "  ·  " + host.tr("artlyrics.card.paused");
		}
		if (!sub.isBlank()) {
			c.text(Draw.ellipsize(c, sub, FONT, lx1 - lx0 - 10), FONT, lx0 + 5, ly0 + 14, 0xFF77727F, false);
		}
		// The window with the reels: the tape winds from the left one to the right one as the song plays.
		int wx0 = x + 34;
		int wx1 = x + w - 34;
		int wy0 = y + 41;
		int wy1 = y + 58;
		Draw.roundRect(c, wx0, wy0, wx1, wy1, 8, 0xE60C0C10);
		float p = songProgress(track, host.positionMs());
		float cyR = (wy0 + wy1) / 2f;
		float[] reels = {wx0 + 9.5f, wx1 - 9.5f};
		float[] wound = {3.4f + 3.6f * (1f - p), 3.4f + 3.6f * p};
		c.fill(Math.round(reels[0]), wy1 - 3, Math.round(reels[1]), wy1 - 2, 0xFF3B2A22);
		for (int i = 0; i < 2; i++) {
			Draw.circle(c, reels[i], cyR, wound[i] + 0.8f, 0xFF2A1E18);
			Draw.circle(c, reels[i], cyR, wound[i], 0xFF7A5238);
			Draw.circle(c, reels[i], cyR, 3.2f, 0xFFE9E3D6);
			double a = vinylTurn * Math.PI * 2 * (i == 0 ? 1 : 1.15);
			for (int k = 0; k < 3; k++) {
				double ak = a + k * Math.PI * 2 / 3;
				Draw.circle(c, reels[i] + (float) Math.cos(ak) * 1.8f, cyR + (float) Math.sin(ak) * 1.8f, 0.8f, 0xFF2A2631);
			}
		}
		drawLyrics(c, x + 12, y + TAPE_TOP - 2, w - 24, cardFont(config.font), now);
	}

	/** An instant photo: white frame, the cover as the picture, a strip of tape and a handwritten caption. */
	private void drawPolaroid(Canvas c, UiHost host, NowPlaying track, int x, int y, int w, int h, long now) {
		ArtlyricsConfig config = host.config();
		Palette palette = config.palette();
		Theme.apply(config.menuTheme);
		float paper = Math.max(0.85f, config.cardOpacity);
		Draw.roundRect(c, x + 2, y + 3, x + w + 2, y + h + 3, 3, Draw.withAlpha(0x000000, 0.25f * paper));
		Draw.roundRect(c, x, y, x + w, y + h, 3, Draw.withAlpha(0xF7F4EE, paper));
		int photo = w - 16;
		drawArt(c, host, config, palette, x + 8, y + 8, photo, now);
		c.fill(x + 8, y + 8, x + 8 + photo, y + 9, 0x30000000);
		// A strip of tape holding it up.
		c.fill(x + w / 2 - 16, y - 4, x + w / 2 + 16, y + 6, Draw.withAlpha(Palette.lerpRgb(palette.from(), 0xFFFFFF, 0.35f), 0.6f));
		TextFont hand = TextFont.HANDWRITTEN;
		int ink = 0xFF2B2A33;
		int ty = y + 8 + photo + 5;
		c.text(Draw.ellipsize(c, track.title(), hand, w - 16), hand, x + 8, ty, ink, false);
		ty += 10;
		if (config.cardArtist) {
			c.text(Draw.ellipsize(c, track.artist(), hand, w - 16), hand, x + 8, ty, 0xFF7B7784, false);
			ty += 9;
		}
		int accentInk = 0xFF000000 | Palette.lerpRgb(palette.accent() == 0xFFFFFF ? palette.to() : palette.accent(), 0x000000, 0.35f);
		int sungInk = 0xFF000000 | Palette.lerpRgb(palette.to(), 0x2B2A33, 0.55f);
		drawLyrics(c, x + 8, ty - 1, w - 16, hand, now, new int[] {0xFFAFAAB8, sungInk, accentInk, 0xFF8E8A96});
	}

	/** A neon sign: glowing tubes around the card and the words, buzzing and now and then flickering. */
	private void drawNeon(Canvas c, UiHost host, NowPlaying track, int x, int y, int w, int h, long now) {
		ArtlyricsConfig config = host.config();
		Palette palette = config.palette();
		Theme.apply(config.menuTheme);
		double seconds = now / 1e9;
		int neon = palette.colorAt(0.5f + 0.5f * (float) Math.sin(seconds * 0.4), seconds);
		int bright = Palette.lerpRgb(neon, 0xFFFFFF, 0.55f);
		float flicker = 0.9f + 0.1f * (float) (Math.sin(seconds * 31.0) * Math.sin(seconds * 17.0));
		if (Math.sin(seconds * 1.3) * Math.sin(seconds * 2.9) > 0.96) {
			flicker *= 0.55f; // the tube stutters
		}
		Draw.roundRect(c, x, y, x + w, y + h, 6, Draw.withAlpha(0x08070D, Math.max(0.6f, config.cardOpacity)));
		for (int i = 3; i >= 1; i--) {
			Draw.roundOutline(c, x - i, y - i, x + w + i, y + h + i, 6 + i, Draw.withAlpha(neon, (0.42f - i * 0.11f) * flicker));
		}
		Draw.roundOutline(c, x, y, x + w, y + h, 6, Draw.withAlpha(bright, 0.95f * flicker));
		int ax = x + PAD;
		int ay = y + PAD;
		drawArt(c, host, config, palette, ax, ay, ART, now);
		Draw.roundOutline(c, ax - 1, ay - 1, ax + ART + 1, ay + ART + 1, 3, Draw.withAlpha(bright, 0.8f * flicker));
		int tx = ax + ART + 7;
		int tw = x + w - PAD - tx;
		glowText(c, Draw.ellipsize(c, track.title(), FONT, tw), FONT, tx, ay + 2, neon, bright, flicker);
		String sub = config.cardArtist ? track.artist() : "";
		if (!track.playing()) {
			sub = sub.isBlank() ? host.tr("artlyrics.card.paused") : sub + "  ·  " + host.tr("artlyrics.card.paused");
		}
		if (!sub.isBlank()) {
			c.text(Draw.ellipsize(c, sub, FONT, tw), FONT, tx, ay + 13, Draw.withAlpha(neon, 0.7f * flicker), false);
		}
		int cy = ay + ART + PAD;
		if (config.cardProgress) {
			int bx0 = x + PAD;
			int bx1 = x + w - PAD;
			float p = songProgress(track, host.positionMs());
			int filled = bx0 + Math.round((bx1 - bx0) * p);
			c.fill(bx0, cy + 4, bx1, cy + 5, Draw.withAlpha(neon, 0.25f));
			c.fill(bx0, cy + 3, filled, cy + 6, Draw.withAlpha(neon, 0.3f * flicker));
			c.fill(bx0, cy + 4, filled, cy + 5, Draw.withAlpha(bright, flicker));
			Draw.circle(c, filled, cy + 4.5f, 3f, Draw.withAlpha(neon, 0.45f * flicker));
			Draw.circle(c, filled, cy + 4.5f, 1.6f, Draw.withAlpha(0xFFFFFF, flicker));
			cy += ROW;
		}
		drawLyrics(c, x + PAD, cy, w - PAD * 2, cardFont(config.font), now, new int[] {
				Draw.withAlpha(neon, 0.35f), Draw.withAlpha(bright, flicker), 0xFFFFFFFF, Draw.withAlpha(neon, 0.6f)});
	}

	/** Text in a neon tube: a soft glow in {@code glow} around letters in {@code core}. */
	private static void glowText(Canvas c, String text, TextFont font, int x, int y, int glow, int core, float flicker) {
		int halo = Draw.withAlpha(glow, 0.28f * flicker);
		c.text(text, font, x - 1, y, halo, false);
		c.text(text, font, x + 1, y, halo, false);
		c.text(text, font, x, y - 1, halo, false);
		c.text(text, font, x, y + 1, halo, false);
		c.text(text, font, x, y, Draw.withAlpha(core, flicker), false);
	}

	/** A slim card with the song's waveform: lit up to where the song is, bouncing near the playhead with the words. */
	private void drawWave(Canvas c, UiHost host, NowPlaying track, int x, int y, int w, int h, long now) {
		ArtlyricsConfig config = host.config();
		Palette palette = config.palette();
		Theme.apply(config.menuTheme);
		double seconds = now / 1e9;
		Draw.roundRect(c, x, y, x + w, y + h, 8, Draw.withAlpha(Theme.CARD_BG, config.cardOpacity));
		Draw.roundOutline(c, x, y, x + w, y + h, 8, Draw.withAlpha(Theme.HIGHLIGHT, 0.07f));
		int ax = x + PAD;
		int ay = y + PAD;
		drawArt(c, host, config, palette, ax, ay, WAVE_ART, now);
		int tx = ax + WAVE_ART + 7;
		long pos = host.positionMs();
		String time = clock(pos) + (track.durationMs() > 0 ? " / " + clock(track.durationMs()) : "");
		int timeW = c.textWidth(time, null);
		int tw = x + w - PAD - tx - timeW - 6;
		c.text(Draw.ellipsize(c, track.title(), FONT, tw), FONT, tx, ay + 3, Theme.TEXT, false);
		c.text(time, null, x + w - PAD - timeW, ay + 3, Theme.MUTED, false);
		String sub = config.cardArtist ? track.artist() : "";
		if (!track.playing()) {
			sub = sub.isBlank() ? host.tr("artlyrics.card.paused") : sub + "  ·  " + host.tr("artlyrics.card.paused");
		}
		if (!sub.isBlank()) {
			c.text(Draw.ellipsize(c, sub, FONT, x + w - PAD - tx), FONT, tx, ay + 14, Theme.MUTED, false);
		}
		// The waveform: a shape of its own for every song, lit up to the playhead.
		int wy = ay + WAVE_ART + 4;
		float mid = wy + WAVE_H / 2f;
		int x0 = x + PAD;
		int x1 = x + w - PAD;
		int n = (x1 - x0) / 3;
		float p = songProgress(track, pos);
		float kick = beatAgeMs == Long.MAX_VALUE || !track.playing() ? 0f : (float) Math.exp(-beatAgeMs / 230.0);
		int seed = track.title().hashCode() * 31 + track.artist().hashCode();
		for (int i = 0; i < n; i++) {
			float u = n > 1 ? i / (float) (n - 1) : 0f;
			float shape = 0.25f + 0.75f * smoothNoise(i * 0.22f, seed);
			float near = (float) Math.exp(-Math.pow((u - p) * 14.0, 2));
			float wiggle = track.playing() ? 0.12f * (float) Math.sin(seconds * 9.0 + i * 0.9) * near : 0f;
			float bh = Math.max(1f, shape * (WAVE_H / 2f - 1f) * (0.75f + 0.5f * kick * near + wiggle));
			int bx = x0 + i * 3;
			boolean played = u <= p;
			int color = played ? 0xFF000000 | palette.colorAt(u, seconds) : Draw.withAlpha(Theme.HIGHLIGHT, 0.22f);
			c.fill(bx, Math.round(mid - bh), bx + 2, Math.round(mid + bh), color);
		}
		int head = x0 + Math.round((n - 1) * 3 * p) + 1;
		c.fill(head, wy, head + 1, wy + WAVE_H, 0xE0FFFFFF);
		drawLyrics(c, x + PAD, wy + WAVE_H + 3, w - PAD * 2, cardFont(config.font), now);
	}

	/** Smooth repeatable noise in 0..1 along x, different for every seed. */
	private static float smoothNoise(float x, int seed) {
		int i = (int) Math.floor(x);
		float f = x - i;
		float a = hash01(i, seed);
		float b = hash01(i + 1, seed);
		float t = f * f * (3f - 2f * f);
		return a + (b - a) * t;
	}

	private static float hash01(int i, int seed) {
		int h = i * 0x27D4EB2D + seed * 0x165667B1;
		h ^= h >>> 15;
		h *= 0x85EBCA77;
		h ^= h >>> 13;
		return (h >>> 8) / (float) (1 << 24);
	}

	/** Where a card of size (w, h) goes on a screen of size (sw, sh): its top-left corner. */
	public static int[] position(ArtlyricsConfig config, int sw, int sh, int w, int h) {
		int x = switch (config.cardCorner) {
			case TOP_LEFT, BOTTOM_LEFT -> MARGIN;
			case TOP_CENTER -> (sw - w) / 2;
			case TOP_RIGHT, BOTTOM_RIGHT -> sw - w - MARGIN;
			case CUSTOM -> Math.round(config.cardX * Math.max(0, sw - w));
		};
		int y = switch (config.cardCorner) {
			case TOP_LEFT, TOP_RIGHT -> MARGIN;
			case TOP_CENTER -> MARGIN + 18; // clear of boss bar titles
			case BOTTOM_LEFT -> sh - h - 48; // above the chat input
			case BOTTOM_RIGHT -> sh - h - MARGIN;
			case CUSTOM -> Math.round(config.cardY * Math.max(0, sh - h));
		};
		return new int[] {x, y};
	}

	/** The card's width now (the Mini pill grows and shrinks with the line). */
	public int cardWidth(ArtlyricsConfig config) {
		if (config.cardStyle == ArtlyricsConfig.CardStyle.PILL) {
			return Math.round(pillWidth < 0 ? PILL_MIN_W : pillWidth);
		}
		return width(config);
	}

	// ---- Mini ----

	private int measurePill(Canvas c, UiHost host, long now) {
		ArtlyricsConfig config = host.config();
		Lyrics lyrics = host.lyrics();
		long timeMs = host.lyricsTimeMs();
		long lingerMs = Math.round(config.lingerSeconds * 1000);
		TextFont font = cardFont(config.font);
		List<Piece> pieces = new ArrayList<>();
		int active = -1;
		beatAgeMs = Long.MAX_VALUE;
		int key = -1;
		if (lyrics != null) {
			int index = lyrics.lineIndexAt(timeMs);
			if (index >= 0 && !lyrics.lines().get(index).isBlank() && timeMs < lyrics.visibleEnd(index, lingerMs)) {
				LyricLine line = lyrics.lines().get(index);
				key = index;
				active = line.wordIndexAt(timeMs);
				if (active >= 0) {
					beatAgeMs = Math.max(0, timeMs - line.words().get(active).startMs());
				}
				for (int i = 0; i < line.words().size(); i++) {
					LyricWord w = line.words().get(i);
					String text = config.uppercase ? w.text().toUpperCase(Locale.ROOT) : w.text();
					int color = timeMs >= w.startMs() ? Theme.TEXT : Theme.MUTED;
					pieces.add(new Piece(text, c.textWidth(text, font), color));
				}
			}
		}
		if (key != lineKey) {
			lineKey = key;
			lineChangedNanos = now;
			pillScroll = 0f;
			chipX = Float.NaN;
		}
		pillPieces = pieces;
		pillActive = active;
		int textW = 0;
		if (pieces.isEmpty()) {
			NowPlaying track = host.track();
			String fallback = track == null ? "" : track.title() + (track.artist().isBlank() ? "" : "  ·  " + track.artist());
			textW = c.textWidth(fallback, FONT);
		} else {
			for (Piece p : pieces) {
				textW += p.width;
			}
		}
		int target = Math.max(PILL_MIN_W, Math.min(PILL_MAX_W, 3 + PILL_ART + 6 + textW + 6 + 12 + 7));
		pillWidth = pillWidth < 0 ? target : pillWidth + (target - pillWidth) * Easing.approach(dt, 6f);
		return PILL_H;
	}

	/** Mini: cover, the line being sung (the current word sits in a soft highlight) and little moving bars. */
	private void drawPill(Canvas c, UiHost host, NowPlaying track, int x, int y, int width, long now) {
		ArtlyricsConfig config = host.config();
		Palette palette = config.palette();
		int accent = Theme.accent(palette.from());
		Theme.apply(config.menuTheme);
		int h = PILL_H;
		Draw.roundRect(c, x, y, x + width, y + h, h / 2, Draw.withAlpha(Theme.CARD_BG, config.cardOpacity));
		Draw.roundOutline(c, x, y, x + width, y + h, h / 2, Draw.withAlpha(Theme.HIGHLIGHT, 0.08f));
		double seconds = now / 1e9;

		int ax = x + 3;
		int ay = y + 3;
		c.gradientV(ax, ay, ax + PILL_ART, ay + PILL_ART, 0xFF000000 | palette.colorAt(0f, seconds), 0xFF000000 | palette.colorAt(1f, seconds));
		c.icon("note", ax + 2, ay + 2, 0xE0FFFFFF);
		drawCover(c, host, config, ax, ay, PILL_ART, now);

		int eqW = 12;
		int ex = x + width - 7 - eqW;
		drawPillBars(c, track, palette, ex, y + 5, eqW, h - 10, seconds);

		int tx = ax + PILL_ART + 6;
		int tw = ex - 5 - tx;
		int ty = y + (h - 8) / 2;
		TextFont font = cardFont(config.font);
		if (pillPieces.isEmpty()) {
			String title = Draw.ellipsize(c, track.title(), FONT, tw);
			c.text(title, FONT, tx, ty, Theme.TEXT, false);
			int used = c.textWidth(title, FONT);
			if (!track.artist().isBlank() && used + 20 < tw) {
				c.text(Draw.ellipsize(c, "  ·  " + track.artist(), FONT, tw - used), FONT, tx + used, ty, Theme.MUTED, false);
			}
			return;
		}
		// Long lines scroll so the word being sung stays in view.
		int total = 0;
		int activeX = 0;
		int activeW = 0;
		for (int i = 0; i < pillPieces.size(); i++) {
			if (i == pillActive) {
				activeX = total;
				activeW = pillPieces.get(i).width;
			}
			total += pillPieces.get(i).width;
		}
		float targetScroll = total <= tw ? 0f : Math.max(0f, Math.min(total - tw, activeX + activeW - tw * 0.7f));
		pillScroll += (targetScroll - pillScroll) * Easing.approach(dt, 5f);
		float fade = Easing.inOutSine((now - lineChangedNanos) / 280_000_000f);
		float alpha = c.alpha();
		if (pillActive >= 0) {
			// The highlight glides from word to word.
			String word = pillPieces.get(pillActive).text.stripTrailing();
			float targetX = tx + activeX - pillScroll - 2f;
			float targetW = c.textWidth(word, font) + 4f;
			if (Float.isNaN(chipX)) {
				chipX = targetX;
				chipW = targetW;
			}
			chipX += (targetX - chipX) * Easing.approach(dt, 14f);
			chipW += (targetW - chipW) * Easing.approach(dt, 14f);
			c.setAlpha(alpha * fade);
			Draw.roundRect(c, Math.round(chipX), ty - 2, Math.round(chipX + chipW), ty + 10, 3, Draw.withAlpha(accent & 0xFFFFFF, 0.38f));
		}
		float px = tx - pillScroll;
		for (int i = 0; i < pillPieces.size(); i++) {
			Piece p = pillPieces.get(i);
			float x0 = px;
			float x1 = px + p.width;
			px = x1;
			if (x1 <= tx || x0 >= tx + tw) {
				continue;
			}
			// Words leaving the edges fade instead of being cut.
			float edge = Math.min(Easing.clamp01((x0 - tx + 6f) / 6f), Easing.clamp01((tx + tw - x1 + 6f) / 6f));
			c.setAlpha(alpha * fade * edge);
			int color = i == pillActive ? 0xFFFFFFFF : p.color;
			c.text(p.text, font, Math.round(x0), ty, color, false);
		}
		c.setAlpha(alpha);
		if (config.cardProgress && track.durationMs() > 0) {
			float pr = Math.min(1f, host.positionMs() / (float) track.durationMs());
			int bx0 = x + h / 2;
			int bx1 = x + width - h / 2;
			int filled = bx0 + Math.round((bx1 - bx0) * pr);
			Draw.gradientH(c, bx0, y + h - 2, Math.max(bx0 + 1, filled), y + h - 1, 0xC0000000 | palette.from(), 0xC0000000 | palette.to());
		}
	}

	/** Four little bars that bounce with the words. */
	private void drawPillBars(Canvas c, NowPlaying track, Palette palette, int x, int y, int width, int height, double seconds) {
		float kick = beatAgeMs == Long.MAX_VALUE ? 0f : (float) Math.exp(-beatAgeMs / 240.0);
		float energy = track.playing() ? 0.35f + 0.65f * kick : 0.12f;
		for (int i = 0; i < 4; i++) {
			double wave = 0.5 + 0.5 * Math.sin(seconds * (5.0 + i * 1.7) + i * 2.1);
			float target = Math.max(0.15f, energy * (0.4f + 0.6f * (float) wave));
			float speed = target > bars[i] ? 18f : 6f;
			bars[i] += (target - bars[i]) * Easing.approach(dt, speed);
			int bh = Math.max(1, Math.round(bars[i] * height));
			int bx = x + i * 3;
			int color = 0xFF000000 | palette.colorAt(i / 3f, seconds);
			c.fill(bx, y + height - bh, bx + 2, y + height, color);
		}
	}

	// ---- Expanded ----

	/** Expanded: the line before (faint), the current one (sung words lit) and the next lines, gliding up as the song goes on. */
	private void drawLyricList(Canvas c, ArtlyricsConfig config, int x, int y, int width, long now) {
		TextFont font = cardFont(config.font);
		listScroll += (0f - listScroll) * Easing.approach(dt, 7f);
		float alpha = c.alpha();
		float top = y;
		float bottom = y + (1 + shownRows + nextLines.size()) * ROW;
		float ry = y + 2 + listScroll;
		if (previousLine != null) {
			drawListLine(c, previousLine, font, x, ry, width, Theme.FAINT, 0.55f, top, bottom, alpha);
		}
		ry += ROW;
		for (int r = 0; r < rows.size(); r++) {
			float fit = Easing.clamp01(shownRows - r);
			float edge = edgeFade(ry, top, bottom);
			c.setAlpha(alpha * fit * edge);
			int px = x;
			for (Piece piece : rows.get(r)) {
				c.text(piece.text, font, px, Math.round(ry), piece.color, false);
				px += piece.width;
			}
			ry += ROW;
		}
		c.setAlpha(alpha);
		float dim = 0.5f;
		for (String next : nextLines) {
			drawListLine(c, next, font, x, ry, width, Theme.FAINT, dim, top, bottom, alpha);
			ry += ROW;
			dim *= 0.6f;
		}
		c.setAlpha(alpha);
	}

	private void drawListLine(Canvas c, String text, TextFont font, int x, float y, int width, int color, float strength,
							  float top, float bottom, float alpha) {
		float edge = edgeFade(y, top, bottom);
		if (edge <= 0.01f) {
			return;
		}
		c.setAlpha(alpha * strength * edge);
		c.text(Draw.ellipsize(c, text, font, width), font, x, Math.round(y), color, false);
	}

	/** Lines gliding past the top or bottom of the list fade out instead of spilling over. */
	private static float edgeFade(float y, float top, float bottom) {
		return Math.min(Easing.clamp01((y - top + 4f) / 6f), Easing.clamp01((bottom - (y + 8f) + 4f) / 6f));
	}

	/** The holiday's decorations drifting softly over the card, behind the text. */
	private void drawDecorations(Canvas c, HolidayFinder.Active holiday, int x, int y, int width, int height, long now) {
		float alpha = c.alpha();
		for (Decorations.Piece p : Decorations.at(holiday.theme(), holiday.decorationColors(), 9, now / 1e9, width, height)) {
			if (p.x() < 3 || p.x() > width - 3 || p.y() < 2 || p.y() > height - 2) {
				continue;
			}
			c.setAlpha(alpha * p.alpha() * 0.35f);
			c.push();
			c.translate(x + p.x(), y + p.y());
			c.scale(p.scale() * 0.8f);
			c.text(p.glyph(), null, -c.textWidth(p.glyph(), null) / 2, -4, 0xFF000000 | p.color(), false);
			c.pop();
		}
		c.setAlpha(alpha);
	}

	private static int art(ArtlyricsConfig config) {
		if (config.cardStyle == ArtlyricsConfig.CardStyle.PLAYER) {
			return PLAYER_ART;
		}
		if (config.cardStyle == ArtlyricsConfig.CardStyle.NEON) {
			return ART;
		}
		return config.cardBigCover ? ART_BIG : ART;
	}

	/** The card's width for its style (unscaled). */
	public static int width(ArtlyricsConfig config) {
		return switch (config.cardStyle) {
			case PLAYER -> PLAYER_WIDTH;
			case POLAROID -> POLAROID_W;
			case WAVE -> WAVE_W;
			default -> WIDTH;
		};
	}

	/**
	 * A record behind the cover. It slides out while the song plays and back in when paused, and turns at about
	 * the speed of a real one; the shine on its grooves and the dot on the label show it turning.
	 */
	private void drawVinyl(Canvas c, NowPlaying track, Palette palette, int ax, int ay, int art, double seconds) {
		vinylOut += ((track.playing() ? 1f : 0.25f) - vinylOut) * Easing.approach(dt, 5f);
		if (track.playing()) {
			vinylTurn += dt * 0.55; // 33 rpm
		}
		float r = art / 2f - 1f;
		float cx = ax + art / 2f + VINYL_OUT * Easing.inOutSine(vinylOut);
		float cy = ay + art / 2f;
		Draw.circle(c, cx, cy, r, 0xFF101014);
		for (float g = r - 2; g > r * 0.42f; g -= 2.5f) {
			Draw.circle(c, cx, cy, g, 0xFF26262E);
			Draw.circle(c, cx, cy, g - 1f, 0xFF15151A);
		}
		// Shine: two soft spots on opposite sides of the grooves.
		double angle = vinylTurn * Math.PI * 2;
		for (int k = 0; k < 2; k++) {
			double a = angle + k * Math.PI;
			for (int i = 0; i < 4; i++) {
				float rr = r * (0.58f + i * 0.1f);
				float px = cx + (float) Math.cos(a) * rr;
				float py = cy + (float) Math.sin(a) * rr;
				c.fill(Math.round(px) - 1, Math.round(py) - 1, Math.round(px) + 1, Math.round(py) + 1, 0x40FFFFFF);
			}
		}
		// Label in the palette's colors, with a dot that goes round.
		float label = r * 0.36f;
		Draw.circle(c, cx, cy, label, 0xFF000000 | palette.colorAt(0.3f, seconds));
		Draw.circle(c, cx, cy, label * 0.62f, 0xFF000000 | palette.colorAt(0.8f, seconds));
		float dx = cx + (float) Math.cos(angle) * label * 0.75f;
		float dy = cy + (float) Math.sin(angle) * label * 0.75f;
		c.fill(Math.round(dx) - 1, Math.round(dy) - 1, Math.round(dx) + 1, Math.round(dy) + 1, 0xC0FFFFFF);
		Draw.circle(c, cx, cy, 1.5f, 0xFF0A0A0C);
	}

	/** Bars that move to the music: each sung word gives them a kick, and they settle while paused. */
	private void drawBars(Canvas c, NowPlaying track, Palette palette, int x, int y, int width, int height, double seconds) {
		float kick = beatAgeMs == Long.MAX_VALUE ? 0f : (float) Math.exp(-beatAgeMs / 260.0);
		float energy = track.playing() ? 0.3f + 0.7f * kick : 0.05f;
		int gap = 2;
		int bw = Math.max(2, (width - gap * (BARS - 1)) / BARS);
		int bx = x;
		int bottom = y + height;
		for (int i = 0; i < BARS; i++) {
			double wave = 0.5 + 0.5 * Math.sin(seconds * (3.1 + (i * 7 % 5) * 0.9) + i * 1.7)
					* Math.sin(seconds * (1.3 + (i % 3) * 0.6) + i * 0.4);
			float shape = 0.55f + 0.45f * (float) Math.sin(Math.PI * (i + 0.5) / BARS); // taller in the middle
			float target = Math.max(0.08f, energy * shape * (0.35f + 0.65f * (float) wave));
			// Quick to jump up, slower to fall: like a real meter.
			float speed = target > bars[i] ? 18f : 6f;
			bars[i] += (target - bars[i]) * Easing.approach(dt, speed);
			int bh = Math.max(1, Math.round(bars[i] * height));
			int color = 0xFF000000 | palette.colorAt(i / (float) (BARS - 1), seconds);
			Draw.roundRect(c, bx, bottom - bh, bx + bw, bottom, 1, Draw.withAlpha(color & 0xFFFFFF, 0.9f));
			bx += bw + gap;
		}
	}

	/** The cover over the art tile, fading smoothly from the previous one (or from the plain tile). */
	private void drawCover(Canvas c, UiHost host, ArtlyricsConfig config, int x, int y, int size, long now) {
		CoverImage cover = config.cardCover ? host.cover() : null;
		if (cover != shownCover) {
			previousCover = shownCover;
			shownCover = cover;
			coverFade = 0f;
			coverStartNanos = now;
		}
		coverFade = Math.min(1f, coverFade + dt / COVER_FADE_S);
		float eased = Easing.inOutSine(coverFade);
		long elapsedMs = config.coverAnimate ? (now - coverStartNanos) / 1_000_000L : 0L;
		float alpha = c.alpha();
		if (previousCover != null && eased < 1f) {
			c.setAlpha(alpha * (1f - eased));
			c.cover(previousCover, config.coverAnimate ? elapsedMs : 0L, x, y, size);
		}
		if (shownCover != null) {
			c.setAlpha(alpha * eased);
			if (!c.cover(shownCover, elapsedMs, x, y, size)) {
				coverFade = 0f; // still being prepared: start the fade once it can be drawn
			}
		}
		c.setAlpha(alpha);
		if (eased >= 1f) {
			previousCover = null;
		}
	}

	private void drawProgress(Canvas c, NowPlaying track, long positionMs, int x, int y, int width, int accent, Palette palette) {
		String elapsed = clock(positionMs);
		String total = track.durationMs() > 0 ? clock(track.durationMs()) : "-:--";
		int left = c.textWidth(elapsed, null) + 5;
		int right = c.textWidth(total, null) + 5;
		c.text(elapsed, null, x, y, Theme.MUTED, false);
		c.text(total, null, x + width - c.textWidth(total, null), y, Theme.MUTED, false);
		int bx0 = x + left;
		int bx1 = x + width - right;
		int by = y + 3;
		Draw.roundRect(c, bx0, by, bx1, by + 3, 1, Draw.withAlpha(Theme.HIGHLIGHT, 0.19f));
		if (track.durationMs() > 0 && bx1 > bx0) {
			float p = Math.min(1f, positionMs / (float) track.durationMs());
			int filled = bx0 + Math.round((bx1 - bx0) * p);
			Draw.gradientH(c, bx0, by, Math.max(bx0 + 1, filled), by + 3, 0xFF000000 | palette.from(), 0xFF000000 | palette.to());
			Draw.circle(c, filled, by + 1.5f, 2.5f, accent);
		}
	}

	private void drawLyrics(Canvas c, int x, int y, int width, TextFont font, long now) {
		drawLyrics(c, x, y, width, font, now, null);
	}

	/**
	 * The lyric rows. {@code stateColors} (not sung, sung, being sung; then the status text) recolors the words for
	 * cards whose background isn't dark.
	 */
	private void drawLyrics(Canvas c, int x, int y, int width, TextFont font, long now, int @Nullable [] stateColors) {
		float fade = Easing.inOutSine((now - lineChangedNanos) / 320_000_000f);
		float alpha = c.alpha();
		if (rows.isEmpty()) {
			if (status != null && shownRows > 0.05f) {
				c.setAlpha(alpha * fade * Math.min(1f, shownRows));
				c.text(Draw.ellipsize(c, status, FONT, width), FONT, x, y + 2, stateColors == null ? Theme.MUTED : stateColors[3], false);
				c.setAlpha(alpha);
			}
			return;
		}
		if (fade < 1f && !previousRows.isEmpty()) {
			// The old line drifts up and fades as the new one comes in.
			int py = y + 2 - Math.round(4f * fade);
			for (int r = 0; r < previousRows.size() && r < MAX_LYRIC_ROWS; r++) {
				c.setAlpha(alpha * (1f - fade) * Easing.clamp01(shownRows - r));
				int px = x;
				for (Piece piece : previousRows.get(r)) {
					c.text(piece.text, font, px, py, stateColors == null ? piece.color : stateColors[piece.state], false);
					px += piece.width;
				}
				py += ROW;
			}
			c.setAlpha(alpha);
		}
		int ry = y + 2 + Math.round(4f * (1f - fade));
		for (int r = 0; r < rows.size(); r++) {
			// Rows that don't fit yet (the card is still growing) fade in as it does.
			float fit = Easing.clamp01(shownRows - r);
			c.setAlpha(alpha * fade * fit);
			int px = x;
			for (Piece piece : rows.get(r)) {
				c.text(piece.text, font, px, ry, stateColors == null ? piece.color : stateColors[piece.state], false);
				px += piece.width;
			}
			ry += ROW;
		}
		c.setAlpha(alpha);
	}

	private void computeContent(Canvas c, UiHost host, int width, long now) {
		ArtlyricsConfig config = host.config();
		Lyrics lyrics = host.lyrics();
		long timeMs = host.lyricsTimeMs();
		long lingerMs = Math.round(config.lingerSeconds * 1000);

		LyricLine line = null;
		boolean live = false;
		int key = -1;
		if (lyrics != null) {
			int index = lyrics.lineIndexAt(timeMs);
			if (index >= 0 && !lyrics.lines().get(index).isBlank() && timeMs < lyrics.visibleEnd(index, lingerMs)) {
				line = lyrics.lines().get(index);
				live = true;
				key = index;
			} else if (config.cardNextLine) {
				for (int i = index + 1; i < lyrics.lines().size(); i++) {
					if (!lyrics.lines().get(i).isBlank()) {
						line = lyrics.lines().get(i);
						key = 100_000 + i;
						break;
					}
				}
			}
		}
		beatAgeMs = Long.MAX_VALUE;
		if (live) {
			int active = line.wordIndexAt(timeMs);
			if (active >= 0) {
				beatAgeMs = Math.max(0, timeMs - line.words().get(active).startMs());
			}
		}
		if (key != lineKey) {
			// Expanded: the list glides up by one line when the song moves on.
			if (lineKey != Integer.MIN_VALUE && key >= 0) {
				listScroll = ROW;
			}
			lineKey = key;
			lineChangedNanos = now;
			previousRows = rows;
		}
		previousLine = null;
		nextLines.clear();
		if (lyrics != null && line != null) {
			int at = key >= 100_000 ? key - 100_000 : key;
			for (int i = at - 1; i >= 0; i--) {
				if (!lyrics.lines().get(i).isBlank()) {
					previousLine = listText(lyrics.lines().get(i), config);
					break;
				}
			}
			for (int i = at + 1; i < lyrics.lines().size() && nextLines.size() < NEXT_LINES; i++) {
				if (!lyrics.lines().get(i).isBlank()) {
					nextLines.add(listText(lyrics.lines().get(i), config));
				}
			}
		}
		if (line == null) {
			rows = List.of();
			status = status(host);
		} else {
			rows = wrap(c, line, config, timeMs, width, live, cardFont(config.font), now);
			status = null;
		}
	}

	private static String listText(LyricLine line, ArtlyricsConfig config) {
		String text = line.text();
		return config.uppercase ? text.toUpperCase(Locale.ROOT) : text;
	}

	/** Wraps a line into at most two rows; long lines start late enough to include the word being sung. */
	private static List<List<Piece>> wrap(Canvas c, LyricLine line, ArtlyricsConfig config, long timeMs, int maxWidth,
										  boolean live, TextFont font, long now) {
		List<LyricWord> words = line.words();
		int n = words.size();
		int active = live ? line.wordIndexAt(timeMs) : -1;
		Palette palette = config.palette();
		double seconds = now / 1e9;
		Piece[] pieces = new Piece[n];
		for (int i = 0; i < n; i++) {
			LyricWord w = words.get(i);
			String text = config.uppercase ? w.text().toUpperCase(Locale.ROOT) : w.text();
			int color;
			int state;
			if (!live) {
				color = Theme.FAINT;
				state = 0;
			} else if (i == active && w.isActiveAt(timeMs)) {
				color = Theme.readable(0xFF000000 | palette.accent());
				state = 2;
			} else if (timeMs >= w.startMs()) {
				color = Theme.readable(0xFF000000 | palette.colorAt(n > 1 ? i / (float) (n - 1) : 0.5f, seconds));
				state = 1;
			} else {
				color = Theme.FAINT;
				state = 0;
			}
			pieces[i] = new Piece(text, c.textWidth(text, font), color, state);
		}
		for (int start = 0; start < n; start++) {
			List<List<Piece>> rows = new ArrayList<>();
			List<Piece> row = new ArrayList<>();
			int rowWidth = 0;
			int last = start - 1;
			for (int i = start; i < n; i++) {
				if (!row.isEmpty() && rowWidth + pieces[i].width > maxWidth) {
					rows.add(row);
					if (rows.size() == MAX_LYRIC_ROWS) {
						row = null;
						break;
					}
					row = new ArrayList<>();
					rowWidth = 0;
				}
				row.add(pieces[i]);
				rowWidth += pieces[i].width;
				last = i;
			}
			if (row != null && !row.isEmpty()) {
				rows.add(row);
			}
			if (active <= last || start == n - 1) {
				return rows;
			}
		}
		return List.of();
	}

	/** The lyric font on the card: very thin or flowing fonts are hard to read that small, so those use Soft. */
	static TextFont cardFont(TextFont font) {
		return font == TextFont.FANCY || font == TextFont.DECO ? TextFont.SOFT : font;
	}

	static @Nullable String status(UiHost host) {
		return switch (host.lyricsState()) {
			case WAITING, SEARCHING -> host.tr("artlyrics.status.searching");
			case INSTRUMENTAL -> host.tr("artlyrics.status.instrumental");
			case UNSYNCED_ONLY -> host.tr("artlyrics.status.unsynced_only");
			case NOT_FOUND -> host.tr("artlyrics.status.not_found");
			case ERROR -> host.tr("artlyrics.status.error");
			case FOUND, IDLE -> null;
		};
	}

	static String clock(long ms) {
		long seconds = Math.max(0, ms / 1000);
		return seconds / 60 + ":" + String.format(Locale.ROOT, "%02d", seconds % 60);
	}
}
