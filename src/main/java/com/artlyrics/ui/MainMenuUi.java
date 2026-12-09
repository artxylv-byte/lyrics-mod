package com.artlyrics.ui;

import com.artlyrics.config.ArtlyricsConfig;
import com.artlyrics.config.ArtlyricsConfig.MenuChoice;
import com.artlyrics.config.ArtlyricsConfig.TextFont;
import com.artlyrics.config.Palette;
import com.artlyrics.cover.CoverImage;
import com.artlyrics.lyrics.LyricLine;
import com.artlyrics.lyrics.LyricWord;
import com.artlyrics.lyrics.Lyrics;
import com.artlyrics.nowplaying.MediaCommand;
import com.artlyrics.nowplaying.NowPlaying;
import com.artlyrics.render.Easing;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Artlyrics' main menu: a live sky with hills, music notes drifting up, the title in the song's colors with a lyric
 * as its splash, the game's buttons, and what's playing with its lyrics sung word by word. On first showing at a
 * start it can ask which main menu to use (this one or the other mods' one) instead.
 */
public final class MainMenuUi {
	/** What the menu does: opens Minecraft's screens and switches menus. */
	public interface MenuHost {
		void singleplayer();

		void multiplayer();

		void realms();

		void options();

		void artlyrics();

		void quit();

		boolean hasMods();

		void mods();

		/** Switches to the other main menu (Toad's Visuals or Minecraft's) for now. */
		void useOtherMenu();

		String otherMenuName();

		void choose(MenuChoice choice, boolean remember);

		/** e.g. "1.21.11". */
		String gameVersion();

		/** 1 just as a word is sung, fading to 0. */
		default float beat() {
			return 0f;
		}
	}

	private static final TextFont UI = TextFont.SOFT;
	private static final String[] SPLASHES = {
			"Now with lyrics in the sky!", "Sing along!", "Turn it up!", "Every word a lantern!", "Look up!",
			"Written in the sky!", "Also try the demo song!", "Music to mine to!"};
	private static final String[] NOTES = {"♪", "♫"};

	private final UiHost host;
	private final MenuHost menu;
	private boolean choosing;
	private boolean remember;
	private final Map<String, Float> anim = new HashMap<>();
	private final List<Hit> hits = new ArrayList<>();
	private long openedNanos;
	private long lastNanos;
	private boolean started;
	private float dt;
	private long now;
	private int mouseX;
	private int mouseY;
	private int splash = -1;
	private @Nullable String tooltip;

	private record Hit(int x0, int y0, int x1, int y1, Runnable action) {
		boolean contains(double x, double y) {
			return x >= x0 && x < x1 && y >= y0 && y < y1;
		}
	}

	public MainMenuUi(UiHost host, MenuHost menu, boolean choosing) {
		this.host = host;
		this.menu = menu;
		this.choosing = choosing;
	}

	public boolean choosing() {
		return choosing;
	}

	// ------------------------------------------------------------------------------------------------------------

	public void render(Canvas c, int mouseX, int mouseY, long nowNanos) {
		ArtlyricsConfig config = host.config();
		Theme.apply(config.menuTheme);
		if (!started) {
			started = true;
			openedNanos = nowNanos;
			lastNanos = nowNanos;
			splash = (int) ((nowNanos / 1_000_000L) % SPLASHES.length);
		}
		dt = Math.min(0.1f, (nowNanos - lastNanos) / 1e9f);
		lastNanos = nowNanos;
		now = nowNanos;
		this.mouseX = mouseX;
		this.mouseY = mouseY;
		hits.clear();
		tooltip = null;

		int w = c.width();
		int h = c.height();
		drawBackground(c, config, w, h);
		if (choosing) {
			drawChooser(c, config, w, h);
			return;
		}
		float intro = Easing.outCubic(Easing.clamp01((now - openedNanos) / 600_000_000f));
		float alpha = c.alpha();
		c.setAlpha(alpha * intro);

		int margin = Math.round(clamp(w * 0.06f, 14f, 48f));
		boolean wide = w >= 400;
		int titleY = Math.round(h * (h < 300 ? 0.08f : wide ? 0.13f : 0.08f));
		int buttonsTop = drawTitle(c, config, margin, titleY, w);
		drawButtons(c, config, margin, buttonsTop + Math.round((1f - intro) * 8f), wide ? 1f : 0.9f);
		if (wide) {
			int pw = Math.round(clamp(w * 0.38f, 160f, 270f));
			drawNowPlaying(c, config, w - margin - pw, titleY, pw, h - titleY - 30);
		} else {
			drawLyricStrip(c, config, w, h - 44);
		}
		drawCorner(c, w);
		drawFooter(c, w, h);
		c.setAlpha(alpha);
		drawTooltip(c, w, h);
	}

	// ---- Background ----

	private void drawBackground(Canvas c, ArtlyricsConfig config, int w, int h) {
		int skyId = config.menuSky.ordinal();
		if (!c.sky(skyId, 0, 0, w, h)) {
			// Without the sky shader: a gradient in the sky's colors.
			c.gradientV(0, 0, w, h, 0xFF000000 | config.menuSky.zenith, 0xFF000000 | config.menuSky.horizon);
		}
		// Darker towards the left, where the buttons are, so they read on any sky.
		Draw.gradientH(c, 0, 0, Math.round(w * 0.6f), h, 0x8C000000, 0x00000000);
		c.gradientV(0, h - 40, w, h, 0x00000000, 0x80000000);
		if (config.menuNotes) {
			drawNotes(c, config, w, h);
		}
	}

	/** Music notes drifting up, swaying, a little bigger and brighter on every sung word. */
	private void drawNotes(Canvas c, ArtlyricsConfig config, int w, int h) {
		Palette palette = config.palette();
		double seconds = now / 1e9;
		float beat = menu.beat();
		for (int i = 0; i < 16; i++) {
			float r1 = hash(i, 1);
			float r2 = hash(i, 2);
			float speed = 9f + 16f * r2;
			float travel = h + 40f;
			float y = h + 20f - (float) ((seconds * speed + r1 * travel) % travel);
			float x = r1 * w + (float) Math.sin(seconds * (0.4 + r2) + i) * 12f;
			float life = Easing.clamp01((h + 20f - y) / 60f) * Easing.clamp01(y / 80f);
			float a = life * (0.22f + 0.3f * beat);
			if (a <= 0.02f) {
				continue;
			}
			float scale = (1f + 1.2f * r2) * (1f + 0.15f * beat);
			c.push();
			c.translate(x, y);
			c.scale(scale);
			c.text(NOTES[i % 2], null, 0, 0, Draw.withAlpha(palette.colorAt(r1, seconds), a), false);
			c.pop();
		}
	}

	// ---- Title ----

	/** The title in the song's colors, the edition line and a lyric as the splash. Returns where the buttons start. */
	private int drawTitle(Canvas c, ArtlyricsConfig config, int x, int y, int w) {
		Palette palette = config.palette();
		double seconds = now / 1e9;
		String title = "MINECRAFT";
		TextFont font = TextFont.POSTER;
		float s = clamp(w / 210f, 2f, 3.6f);
		float bob = (float) Math.sin(seconds * 1.3) * 1.5f;
		c.push();
		c.translate(x, y + bob);
		c.scale(s);
		int tx = 0;
		for (int i = 0; i < title.length(); i++) {
			String letter = title.substring(i, i + 1);
			int rgb = palette.colorAt(i / (float) (title.length() - 1), seconds);
			c.text(letter, font, tx + 1, 1, 0x70000000, false);
			c.text(letter, font, tx, 0, 0xFF000000 | Palette.lerpRgb(rgb, 0xFFFFFF, 0.25f), false);
			tx += c.textWidth(letter, font);
		}
		c.pop();
		int titleW = Math.round(tx * s);
		int subY = Math.round(y + 9 * s + 4);
		String edition = host.tr("artlyrics.menu.edition").toUpperCase(Locale.ROOT);
		int accent = Theme.accent(palette.from());
		c.text(edition, UI, x + 2, subY, accent, true);

		// The splash: the line being sung, or a cheerful line when nothing is.
		String line = currentLine();
		String splashText = line != null ? line : SPLASHES[splash];
		float pulse = 1f + 0.04f * (float) Math.sin(seconds * 7.0);
		float sw = c.textWidth(splashText, UI);
		// As wide as the title at most (but never squeezed too small), so it stays clear of the card on the right.
		float maxW = Math.max(110f, Math.max(titleW, w * 0.3f));
		float ss = Math.min(1f, maxW / Math.max(1f, sw)) * pulse;
		c.push();
		c.translate(x + 2, subY + 12);
		c.scale(ss);
		c.text(splashText, UI, 0, 0, 0xFFFFFF55, true);
		c.pop();
		return subY + 30;
	}

	// ---- Buttons ----

	private void drawButtons(Canvas c, ArtlyricsConfig config, int x, int y, float scale) {
		List<Object[]> buttons = new ArrayList<>();
		buttons.add(new Object[] {"menu.singleplayer", "home", (Runnable) menu::singleplayer});
		buttons.add(new Object[] {"menu.multiplayer", "compass", (Runnable) menu::multiplayer});
		buttons.add(new Object[] {"menu.online", "star", (Runnable) menu::realms});
		if (menu.hasMods()) {
			buttons.add(new Object[] {"artlyrics.menu.mods", "plus", (Runnable) menu::mods});
		}
		buttons.add(new Object[] {"menu.options", "keys", (Runnable) menu::options});
		buttons.add(new Object[] {"artlyrics.menu.artlyrics", "note", (Runnable) menu::artlyrics});
		buttons.add(new Object[] {"menu.quit", "close", (Runnable) menu::quit});
		int bw = Math.round(clamp(c.width() * 0.28f, 130f, 170f) * scale);
		// Short screens: the buttons get a little slimmer so they all fit above the footer.
		int room = c.height() - 16 - y;
		int count = buttons.size();
		int gap = room < count * 24 ? 3 : 4;
		int bh = Math.round(Math.max(14f, Math.min(20f * scale, (room - gap * (count - 1)) / (float) count)));
		int accent = Theme.accent(config.palette().from());
		for (int i = 0; i < buttons.size(); i++) {
			Object[] b = buttons.get(i);
			int by = y + i * (bh + gap);
			// Each button slides in a moment after the one above.
			float in = Easing.outCubic(Easing.clamp01(((now - openedNanos) / 1e9f - i * 0.05f) / 0.4f));
			int bx = x - Math.round((1f - in) * 24f);
			boolean over = inside(bx, by, bx + bw, by + bh);
			float hv = smooth("btn:" + i, over ? 1f : 0f, 14f);
			int shift = Math.round(hv * 5f);
			Draw.roundRect(c, bx + shift, by, bx + shift + bw, by + bh, 6,
					Draw.lerpArgb(Draw.withAlpha(Theme.CARD_BG, 0.7f), Draw.withAlpha(accent & 0xFFFFFF, 0.55f), hv));
			Draw.roundOutline(c, bx + shift, by, bx + shift + bw, by + bh, 6, Draw.withAlpha(Theme.HIGHLIGHT, 0.1f + 0.2f * hv));
			if (hv > 0.01f) {
				c.fill(bx + shift + 2, by + 4, bx + shift + 4, by + bh - 4, Draw.withAlpha(0xFFFFFF, hv));
			}
			c.icon((String) b[1], bx + shift + 9, by + (bh - 10) / 2, Draw.lerpArgb(Theme.MUTED, 0xFFFFFFFF, 0.4f + 0.6f * hv));
			c.text(host.tr((String) b[0]), UI, bx + shift + 25, by + (bh - 8) / 2, Draw.lerpArgb(Theme.TEXT, 0xFFFFFFFF, hv), false);
			hits.add(new Hit(bx, by, bx + bw + 6, by + bh, (Runnable) b[2]));
		}
	}

	// ---- Now playing ----

	/** The card on the right: cover, title, artist, progress, controls, and the lyrics around the line being sung. */
	private void drawNowPlaying(Canvas c, ArtlyricsConfig config, int x, int y, int w, int maxH) {
		NowPlaying track = host.track();
		Palette palette = config.palette();
		double seconds = now / 1e9;
		int accent = Theme.accent(palette.from());
		int pad = 10;
		int art = 46;
		int h = Math.min(maxH, track == null ? 96 : 210);
		Draw.roundRect(c, x, y, x + w, y + h, 10, Draw.withAlpha(Theme.CARD_BG, 0.72f));
		Draw.roundOutline(c, x, y, x + w, y + h, 10, Draw.withAlpha(Theme.HIGHLIGHT, 0.1f));
		c.text(host.tr("artlyrics.toast.now_playing").toUpperCase(Locale.ROOT), UI, x + pad, y + pad, accent, false);
		int ay = y + pad + 13;
		c.gradientV(x + pad, ay, x + pad + art, ay + art, 0xFF000000 | palette.colorAt(0f, seconds), 0xFF000000 | palette.colorAt(1f, seconds));
		c.push();
		c.translate(x + pad + art / 2f - 10, ay + art / 2f - 10);
		c.scale(2f);
		c.icon("note", 0, 0, 0xE0FFFFFF);
		c.pop();
		CoverImage cover = config.cardCover ? host.cover() : null;
		if (cover != null) {
			c.cover(cover, config.coverAnimate ? now / 1_000_000L : 0L, x + pad, ay, art);
		}
		int tx = x + pad + art + 8;
		int tw = x + w - pad - tx;
		if (track == null) {
			c.text(host.tr("artlyrics.ui.nothing_playing"), UI, tx, ay + 4, Theme.TEXT, false);
			c.text(Draw.ellipsize(c, host.tr("artlyrics.menu.play_hint"), UI, tw), UI, tx, ay + 16, Theme.MUTED, false);
			int bx = tx;
			int by = ay + 30;
			String demo = host.tr("artlyrics.menu.try_demo");
			int bw = c.textWidth(demo, UI) + 16;
			boolean over = inside(bx, by, bx + bw, by + 14);
			float hv = smooth("demo", over ? 1f : 0f, 14f);
			Draw.roundRect(c, bx, by, bx + bw, by + 14, 7, Draw.lerpArgb(Draw.withAlpha(accent & 0xFFFFFF, 0.35f), Draw.withAlpha(accent & 0xFFFFFF, 0.6f), hv));
			c.text(demo, UI, bx + 8, by + 3, 0xFFFFFFFF, false);
			hits.add(new Hit(bx, by, bx + bw, by + 14, () -> host.setDemoActive(true)));
			return;
		}
		c.push();
		c.translate(tx, ay + 2);
		c.scale(1.25f);
		c.text(Draw.ellipsize(c, track.title(), UI, Math.round(tw / 1.25f)), UI, 0, 0, Theme.TEXT, false);
		c.pop();
		c.text(Draw.ellipsize(c, track.artist(), UI, tw), UI, tx, ay + 15, Theme.MUTED, false);
		String from = track.playing() ? track.player() : host.tr("artlyrics.card.paused");
		c.text(Draw.ellipsize(c, from, UI, tw), UI, tx, ay + 26, Theme.FAINT, false);

		// Progress with times.
		int py = ay + art + 8;
		long pos = host.positionMs();
		String elapsed = SongCardView.clock(pos);
		String total = track.durationMs() > 0 ? SongCardView.clock(track.durationMs()) : "-:--";
		c.text(elapsed, null, x + pad, py, Theme.MUTED, false);
		c.text(total, null, x + w - pad - c.textWidth(total, null), py, Theme.MUTED, false);
		int b0 = x + pad + c.textWidth(elapsed, null) + 6;
		int b1 = x + w - pad - c.textWidth(total, null) - 6;
		Draw.roundRect(c, b0, py + 3, b1, py + 6, 1, Draw.withAlpha(Theme.HIGHLIGHT, 0.19f));
		if (track.durationMs() > 0) {
			int filled = b0 + Math.round((b1 - b0) * Math.min(1f, pos / (float) track.durationMs()));
			Draw.gradientH(c, b0, py + 3, Math.max(b0 + 1, filled), py + 6, 0xFF000000 | palette.from(), 0xFF000000 | palette.to());
			Draw.circle(c, filled, py + 4.5f, 3f, 0xFFFFFFFF);
		}
		int ly = py + 14;
		if (config.mediaControls) {
			int cxm = x + w / 2;
			mediaButton(c, "prev", cxm - 34, ly, MediaCommand.PREVIOUS);
			mediaButton(c, track.playing() ? "pause" : "play", cxm - 10, ly, MediaCommand.PLAY_PAUSE);
			mediaButton(c, "next", cxm + 14, ly, MediaCommand.NEXT);
			ly += 26;
		}
		c.fill(x + pad, ly, x + w - pad, ly + 1, Theme.LINE);
		drawLyrics(c, config, x + pad, ly + 8, w - pad * 2, y + h - pad - (ly + 8));
	}

	private void mediaButton(Canvas c, String icon, int x, int y, MediaCommand command) {
		boolean over = inside(x, y, x + 20, y + 20);
		float hv = smooth("media:" + icon, over ? 1f : 0f, 14f);
		Draw.circle(c, x + 10, y + 10, 10f, Draw.withAlpha(0xFFFFFF, 0.08f + 0.14f * hv));
		c.icon(icon, x + 5, y + 5, Draw.lerpArgb(Theme.MUTED, 0xFFFFFFFF, 0.5f + 0.5f * hv));
		hits.add(new Hit(x, y, x + 20, y + 20, () -> host.sendMedia(command)));
	}

	/** The line before (faint), the line being sung (big, lighting up word by word) and the next lines. */
	private void drawLyrics(Canvas c, ArtlyricsConfig config, int x, int y, int w, int maxH) {
		Lyrics lyrics = host.lyrics();
		TextFont font = SongCardView.cardFont(config.font);
		if (lyrics == null || lyrics.lines().isEmpty()) {
			String status = SongCardView.status(host);
			c.text(Draw.ellipsize(c, status == null ? host.tr("artlyrics.menu.no_lyrics") : status, UI, w), UI, x, y, Theme.MUTED, false);
			return;
		}
		long t = host.lyricsTimeMs();
		List<LyricLine> lines = lyrics.lines();
		int index = Math.max(0, lyrics.lineIndexAt(t));
		int prev = previous(lines, index);
		int ry = y;
		if (prev >= 0 && lyrics.lineIndexAt(t) >= 0) {
			c.text(Draw.ellipsize(c, text(lines.get(prev), config), font, w), font, x, ry, Theme.FAINT, false);
			ry += 12;
		}
		LyricLine line = lines.get(index);
		boolean live = lyrics.lineIndexAt(t) >= 0 && !line.isBlank();
		if (!live) {
			int next = next(lines, index - 1);
			if (next >= 0) {
				line = lines.get(next);
				index = next;
			}
		}
		float big = 1.45f;
		ry = drawSungLine(c, config, line, live, t, font, x, ry, w, big);
		ry += 4;
		int shown = 0;
		for (int i = index + 1; i < lines.size() && shown < 3 && ry + 10 < y + maxH; i++) {
			if (lines.get(i).isBlank()) {
				continue;
			}
			c.setAlpha(c.alpha() * (shown == 0 ? 0.75f : shown == 1 ? 0.5f : 0.3f));
			c.text(Draw.ellipsize(c, text(lines.get(i), config), font, w), font, x, ry, Theme.MUTED, false);
			c.setAlpha(c.alpha() / (shown == 0 ? 0.75f : shown == 1 ? 0.5f : 0.3f));
			ry += 11;
			shown++;
		}
	}

	/** A line at {@code scale}, wrapped to {@code w}: sung words in the palette, the word being sung lit up. */
	private int drawSungLine(Canvas c, ArtlyricsConfig config, LyricLine line, boolean live, long t, TextFont font, int x, int y, int w, float scale) {
		Palette palette = config.palette();
		double seconds = now / 1e9;
		List<LyricWord> words = line.words();
		int n = words.size();
		int active = live ? line.wordIndexAt(t) : -1;
		float maxRow = w / scale;
		float px = 0;
		int row = 0;
		c.push();
		c.translate(x, y);
		c.scale(scale);
		for (int i = 0; i < n && row < 3; i++) {
			LyricWord word = words.get(i);
			String s = config.uppercase ? word.text().toUpperCase(Locale.ROOT) : word.text();
			int ww = c.textWidth(s, font);
			if (px > 0 && px + ww > maxRow) {
				row++;
				px = 0;
				if (row >= 3) {
					break;
				}
			}
			int color;
			if (!live) {
				color = Theme.FAINT;
			} else if (i == active && word.isActiveAt(t)) {
				color = 0xFFFFFFFF;
				// A soft light behind the word being sung.
				Draw.roundRect(c, Math.round(px) - 2, row * 10 - 1, Math.round(px + ww) + 1, row * 10 + 9, 3,
						Draw.withAlpha(Theme.accent(palette.from()) & 0xFFFFFF, 0.35f));
			} else if (t >= word.startMs()) {
				color = 0xFF000000 | Palette.lerpRgb(palette.colorAt(n > 1 ? i / (float) (n - 1) : 0.5f, seconds), 0xFFFFFF, 0.15f);
			} else {
				color = Theme.FAINT;
			}
			c.text(s, font, Math.round(px), row * 10, color, false);
			px += ww;
		}
		c.pop();
		return y + Math.round((row + 1) * 10 * scale);
	}

	/** On narrow screens: just the line being sung, at the bottom. */
	private void drawLyricStrip(Canvas c, ArtlyricsConfig config, int w, int y) {
		Lyrics lyrics = host.lyrics();
		if (lyrics == null) {
			return;
		}
		long t = host.lyricsTimeMs();
		int index = lyrics.lineIndexAt(t);
		if (index < 0 || lyrics.lines().get(index).isBlank()) {
			return;
		}
		int pw = Math.min(w - 20, 360);
		drawSungLine(c, config, lyrics.lines().get(index), true, t, SongCardView.cardFont(config.font), (w - pw) / 2, y, pw, 1.2f);
	}

	private static int previous(List<LyricLine> lines, int index) {
		for (int i = index - 1; i >= 0; i--) {
			if (!lines.get(i).isBlank()) {
				return i;
			}
		}
		return -1;
	}

	private static int next(List<LyricLine> lines, int index) {
		for (int i = index + 1; i < lines.size(); i++) {
			if (!lines.get(i).isBlank()) {
				return i;
			}
		}
		return -1;
	}

	private static String text(LyricLine line, ArtlyricsConfig config) {
		return config.uppercase ? line.text().toUpperCase(Locale.ROOT) : line.text();
	}

	private @Nullable String currentLine() {
		Lyrics lyrics = host.lyrics();
		if (lyrics == null || host.track() == null) {
			return null;
		}
		int index = lyrics.lineIndexAt(host.lyricsTimeMs());
		if (index < 0 || lyrics.lines().get(index).isBlank()) {
			return null;
		}
		return text(lyrics.lines().get(index), host.config());
	}

	// ---- Corners ----

	/** Top right: switch to the other menu. */
	private void drawCorner(Canvas c, int w) {
		String label = String.format(Locale.ROOT, host.tr("artlyrics.menu.use_other"), menu.otherMenuName());
		int bw = c.textWidth(label, UI) + 26;
		int x = w - bw - 8;
		int y = 8;
		boolean over = inside(x, y, x + bw, y + 16);
		float hv = smooth("other", over ? 1f : 0f, 14f);
		Draw.roundRect(c, x, y, x + bw, y + 16, 8, Draw.withAlpha(Theme.CARD_BG, 0.55f + 0.3f * hv));
		Draw.roundOutline(c, x, y, x + bw, y + 16, 8, Draw.withAlpha(Theme.HIGHLIGHT, 0.12f + 0.2f * hv));
		c.icon("move", x + 6, y + 3, Draw.lerpArgb(Theme.MUTED, 0xFFFFFFFF, hv));
		c.text(label, UI, x + 20, y + 4, Draw.lerpArgb(Theme.MUTED, 0xFFFFFFFF, hv), false);
		hits.add(new Hit(x, y, x + bw, y + 16, menu::useOtherMenu));
	}

	private void drawFooter(Canvas c, int w, int h) {
		String left = "Minecraft " + menu.gameVersion() + "  ·  Artlyrics " + shortVersion();
		c.text(left, null, 4, h - 11, 0xB0FFFFFF, true);
		String right = "Copyright Mojang AB. Do not distribute!";
		c.text(right, null, w - 4 - c.textWidth(right, null), h - 11, 0xB0FFFFFF, true);
	}

	private String shortVersion() {
		String v = host.version();
		int plus = v.indexOf('+');
		return plus > 0 ? v.substring(0, plus) : v;
	}

	// ---- Chooser ----

	/** Which main menu? Two cards, a "remember" switch. */
	private void drawChooser(Canvas c, ArtlyricsConfig config, int w, int h) {
		float in = Easing.outCubic(Easing.clamp01((now - openedNanos) / 500_000_000f));
		c.fill(0, 0, w, h, Draw.withAlpha(0x000000, 0.45f * in));
		int pw = Math.min(380, w - 24);
		int ph = 184;
		int px = (w - pw) / 2;
		int py = (h - ph) / 2 + Math.round((1f - in) * 10f);
		float alpha = c.alpha();
		c.setAlpha(alpha * in);
		Draw.roundRect(c, px, py, px + pw, py + ph, 12, Draw.withAlpha(Theme.PANEL, 0.92f));
		Draw.roundOutline(c, px, py, px + pw, py + ph, 12, Draw.withAlpha(Theme.HIGHLIGHT, 0.12f));
		String title = host.tr("artlyrics.menu.choose_title");
		c.push();
		c.translate(px + pw / 2f - c.textWidth(title, UI) * 0.75f, py + 12);
		c.scale(1.5f);
		c.text(title, UI, 0, 0, Theme.TEXT, false);
		c.pop();
		String sub = host.tr("artlyrics.menu.choose_sub");
		c.text(Draw.ellipsize(c, sub, UI, pw - 20), UI, px + (pw - Math.min(pw - 20, c.textWidth(sub, UI))) / 2, py + 30, Theme.MUTED, false);

		int gap = 10;
		int cw = (pw - 20 - gap) / 2;
		int ch = 100;
		int cy = py + 46;
		card(c, config, px + 10, cy, cw, ch, false);
		card(c, config, px + 10 + cw + gap, cy, cw, ch, true);

		// Remember my choice.
		int ry = cy + ch + 10;
		String label = host.tr("artlyrics.menu.remember");
		int lw = c.textWidth(label, UI);
		int sx = px + (pw - (lw + 30)) / 2;
		float t = smooth("remember", remember ? 1f : 0f, 16f);
		int accent = Theme.accent(config.palette().from());
		Draw.roundRect(c, sx, ry, sx + 22, ry + 12, 6, Draw.lerpArgb(Theme.OFF, accent, t));
		Draw.circle(c, sx + 6 + t * 10, ry + 6, 4.5f, 0xFFFFFFFF);
		c.text(label, UI, sx + 30, ry + 2, Theme.TEXT, false);
		hits.add(new Hit(sx, ry - 2, sx + 30 + lw, ry + 14, () -> remember = !remember));
		c.setAlpha(alpha);
	}

	private void card(Canvas c, ArtlyricsConfig config, int x, int y, int w, int h, boolean artlyrics) {
		boolean over = inside(x, y, x + w, y + h);
		float hv = smooth(artlyrics ? "card:a" : "card:o", over ? 1f : 0f, 14f);
		int lift = Math.round(hv * 3f);
		y -= lift;
		int accent = Theme.accent(config.palette().from());
		Draw.roundRect(c, x, y, x + w, y + h, 8, Draw.lerpArgb(Theme.CARD, Theme.CARD_HOVER, hv));
		Draw.roundOutline(c, x, y, x + w, y + h, 8, hv > 0.05f ? Draw.withAlpha(accent & 0xFFFFFF, 0.4f + 0.6f * hv) : Draw.withAlpha(Theme.HIGHLIGHT, 0.1f));
		int tx = x + 6;
		int ty = y + 6;
		int tw = w - 12;
		int th = 58;
		if (artlyrics) {
			// A little live sky with the title and a lyric.
			if (!c.sky(config.menuSky.ordinal(), tx, ty, tw, th)) {
				c.gradientV(tx, ty, tx + tw, ty + th, 0xFF000000 | config.menuSky.zenith, 0xFF000000 | config.menuSky.horizon);
			}
			c.push();
			c.translate(tx + 6, ty + 8);
			c.scale(1.2f);
			c.text("MINECRAFT", TextFont.POSTER, 0, 0, 0xFF000000 | Palette.lerpRgb(config.palette().from(), 0xFFFFFF, 0.3f), true);
			c.pop();
			c.text("♪ Look up, the sky is singing", null, tx + 6, ty + th - 14, 0xFFFFFFFF, true);
		} else {
			// A plain sketch of a menu: a title and buttons.
			c.gradientV(tx, ty, tx + tw, ty + th, 0xFF2A3344, 0xFF12161F);
			c.fill(tx + tw / 2 - 26, ty + 8, tx + tw / 2 + 26, ty + 16, 0xC0FFFFFF);
			for (int i = 0; i < 3; i++) {
				Draw.roundRect(c, tx + tw / 2 - 30, ty + 22 + i * 11, tx + tw / 2 + 30, ty + 30 + i * 11, 2, 0x70FFFFFF);
			}
		}
		String name = artlyrics ? "Artlyrics" : menu.otherMenuName();
		c.text(Draw.ellipsize(c, name, UI, tw), UI, tx, ty + th + 6, Theme.TEXT, false);
		String desc = host.tr(artlyrics ? "artlyrics.menu.artlyrics_desc" : "artlyrics.menu.other_desc");
		c.text(Draw.ellipsize(c, desc, UI, tw), UI, tx, ty + th + 18, Theme.MUTED, false);
		hits.add(new Hit(x, y, x + w, y + h + lift, () -> menu.choose(artlyrics ? MenuChoice.ARTLYRICS : MenuChoice.OTHER, remember)));
	}

	// ---- Bits ----

	private void drawTooltip(Canvas c, int w, int h) {
		if (tooltip == null) {
			return;
		}
		int tw = c.textWidth(tooltip, UI) + 10;
		int x = Math.min(w - tw - 4, mouseX + 8);
		int y = Math.min(h - 18, mouseY + 14);
		Draw.roundRect(c, x, y, x + tw, y + 14, 4, 0xF0000000 | (Theme.CARD & 0xFFFFFF));
		c.text(tooltip, UI, x + 5, y + 3, Theme.TEXT, false);
	}

	private boolean inside(int x0, int y0, int x1, int y1) {
		return mouseX >= x0 && mouseX < x1 && mouseY >= y0 && mouseY < y1;
	}

	private float smooth(String id, float target, float rate) {
		Float current = anim.get(id);
		float v = current == null ? target : current + (target - current) * Easing.approach(dt, rate);
		anim.put(id, v);
		return v;
	}

	private static float clamp(float v, float min, float max) {
		return Math.max(min, Math.min(max, v));
	}

	/** A repeatable random number in [0, 1). */
	private static float hash(int i, int k) {
		int h = i * 0x9E3779B1 + k * 0x85EBCA77;
		h ^= h >>> 15;
		h *= 0x2C1B3C6D;
		h ^= h >>> 12;
		return (h >>> 8) / (float) (1 << 24);
	}

	public boolean mouseClicked(double x, double y, int button) {
		if (button != 0) {
			return false;
		}
		for (int i = hits.size() - 1; i >= 0; i--) {
			Hit hit = hits.get(i);
			if (hit.contains(x, y)) {
				hit.action.run();
				return true;
			}
		}
		return false;
	}
}
