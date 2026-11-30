package com.artlyrics.ui;

import com.artlyrics.config.ArtlyricsConfig;
import com.artlyrics.config.ArtlyricsConfig.TextFont;
import com.artlyrics.config.ArtlyricsConfig.Widget;
import com.artlyrics.config.Palette;
import com.artlyrics.render.Easing;

import java.util.ArrayList;
import java.util.List;

/**
 * The armor display and the PvP pieces of the HUD (stats, keystrokes, potion timers), in the song card's colors.
 * Every piece is drawn with its top-left at (x, y), unscaled; {@link #drawHud} puts them where they were placed.
 */
public final class PvpHudView {
	private static final TextFont FONT = TextFont.SOFT;
	private static final int PAD = 5;

	private static final int CARD_W = 96;
	private static final int CARD_ROW = 20;
	private static final int STRIP_SLOT = 20;
	private static final int RING = 24;
	private static final int MINI_ROW = 18;

	private static final int KEY = 18;
	private static final int GAP = 2;
	private static final int KEYS_W = KEY * 3 + GAP * 2;
	private static final int SPACE_H = 9;

	private static final int POTION_W = 122;
	private static final int POTION_ROW = 22;

	private final float[] press = new float[HudData.Key.values().length];
	private long lastNanos;
	private boolean hasFrame;
	private float dt;

	private void tick(long now) {
		dt = hasFrame ? Math.min(0.25f, (now - lastNanos) / 1e9f) : 0f;
		lastNanos = now;
		hasFrame = true;
	}

	/** Draws every piece that's turned on, where it was placed. */
	public void drawHud(Canvas c, ArtlyricsConfig config, HudData data, long now) {
		tick(now);
		for (Widget widget : Widget.values()) {
			if (!config.shows(widget)) {
				continue;
			}
			int[] size = size(c, widget, config, data);
			if (size[0] <= 0) {
				continue;
			}
			ArtlyricsConfig.Spot spot = config.spot(widget);
			int w = Math.round(size[0] * spot.scale);
			int h = Math.round(size[1] * spot.scale);
			int[] pos = position(spot, c.width(), c.height(), w, h);
			c.push();
			c.translate(pos[0], pos[1]);
			c.scale(spot.scale);
			draw(c, widget, config, data, 0, 0, now);
			c.pop();
		}
	}

	/** Top-left corner for a piece of size (w, h) at {@code spot} on a screen of size (sw, sh). */
	public static int[] position(ArtlyricsConfig.Spot spot, int sw, int sh, int w, int h) {
		return new int[] {Math.round(spot.x * Math.max(0, sw - w)), Math.round(spot.y * Math.max(0, sh - h))};
	}

	/** Unscaled {width, height} of a piece; width 0 when it has nothing to show. */
	public int[] size(Canvas c, Widget widget, ArtlyricsConfig config, HudData data) {
		return switch (widget) {
			case ARMOR -> armorSize(config, gear(config, data));
			case STATS -> new int[] {statsWidth(c, config, data), 14};
			case KEYS -> new int[] {KEYS_W, KEY * 3 + GAP * 3 + SPACE_H};
			case POTIONS -> {
				int n = data.effects().size();
				yield n == 0 ? new int[] {0, 0} : new int[] {POTION_W, PAD * 2 + n * POTION_ROW - 2};
			}
		};
	}

	public void draw(Canvas c, Widget widget, ArtlyricsConfig config, HudData data, int x, int y, long now) {
		Theme.apply(config.menuTheme);
		switch (widget) {
			case ARMOR -> drawArmor(c, config, gear(config, data), x, y, now);
			case STATS -> drawStats(c, config, data, x, y);
			case KEYS -> drawKeys(c, config, data, x, y);
			case POTIONS -> drawPotions(c, config, data, x, y, now);
		}
	}

	private static List<HudData.Gear> gear(ArtlyricsConfig config, HudData data) {
		List<HudData.Gear> list = new ArrayList<>(data.armor());
		if (config.armorHands) {
			list.addAll(data.hands());
		}
		return list;
	}

	private static int accent(ArtlyricsConfig config) {
		return Theme.accent(config.palette().from());
	}

	private static int panel(ArtlyricsConfig config) {
		return Draw.withAlpha(Theme.CARD_BG, config.cardOpacity);
	}

	private static void panel(Canvas c, ArtlyricsConfig config, int x0, int y0, int x1, int y1, int r) {
		Draw.roundRect(c, x0, y0, x1, y1, r, panel(config));
		Draw.roundOutline(c, x0, y0, x1, y1, r, Draw.withAlpha(Theme.HIGHLIGHT, 0.07f));
	}

	// ---- Armor ----

	private static int[] armorSize(ArtlyricsConfig config, List<HudData.Gear> gear) {
		int n = gear.size();
		if (n == 0) {
			return new int[] {0, 0};
		}
		return switch (config.armorStyle) {
			case CARD -> new int[] {CARD_W, PAD * 2 + n * CARD_ROW - 2};
			case STRIP -> new int[] {PAD * 2 + n * STRIP_SLOT, 26};
			case RINGS -> new int[] {n * RING + (n - 1) * 3, RING};
			case MINIMAL -> new int[] {52, n * MINI_ROW};
		};
	}

	/** Green when new, yellow at half, red when nearly broken. */
	static int wearRgb(float left) {
		if (left > 0.5f) {
			return Palette.lerpRgb(0xFFD25A, 0x6BE38A, (left - 0.5f) * 2f);
		}
		return Palette.lerpRgb(0xFF5A5A, 0xFFD25A, left * 2f);
	}

	/** Nearly broken pieces blink. */
	private static float blink(HudData.Gear g, long now) {
		if (!g.wears() || g.left() > 0.15f) {
			return 1f;
		}
		return 0.55f + 0.45f * (float) Math.cos(now / 1e9 * 6.0);
	}

	private static String amount(HudData.Gear g, boolean percent) {
		if (g.wears()) {
			return percent ? Math.round(g.left() * 100) + "%" : String.valueOf(g.remaining());
		}
		return g.count() > 1 ? "×" + g.count() : "";
	}

	private static void item(Canvas c, HudData.Gear g, int x, int y) {
		if (!c.item(g.stack(), x, y)) {
			// Where items can't be drawn: a tile with the item's first letter.
			Draw.roundRect(c, x + 1, y + 1, x + 15, y + 15, 3, Draw.withAlpha(Theme.HIGHLIGHT, 0.18f));
			String letter = g.name().isEmpty() ? "?" : g.name().substring(0, 1);
			c.text(letter, FONT, x + 8 - c.textWidth(letter, FONT) / 2, y + 4, Theme.TEXT, false);
		}
	}

	private void drawArmor(Canvas c, ArtlyricsConfig config, List<HudData.Gear> gear, int x, int y, long now) {
		int[] size = armorSize(config, gear);
		if (size[0] == 0) {
			return;
		}
		switch (config.armorStyle) {
			case CARD -> {
				panel(c, config, x, y, x + size[0], y + size[1], 5);
				int ry = y + PAD;
				for (HudData.Gear g : gear) {
					item(c, g, x + PAD, ry + 1);
					int tx = x + PAD + 20;
					int tw = x + size[0] - PAD - tx;
					int rgb = wearRgb(g.left());
					float b = blink(g, now);
					String value = amount(g, true);
					if (!value.isEmpty()) {
						c.text(value, FONT, x + size[0] - PAD - c.textWidth(value, FONT), ry + 2, Draw.withAlpha(g.wears() ? rgb : 0xFFFFFF, b), false);
					}
					if (g.wears()) {
						String left = String.valueOf(g.remaining());
						c.text(left, FONT, tx, ry + 2, Theme.MUTED, false);
						Draw.roundRect(c, tx, ry + 13, tx + tw, ry + 16, 1, Draw.withAlpha(Theme.HIGHLIGHT, 0.15f));
						int fill = tx + Math.round(tw * g.left());
						Draw.roundRect(c, tx, ry + 13, Math.max(tx + 2, fill), ry + 16, 1, Draw.withAlpha(rgb, b));
					}
					ry += CARD_ROW;
				}
			}
			case STRIP -> {
				panel(c, config, x, y, x + size[0], y + size[1], 13);
				int sx = x + PAD;
				for (HudData.Gear g : gear) {
					item(c, g, sx + 2, y + 3);
					if (g.wears()) {
						int rgb = wearRgb(g.left());
						Draw.roundRect(c, sx + 2, y + 21, sx + 18, y + 23, 1, Draw.withAlpha(Theme.HIGHLIGHT, 0.15f));
						Draw.roundRect(c, sx + 2, y + 21, sx + 2 + Math.max(2, Math.round(16 * g.left())), y + 23, 1, Draw.withAlpha(rgb, blink(g, now)));
					} else if (g.count() > 1) {
						String n = String.valueOf(g.count());
						c.text(n, FONT, sx + 19 - c.textWidth(n, FONT), y + 14, 0xFFFFFFFF, true);
					}
					sx += STRIP_SLOT;
				}
			}
			case RINGS -> {
				int rx = x;
				for (HudData.Gear g : gear) {
					float cxp = rx + RING / 2f;
					float cyp = y + RING / 2f;
					Draw.circle(c, cxp, cyp, RING / 2f, panel(config));
					ring(c, cxp, cyp, RING / 2f - 1.6f, 1f, Draw.withAlpha(Theme.HIGHLIGHT, 0.14f));
					if (g.wears()) {
						ring(c, cxp, cyp, RING / 2f - 1.6f, g.left(), Draw.withAlpha(wearRgb(g.left()), blink(g, now)));
					} else {
						ring(c, cxp, cyp, RING / 2f - 1.6f, 1f, Draw.withAlpha(accent(config) & 0xFFFFFF, 0.55f));
					}
					item(c, g, Math.round(cxp) - 8, Math.round(cyp) - 8);
					if (!g.wears() && g.count() > 1) {
						String n = String.valueOf(g.count());
						c.text(n, FONT, rx + RING - c.textWidth(n, FONT), y + RING - 8, 0xFFFFFFFF, true);
					}
					rx += RING + 3;
				}
			}
			case MINIMAL -> {
				int ry = y;
				for (HudData.Gear g : gear) {
					item(c, g, x, ry);
					String value = amount(g, false);
					if (!value.isEmpty()) {
						int rgb = g.wears() ? wearRgb(g.left()) : 0xFFFFFF;
						c.text(value, FONT, x + 19, ry + 4, Draw.withAlpha(rgb, blink(g, now)), true);
					}
					ry += MINI_ROW;
				}
			}
		}
	}

	/** A ring around (cx, cy), filled clockwise from the top for {@code amount} (0..1) of the way round. */
	private static void ring(Canvas c, float cx, float cy, float radius, float amount, int argb) {
		int steps = 56;
		int lit = Math.round(steps * Easing.clamp01(amount));
		for (int i = 0; i < lit; i++) {
			double a = -Math.PI / 2 + (i + 0.5) / steps * Math.PI * 2;
			Draw.circle(c, cx + (float) Math.cos(a) * radius, cy + (float) Math.sin(a) * radius, 1.15f, argb);
		}
	}

	// ---- Stats ----

	private record Part(String value, String unit, int color) {
	}

	private static List<Part> statParts(ArtlyricsConfig config, HudData data) {
		List<Part> parts = new ArrayList<>();
		if (config.statsFps) {
			parts.add(new Part(String.valueOf(data.fps()), " FPS", Theme.TEXT));
		}
		if (config.statsCps) {
			parts.add(new Part(data.leftCps() + " | " + data.rightCps(), " CPS", Theme.TEXT));
		}
		if (config.statsPing) {
			int ping = data.pingMs();
			int color = ping < 0 ? Theme.MUTED : ping < 80 ? Theme.GOOD : ping < 160 ? Theme.WARN : Theme.BAD;
			parts.add(new Part(ping < 0 ? "-" : String.valueOf(ping), " ms", color));
		}
		return parts;
	}

	private static int statsWidth(Canvas c, ArtlyricsConfig config, HudData data) {
		List<Part> parts = statParts(config, data);
		if (parts.isEmpty()) {
			return 0;
		}
		int w = 12;
		for (Part p : parts) {
			w += c.textWidth(p.value, FONT) + c.textWidth(p.unit, FONT) + 9;
		}
		return w - 9;
	}

	private void drawStats(Canvas c, ArtlyricsConfig config, HudData data, int x, int y) {
		List<Part> parts = statParts(config, data);
		if (parts.isEmpty()) {
			return;
		}
		int w = statsWidth(c, config, data);
		panel(c, config, x, y, x + w, y + 14, 7);
		int tx = x + 6;
		int accent = accent(config);
		for (int i = 0; i < parts.size(); i++) {
			Part p = parts.get(i);
			if (i > 0) {
				Draw.circle(c, tx - 4.5f, y + 7f, 1.2f, Draw.withAlpha(accent & 0xFFFFFF, 0.8f));
			}
			c.text(p.value, FONT, tx, y + 3, p.color, false);
			tx += c.textWidth(p.value, FONT);
			c.text(p.unit, FONT, tx, y + 3, Theme.MUTED, false);
			tx += c.textWidth(p.unit, FONT) + 9;
		}
	}

	// ---- Keystrokes ----

	private void drawKeys(Canvas c, ArtlyricsConfig config, HudData data, int x, int y) {
		for (HudData.Key k : HudData.Key.values()) {
			float target = data.down(k) ? 1f : 0f;
			// Lights up at once, fades slowly, so even quick taps show.
			float rate = target > press[k.ordinal()] ? 40f : 9f;
			press[k.ordinal()] += (target - press[k.ordinal()]) * Easing.approach(dt, rate);
		}
		int accent = accent(config);
		key(c, config, x + KEY + GAP, y, KEY, KEY, data.keyLabel(HudData.Key.FORWARD), null, HudData.Key.FORWARD, accent);
		int ry = y + KEY + GAP;
		key(c, config, x, ry, KEY, KEY, data.keyLabel(HudData.Key.LEFT), null, HudData.Key.LEFT, accent);
		key(c, config, x + KEY + GAP, ry, KEY, KEY, data.keyLabel(HudData.Key.BACK), null, HudData.Key.BACK, accent);
		key(c, config, x + (KEY + GAP) * 2, ry, KEY, KEY, data.keyLabel(HudData.Key.RIGHT), null, HudData.Key.RIGHT, accent);
		ry += KEY + GAP;
		int half = (KEYS_W - GAP) / 2;
		key(c, config, x, ry, half, KEY, data.keyLabel(HudData.Key.ATTACK), data.leftCps() + " CPS", HudData.Key.ATTACK, accent);
		key(c, config, x + half + GAP, ry, KEYS_W - half - GAP, KEY, data.keyLabel(HudData.Key.USE), data.rightCps() + " CPS", HudData.Key.USE, accent);
		ry += KEY + GAP;
		key(c, config, x, ry, KEYS_W, SPACE_H, "", null, HudData.Key.JUMP, accent);
	}

	private void key(Canvas c, ArtlyricsConfig config, int x, int y, int w, int h, String label, String sub, HudData.Key k, int accent) {
		float p = press[k.ordinal()];
		int bg = Draw.lerpArgb(panel(config), Draw.withAlpha(accent & 0xFFFFFF, 0.9f), p);
		Draw.roundRect(c, x, y, x + w, y + h, 3, bg);
		Draw.roundOutline(c, x, y, x + w, y + h, 3, Draw.withAlpha(Theme.HIGHLIGHT, 0.07f + 0.2f * p));
		int color = Draw.lerpArgb(Theme.TEXT, Theme.readable(0xFF000000 | accent), p);
		if (label.isEmpty()) {
			// The space bar: a short line in the middle.
			int lw = w / 3;
			c.fill(x + (w - lw) / 2, y + h / 2, x + (w + lw) / 2, y + h / 2 + 1, color);
			return;
		}
		String shown = Draw.ellipsize(c, label, FONT, w - 2);
		if (sub == null) {
			c.text(shown, FONT, x + (w - c.textWidth(shown, FONT)) / 2, y + (h - 8) / 2, color, false);
		} else {
			c.text(shown, FONT, x + (w - c.textWidth(shown, FONT)) / 2, y + 2, color, false);
			int subColor = Draw.lerpArgb(Theme.MUTED, color, p);
			c.push();
			c.translate(x + w / 2f, y + 11);
			c.scale(0.7f);
			c.text(sub, FONT, -c.textWidth(sub, FONT) / 2, 0, subColor, false);
			c.pop();
		}
	}

	// ---- Potions ----

	private static final String[] ROMAN = {"", " II", " III", " IV", " V", " VI", " VII", " VIII", " IX", " X"};

	private void drawPotions(Canvas c, ArtlyricsConfig config, HudData data, int x, int y, long now) {
		List<HudData.Effect> effects = data.effects();
		if (effects.isEmpty()) {
			return;
		}
		int h = PAD * 2 + effects.size() * POTION_ROW - 2;
		panel(c, config, x, y, x + POTION_W, y + h, 5);
		int ry = y + PAD;
		for (HudData.Effect e : effects) {
			// Effects about to run out blink.
			float b = !e.infinite() && e.ticks() < 200 ? 0.5f + 0.5f * (float) Math.cos(now / 1e9 * 7.0) : 1f;
			if (e.sprite() == null || !c.vanillaSprite(e.sprite(), x + PAD, ry + 1, 18, 18, Draw.withAlpha(0xFFFFFF, 0.4f + 0.6f * b))) {
				Draw.circle(c, x + PAD + 9f, ry + 10f, 6f, Draw.withAlpha(e.rgb(), b));
			}
			int tx = x + PAD + 22;
			int tw = x + POTION_W - PAD - tx;
			String time = e.infinite() ? "∞" : clock(e.ticks());
			TextFont timeFont = e.infinite() ? null : FONT;
			int timeW = c.textWidth(time, timeFont);
			String name = e.name() + (e.amplifier() >= 0 && e.amplifier() < ROMAN.length ? ROMAN[e.amplifier()] : " " + (e.amplifier() + 1));
			int nameColor = e.harmful() ? Palette.lerpRgb(0xFFFFFF, 0xFF7A7A, 0.6f) | 0xFF000000 : Theme.TEXT;
			c.text(Draw.ellipsize(c, name, FONT, tw - timeW - 4), FONT, tx, ry + 2, nameColor, false);
			c.text(time, timeFont, x + POTION_W - PAD - timeW, ry + 2, Draw.withAlpha(Theme.MUTED & 0xFFFFFF, b), false);
			Draw.roundRect(c, tx, ry + 13, tx + tw, ry + 16, 1, Draw.withAlpha(Theme.HIGHLIGHT, 0.15f));
			int fill = tx + Math.max(2, Math.round(tw * e.left()));
			Draw.roundRect(c, tx, ry + 13, fill, ry + 16, 1, Draw.withAlpha(Palette.lerpRgb(e.rgb(), 0xFFFFFF, 0.2f), b));
			ry += POTION_ROW;
		}
	}

	static String clock(int ticks) {
		int s = Math.max(0, ticks / 20);
		return s >= 3600 ? (s / 3600) + ":" + String.format(java.util.Locale.ROOT, "%02d:%02d", (s / 60) % 60, s % 60)
				: (s / 60) + ":" + String.format(java.util.Locale.ROOT, "%02d", s % 60);
	}
}
