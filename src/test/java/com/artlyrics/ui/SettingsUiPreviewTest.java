package com.artlyrics.ui;

import com.artlyrics.config.ArtlyricsConfig;
import com.artlyrics.config.Look;
import com.artlyrics.config.LyricStyle;
import com.artlyrics.lyrics.LrcParser;
import com.artlyrics.lyrics.Lyrics;
import com.artlyrics.lyrics.LyricsManager;
import com.artlyrics.nowplaying.NowPlaying;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Renders every settings page and the song card to PNG files with {@link JavaCanvas}, so the UI can be looked at
 * without starting Minecraft. Run with {@code ./gradlew test -Dartlyrics.uiPreview=true}; images go to
 * {@code build/ui-preview}.
 */
@EnabledIfSystemProperty(named = "artlyrics.uiPreview", matches = "true")
class SettingsUiPreviewTest {
	private static final Path OUT = Path.of("build", "ui-preview");
	private static final int W = 480;
	private static final int H = 270;
	private static final int SCALE = 3;

	@Test
	void renderPages() throws Exception {
		for (SettingsUi.Page page : SettingsUi.Page.values()) {
			FakeHost host = new FakeHost();
			render(host, page, 0, "page-" + (page.ordinal() + 1) + "-" + page.name().toLowerCase(), W, H);
		}
		// The Look page scrolled down, with the custom palette editor open.
		FakeHost custom = new FakeHost();
		custom.config.style = LyricStyle.CUSTOM;
		render(custom, SettingsUi.Page.LOOK, 260, "page-3-look-scrolled", W, H);
		render(custom, SettingsUi.Page.LOOK, 600, "page-3-look-bottom", W, H);
		// Light and glass menu themes.
		FakeHost light = new FakeHost();
		light.config.menuTheme = com.artlyrics.config.ArtlyricsConfig.MenuTheme.LIGHT;
		render(light, SettingsUi.Page.LOOK, 0, "theme-light-look", W, H);
		FakeHost sakura = new FakeHost();
		sakura.config.menuTheme = com.artlyrics.config.ArtlyricsConfig.MenuTheme.SAKURA;
		render(sakura, SettingsUi.Page.NOW_PLAYING, 0, "theme-sakura-now-playing", W, H);
		render(new FakeHost(), SettingsUi.Page.LOOK, 330, "page-3-look-fonts", W, H);
		com.artlyrics.ui.Theme.apply(com.artlyrics.config.ArtlyricsConfig.MenuTheme.DARK);
		// Media controls on.
		FakeHost controls = new FakeHost();
		controls.config.mediaControls = true;
		render(controls, SettingsUi.Page.NOW_PLAYING, 0, "now-playing-controls", W, H);
		render(controls, SettingsUi.Page.MUSIC, 0, "music-controls", W, H);
		// The Music page scrolled to the lyrics sources and updates.
		render(new FakeHost(), SettingsUi.Page.MUSIC, 600, "page-7-music-bottom", W, H);
		render(new FakeHost(), SettingsUi.Page.SOURCES, 0, "page-8-sources", W, H);
		// Small screens (GUI scale 4 on a 1366x768 display) get the compact sidebar.
		render(new FakeHost(), SettingsUi.Page.NOW_PLAYING, 0, "compact-now-playing", 341, 192);
		// Nothing playing.
		FakeHost idle = new FakeHost();
		idle.track = null;
		idle.problem = "Install 'playerctl' so Artlyrics can see what's playing";
		render(idle, SettingsUi.Page.NOW_PLAYING, 0, "idle-now-playing", W, H);
	}

	@Test
	void renderSongCards() throws Exception {
		for (Look look : new Look[] {Look.STARLIGHT, Look.CAMPFIRE, Look.NOTEBOOK}) {
			FakeHost host = new FakeHost();
			host.config.apply(look);
			JavaCanvas canvas = new JavaCanvas(W, H, SCALE);
			canvas.paintBackdrop();
			SongCardView view = new SongCardView();
			long t = 1_000_000_000L;
			// Let the fade-in finish on scratch canvases, then draw the final frame.
			for (int i = 0; i < 30; i++) {
				view.drawHud(i == 29 ? canvas : new JavaCanvas(W, H, 1), host, t + i * 50_000_000L);
			}
			canvas.save(OUT.resolve("card-" + look.name().toLowerCase() + ".png"));
		}
		for (Look look : new Look[] {Look.STARLIGHT, Look.NOTEBOOK}) {
			FakeHost host = new FakeHost();
			host.config.apply(look);
			host.config.cardStyle = com.artlyrics.config.ArtlyricsConfig.CardStyle.PLAYER;
			JavaCanvas canvas = new JavaCanvas(W, H, SCALE);
			canvas.paintBackdrop();
			SongCardView view = new SongCardView();
			long t = 1_000_000_000L;
			for (int i = 0; i < 30; i++) {
				view.drawHud(i == 29 ? canvas : new JavaCanvas(W, H, 1), host, t + i * 50_000_000L);
			}
			canvas.save(OUT.resolve("card-player-" + look.name().toLowerCase() + ".png"));
		}
	}

	@Test
	void renderEveryCardStyleAndThePvpHud() throws Exception {
		for (com.artlyrics.config.ArtlyricsConfig.CardStyle style : com.artlyrics.config.ArtlyricsConfig.CardStyle.values()) {
			FakeHost host = new FakeHost();
			host.config.apply(Look.STARLIGHT);
			host.config.cardStyle = style;
			host.config.cardCorner = com.artlyrics.config.ArtlyricsConfig.CardCorner.TOP_LEFT;
			JavaCanvas canvas = new JavaCanvas(W, H, SCALE);
			canvas.paintBackdrop();
			SongCardView view = new SongCardView();
			long t = 1_000_000_000L;
			for (int i = 0; i < 30; i++) {
				view.drawHud(i == 29 ? canvas : new JavaCanvas(W, H, 1), host, t + i * 50_000_000L);
			}
			canvas.save(OUT.resolve("style-" + style.name().toLowerCase() + ".png"));
		}
		for (com.artlyrics.config.ArtlyricsConfig.ArmorHudStyle style : com.artlyrics.config.ArtlyricsConfig.ArmorHudStyle.values()) {
			FakeHost host = new FakeHost();
			host.config.armorHud = true;
			host.config.armorStyle = style;
			host.config.statsHud = true;
			host.config.keysHud = true;
			host.config.potionHud = true;
			JavaCanvas canvas = new JavaCanvas(W, H, SCALE);
			canvas.paintBackdrop();
			new PvpHudView().drawHud(canvas, host.config, HudData.sample(1_000_000_000L, id -> null), 1_000_000_000L);
			canvas.save(OUT.resolve("pvp-hud-" + style.name().toLowerCase() + ".png"));
		}
		FakeHost glow = new FakeHost();
		glow.config.ambientGlow = true;
		glow.config.ambientStrength = 1f;
		JavaCanvas extras = new JavaCanvas(W, H, SCALE);
		extras.paintBackdrop();
		ExtrasView extrasView = new ExtrasView();
		for (int i = 0; i < 20; i++) {
			extrasView.drawHud(i == 19 ? extras : new JavaCanvas(W, H, 1), glow, i % 6 == 0 ? 1f : 0.2f, 1_000_000_000L + i * 50_000_000L);
		}
		extras.save(OUT.resolve("extras-pop-up-and-glow.png"));

		FakeHost all = new FakeHost();
		all.config.armorHud = true;
		all.config.statsHud = true;
		all.config.keysHud = true;
		all.config.potionHud = true;
		SettingsUi layout = new SettingsUi(all);
		layout.openLayout();
		JavaCanvas shot = new JavaCanvas(W, H, SCALE);
		shot.paintBackdrop();
		layout.render(new JavaCanvas(W, H, 1), -1, -1, 1_000_000_000L);
		layout.render(shot, -1, -1, 1_500_000_000L);
		shot.save(OUT.resolve("layout-editor-hud.png"));
		for (SettingsUi.Page page : new SettingsUi.Page[] {SettingsUi.Page.FIGHTS, SettingsUi.Page.PVP_HUD, SettingsUi.Page.ARMOR,
				SettingsUi.Page.BOOST, SettingsUi.Page.CLEAR_VIEW}) {
			render(new FakeHost(), page, 0, "page-" + page.name().toLowerCase(), W, H);
		}
	}

	/** A menu host that does nothing, with Toad's Visuals and a resource pack as the other menus. */
	static MainMenuUi.MenuHost previewMenu(java.util.List<MenuSource> others) {
		return new MainMenuUi.MenuHost() {
			public void singleplayer() { }
			public void multiplayer() { }
			public void realms() { }
			public void options() { }
			public void artlyrics() { }
			public void quit() { }
			public boolean hasMods() { return true; }
			public void mods() { }
			public void language() { }
			public void accessibility() { }
			public void skin() { }
			public void credits() { }
			public void useOtherMenu() { }
			public String otherMenuName() { return MenuSource.displayName(others, "Minecraft"); }
			public java.util.List<MenuSource> otherMenus() { return others; }
			public void choose(com.artlyrics.config.ArtlyricsConfig.MenuChoice choice, boolean remember) { }
			public String versionLine() { return "Minecraft 1.21.11/Fabric (Modded)"; }
			public String playerName() { return "Steve"; }
			public String splash() { return "Also try Terraria!"; }
			public float beat() { return 0.4f; }
			public float bass() { return 0.6f; }
		};
	}

	/** Plays the menu for {@code seconds} at 30 frames a second from {@code startMs} into the song, saving the last frame. */
	static void playMenu(FakeHost host, MainMenuUi ui, int w, int h, int mouseX, int mouseY, long startMs, float seconds, Path file) throws Exception {
		int frames = Math.round(seconds * 30);
		long t0 = 1_000_000_000L;
		for (int i = 0; i <= frames; i++) {
			long nanos = t0 + i * 33_333_333L;
			host.timeMs = startMs + (nanos - t0) / 1_000_000L;
			boolean last = i == frames;
			JavaCanvas canvas = new JavaCanvas(w, h, last ? SCALE : 1);
			ui.render(canvas, mouseX, mouseY, nanos);
			if (last) {
				canvas.save(file);
			}
		}
	}

	@Test
	void renderMainMenuAndChooser() throws Exception {
		MainMenuUi.skipIntro();
		MenuSource toads = new MenuSource(MenuSource.Kind.MOD, "mod:toadsvisuals", "Toad's Visuals", "3.0.0", null);
		MenuSource pack = new MenuSource(MenuSource.Kind.PACK, "pack:file/Faithful 32x.zip", "Faithful 32x", "", null);
		int[][] sizes = {{640, 360}, {W, H}, {427, 240}};
		for (int[] size : sizes) {
			FakeHost host = new FakeHost();
			host.config.mediaControls = true;
			// Mid-line, a little after the song started: words lighting up, a note or two in the air.
			playMenu(host, new MainMenuUi(host, previewMenu(java.util.List.of(toads)), false, java.util.List.of()),
					size[0], size[1], -1, -1, 6_200, 1.2f, OUT.resolve("main-menu-" + size[0] + ".png"));
			FakeHost chooser = new FakeHost();
			playMenu(chooser, new MainMenuUi(chooser, previewMenu(java.util.List.of(toads)), true, java.util.List.of()),
					size[0], size[1], size[0] / 2 - 60, size[1] / 2, 2_000, 0.8f, OUT.resolve("main-menu-" + size[0] + "-chooser.png"));
		}
		// Hovering a button, nothing playing.
		FakeHost idle = new FakeHost();
		idle.track = null;
		playMenu(idle, new MainMenuUi(idle, previewMenu(java.util.List.of()), false, java.util.List.of()),
				W, H, W / 2, 140, 0, 0.8f, OUT.resolve("main-menu-idle.png"));
		// A pack only, and something new since last time.
		FakeHost again = new FakeHost();
		playMenu(again, new MainMenuUi(again, previewMenu(java.util.List.of(pack)), true, java.util.List.of(pack)),
				W, H, -1, -1, 2_000, 0.8f, OUT.resolve("main-menu-chooser-new-pack.png"));
		// During the instrumental before the first line.
		FakeHost pause = new FakeHost();
		playMenu(pause, new MainMenuUi(pause, previewMenu(java.util.List.of(toads)), false, java.util.List.of()),
				640, 360, -1, -1, 33_000, 1.6f, OUT.resolve("main-menu-pause.png"));
		// Pointing at the copyright line in the bottom left: the whole notice.
		for (int[] size : new int[][] {{640, 360}, {427, 240}}) {
			FakeHost owner = new FakeHost();
			playMenu(owner, new MainMenuUi(owner, previewMenu(java.util.List.of(toads)), false, java.util.List.of()),
					size[0], size[1], 14, size[1] - 16, 6_200, 0.8f, OUT.resolve("main-menu-copyright-" + size[0] + ".png"));
		}
		render(new FakeHost(), SettingsUi.Page.MAIN_MENU, 0, "page-main-menu", W, H);
		render(new FakeHost(), SettingsUi.Page.MAIN_MENU, 0, "page-main-menu-427", 427, 240);
		render(new FakeHost(), SettingsUi.Page.LYRICS, 2000, "page-lyrics-beat", W, H);
		render(new FakeHost(), SettingsUi.Page.MAIN_MENU, 260, "page-main-menu-2", W, H);
		render(new FakeHost(), SettingsUi.Page.MAIN_MENU, 560, "page-main-menu-3", W, H);
		FakeHost tuned = new FakeHost();
		tuned.config.menuLayout = com.artlyrics.config.ArtlyricsConfig.MenuLayout.LEFT;
		tuned.config.menuButtons = com.artlyrics.config.ArtlyricsConfig.MenuButtons.CLEAR;
		tuned.config.menuBackground = com.artlyrics.config.ArtlyricsConfig.MenuBackground.COVER;
		render(tuned, SettingsUi.Page.MAIN_MENU, 0, "page-main-menu-tuned", W, H);
	}

	/** Frames of the menu moving with a 120 BPM beat, for an animation: build/ui-preview/beat/frame-NN.png. */
	@Test
	void renderMenuOnTheBeat() throws Exception {
		MainMenuUi.skipIntro();
		MenuSource toads = new MenuSource(MenuSource.Kind.MOD, "mod:toadsvisuals", "Toad's Visuals", "3.0.0", null);
		FakeHost host = new FakeHost();
		host.config.menuBackground = com.artlyrics.config.ArtlyricsConfig.MenuBackground.COLORS;
		host.config.menuColor = com.artlyrics.config.ArtlyricsConfig.MenuColor.AMETHYST;
		long t0 = 1_000_000_000L;
		long[] clock = {t0};
		MainMenuUi.MenuHost base = previewMenu(java.util.List.of(toads));
		// A kick every half second, the bass swelling with it.
		java.util.function.DoubleUnaryOperator sinceBeat = t -> ((t - 0.25) % 0.5 + 0.5) % 0.5;
		MainMenuUi.MenuHost beating = (MainMenuUi.MenuHost) java.lang.reflect.Proxy.newProxyInstance(
				MainMenuUi.MenuHost.class.getClassLoader(), new Class<?>[] {MainMenuUi.MenuHost.class}, (proxy, method, args) -> {
					double t = (clock[0] - t0) / 1e9;
					return switch (method.getName()) {
						case "beat" -> (float) Math.exp(-sinceBeat.applyAsDouble(t) / 0.16);
						case "bass" -> (float) (0.2 + 0.7 * Math.exp(-sinceBeat.applyAsDouble(t) / 0.25));
						default -> method.invoke(base, args);
					};
				});
		MainMenuUi ui = new MainMenuUi(host, beating, false, java.util.List.of());
		Path dir = OUT.resolve("beat");
		java.nio.file.Files.createDirectories(dir);
		// Settle in for a second, then keep 2 seconds at 30 frames a second.
		for (int i = 0; i < 90; i++) {
			clock[0] = t0 + i * 33_333_333L;
			host.timeMs = 6_000 + (clock[0] - t0) / 1_000_000L;
			boolean save = i >= 30;
			JavaCanvas canvas = new JavaCanvas(640, 360, save ? 2 : 1);
			ui.render(canvas, -1, -1, clock[0]);
			if (save) {
				canvas.save(dir.resolve(String.format(java.util.Locale.ROOT, "frame-%02d.png", i - 30)));
			}
		}
	}

	/** The menu's looks: layouts, button styles, backgrounds and colors. */
	@Test
	void renderMenuLooks() throws Exception {
		MainMenuUi.skipIntro();
		MenuSource toads = new MenuSource(MenuSource.Kind.MOD, "mod:toadsvisuals", "Toad's Visuals", "3.0.0", null);
		record Look(String name, java.util.function.Consumer<com.artlyrics.config.ArtlyricsConfig> set) { }
		java.util.List<Look> looks = java.util.List.of(
				new Look("left-clear-cover", c -> {
					c.menuLayout = com.artlyrics.config.ArtlyricsConfig.MenuLayout.LEFT;
					c.menuButtons = com.artlyrics.config.ArtlyricsConfig.MenuButtons.CLEAR;
					c.menuBackground = com.artlyrics.config.ArtlyricsConfig.MenuBackground.COVER;
				}),
				new Look("right-classic-colors", c -> {
					c.menuLayout = com.artlyrics.config.ArtlyricsConfig.MenuLayout.RIGHT;
					c.menuButtons = com.artlyrics.config.ArtlyricsConfig.MenuButtons.CLASSIC;
					c.menuBackground = com.artlyrics.config.ArtlyricsConfig.MenuBackground.COLORS;
					c.menuColor = com.artlyrics.config.ArtlyricsConfig.MenuColor.EMBER;
					c.menuClock = true;
				}),
				new Look("center-sky-amethyst", c -> {
					c.menuBackground = com.artlyrics.config.ArtlyricsConfig.MenuBackground.SKY;
					c.menuColor = com.artlyrics.config.ArtlyricsConfig.MenuColor.AMETHYST;
					c.menuBadge = com.artlyrics.config.ArtlyricsConfig.MenuBadge.JAVA;
					c.menuLyricSize = com.artlyrics.config.ArtlyricsConfig.MenuLyricSize.LARGE;
					c.menuClock = true;
				}),
				new Look("center-minimal", c -> {
					c.menuLyrics = false;
					c.menuProfile = false;
					c.menuSwitchLink = false;
					c.menuSplash = com.artlyrics.config.ArtlyricsConfig.MenuSplash.OFF;
					c.menuBadge = com.artlyrics.config.ArtlyricsConfig.MenuBadge.NONE;
					c.menuRealms = false;
					c.menuDim = 0.5f;
				}));
		for (Look look : looks) {
			for (int[] size : new int[][] {{640, 360}, {427, 240}}) {
				FakeHost host = new FakeHost();
				look.set().accept(host.config);
				// Pointing at Multiplayer, to show the buttons' hover.
				int bx = switch (host.config.menuLayout) {
					case LEFT -> Math.max(10, Math.round(size[0] * 0.045f)) + 128;
					case RIGHT -> size[0] - Math.max(10, Math.round(size[0] * 0.045f)) - 128;
					default -> size[0] / 2;
				};
				playMenu(host, new MainMenuUi(host, previewMenu(java.util.List.of(toads)), false, java.util.List.of()),
						size[0], size[1], bx, size[1] == 360 ? 172 : 104, 6_200, 1.2f, OUT.resolve("menu-look-" + look.name() + "-" + size[0] + ".png"));
			}
		}
	}

	@Test
	void renderMiniAndExpandedCards() throws Exception {
		for (com.artlyrics.config.ArtlyricsConfig.CardStyle style : new com.artlyrics.config.ArtlyricsConfig.CardStyle[] {
				com.artlyrics.config.ArtlyricsConfig.CardStyle.PILL, com.artlyrics.config.ArtlyricsConfig.CardStyle.PLAYER}) {
			FakeHost host = new FakeHost();
			host.config.apply(Look.DAYDREAM);
			host.config.cardStyle = style;
			host.config.cardCorner = com.artlyrics.config.ArtlyricsConfig.CardCorner.TOP_CENTER;
			JavaCanvas canvas = new JavaCanvas(W, H, SCALE);
			canvas.paintBackdrop();
			SongCardView view = new SongCardView();
			long t = 1_000_000_000L;
			for (int i = 0; i < 30; i++) {
				view.drawHud(i == 29 ? canvas : new JavaCanvas(W, H, 1), host, t + i * 50_000_000L);
			}
			canvas.save(OUT.resolve("card-" + style.name().toLowerCase() + "-daydream.png"));
		}
		FakeHost mini = new FakeHost();
		mini.config.cardStyle = com.artlyrics.config.ArtlyricsConfig.CardStyle.PILL;
		render(mini, SettingsUi.Page.CARD, 0, "card-page-mini", W, H);
		render(new FakeHost(), SettingsUi.Page.LOOK, 0, "look-page-daydream", W, H);
	}

	@Test
	void renderSkiesAndPlayerCardPages() throws Exception {
		FakeHost skies = new FakeHost();
		skies.config.sky = com.artlyrics.sky.SkyTheme.AURORA;
		render(skies, SettingsUi.Page.SKIES, 0, "skies-aurora", W, H);
		render(skies, SettingsUi.Page.SKIES, 400, "skies-options", W, H);
		render(skies, SettingsUi.Page.HOME, 0, "home-aurora", W, H);
		FakeHost player = new FakeHost();
		player.config.cardStyle = com.artlyrics.config.ArtlyricsConfig.CardStyle.PLAYER;
		render(player, SettingsUi.Page.CARD, 0, "card-page-player", W, H);
		render(new FakeHost(), SettingsUi.Page.HOME, 0, "home-compact", 341, 192);
	}

	@Test
	void clickingNavigationAndControlsWorks() {
		FakeHost host = new FakeHost();
		SettingsUi ui = new SettingsUi(host);
		JavaCanvas canvas = new JavaCanvas(W, H, 1);
		// Past the opening animation, so the panel is in its final place.
		ui.render(canvas, -1, -1, 1_000_000_000L);
		ui.render(canvas, -1, -1, 1_500_000_000L);
		// Click the "Look" item in the sidebar (it lists the pages of the selected tab).
		int panelW = Math.min(480, W - 16);
		int panelH = Math.min(300, H - 16);
		int panelX = (W - panelW) / 2;
		int panelY = (H - panelH) / 2;
		java.util.List<SettingsUi.Page> pages = SettingsUi.pagesIn(SettingsUi.Tab.LYRICS);
		int navTop = panelY + SettingsUi.BAR_H + 8;
		int step = Math.max(14, Math.min(20, (panelY + panelH - 30 - navTop) / pages.size()));
		ui.mouseClicked(panelX + 30, navTop + pages.indexOf(SettingsUi.Page.LOOK) * step + 5, 0);
		assertEquals(SettingsUi.Page.LOOK, ui.page());
		// Click the master switch: lyrics turn off.
		ui.render(canvas, -1, -1, 2_000_000_000L);
		int switchX = panelX + panelW - 12 - 11;
		ui.mouseClicked(switchX, panelY + SettingsUi.BAR_H + 9 + 2 + 6, 0);
		assertEquals(false, host.config.enabled);
		// The PvP and Extras tabs in the top bar switch to their first page; Lyrics goes back to the last page there.
		ui.render(canvas, -1, -1, 2_500_000_000L);
		int side = panelW < 380 ? 30 : 112;
		int lyricsTabW = Math.max(58, canvas.textWidth("LYRICS", com.artlyrics.config.ArtlyricsConfig.TextFont.SOFT) + 22);
		int pvpTabW = Math.max(58, canvas.textWidth("PVP", com.artlyrics.config.ArtlyricsConfig.TextFont.SOFT) + 22);
		int pvpX = panelX + side + 8 + lyricsTabW + 2 + 10;
		ui.mouseClicked(pvpX, panelY + 10, 0);
		assertEquals(SettingsUi.Page.FIGHTS, ui.page());
		ui.render(canvas, -1, -1, 2_700_000_000L);
		int extrasX = panelX + side + 8 + lyricsTabW + 2 + pvpTabW + 2 + 10;
		ui.mouseClicked(extrasX, panelY + 10, 0);
		assertEquals(SettingsUi.Page.SKIES, ui.page());
		ui.render(canvas, -1, -1, 3_000_000_000L);
		ui.mouseClicked(panelX + side + 8 + 10, panelY + 10, 0);
		assertEquals(SettingsUi.Page.LOOK, ui.page());
	}

	@Test
	void layoutEditorMovesTheCard() throws Exception {
		FakeHost host = new FakeHost();
		SettingsUi ui = new SettingsUi(host);
		JavaCanvas canvas = new JavaCanvas(W, H, 1);
		ui.render(canvas, -1, -1, 1_000_000_000L);
		ui.openLayout();
		assertEquals(true, SongCardView.hudHidden);
		ui.render(canvas, -1, -1, 1_100_000_000L);
		// The card starts in the top-left corner: drag it to the middle of the screen.
		ui.mouseClicked(20, 20, 0);
		ui.mouseDragged(W / 2.0, H / 2.0);
		ui.mouseReleased();
		assertEquals(com.artlyrics.config.ArtlyricsConfig.CardCorner.CUSTOM, host.config.cardCorner);
		assertEquals((W / 2.0 - 14) / (W - SongCardView.WIDTH), host.config.cardX, 0.02, "cardX");
		// Scrolling over it makes it bigger.
		ui.render(canvas, W / 2, H / 2, 1_200_000_000L);
		ui.mouseScrolled(W / 2.0 + 5, H / 2.0 + 5, 2);
		assertEquals(1.1f, host.config.cardScale, 0.001f);
		// Drag the hover lyrics (around the crosshair) up and to the right.
		ui.render(canvas, -1, -1, 1_300_000_000L);
		float before = host.config.hoverRaise;
		ui.mouseClicked(W / 2.0, H / 2.0 - 30, 0);
		ui.mouseDragged(W / 2.0 + 60, H / 2.0 - 70);
		ui.mouseReleased();
		assertEquals(true, host.config.hoverSide > 5f, "hoverSide " + host.config.hoverSide);
		assertEquals(true, host.config.hoverRaise > before, "hoverRaise " + host.config.hoverRaise);
		// Saved image of the editor.
		JavaCanvas shot = new JavaCanvas(W, H, SCALE);
		shot.paintBackdrop();
		ui.render(shot, W / 2, H / 2, 1_400_000_000L);
		shot.save(OUT.resolve("layout-editor.png"));
		ui.onClosed();
		assertEquals(false, SongCardView.hudHidden);
	}

	private static void render(FakeHost host, SettingsUi.Page page, int scroll, String name, int w, int h) throws Exception {
		JavaCanvas canvas = new JavaCanvas(w, h, SCALE);
		canvas.paintBackdrop();
		SettingsUi ui = new SettingsUi(host);
		ui.setPage(page);
		long t = 1_000_000_000L;
		// Let open, page and scroll animations settle.
		for (int i = 0; i < 40; i++) {
			if (i == 1 && scroll > 0) {
				int panelX = (w - Math.min(470, w - 16)) / 2;
				ui.mouseScrolled(panelX + 200, h / 2.0, -scroll / 26.0);
			}
			JavaCanvas frame = i == 39 ? canvas : new JavaCanvas(w, h, 1);
			ui.render(frame, -1, -1, t + i * 50_000_000L);
		}
		canvas.save(OUT.resolve(name + ".png"));
	}

	/** A pretend mod: plays the demo lyrics at a fixed moment, translations from en_us.json. */
	static final class FakeHost implements UiHost {
		final ArtlyricsConfig config = new ArtlyricsConfig();
		@Nullable NowPlaying track = new NowPlaying("Spotify", "Written in the Sky", "Artlyrics Demo", "", 32_000, 2_600, true, 0);
		@Nullable String problem;
		boolean demo;
		final Lyrics lyrics;
		private final Map<String, String> lang = new HashMap<>();

		FakeHost() {
			try (InputStream in = FakeHost.class.getResourceAsStream("/artlyrics/demo.lrc")) {
				lyrics = LrcParser.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8), 32_000, "demo");
			} catch (Exception e) {
				throw new IllegalStateException(e);
			}
			try (InputStream in = FakeHost.class.getResourceAsStream("/assets/artlyrics/lang/en_us.json")) {
				JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
				for (Map.Entry<String, JsonElement> e : o.entrySet()) {
					lang.put(e.getKey(), e.getValue().getAsString());
				}
			} catch (Exception e) {
				throw new IllegalStateException(e);
			}
			// The few of Minecraft's own strings the main menu shows, so previews read like the game.
			lang.put("menu.singleplayer", "Singleplayer");
			lang.put("menu.multiplayer", "Multiplayer");
			lang.put("menu.online", "Minecraft Realms");
			lang.put("menu.options", "Options...");
			lang.put("menu.quit", "Quit Game");
			lang.put("title.credits", "Copyright Mojang AB. Do not distribute!");
			lang.put("options.language", "Language...");
			lang.put("options.accessibility", "Accessibility Settings...");
			lang.put("options.skinCustomisation", "Skin Customization...");
		}

		@Override
		public ArtlyricsConfig config() {
			return config;
		}

		@Override
		public void settingsChanged() {
		}

		@Override
		public @Nullable NowPlaying track() {
			return track;
		}

		long timeMs = 2_600;

		@Override
		public long positionMs() {
			return timeMs;
		}

		@Override
		public long lyricsTimeMs() {
			return timeMs + config().offsetMs;
		}

		@Override
		public int songOffsetMs() {
			return 0;
		}

		@Override
		public void resetSongOffset() {
		}

		@Override
		public void openLyricsFolder() {
		}

		@Override
		public String lyricsDetail() {
			return "LRCLIB";
		}

		boolean withCover = true;
		final com.artlyrics.update.Updater updater = new com.artlyrics.update.Updater("1.5.0+mc1.21.11", null, "o/r",
				java.util.List.of("main"), "preview");

		@Override
		public com.artlyrics.update.Updater updater() {
			return updater;
		}

		final com.artlyrics.spotify.SpotifyAccount spotify = new com.artlyrics.spotify.SpotifyAccount(
				java.nio.file.Path.of("build/ui-preview-spotify.json"), url -> { });

		@Override
		public com.artlyrics.spotify.SpotifyAccount spotify() {
			return spotify;
		}

		@Override
		public com.artlyrics.cover.CoverImage cover() {
			return withCover ? SettingsUi.sampleCover() : null;
		}

		@Override
		public @Nullable Lyrics lyrics() {
			return track == null ? null : lyrics;
		}

		@Override
		public LyricsManager.State lyricsState() {
			return track == null ? LyricsManager.State.IDLE : LyricsManager.State.FOUND;
		}

		@Override
		public @Nullable String problem() {
			return problem;
		}

		@Override
		public boolean demoActive() {
			return demo;
		}

		@Override
		public void setDemoActive(boolean active) {
			demo = active;
		}

		@Override
		public void refreshLyrics() {
		}

		@Override
		public String version() {
			return "1.18.0";
		}

		@Override
		public String playerName() {
			return "Steve";
		}

		@Override
		public String versionLine() {
			return "Minecraft 1.21.11/Fabric (Modded)";
		}

		@Override
		public boolean hasModMenu() {
			return true;
		}

		@Override
		public float beatKick() {
			return 0.7f;
		}

		@Override
		public float beatBass() {
			return 0.6f;
		}

		@Override
		public float[] beatMeter() {
			return new float[] {0.7f, 0.6f};
		}

		@Override
		public String beatSource() {
			return "heard";
		}

		@Override
		public String tr(String key) {
			return lang.getOrDefault(key, key);
		}

		@Override
		public void close() {
		}
	}
}
