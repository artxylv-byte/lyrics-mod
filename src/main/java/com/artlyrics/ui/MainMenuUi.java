package com.artlyrics.ui;

import com.artlyrics.config.ArtlyricsConfig;
import com.artlyrics.config.ArtlyricsConfig.MenuBackground;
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
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Artlyrics' main menu. At heart it is Minecraft's own title screen: the spinning panorama (a resource pack's, when
 * one brings its own), the real logo with an "Artlyrics Edition" badge, a tilted yellow splash and the familiar
 * stack of buttons. Then the music: the song's lyrics along the bottom like film subtitles, lit word by word, a
 * note particle popping out of each sung word, dust drifting through the light, and the player's face in the
 * corner. On the first showing at a start it can instead ask which main menu to use: this one, or the one another
 * mod or resource pack brings.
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

		void language();

		void accessibility();

		/** Skin customization (from the player's face in the corner). */
		void skin();

		void credits();

		/** Switches to the other main menu (a mod's, a pack's or Minecraft's) for now. */
		void useOtherMenu();

		String otherMenuName();

		/** The other menus found: mods with their own menu, resource packs that repaint the title screen. */
		List<MenuSource> otherMenus();

		void choose(MenuChoice choice, boolean remember);

		/** e.g. "Minecraft 1.21.11/Fabric (Modded)". */
		String versionLine();

		String playerName();

		/** Minecraft's splash for this time, or null when the player turned splashes off. */
		@Nullable String splash();

		/** The button click sound. */
		default void click() {
		}

		/** 1 just as a word is sung, fading to 0. */
		default float beat() {
			return 0f;
		}
	}

	private static final String LOGO = "minecraft:textures/gui/title/minecraft.png";
	private static final String LOGO_EGG = "minecraft:textures/gui/title/minceraft.png";
	private static final String EDITION = "artlyrics:textures/gui/title/edition.png";
	private static final int EDITION_W = 106;
	private static final String VANILLA_EDITION = "minecraft:textures/gui/title/edition.png";
	private static final String NOTE = "minecraft:textures/particle/note.png";
	private static final String PANORAMA_FACE = "minecraft:textures/gui/title/background/panorama_0.png";
	private static final String[] SPLASHES = {"Now with lyrics!", "Sing along!", "Turn it up!", "Look up!",
			"Written in the sky!", "Music to mine to!"};
	/** The height of the button stack: three rows, Mods/Artlyrics, a gap, then Options and Quit. */
	private static final int STACK_H = 128;
	private static final int TEXT = 0xFFE0E0E0;
	private static final int HOVER_TEXT = 0xFFFFFFA0;
	private static final int GREY = 0xFFA0A0A0;
	/** Key codes (GLFW). */
	private static final int KEY_TAB = 258;
	private static final int KEY_ENTER = 257;
	private static final int KEY_KP_ENTER = 335;
	private static final int KEY_SPACE = 32;
	private static final int KEY_RIGHT = 262;
	private static final int KEY_LEFT = 263;
	private static final int KEY_DOWN = 264;
	private static final int KEY_UP = 265;

	/** The menu fades up from black once per game start, as Minecraft's own does. */
	private static boolean introPlayed;

	private final UiHost host;
	private final MenuHost menu;
	private final boolean choosing;
	private final List<MenuSource> added;
	private boolean remember;
	private final boolean easterEgg = Math.random() < 1.0E-4;
	private final Map<String, Float> anim = new HashMap<>();
	private final List<Hit> hits = new ArrayList<>();
	private List<Hit> lastHits = List.of();
	private final List<Note> notes = new ArrayList<>();
	private @Nullable String focus;
	private long openedNanos;
	private long lastNanos;
	private boolean started;
	private boolean intro;
	private float dt;
	private long now;
	private int mouseX;
	private int mouseY;
	private int lastMouseX = Integer.MIN_VALUE;
	private int lastMouseY = Integer.MIN_VALUE;
	private @Nullable String tooltip;
	/** How wide the lyrics may get, so they keep clear of the copyright line in the bottom left corner. */
	private int lyricsMaxW = 400;
	private @Nullable String baseSplash;
	private boolean splashes = true;
	private String splashText = "";
	private long splashSince;
	private int fallbackSplash;
	// Lyrics: what's in the main slot, what was there before (for the slide), and the word last sung.
	private @Nullable Item item;
	private @Nullable Item oldItem;
	private long switchNanos;
	private long lastWordKey = -1;
	private long nextAmbientNote;
	private int noteSerial;

	private record Hit(String id, int x0, int y0, int x1, int y1, Runnable action, boolean focusable) {
		boolean contains(double x, double y) {
			return x >= x0 && x < x1 && y >= y0 && y < y1;
		}
	}

	/** A note particle (Minecraft's own note texture, in note block colors) rising from a sung word. */
	private static final class Note {
		float x;
		float y;
		long born;
		float pitch;
		float sway;
		float rise;
		float life;
	}

	/**
	 * What the main lyric slot holds: a line (sung now, or coming up and not yet sung) or the pause before line
	 * {@code line} with how far through it is.
	 */
	private record Item(long key, int line, boolean live, boolean pause, float progress) {
	}

	public MainMenuUi(UiHost host, MenuHost menu, boolean choosing, List<MenuSource> added) {
		this.host = host;
		this.menu = menu;
		this.choosing = choosing;
		this.added = List.copyOf(added);
		// Asked again because something new turned up: they'd remembered before, so keep remembering.
		this.remember = !added.isEmpty();
	}

	public boolean choosing() {
		return choosing;
	}

	/** For previews: the menu as it looks once it's in, without the first-start fade from black. */
	public static void skipIntro() {
		introPlayed = true;
	}

	// ------------------------------------------------------------------------------------------------------------

	public void render(Canvas c, int mouseX, int mouseY, long nowNanos) {
		ArtlyricsConfig config = host.config();
		Theme.apply(config.menuTheme);
		if (!started) {
			started = true;
			openedNanos = nowNanos;
			lastNanos = nowNanos;
			intro = !introPlayed && !choosing;
			if (!choosing) {
				introPlayed = true;
			}
			baseSplash = menu.splash();
			splashes = baseSplash != null;
			fallbackSplash = (int) ((nowNanos / 1_000_000L) % SPLASHES.length);
		}
		dt = Math.min(0.1f, (nowNanos - lastNanos) / 1e9f);
		lastNanos = nowNanos;
		now = nowNanos;
		if (mouseX != lastMouseX || mouseY != lastMouseY) {
			// The mouse moved: it leads again, not the keyboard.
			if (lastMouseX != Integer.MIN_VALUE) {
				focus = null;
			}
			lastMouseX = mouseX;
			lastMouseY = mouseY;
		}
		if (focus == null) {
			this.mouseX = mouseX;
			this.mouseY = mouseY;
		}
		hits.clear();
		tooltip = null;

		int w = c.width();
		int h = c.height();
		float time = (now - openedNanos) / 1e9f;
		drawBackground(c, config, w, h);
		if (choosing) {
			drawChooser(c, config, w, h, time);
		} else {
			drawMenu(c, config, w, h, time);
		}
		drawTooltip(c, w, h);
		if (intro) {
			float black = 1f - Easing.clamp01(time / 1.1f);
			if (black > 0f) {
				c.fill(0, 0, w, h, Draw.withAlpha(0x000000, black * black));
			}
		}
		lastHits = List.copyOf(hits);
	}

	private void drawMenu(Canvas c, ArtlyricsConfig config, int w, int h, float time) {
		drawDust(c, w, h);
		if (config.menuNotes) {
			drawNotes(c, w, h);
		}
		int logoY = Math.round(8 + 22 * Easing.clamp01((h - 240) / 120f));
		int minTop = logoY + 52 + (h >= 300 ? 14 : 6);
		int maxTop = h - 13 - 40 - STACK_H;
		int top = Math.max(minTop, Math.min(h / 4 + 48, maxTop));

		float alpha = c.alpha();
		float logoIn = appear(time, intro ? 0.45f : 0f, intro ? 0.9f : 0.25f);
		c.setAlpha(alpha * logoIn);
		String link = switchLabel(c, w, logoY);
		drawLogo(c, w, logoY - Math.round((1f - logoIn) * 4f));
		drawSplash(c, w, logoY, link);
		c.setAlpha(alpha);

		drawButtons(c, config, w, top, time);

		float cornersIn = appear(time, intro ? 1.1f : 0.05f, 0.4f);
		c.setAlpha(alpha * cornersIn);
		drawProfile(c);
		drawSwitch(c, w, link);
		drawFooter(c, w, h);
		c.setAlpha(alpha);

		float lyricsIn = appear(time, intro ? 1.2f : 0.1f, 0.5f);
		c.setAlpha(alpha * lyricsIn);
		drawLyrics(c, config, w, top + STACK_H + 6, h - 13);
		c.setAlpha(alpha);
	}

	private static float appear(float time, float delay, float length) {
		return Easing.outCubic(Easing.clamp01((time - delay) / length));
	}

	// ---- Background ---------------------------------------------------------------------------------------------

	private void drawBackground(Canvas c, ArtlyricsConfig config, int w, int h) {
		boolean drawn = config.menuBackground == MenuBackground.PANORAMA && c.panorama();
		if (!drawn && !c.sky(config.menuSky.ordinal(), 0, 0, w, h)) {
			c.gradientV(0, 0, w, h, 0xFF000000 | config.menuSky.zenith, 0xFF000000 | config.menuSky.horizon);
		}
		// A soft grade: a little darker at the top, more at the bottom where the lyrics are.
		c.gradientV(0, 0, w, 50, 0x38000000, 0x00000000);
		c.gradientV(0, h - 110, w, h, 0x00000000, 0xA0000000);
		if (choosing || host.track() == null) {
			return;
		}
		// The song's color breathing up from the bottom edge, brighter on each word.
		float beat = menu.beat();
		int accent = config.palette().colorAt(0.5f, now / 1e9);
		c.gradientV(0, h - 60, w, h, Draw.withAlpha(accent, 0f), Draw.withAlpha(accent, 0.06f + 0.09f * beat));
	}

	/** Specks of dust floating through the light, one pixel each, a few closer and bigger. */
	private void drawDust(Canvas c, int w, int h) {
		double seconds = now / 1e9;
		float beat = menu.beat();
		for (int i = 0; i < 38; i++) {
			float r1 = hash(i, 11);
			float r2 = hash(i, 12);
			float r3 = hash(i, 13);
			boolean near = r3 > 0.88f;
			float speed = (near ? 7f : 2.5f) + 3f * r2;
			float spanX = w + 20f;
			float spanY = h + 20f;
			float x = (float) (((r1 * spanX - seconds * speed) % spanX + spanX) % spanX) - 10;
			float drift = (float) (seconds * (near ? 2.2 : 1.2));
			float y = (float) (((r2 * spanY - drift) % spanY + spanY) % spanY) - 10 + (float) Math.sin(seconds * 0.4 + i) * 5f;
			float twinkle = 0.5f + 0.5f * (float) Math.sin(seconds * (0.7 + r3) + i * 1.7);
			float a = ((near ? 0.35f : 0.16f) + 0.3f * twinkle) * (1f + 0.6f * beat);
			int size = near ? 2 : 1;
			int px = Math.round(x);
			int py = Math.round(y);
			c.fill(px, py, px + size, py + size, Draw.withAlpha(0xFFF4DE, Math.min(0.85f, a)));
		}
	}

	private void drawNotes(Canvas c, int w, int h) {
		NowPlaying track = host.track();
		// While music plays without words to follow, notes still rise now and then.
		if (track != null && track.playing() && (item == null || !item.live) && now >= nextAmbientNote) {
			int seed = ++noteSerial;
			nextAmbientNote = now + 700_000_000L + (long) (hash(seed, 3) * 700_000_000L);
			float r = hash(seed, 4);
			spawnNote(w * (0.12f + 0.76f * r), h - 24 - 20 * hash(seed, 5), r, 54f);
		}
		for (Iterator<Note> it = notes.iterator(); it.hasNext(); ) {
			Note n = it.next();
			float age = (now - n.born) / 1e9f;
			if (age > n.life || age < 0) {
				it.remove();
				continue;
			}
			float k = age / n.life;
			float y = n.y - n.rise * Easing.outCubic(k);
			float x = n.x + (float) Math.sin(age * 2.6f + n.sway) * 3f;
			float pop = age < 0.14f ? Easing.outBack(age / 0.14f) : 1f;
			float fade = k > 0.55f ? 1f - (k - 0.55f) / 0.45f : 1f;
			int size = Math.max(2, Math.round(8 * pop));
			int color = Draw.withAlpha(noteColor(n.pitch), 0.9f * fade);
			int nx = Math.round(x - size / 2f);
			int ny = Math.round(y - size / 2f);
			if (!c.texture(NOTE, nx, ny, size, size, 0, 0, 8, 8, 8, 8, color)) {
				c.text("♪", null, nx, ny, color, false);
			}
		}
	}

	private void spawnNote(float x, float y, float pitch, float rise) {
		if (notes.size() >= 28) {
			notes.remove(0);
		}
		int seed = ++noteSerial;
		Note n = new Note();
		n.x = x;
		n.y = y;
		n.born = now;
		n.pitch = pitch;
		n.sway = hash(seed, 7) * 6f;
		n.rise = rise;
		n.life = 1.5f + 0.4f * hash(seed, 8);
		notes.add(n);
	}

	/** A note block's color for {@code pitch} in [0, 1), as Minecraft colors its note particles. */
	static int noteColor(float pitch) {
		double p = pitch * Math.PI * 2;
		int r = Math.round(255 * (float) Math.max(0, Math.sin(p) * 0.65 + 0.35));
		int g = Math.round(255 * (float) Math.max(0, Math.sin(p + Math.PI * 2 / 3) * 0.65 + 0.35));
		int b = Math.round(255 * (float) Math.max(0, Math.sin(p + Math.PI * 4 / 3) * 0.65 + 0.35));
		return (r << 16) | (g << 8) | b;
	}

	// ---- Logo and splash ----------------------------------------------------------------------------------------

	private void drawLogo(Canvas c, int w, int y) {
		int x = w / 2 - 128;
		if (!c.texture(easterEgg ? LOGO_EGG : LOGO, x, y, 256, 44, 0, 0, 256, 44, 256, 64, 0xFFFFFFFF)) {
			c.push();
			c.translate(x + 20, y + 6);
			c.scale(4f);
			c.text("MINECRAFT", TextFont.POSTER, 0, 0, 0xFFD0C5C0, true);
			c.pop();
		}
		c.texture(EDITION, w / 2 - EDITION_W / 2, y + 37, EDITION_W, 16, 0, 0, EDITION_W, 16, EDITION_W, 16, 0xFFFFFFFF);
	}

	/** Minecraft's splash, tilted and pulsing; while a song plays it's about the song. */
	private void drawSplash(Canvas c, int w, int logoY, String link) {
		if (!splashes) {
			return;
		}
		String text = splashFor(host.track());
		if (!text.equals(splashText)) {
			// A new song: the splash pops in again.
			splashSince = splashText.isEmpty() ? 0 : now;
			splashText = text;
		}
		float pop = splashSince == 0 ? 1f : Easing.outBack(Easing.clamp01((now - splashSince) / 350_000_000f));
		long ms = now / 1_000_000L;
		float s = 1.8f - Math.abs((float) Math.sin((ms % 1000L) / 1000f * Math.PI * 2)) * 0.1f;
		int tw = c.textWidth(text, null);
		s = s * 100f / (tw + 32) * pop;
		if (s <= 0.01f) {
			return;
		}
		// On small screens the tilted splash reaches up into the corner link; shrink it until it clears.
		float cos = 0.9397f;
		float sin = 0.3420f;
		int linkLeft = w - 6 - c.textWidth(link, null) - 18;
		for (int i = 0; i < 14; i++) {
			float half = s * tw / 2f;
			float right = w / 2f + 123 + half * cos;
			float topY = logoY + 39 - half * sin - 8f * s * cos;
			if (right < linkLeft || topY >= 24) {
				break;
			}
			s *= 0.94f;
		}
		c.push();
		c.translate(w / 2f + 123, logoY + 39);
		c.rotate(-20f);
		c.scale(s);
		c.text(text, null, -tw / 2, -8, 0xFFFFFF00, true);
		c.pop();
	}

	private String splashFor(@Nullable NowPlaying track) {
		if (track == null || track.title() == null || track.title().isBlank()) {
			return baseSplash != null && !baseSplash.isBlank() ? baseSplash : SPLASHES[fallbackSplash];
		}
		String title = track.title().strip();
		String artist = track.artist() == null ? "" : track.artist().strip();
		boolean artistOk = !artist.isEmpty() && artist.length() <= 24;
		int pick = Math.floorMod(title.hashCode(), 4);
		if (!artistOk) {
			pick = pick % 2 == 0 ? 0 : 3;
		}
		if (title.length() > 26) {
			pick = artistOk ? 1 + pick % 2 : -1;
		}
		return switch (pick) {
			case 0 -> String.format(Locale.ROOT, host.tr("artlyrics.menu.splash.title"), title);
			case 1 -> String.format(Locale.ROOT, host.tr("artlyrics.menu.splash.also_try"), artist);
			case 2 -> String.format(Locale.ROOT, host.tr("artlyrics.menu.splash.more"), artist);
			case 3 -> String.format(Locale.ROOT, host.tr("artlyrics.menu.splash.bang"), title);
			default -> SPLASHES[fallbackSplash];
		};
	}

	// ---- Buttons ------------------------------------------------------------------------------------------------

	private void drawButtons(Canvas c, ArtlyricsConfig config, int w, int top, float time) {
		int accent = config.palette().colorAt(0.5f, now / 1e9);
		int x = w / 2 - 100;
		int y = top;
		int row = 0;
		button(c, accent, "singleplayer", x, y, 200, host.tr("menu.singleplayer"), null, menu::singleplayer, buttonIn(time, row++));
		y += 24;
		button(c, accent, "multiplayer", x, y, 200, host.tr("menu.multiplayer"), null, menu::multiplayer, buttonIn(time, row++));
		y += 24;
		button(c, accent, "realms", x, y, 200, host.tr("menu.online"), null, menu::realms, buttonIn(time, row++));
		y += 24;
		float in = buttonIn(time, row++);
		if (menu.hasMods()) {
			button(c, accent, "mods", x, y, 98, host.tr("artlyrics.menu.mods"), null, menu::mods, in);
			button(c, accent, "artlyrics", x + 102, y, 98, host.tr("artlyrics.menu.artlyrics"), "note", menu::artlyrics, in);
		} else {
			button(c, accent, "artlyrics", x, y, 200, host.tr("artlyrics.menu.artlyrics"), "note", menu::artlyrics, in);
		}
		y += 36;
		in = buttonIn(time, row);
		iconButton(c, accent, "language", x - 24, y, "icon/language", host.tr("options.language"), menu::language, in);
		button(c, accent, "options", x, y, 98, host.tr("menu.options"), null, menu::options, in);
		button(c, accent, "quit", x + 102, y, 98, host.tr("menu.quit"), null, menu::quit, in);
		iconButton(c, accent, "accessibility", x + 204, y, "icon/accessibility", host.tr("options.accessibility"), menu::accessibility, in);
	}

	private float buttonIn(float time, int row) {
		return intro ? appear(time, 0.8f + row * 0.07f, 0.4f) : appear(time, row * 0.03f, 0.25f);
	}

	/** Whether {@code id} is the one being pointed at: keyboard focus when there is one, else the mouse. */
	private boolean active(String id, int x0, int y0, int x1, int y1) {
		return focus != null ? id.equals(focus) : inside(x0, y0, x1, y1);
	}

	/** One of the menu's buttons: smoked glass with a fine edge, white-edged and warm when pointed at. */
	private void button(Canvas c, int accent, String id, int x, int y, int w, String label, @Nullable String icon, Runnable action, float in) {
		if (in <= 0.01f) {
			return;
		}
		float alpha = c.alpha();
		c.setAlpha(alpha * in);
		y += Math.round((1f - in) * 6f);
		float hv = smooth("b:" + id, active(id, x, y, x + w, y + 20) ? 1f : 0f, 18f);
		frame(c, accent, x, y, w, 20, hv);
		int tw = c.textWidth(label, null);
		int color = Draw.lerpArgb(TEXT, HOVER_TEXT, hv);
		if (icon != null) {
			int total = 14 + tw;
			int tx = x + (w - total) / 2;
			c.icon(icon, tx, y + 5, Draw.lerpArgb(0xFFB8B8B8, accent | 0xFF000000, hv));
			c.text(label, null, tx + 14, y + 6, color, true);
		} else {
			c.text(label, null, x + (w - tw) / 2, y + 6, color, true);
		}
		c.setAlpha(alpha);
		hits.add(new Hit(id, x, y, x + w, y + 20, action, true));
	}

	private void iconButton(Canvas c, int accent, String id, int x, int y, String sprite, String tip, Runnable action, float in) {
		if (in <= 0.01f) {
			return;
		}
		float alpha = c.alpha();
		c.setAlpha(alpha * in);
		y += Math.round((1f - in) * 6f);
		boolean on = active(id, x, y, x + 20, y + 20);
		float hv = smooth("b:" + id, on ? 1f : 0f, 18f);
		frame(c, accent, x, y, 20, 20, hv);
		if (!c.vanillaSprite(sprite, x + 3, y + 3, 15, 15, 0xFFFFFFFF)) {
			c.icon(id.equals("language") ? "compass" : "eye", x + 5, y + 5, 0xFFE0E0E0);
		}
		c.setAlpha(alpha);
		if (on) {
			tooltip = tip;
		}
		hits.add(new Hit(id, x, y, x + 20, y + 20, action, true));
	}

	/** The button body: a dark outline, smoked glass with a lit top edge, white edge and song color on hover. */
	private static void frame(Canvas c, int accent, int x, int y, int w, int h, float hv) {
		c.fill(x + 1, y + h, x + w + 1, y + h + 1, 0x30000000);
		int edge = Draw.lerpArgb(0xC0000000, 0xFFFFFFFF, hv);
		c.fill(x, y, x + w, y + 1, edge);
		c.fill(x, y + h - 1, x + w, y + h, edge);
		c.fill(x, y + 1, x + 1, y + h - 1, edge);
		c.fill(x + w - 1, y + 1, x + w, y + h - 1, edge);
		int topRgb = Palette.lerpRgb(0x34343C, accent & 0xFFFFFF, 0.30f * hv);
		int bottomRgb = Palette.lerpRgb(0x16161B, accent & 0xFFFFFF, 0.18f * hv);
		c.gradientV(x + 1, y + 1, x + w - 1, y + h - 1, Draw.withAlpha(topRgb, 0.74f + 0.1f * hv), Draw.withAlpha(bottomRgb, 0.82f + 0.08f * hv));
		if (h >= 6) {
			c.fill(x + 1, y + 1, x + w - 1, y + 2, Draw.withAlpha(0xFFFFFF, 0.13f + 0.1f * hv));
			c.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, 0x38000000);
		}
	}

	// ---- Corners ------------------------------------------------------------------------------------------------

	/** Top left: the player's face and name; opens skin customization. */
	private void drawProfile(Canvas c) {
		String name = menu.playerName();
		int x = 6;
		int y = 6;
		int tw = c.textWidth(name, null);
		boolean on = active("profile", x - 2, y - 2, x + 22 + tw, y + 18);
		float hv = smooth("profile", on ? 1f : 0f, 16f);
		c.fill(x - 1, y - 1, x + 17, y + 17, Draw.lerpArgb(0xA0000000, 0xFFFFFFFF, hv));
		if (!c.playerFace(x, y, 16)) {
			// A plain face where the skin can't be drawn.
			c.fill(x, y, x + 16, y + 16, 0xFF7A5539);
			c.fill(x, y, x + 16, y + 4, 0xFF3B2A1C);
			c.fill(x + 4, y + 8, x + 6, y + 10, 0xFFFFFFFF);
			c.fill(x + 10, y + 8, x + 12, y + 10, 0xFFFFFFFF);
			c.fill(x + 5, y + 8, x + 6, y + 10, 0xFF4B3A8C);
			c.fill(x + 10, y + 8, x + 11, y + 10, 0xFF4B3A8C);
		}
		c.text(name, null, x + 22, y + 4, Draw.lerpArgb(0xFFFFFFFF, HOVER_TEXT, hv), true);
		if (on) {
			tooltip = host.tr("options.skinCustomisation");
		}
		hits.add(new Hit("profile", x - 2, y - 2, x + 22 + tw, y + 18, menu::skin, true));
	}

	/** Top right: switch to the other main menu for now. */
	private void drawSwitch(Canvas c, int w, String label) {
		int tw = c.textWidth(label, null);
		int x = w - 6 - tw;
		int y = 10;
		boolean on = active("switch", x - 16, y - 4, w - 2, y + 12);
		float hv = smooth("switch", on ? 1f : 0f, 16f);
		if (on && !label.equals(switchLabel())) {
			tooltip = switchLabel();
		}
		int color = Draw.lerpArgb(0xFFC8C8C8, 0xFFFFFFFF, hv);
		c.icon("move", x - 14, y - 1, color);
		c.text(label, null, x, y, color, true);
		if (hv > 0.02f) {
			c.fill(x, y + 9, x + Math.round(tw * hv), y + 10, color);
		}
		hits.add(new Hit("switch", x - 16, y - 4, w - 2, y + 12, menu::useOtherMenu, true));
	}

	private String switchLabel() {
		return String.format(Locale.ROOT, host.tr("artlyrics.menu.use_other"), menu.otherMenuName());
	}

	/** The corner link's text: in full, just the menu's name, or nothing (an icon with a tooltip) when the logo is near. */
	private String switchLabel(Canvas c, int w, int logoY) {
		String full = switchLabel();
		if (logoY >= 24) {
			return full;
		}
		int room = w - 6 - (w / 2 + 128 + 6) - 16;
		if (c.textWidth(full, null) <= room) {
			return full;
		}
		String name = menu.otherMenuName();
		return c.textWidth(name, null) <= room ? name : "";
	}

	private void drawFooter(Canvas c, int w, int h) {
		String version = menu.versionLine();
		c.text(version, null, 2, h - 10, 0xFFFFFFFF, true);
		String credits = host.tr("title.credits");
		int cw = c.textWidth(credits, null);
		int cx = w - cw - 2;
		boolean on = inside(cx, h - 10, w, h);
		c.text(credits, null, cx, h - 10, 0xFFFFFFFF, true);
		if (on) {
			c.fill(cx, h - 1, cx + cw, h, 0xFFFFFFFF);
		}
		hits.add(new Hit("credits", cx, h - 10, w, h, menu::credits, false));
		drawClaim(c, w, h);
	}

	/**
	 * Above the version line: Artlyrics' own copyright ("Artlyrics 1.16.1 · © 2026 ArtxyLV", or just the owner when
	 * the screen is narrow). Pointing at it shows the whole notice. Mojang's line in the other corner stays as it is.
	 */
	private void drawClaim(Canvas c, int w, int h) {
		String owner = host.tr("artlyrics.copyright.owner");
		String full = "Artlyrics " + shortVersion() + " \u00b7 " + owner;
		String claim = full;
		lyricsMaxW = 400;
		if (h < 330) {
			// Here the lyrics reach down beside it: keep them clear of the corner.
			if (w - 2 * (c.textWidth(full, null) + 8) < 300) {
				claim = owner;
			}
			lyricsMaxW = w - 2 * (c.textWidth(claim, null) + 8);
		}
		int cw = c.textWidth(claim, null);
		boolean on = inside(0, h - 21, cw + 4, h - 11);
		float hv = smooth("claim", on ? 1f : 0f, 16f);
		c.text(claim, null, 2, h - 20, Draw.lerpArgb(0xFF9A9A9A, 0xFFFFFFFF, hv), true);
		if (on) {
			tooltip = host.tr("artlyrics.copyright.notice");
		}
	}

	private String shortVersion() {
		String v = host.version();
		int plus = v.indexOf('+');
		return plus > 0 ? v.substring(0, plus) : v;
	}

	// ---- Lyrics, like subtitles ---------------------------------------------------------------------------------

	private void drawLyrics(Canvas c, ArtlyricsConfig config, int w, int top, int bottom) {
		int room = bottom - top;
		int cx = w / 2;
		int maxW = Math.min(Math.min(w - 40, 400), lyricsMaxW);
		NowPlaying track = host.track();
		if (track == null) {
			item = null;
			drawIdle(c, cx, top + Math.max(0, (room - 9) / 2));
			return;
		}
		boolean hover = inside(cx - maxW / 2, top, cx + maxW / 2, bottom);
		float hv = smooth("lyrics", hover ? 1f : 0f, 10f);
		float scale = room >= 62 ? 1.5f : room >= 40 ? 1.25f : 1f;
		boolean caption = room >= 30;
		int maxRows = room >= 76 ? 2 : 1;
		int slotH = Math.round(maxRows * 10 * scale);
		boolean showNext = room >= (caption ? 13 : 0) + slotH + 4 + 9 + 8;
		int contentH = (caption ? 13 : 0) + slotH + (showNext ? 13 : 0) + 6;
		int y = top + Math.max(0, (room - contentH) / 2);
		if (caption) {
			drawCaption(c, config, track, cx, y, hv);
			y += 13;
		}
		int slotY = y;
		int nextY = slotY + slotH + 4;
		int progressY = Math.min(bottom - 1, (showNext ? nextY + 9 : slotY + slotH) + 5);

		Lyrics lyrics = host.lyrics();
		long t = host.lyricsTimeMs();
		if (lyrics == null || lyrics.lines().isEmpty()) {
			item = null;
			String status = SongCardView.status(host);
			String text = Draw.ellipsize(c, status == null ? host.tr("artlyrics.menu.no_lyrics") : status, null, maxW);
			c.text(text, null, cx - c.textWidth(text, null) / 2, slotY + (slotH - 8) / 2, GREY, true);
		} else {
			Item current = itemAt(lyrics, t);
			if (item == null || current.key != item.key) {
				oldItem = item;
				switchNanos = now;
			}
			item = current;
			float p = oldItem == null ? 1f : Easing.outCubic(Easing.clamp01((now - switchNanos) / 450_000_000f));
			if (p >= 1f) {
				oldItem = null;
			}
			List<LyricLine> lines = lyrics.lines();
			TextFont font = SongCardView.cardFont(config.font);
			int accent = config.palette().colorAt(0.5f, now / 1e9);
			// The one going away slides up and fades.
			if (oldItem != null) {
				drawItem(c, config, lines, oldItem, t, font, accent, cx, slotY - p * (slotH * 0.6f + 6), scale * (1f - 0.08f * p), 1f - p, maxW, maxRows, slotH, false);
			}
			// The new one comes up from the next line's place (when it was the next line), growing.
			boolean fromNext = oldItem != null && !item.pause && nextLine(lines, oldItem) == item.line;
			float iy = fromNext ? nextY + (slotY - nextY) * p : slotY + (1f - p) * 6f;
			float is = fromNext ? 1f + (scale - 1f) * p : scale;
			float ia = fromNext ? 0.5f + 0.5f * p : p;
			drawItem(c, config, lines, item, t, font, accent, cx, iy, is, ia, maxW, maxRows, slotH, true);
			if (showNext) {
				int next = nextLine(lines, item);
				if (next >= 0) {
					drawPlainLine(c, config, lines.get(next), font, cx, nextY + (1f - p) * 8f, 1f, 0.5f * p, maxW);
				}
			}
		}
		drawProgress(c, config, track, cx, progressY, Math.min(maxW, 180), hv);
	}

	/** What the main slot should hold at {@code t}. */
	private static Item itemAt(Lyrics lyrics, long t) {
		List<LyricLine> lines = lyrics.lines();
		int index = lyrics.lineIndexAt(t);
		if (index >= 0) {
			LyricLine line = lines.get(index);
			if (!line.isBlank() && t < Math.max(line.endMs(), line.visibleUntil())) {
				return new Item(index * 2L, index, true, false, 0f);
			}
		}
		int next = -1;
		for (int i = Math.max(0, index); i < lines.size(); i++) {
			if (!lines.get(i).isBlank() && lines.get(i).startMs() > t) {
				next = i;
				break;
			}
		}
		if (next < 0) {
			// After the last line: it stays, sung.
			int last = previous(lines, lines.size());
			return new Item(Math.max(0, last) * 2L, Math.max(0, last), last >= 0, false, 0f);
		}
		long prevEnd = 0;
		int prev = previous(lines, next);
		if (prev >= 0) {
			prevEnd = lines.get(prev).endMs();
		}
		long gap = lines.get(next).startMs() - prevEnd;
		if (gap >= 5000 && t >= prevEnd) {
			return new Item(next * 2L - 1, next, false, true, Easing.clamp01((t - prevEnd) / (float) gap));
		}
		return new Item(next * 2L, next, false, false, 0f);
	}

	private static int nextLine(List<LyricLine> lines, Item item) {
		if (item.pause) {
			return item.line;
		}
		for (int i = item.line + 1; i < lines.size(); i++) {
			if (!lines.get(i).isBlank()) {
				return i;
			}
		}
		return -1;
	}

	private static int previous(List<LyricLine> lines, int index) {
		for (int i = Math.min(index, lines.size()) - 1; i >= 0; i--) {
			if (!lines.get(i).isBlank()) {
				return i;
			}
		}
		return -1;
	}

	private void drawItem(Canvas c, ArtlyricsConfig config, List<LyricLine> lines, Item it, long t, TextFont font, int accent,
						  float cx, float y, float scale, float alpha, int maxW, int maxRows, int slotH, boolean current) {
		if (alpha <= 0.01f) {
			return;
		}
		float a = c.alpha();
		c.setAlpha(a * alpha);
		if (it.pause) {
			drawPause(c, it.progress, cx, y + slotH / 2f, scale, accent);
		} else {
			drawSungLine(c, config, lines.get(it.line), it.line, it.live, t, font, accent, cx, y, scale, maxW, maxRows, slotH, current);
		}
		c.setAlpha(a);
	}

	/** The pause between lines: three dots filling up as the next line nears, breathing. */
	private void drawPause(Canvas c, float progress, float cx, float cy, float scale, int accent) {
		float breathe = 1f + 0.12f * (float) Math.sin(now / 1e9 * 3.2) + 0.15f * menu.beat();
		float end = progress > 0.93f ? 1f - (progress - 0.93f) / 0.07f : 1f;
		float r = 2.2f * scale * breathe * (0.6f + 0.4f * end);
		float gap = 8f * scale;
		for (int k = 0; k < 3; k++) {
			float fill = Easing.clamp01(progress * 3f - k);
			int rgb = Palette.lerpRgb(0xFFFFFF, accent & 0xFFFFFF, 0.25f * fill);
			Draw.circle(c, cx + (k - 1) * gap, cy, r, Draw.withAlpha(rgb, (0.4f + 0.6f * fill) * end));
		}
	}

	/**
	 * A line centred on {@code cx}: words already sung in white, the word being sung lighting up left to right in a
	 * touch of the song's color, the rest dimmed. Long lines wrap to {@code maxRows} rows, then shrink to fit.
	 */
	private void drawSungLine(Canvas c, ArtlyricsConfig config, LyricLine line, int lineIndex, boolean live, long t, TextFont font, int accent,
							  float cx, float y, float scale, int maxW, int maxRows, int slotH, boolean current) {
		List<LyricWord> words = line.words();
		int n = words.size();
		if (n == 0) {
			return;
		}
		String[] texts = new String[n];
		int[] widths = new int[n];
		int total = 0;
		for (int i = 0; i < n; i++) {
			texts[i] = config.uppercase ? words.get(i).text().toUpperCase(Locale.ROOT) : words.get(i).text();
			widths[i] = c.textWidth(texts[i], font);
			total += widths[i];
		}
		// Rows: one if it fits, else two of about even width.
		int split = n;
		if (total > maxW / scale && maxRows > 1 && n > 1) {
			float bestW = Float.MAX_VALUE;
			int run = 0;
			for (int i = 0; i < n - 1; i++) {
				run += widths[i];
				float wMax = Math.max(run, total - run);
				if (wMax < bestW) {
					bestW = wMax;
					split = i + 1;
				}
			}
		}
		int[] rowW = new int[2];
		for (int i = 0; i < n; i++) {
			rowW[i < split ? 0 : 1] += widths[i];
		}
		int rows = split < n ? 2 : 1;
		float s = Math.min(scale, maxW / (float) Math.max(1, Math.max(rowW[0], rowW[1])));
		float blockH = rows * 10 * s;
		float top = y + Math.max(0f, (maxRows * 10 * scale - blockH) / 2f);
		int active = live ? line.wordIndexAt(t) : -1;
		int dim = 0x80FFFFFF;
		int glint = 0xFF000000 | Palette.lerpRgb(0xFFFFFF, accent & 0xFFFFFF, 0.45f);
		for (int r = 0; r < rows; r++) {
			int from = r == 0 ? 0 : split;
			int to = r == 0 ? split : n;
			float rx = cx - rowW[r] * s / 2f;
			float ry = top + r * 10 * s;
			c.push();
			c.translate(rx, ry);
			c.scale(s);
			int px = 0;
			for (int i = from; i < to; i++) {
				LyricWord word = words.get(i);
				String text = texts[i];
				if (!live) {
					c.text(text, font, px, 0, current ? 0xB0FFFFFF : dim, true);
				} else if (t >= word.endMs() || i < active) {
					c.text(text, font, px, 0, 0xFFFFFFFF, true);
				} else if (i == active && t >= word.startMs()) {
					float frac = word.endMs() > word.startMs() ? Easing.clamp01((t - word.startMs()) / (float) (word.endMs() - word.startMs())) : 1f;
					c.text(text, font, px, 0, dim, true);
					int wipe = Math.round(widths[i] * frac);
					if (wipe > 0) {
						c.clip(px, -2, px + wipe, 11);
						c.text(text, font, px, 0, glint, true);
						c.unclip();
					}
					long key = lineIndex * 1000L + i;
					if (current && key != lastWordKey && config.menuNotes && !word.trimmed().isEmpty()) {
						lastWordKey = key;
						float wx = rx + (px + widths[i] / 2f) * s;
						spawnNote(wx + (hash(i, lineIndex) - 0.5f) * widths[i] * s * 0.6f, ry - 2, ((lineIndex * 5 + i) % 24) / 24f, 30f);
					}
				} else {
					c.text(text, font, px, 0, dim, true);
				}
				px += widths[i];
			}
			c.pop();
		}
	}

	private void drawPlainLine(Canvas c, ArtlyricsConfig config, LyricLine line, TextFont font, float cx, float y, float scale, float alpha, int maxW) {
		if (alpha <= 0.01f) {
			return;
		}
		String text = config.uppercase ? line.text().toUpperCase(Locale.ROOT) : line.text();
		text = Draw.ellipsize(c, text, font, Math.round(maxW / scale));
		int tw = c.textWidth(text, font);
		float a = c.alpha();
		c.setAlpha(a * alpha);
		c.push();
		c.translate(cx - tw * scale / 2f, y);
		c.scale(scale);
		c.text(text, font, 0, 0, 0xFFFFFFFF, true);
		c.pop();
		c.setAlpha(a);
	}

	/** "Title · Artist" with a tiny cover; the media buttons show beside it while pointed at. */
	private void drawCaption(Canvas c, ArtlyricsConfig config, NowPlaying track, int cx, int y, float hv) {
		String text = track.title() == null ? "" : track.title();
		if (track.artist() != null && !track.artist().isBlank()) {
			text += "  ·  " + track.artist();
		}
		text = Draw.ellipsize(c, text, null, 260);
		int tw = c.textWidth(text, null);
		CoverImage cover = config.cardCover ? host.cover() : null;
		int coverW = cover != null ? 13 : 0;
		int x = cx - (tw + coverW) / 2;
		if (cover != null) {
			c.fill(x - 1, y - 1, x + 10, y + 10, 0x80000000);
			c.cover(cover, config.coverAnimate ? now / 1_000_000L : 0L, x, y, 9);
		}
		c.text(text, null, x + coverW, y + 1, track.playing() ? 0xFFB4B4B4 : 0xFF808080, true);
		if (config.mediaControls && hv > 0.02f) {
			float a = c.alpha();
			c.setAlpha(a * hv);
			int bx = x + coverW + tw + 10;
			mediaButton(c, "prev", bx, y - 1, MediaCommand.PREVIOUS);
			mediaButton(c, track.playing() ? "pause" : "play", bx + 13, y - 1, MediaCommand.PLAY_PAUSE);
			mediaButton(c, "next", bx + 26, y - 1, MediaCommand.NEXT);
			c.setAlpha(a);
		}
	}

	private void mediaButton(Canvas c, String icon, int x, int y, MediaCommand command) {
		boolean on = inside(x - 1, y - 1, x + 11, y + 11);
		c.icon(icon, x, y, on ? HOVER_TEXT : 0xFFD0D0D0);
		hits.add(new Hit("media:" + icon, x - 1, y - 1, x + 11, y + 11, () -> host.sendMedia(command), false));
	}

	/** A hairline of progress in the song's colors; the times show while pointed at. */
	private void drawProgress(Canvas c, ArtlyricsConfig config, NowPlaying track, int cx, int y, int w, float hv) {
		int x0 = cx - w / 2;
		int x1 = x0 + w;
		c.fill(x0, y, x1, y + 1, 0x38FFFFFF);
		long pos = host.positionMs();
		if (track.durationMs() > 0) {
			int filled = x0 + Math.round(w * Math.min(1f, pos / (float) track.durationMs()));
			Palette palette = config.palette();
			Draw.gradientH(c, x0, y, Math.max(x0 + 1, filled), y + 1, 0xE0000000 | palette.from(), 0xE0000000 | palette.to());
			c.fill(filled, y - 1, filled + 1, y + 2, 0xFFFFFFFF);
		}
		if (hv > 0.02f) {
			float a = c.alpha();
			c.setAlpha(a * hv);
			String elapsed = SongCardView.clock(pos);
			String total = track.durationMs() > 0 ? SongCardView.clock(track.durationMs()) : "-:--";
			c.text(elapsed, null, x0 - 6 - c.textWidth(elapsed, null), y - 4, 0xFFB0B0B0, true);
			c.text(total, null, x1 + 6, y - 4, 0xFFB0B0B0, true);
			c.setAlpha(a);
		}
	}

	/** Nothing playing: a quiet hint and the demo song. */
	private void drawIdle(Canvas c, int cx, int y) {
		String hint = "♪  " + host.tr("artlyrics.menu.idle");
		String sep = "   ·   ";
		String demo = host.tr("artlyrics.menu.try_demo");
		int hw = c.textWidth(hint, null);
		int sw = c.textWidth(sep, null);
		int dw = c.textWidth(demo, null);
		int x = cx - (hw + sw + dw) / 2;
		c.text(hint, null, x, y, GREY, true);
		c.text(sep, null, x + hw, y, 0xFF707070, true);
		int dx = x + hw + sw;
		boolean on = active("demo", dx - 2, y - 3, dx + dw + 2, y + 11);
		float hv = smooth("demo", on ? 1f : 0f, 16f);
		int color = Draw.lerpArgb(0xFFFFFFFF, HOVER_TEXT, hv);
		c.text(demo, null, dx, y, color, true);
		c.fill(dx, y + 9, dx + Math.round(dw * (0.35f + 0.65f * hv)), y + 10, Draw.withAlpha(color & 0xFFFFFF, 0.5f + 0.5f * hv));
		hits.add(new Hit("demo", dx - 2, y - 3, dx + dw + 2, y + 11, () -> host.setDemoActive(true), true));
	}

	// ---- Chooser ------------------------------------------------------------------------------------------------

	/** Which main menu? Two picture cards over the blurred panorama, and a "remember" box. */
	private void drawChooser(Canvas c, ArtlyricsConfig config, int w, int h, float time) {
		c.blur();
		c.fill(0, 0, w, h, 0x70000000);
		float in = Easing.outCubic(Easing.clamp01(time / 0.45f));
		float alpha = c.alpha();
		c.setAlpha(alpha * in);
		int gap = 14;
		int cw = Math.max(110, Math.min(190, (w - 40 - gap) / 2));
		int ph = Math.round(cw * 9 / 16f);
		int contentH = 16 + 8 + 9 + 14 + ph + 30 + 10 + 17 + 8 + 9;
		int y = Math.max(6, (h - contentH) / 2) + Math.round((1f - in) * 6f);

		String title = host.tr("artlyrics.menu.choose_title");
		int tw = c.textWidth(title, null);
		float ts = tw * 2 <= w - 20 ? 2f : 1f;
		c.push();
		c.translate(w / 2f - tw * ts / 2f, y);
		c.scale(ts);
		c.text(title, null, 0, 0, 0xFFFFFFFF, true);
		c.pop();
		y += Math.round(8 * ts) + 8;
		String sub = added.isEmpty() ? host.tr("artlyrics.menu.choose_sub")
				: String.format(Locale.ROOT, host.tr("artlyrics.menu.choose_new"), MenuSource.displayName(added, ""));
		sub = Draw.ellipsize(c, sub, null, w - 20);
		c.text(sub, null, (w - c.textWidth(sub, null)) / 2, y, GREY, true);
		y += 9 + 14;

		int x0 = w / 2 - cw - gap / 2;
		card(c, config, "card:artlyrics", x0, y, cw, ph, true);
		card(c, config, "card:other", x0 + cw + gap, y, cw, ph, false);
		y += ph + 30 + 10;
		checkbox(c, "remember", w / 2, y, host.tr("artlyrics.menu.remember"));
		y += 17 + 8;
		String hint = Draw.ellipsize(c, host.tr("artlyrics.menu.change_later"), null, w - 20);
		c.text(hint, null, (w - c.textWidth(hint, null)) / 2, y, 0xFF808080, true);
		c.setAlpha(alpha);
	}

	private void card(Canvas c, ArtlyricsConfig config, String id, int x, int y, int w, int ph, boolean artlyrics) {
		boolean on = active(id, x - 1, y - 1, x + w + 1, y + ph + 28);
		float hv = smooth(id, on ? 1f : 0f, 16f);
		c.fill(x - 1, y - 1, x + w + 1, y + ph + 1, Draw.lerpArgb(0xFF2A2A2A, 0xFFFFFFFF, hv));
		c.fill(x, y, x + w, y + ph, 0xFF000000);
		c.clip(x, y, x + w, y + ph);
		List<MenuSource> others = menu.otherMenus();
		MenuSource mod = others.stream().filter(s -> s.kind() == MenuSource.Kind.MOD).findFirst().orElse(null);
		if (artlyrics) {
			previewArtlyrics(c, config, x, y, w, ph);
		} else if (mod != null) {
			previewMod(c, mod, x, y, w, ph);
		} else {
			previewMinecraft(c, x, y, w, ph);
		}
		c.unclip();
		if (hv > 0.01f) {
			c.fill(x, y, x + w, y + ph, Draw.withAlpha(0xFFFFFF, 0.06f * hv));
		}
		String name = Draw.ellipsize(c, artlyrics ? "Artlyrics" : menu.otherMenuName(), null, w);
		c.text(name, null, x + (w - c.textWidth(name, null)) / 2, y + ph + 6, Draw.lerpArgb(0xFFFFFFFF, HOVER_TEXT, hv), true);
		String detail = Draw.ellipsize(c, artlyrics ? host.tr("artlyrics.menu.artlyrics_desc") : otherDetail(others), null, w);
		c.text(detail, null, x + (w - c.textWidth(detail, null)) / 2, y + ph + 17, 0xFF9A9A9A, true);
		hits.add(new Hit(id, x - 1, y - 1, x + w + 1, y + ph + 28,
				() -> menu.choose(artlyrics ? MenuChoice.ARTLYRICS : MenuChoice.OTHER, remember), true));
	}

	private String otherDetail(List<MenuSource> others) {
		List<String> parts = new ArrayList<>();
		MenuSource pack = null;
		for (MenuSource s : others) {
			if (s.kind() == MenuSource.Kind.MOD) {
				parts.add(host.tr("artlyrics.menu.kind_mod") + (s.version().isEmpty() ? "" : " " + s.version()));
			} else {
				pack = s;
			}
		}
		if (pack != null) {
			parts.add(parts.isEmpty() ? host.tr("artlyrics.menu.pack_desc") : host.tr("artlyrics.menu.kind_pack") + " " + pack.name());
		}
		return parts.isEmpty() ? host.tr("artlyrics.menu.other_desc") : String.join("  ·  ", parts);
	}

	/** The panorama's front picture, slowly panning, filling the card. */
	private void panoramaSlice(Canvas c, int x, int y, int w, int h) {
		float rw = 200f;
		float rh = rw * h / w;
		float u = 28f + 28f * (float) Math.sin(now / 1e9 * 0.12);
		if (!c.texture(PANORAMA_FACE, x, y, w, h, u, (256f - rh) / 2f, Math.round(rw), Math.round(rh), 256, 256, 0xFFFFFFFF)) {
			c.gradientV(x, y, x + w, y + h, 0xFF5D86B8, 0xFF2F4F35);
		}
	}

	private void miniLogo(Canvas c, int x, int y, int w, int h, boolean ours) {
		int lw = Math.round(w * 0.62f);
		int lh = Math.round(lw * 44 / 256f);
		int lx = x + (w - lw) / 2;
		int ly = y + Math.round(h * 0.08f);
		c.texture(LOGO, lx, ly, lw, lh, 0, 0, 256, 44, 256, 64, 0xFFFFFFFF);
		int ey = ly + lh - Math.round(lw * 7 / 256f);
		if (ours) {
			int ew = Math.round(lw * EDITION_W / 256f);
			int eh = Math.round(ew * 16f / EDITION_W);
			c.texture(EDITION, x + (w - ew) / 2, ey, ew, eh, 0, 0, EDITION_W, 16, EDITION_W, 16, 0xFFFFFFFF);
		} else {
			int ew = lw / 2;
			int eh = Math.round(ew * 14 / 128f);
			c.texture(VANILLA_EDITION, x + (w - ew) / 2, ey, ew, eh, 0, 0, 128, 14, 128, 16, 0xFFFFFFFF);
		}
		// A tiny splash at the logo's corner.
		c.push();
		c.translate(lx + lw * 0.93f, ly + lh * 0.9f);
		c.rotate(-20f);
		c.scale(Math.max(0.3f, lw / 256f) * 1.1f);
		String s = ours ? "Sing along!" : "Also try Terraria!";
		c.text(s, null, -c.textWidth(s, null) / 2, -4, 0xFFFFFF00, true);
		c.pop();
	}

	private void previewArtlyrics(Canvas c, ArtlyricsConfig config, int x, int y, int w, int h) {
		if (config.menuBackground == MenuBackground.SKY) {
			if (!c.sky(config.menuSky.ordinal(), x, y, w, h)) {
				c.gradientV(x, y, x + w, y + h, 0xFF000000 | config.menuSky.zenith, 0xFF000000 | config.menuSky.horizon);
			}
		} else {
			panoramaSlice(c, x, y, w, h);
		}
		c.gradientV(x, y + h / 2, x + w, y + h, 0x00000000, 0xB0000000);
		miniLogo(c, x, y, w, h, true);
		int accent = config.palette().colorAt(0.5f, now / 1e9);
		int bw = Math.round(w * 0.46f);
		int bh = Math.max(4, Math.round(w * 0.046f));
		int by = y + Math.round(h * 0.42f);
		for (int i = 0; i < 3; i++) {
			frame(c, accent, x + (w - bw) / 2, by + i * (bh + 2), bw, bh, i == 0 ? 1f : 0f);
		}
		// A line being sung, over and over.
		String line = host.tr("artlyrics.menu.preview_lyric");
		float s = Math.max(0.5f, Math.min(1f, w / 230f));
		int lw = c.textWidth(line, null);
		float lx = x + (w - lw * s) / 2f;
		float ly = y + h - 13 * s - 3;
		float k = (float) ((now / 1e9) % 3.2) / 2.6f;
		c.push();
		c.translate(lx, ly);
		c.scale(s);
		c.text(line, null, 0, 0, 0x80FFFFFF, true);
		int wipe = Math.round(lw * Easing.clamp01(k));
		if (wipe > 0) {
			c.clip(0, -2, wipe, 11);
			c.text(line, null, 0, 0, 0xFF000000 | Palette.lerpRgb(0xFFFFFF, accent & 0xFFFFFF, 0.3f), true);
			c.unclip();
		}
		c.pop();
		// Two notes drifting up from it.
		for (int i = 0; i < 2; i++) {
			float age = (float) (((now / 1e9) + i * 0.8) % 1.6) / 1.6f;
			int size = Math.max(3, Math.round(6 * s));
			float nx = lx + lw * s * (0.3f + 0.4f * i) + (float) Math.sin(age * 6 + i) * 2;
			float ny = ly - age * 16;
			c.texture(NOTE, Math.round(nx), Math.round(ny), size, size, 0, 0, 8, 8, 8, 8, Draw.withAlpha(noteColor(0.2f + 0.45f * i), 1f - age));
		}
	}

	private void previewMinecraft(Canvas c, int x, int y, int w, int h) {
		panoramaSlice(c, x, y, w, h);
		miniLogo(c, x, y, w, h, false);
		int bw = Math.round(w * 0.46f);
		int bh = Math.max(4, Math.round(w * 0.046f));
		int by = y + Math.round(h * 0.42f);
		int bx = x + (w - bw) / 2;
		for (int i = 0; i < 3; i++) {
			miniVanillaButton(c, bx, by + i * (bh + 2), bw, bh);
		}
		int rw = (bw - 2) / 2;
		int ry = by + 3 * (bh + 2) + 2;
		miniVanillaButton(c, bx, ry, rw, bh);
		miniVanillaButton(c, bx + rw + 2, ry, rw, bh);
	}

	private static void miniVanillaButton(Canvas c, int x, int y, int w, int h) {
		if (!c.vanillaSprite("widget/button", x, y, w, h, 0xFFFFFFFF)) {
			c.fill(x, y, x + w, y + h, 0xFF000000);
			c.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF6F6F6F);
		}
	}

	private void previewMod(Canvas c, MenuSource mod, int x, int y, int w, int h) {
		panoramaSlice(c, x, y, w, h);
		c.fill(x, y, x + w, y + h, 0x90000000);
		int size = Math.min(40, h / 2);
		int ix = x + (w - size) / 2;
		int iy = y + (h - size) / 2 - 6;
		CoverImage icon = mod.icon();
		boolean drawn = icon != null && c.cover(icon, now / 1_000_000L, ix, iy, size);
		if (!drawn) {
			c.fill(ix, iy, ix + size, iy + size, 0x40FFFFFF);
			String letter = mod.name().isEmpty() ? "?" : mod.name().substring(0, 1).toUpperCase(Locale.ROOT);
			c.push();
			c.translate(ix + size / 2f - c.textWidth(letter, null), iy + size / 2f - 8);
			c.scale(2f);
			c.text(letter, null, 0, 0, 0xFFFFFFFF, true);
			c.pop();
		}
		String name = Draw.ellipsize(c, mod.name(), null, w - 8);
		c.text(name, null, x + (w - c.textWidth(name, null)) / 2, iy + size + 5, 0xFFFFFFFF, true);
	}

	private void checkbox(Canvas c, String id, int cx, int y, String label) {
		int tw = c.textWidth(label, null);
		int total = 17 + 4 + tw;
		int x = cx - total / 2;
		boolean on = active(id, x, y, x + total, y + 17);
		String sprite = "widget/checkbox" + (remember ? "_selected" : "") + (on ? "_highlighted" : "");
		if (!c.vanillaSprite(sprite, x, y, 17, 17, 0xFFFFFFFF)) {
			c.fill(x, y, x + 17, y + 17, on ? 0xFFFFFFFF : 0xFFA0A0A0);
			c.fill(x + 1, y + 1, x + 16, y + 16, 0xFF000000);
			if (remember) {
				c.text("✔", null, x + 5, y + 5, 0xFFE0E0E0, false);
			}
		}
		c.text(label, null, x + 21, y + 5, on ? 0xFFFFFFFF : TEXT, true);
		hits.add(new Hit(id, x, y, x + total, y + 17, () -> remember = !remember, true));
	}

	// ---- Bits ---------------------------------------------------------------------------------------------------

	/** A tooltip the way Minecraft draws them: near-black with a purple edge. */
	private void drawTooltip(Canvas c, int w, int h) {
		if (tooltip == null) {
			return;
		}
		// Minecraft's tooltip: dark purple-black with a purple edge; long ones wrap.
		List<String> lines = Draw.wrap(c, tooltip, null, Math.max(80, Math.min(w - 20, 260)));
		int tw = 0;
		for (String line : lines) {
			tw = Math.max(tw, c.textWidth(line, null));
		}
		int th = lines.size() * 10 - 2;
		int x = Math.max(4, Math.min(w - tw - 6, mouseX + 12));
		int y = mouseY - 12;
		if (y + th + 6 > h) {
			// No room below: above the pointer instead, so it doesn't cover what's being pointed at.
			y = mouseY - th - 12;
		}
		y = Math.max(4, Math.min(h - th - 6, y));
		c.fill(x - 3, y - 4, x + tw + 3, y + th + 4, 0xF0100010);
		c.fill(x - 4, y - 3, x - 3, y + th + 3, 0xF0100010);
		c.fill(x + tw + 3, y - 3, x + tw + 4, y + th + 3, 0xF0100010);
		c.gradientV(x - 3, y - 3, x - 2, y + th + 3, 0x505000FF, 0x5028007F);
		c.gradientV(x + tw + 2, y - 3, x + tw + 3, y + th + 3, 0x505000FF, 0x5028007F);
		c.fill(x - 3, y - 3, x + tw + 3, y - 2, 0x505000FF);
		c.fill(x - 3, y + th + 2, x + tw + 3, y + th + 3, 0x5028007F);
		for (int i = 0; i < lines.size(); i++) {
			c.text(lines.get(i), null, x, y + i * 10, 0xFFFFFFFF, true);
		}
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
		for (int i = lastHits.size() - 1; i >= 0; i--) {
			Hit hit = lastHits.get(i);
			if (hit.contains(x, y)) {
				menu.click();
				hit.action.run();
				return true;
			}
		}
		return false;
	}

	/** Tab and the arrow keys move between buttons, Enter or Space presses one. */
	public boolean keyPressed(int key, boolean shift) {
		List<Hit> focusable = lastHits.stream().filter(Hit::focusable).toList();
		if (focusable.isEmpty()) {
			return false;
		}
		int index = -1;
		for (int i = 0; i < focusable.size(); i++) {
			if (focusable.get(i).id.equals(focus)) {
				index = i;
			}
		}
		int n = focusable.size();
		int step = switch (key) {
			case KEY_TAB -> shift ? -1 : 1;
			case KEY_DOWN, KEY_RIGHT -> 1;
			case KEY_UP, KEY_LEFT -> -1;
			default -> 0;
		};
		if (step != 0) {
			index = index < 0 ? (step > 0 ? 0 : n - 1) : (index + step + n) % n;
			Hit f = focusable.get(index);
			focus = f.id;
			// Tooltips follow the keyboard to where the focus is.
			mouseX = f.x0;
			mouseY = f.y1 + 12;
			return true;
		}
		if ((key == KEY_ENTER || key == KEY_KP_ENTER || key == KEY_SPACE) && index >= 0) {
			menu.click();
			focusable.get(index).action.run();
			return true;
		}
		return false;
	}
}
