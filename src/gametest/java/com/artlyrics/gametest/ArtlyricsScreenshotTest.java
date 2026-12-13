package com.artlyrics.gametest;

import com.artlyrics.Artlyrics;
import com.artlyrics.config.ArtlyricsConfig;
import com.artlyrics.config.Look;
import com.artlyrics.config.LyricStyle;
import com.artlyrics.render.Fonts;
import com.artlyrics.screen.ArtlyricsScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.function.Consumer;

/**
 * Opens a world at sunset, plays the built-in demo song frozen at fixed moments and screenshots each look,
 * display mode and settings page. Screenshots land in {@code build/run/clientGameTest/screenshots}.
 */
public class ArtlyricsScreenshotTest implements FabricClientGameTest {
	private static final Logger LOGGER = LoggerFactory.getLogger("Artlyrics-GameTest");
	private static volatile boolean scissorLeftOn;

	@Override
	public void runTest(ClientGameTestContext context) {
		checkFontsLoaded(context);
		if (System.getenv("ARTLYRICS_GAMETEST_QUICK") != null) {
			return; // fonts only, skip the slow world part
		}
		context.runOnClient(client -> client.options.renderDistance().set(5));
		menuShots(context);

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			try {
				// Generous timeout: CI machines and software rendering can be slow to mesh chunks.
				waitForChunks(world, 20 * 60 * 5);
			} catch (AssertionError e) {
				LOGGER.warn("Chunks still rendering after 5 minutes; taking screenshots anyway");
			}
			world.getServer().runCommand("time set 12600");
			world.getServer().runCommand("weather clear");
			// Renderers from other mods (Sodium's terrain) draw straight after the sky with whatever state is left:
			// Artlyrics must leave no scissor smaller than the picture behind, or they get cut to a rectangle. (Newer
			// Minecraft leaves one the size of the whole picture on, which cuts nothing.)
			context.runOnClient(client -> com.artlyrics.compat.Mc.onSkyStage(() -> {
				if (org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_SCISSOR_TEST)) {
					int[] box = new int[4];
					int[] view = new int[4];
					org.lwjgl.opengl.GL11.glGetIntegerv(org.lwjgl.opengl.GL11.GL_SCISSOR_BOX, box);
					org.lwjgl.opengl.GL11.glGetIntegerv(org.lwjgl.opengl.GL11.GL_VIEWPORT, view);
					if (box[0] > view[0] || box[1] > view[1] || box[0] + box[2] < view[0] + view[2] || box[1] + box[3] < view[1] + view[3]) {
						scissorLeftOn = true;
					}
				}
			}));

			// The beat held still, so the shots don't depend on timing; then once right on a drum hit.
			context.runOnClient(client -> com.artlyrics.render.Beat.fixForTests(new float[] {0f, 0f}));
			shot(context, "01-starlight", 4200, -14f, c -> c.apply(Look.STARLIGHT));
			shot(context, "02-starlight-mid-line", 2300, -14f, c -> c.apply(Look.STARLIGHT));
			context.runOnClient(client -> com.artlyrics.render.Beat.fixForTests(new float[] {1f, 1f}));
			shot(context, "02b-starlight-on-the-beat", 2300, -14f, c -> c.apply(Look.STARLIGHT));
			context.runOnClient(client -> com.artlyrics.render.Beat.fixForTests(new float[] {0f, 0f}));
			shot(context, "03-petal-rise", 9300, -14f, c -> c.apply(Look.PETAL));
			shot(context, "04-neon-bloom-arc", 13_200, -14f, c -> {
				c.apply(Look.NEON);
				c.arc = true;
			});
			shot(context, "05-notebook-typewriter", 17_400, -14f, c -> c.apply(Look.NOTEBOOK));
			shot(context, "06-hover-sweep", 21_000, 4f, c -> {
				c.apply(Look.CAMPFIRE);
				c.displayMode = ArtlyricsConfig.DisplayMode.HOVER;
				c.animation = ArtlyricsConfig.Animation.SWEEP;
			});
			shot(context, "07-spotlight-ballroom", 24_600, -14f, c -> {
				c.apply(Look.BALLROOM);
				c.animation = ArtlyricsConfig.Animation.SPOTLIGHT;
			});

			world.getServer().runCommand("time set 18000");
			shot(context, "08-night-custom-colors-card-top-right", 28_800, -14f, c -> {
				c.apply(Look.TIDE);
				c.style = LyricStyle.CUSTOM;
				c.cardCorner = ArtlyricsConfig.CardCorner.TOP_RIGHT;
			});

			shot(context, "08b-hover-sweep-next-line-preview", 9_800, 4f, c -> {
				c.apply(Look.STARLIGHT);
				c.displayMode = ArtlyricsConfig.DisplayMode.HOVER;
				c.animation = ArtlyricsConfig.Animation.SWEEP;
				c.nextLinePreview = true;
			});
			context.runOnClient(client -> Artlyrics.get().config().nextLinePreview = false);

			// The demo song has an animated cover: it must have loaded, and the big cover option shows it larger.
			context.waitFor(client -> Artlyrics.get().covers().current() != null, 20 * 10);
			context.runOnClient(client -> {
				if (!Artlyrics.get().covers().current().animated()) {
					throw new AssertionError("The demo cover should be animated");
				}
			});
			shot(context, "08c-big-animated-cover", 13_200, -14f, c -> {
				c.apply(Look.NEON);
				c.cardBigCover = true;
			});
			context.waitTicks(7);
			context.takeScreenshot("08d-big-animated-cover-later-frame");
			context.runOnClient(client -> Artlyrics.get().config().cardBigCover = false);
			// The player card with its record and bars, under a nebula sky.
			shot(context, "08i-player-card-nebula", 13_200, -26f, c -> {
				c.apply(Look.STARLIGHT);
				c.cardStyle = ArtlyricsConfig.CardStyle.PLAYER;
				c.sky = com.artlyrics.sky.SkyTheme.NEBULA;
			});
			// Playing: the record slides out and the bars move.
			context.runOnClient(client -> Artlyrics.get().tracker().seekDemo(13_200, false));
			context.waitTicks(30);
			context.takeScreenshot("08i-player-card-playing");
			shot(context, "08j-player-card-bottom-right", 4_200, -14f, c -> {
				c.apply(Look.PETAL);
				c.cardStyle = ArtlyricsConfig.CardStyle.PLAYER;
				c.cardCorner = ArtlyricsConfig.CardCorner.BOTTOM_RIGHT;
			});

			// Animated skies (drawn by the GPU), facing each sky's main object.
			String[][] skies = {{"MILKY_WAY", "160", "26"}, {"RINGED_PLANET", "160", "34"}, {"SPIRAL_GALAXY", "205", "40"},
					{"AURORA", "185", "24"}, {"ECLIPSE", "180", "32"}, {"BLACK_HOLE", "200", "32"}, {"NEBULA", "140", "36"},
					{"TWIN_MOONS", "128", "28"}, {"MOON_HALO", "165", "30"}, {"METEOR_SHOWER", "40", "34"}, {"COMET", "244", "24"},
					{"LIGHT_PILLARS", "10", "14"}, {"STAR_RIFT", "90", "35"}, {"SKY_LANTERNS", "300", "22"},
					{"SAKURA_DUSK", "250", "18"}, {"GOLDEN_HOUR", "270", "10"}, {"VIOLET_CLOUDS", "30", "26"}, {"SYNTH_SUNSET", "180", "14"}};
			for (String[] skyShot : skies) {
				com.artlyrics.sky.SkyTheme theme = com.artlyrics.sky.SkyTheme.valueOf(skyShot[0]);
				float yaw = Float.parseFloat(skyShot[1]);
				float pitch = -Math.max(6f, Float.parseFloat(skyShot[2]) - 12f);
				shot(context, "07s-sky-" + skyShot[0].toLowerCase(java.util.Locale.ROOT), 4_200, pitch, c -> {
					c.apply(Look.STARLIGHT);
					c.sky = theme;
					c.enabled = false;
				}, yaw);
			}
			// Daytime with a night sky: it should meet the horizon smoothly.
			world.getServer().runCommand("time set 6000");
			shot(context, "07t-sky-aurora-daytime-horizon", 4_200, -8f, c -> {
				c.apply(Look.STARLIGHT);
				c.sky = com.artlyrics.sky.SkyTheme.AURORA;
			}, 185f);
			world.getServer().runCommand("time set 18000");

			// How skywriting looks in the sky: starlight over the Milky Way, neon at a synth sunset, smoke by day.
			shot(context, "07u-look-starlight-milky-way", 4_200, -16f, c -> {
				c.apply(Look.STARLIGHT);
				c.sky = com.artlyrics.sky.SkyTheme.MILKY_WAY;
				c.skyLook = ArtlyricsConfig.SkyLook.STARLIGHT;
			}, 160f);
			shot(context, "07v-look-neon-synth", 13_200, -14f, c -> {
				c.apply(Look.NEON);
				c.sky = com.artlyrics.sky.SkyTheme.SYNTH_SUNSET;
				c.skyLook = ArtlyricsConfig.SkyLook.NEON;
			}, 180f);
			shot(context, "07w-look-clean-plain-night", 4_200, -14f, c -> {
				c.apply(Look.STARLIGHT);
				c.skyLook = ArtlyricsConfig.SkyLook.CLEAN;
			});
			// Violet clouds with the Daydream look and the Mini card at the top.
			shot(context, "07z-daydream-violet-clouds-mini", 4_200, -20f, c -> {
				c.apply(Look.DAYDREAM);
				c.sky = com.artlyrics.sky.SkyTheme.VIOLET_CLOUDS;
				c.cardStyle = ArtlyricsConfig.CardStyle.PILL;
				c.cardCorner = ArtlyricsConfig.CardCorner.TOP_CENTER;
				c.skyHeight = 14f;
			}, 30f);
			context.runOnClient(client -> Artlyrics.get().tracker().seekDemo(4_400, false));
			context.waitTicks(30);
			context.takeScreenshot("07z-daydream-violet-clouds-mini-playing");
			shot(context, "07z-expanded-card", 9_300, -14f, c -> {
				c.apply(Look.STARLIGHT);
				c.sky = com.artlyrics.sky.SkyTheme.TWIN_MOONS;
				c.cardStyle = ArtlyricsConfig.CardStyle.PLAYER;
			}, 128f);
			world.getServer().runCommand("time set 6000");
			shot(context, "07x-look-smoke-day", 4_200, -16f, c -> {
				c.apply(Look.NOTEBOOK);
				c.skyLook = ArtlyricsConfig.SkyLook.SMOKE;
			});
			shot(context, "07y-look-starlight-day", 4_200, -16f, c -> {
				c.apply(Look.STARLIGHT);
				c.skyLook = ArtlyricsConfig.SkyLook.STARLIGHT;
			});
			world.getServer().runCommand("time set 18000");

			// Holiday themes: Latvia's flag day, Christmas in hover mode, Seollal with lanterns.
			shot(context, "08e-holiday-latvia-flag-day", 4_200, -14f, c -> {
				c.apply(Look.STARLIGHT);
				c.holidayRegion = "LV";
				c.holidayPreview = "NATIONAL";
			});
			shot(context, "08f-holiday-christmas-hover", 9_300, 4f, c -> {
				c.apply(Look.STARLIGHT);
				c.displayMode = ArtlyricsConfig.DisplayMode.HOVER;
				c.holidayPreview = "CHRISTMAS";
			});
			shot(context, "08g-holiday-lunar-new-year", 13_200, -14f, c -> {
				c.apply(Look.STARLIGHT);
				c.holidayRegion = "KR";
				c.holidayPreview = "LUNAR_NEW_YEAR";
			});
			shot(context, "08h-retro-font-rainbow-hover", 21_000, 4f, c -> {
				c.apply(Look.STARLIGHT);
				c.font = ArtlyricsConfig.TextFont.RETRO;
				c.style = com.artlyrics.config.LyricStyle.RAINBOW;
				c.displayMode = ArtlyricsConfig.DisplayMode.HOVER;
				c.animation = ArtlyricsConfig.Animation.SWEEP;
				c.effectColor = ArtlyricsConfig.EffectColor.WHITE;
			});
			pvpShots(context, world);
			if (scissorLeftOn) {
				throw new AssertionError("The sky stage left a scissor smaller than the screen (other mods' terrain would be cut off)");
			}

			context.runOnClient(client -> {
				ArtlyricsConfig c = Artlyrics.get().config();
				c.effectColor = ArtlyricsConfig.EffectColor.AUTO;
				c.holidayPreview = "NATIONAL";
				c.holidayRegion = "LV";
				Artlyrics.get().settingsChanged();
			});

			context.setScreen(() -> new ArtlyricsScreen(null));
			for (int i = 0; i < com.artlyrics.ui.SettingsUi.Page.values().length; i++) {
				int page = i;
				context.runOnClient(client -> {
					if (com.artlyrics.compat.Mc.screen(client) instanceof ArtlyricsScreen screen) {
						screen.showPage(page);
					}
				});
				context.waitTicks(10);
				context.takeScreenshot("09-settings-page-" + (page + 1));
			}
			// The layout editor over the world, with every HUD piece turned on.
			context.runOnClient(client -> {
				ArtlyricsConfig c = Artlyrics.get().config();
				c.armorHud = true;
				c.statsHud = true;
				c.keysHud = true;
				c.potionHud = true;
				if (com.artlyrics.compat.Mc.screen(client) instanceof ArtlyricsScreen screen) {
					screen.openLayout();
				}
			});
			context.waitTicks(10);
			context.takeScreenshot("09z-layout-editor");
			context.setScreen(() -> new ArtlyricsScreen(null));
			context.waitTicks(5);
			// The light menu theme.
			context.runOnClient(client -> {
				Artlyrics.get().config().menuTheme = ArtlyricsConfig.MenuTheme.LIGHT;
				Artlyrics.get().config().holidayPreview = "";
				Artlyrics.get().settingsChanged();
			});
			for (int page : new int[] {0, 2}) {
				context.runOnClient(client -> {
					if (com.artlyrics.compat.Mc.screen(client) instanceof ArtlyricsScreen screen) {
						screen.showPage(page);
					}
				});
				context.waitTicks(10);
				context.takeScreenshot("10-light-theme-page-" + (page + 1));
			}
			context.runOnClient(client -> Artlyrics.get().config().menuTheme = ArtlyricsConfig.MenuTheme.DARK);
			context.setScreen(() -> null);
		}
	}

	/**
	 * The main menus: on the title screen the game first asks which menu to use; Artlyrics' menu has the sky, what's
	 * playing and its lyrics; picking the other menu leaves Minecraft's title screen in place for its mods.
	 */
	private static void menuShots(ClientGameTestContext context) {
		context.runOnClient(client -> {
			com.artlyrics.render.Beat.fixForTests(new float[] {0f, 0f}); // still, so shots don't depend on timing
			com.artlyrics.screen.MainMenus.enabledInTests = true;
			com.artlyrics.screen.MainMenus.forgetPick();
			Artlyrics.get().config().mainMenu = ArtlyricsConfig.MenuChoice.ASK;
			Artlyrics.get().config().menuSky = com.artlyrics.sky.SkyTheme.VIOLET_CLOUDS;
			Artlyrics.get().tracker().seekDemo(2_600, false);
		});
		context.setScreen(net.minecraft.client.gui.screens.TitleScreen::new);
		context.waitTicks(15);
		context.runOnClient(client -> {
			if (!(com.artlyrics.compat.Mc.screen(client) instanceof com.artlyrics.screen.ArtlyricsMenuScreen menu) || !menu.choosing()) {
				throw new AssertionError("The title screen should have become the menu question, but it's " + com.artlyrics.compat.Mc.screen(client));
			}
		});
		context.takeScreenshot("00a-menu-chooser");
		context.runOnClient(client -> com.artlyrics.screen.MainMenus.choose(ArtlyricsConfig.MenuChoice.ARTLYRICS, false));
		context.waitTicks(25);
		context.runOnClient(client -> {
			if (!(com.artlyrics.compat.Mc.screen(client) instanceof com.artlyrics.screen.ArtlyricsMenuScreen menu) || menu.choosing()) {
				throw new AssertionError("Picking Artlyrics should show its menu, but it's " + com.artlyrics.compat.Mc.screen(client));
			}
		});
		context.takeScreenshot("00b-artlyrics-menu");
		// Made your own: the logo and buttons to one side, the song's cover or soft colors behind.
		context.runOnClient(client -> {
			ArtlyricsConfig c = Artlyrics.get().config();
			c.menuLayout = ArtlyricsConfig.MenuLayout.LEFT;
			c.menuButtons = ArtlyricsConfig.MenuButtons.CLEAR;
			c.menuBackground = ArtlyricsConfig.MenuBackground.COVER;
		});
		context.waitTicks(5);
		context.takeScreenshot("00b2-artlyrics-menu-left-cover");
		context.runOnClient(client -> {
			ArtlyricsConfig c = Artlyrics.get().config();
			c.menuLayout = ArtlyricsConfig.MenuLayout.RIGHT;
			c.menuButtons = ArtlyricsConfig.MenuButtons.CLASSIC;
			c.menuBackground = ArtlyricsConfig.MenuBackground.COLORS;
			c.menuColor = ArtlyricsConfig.MenuColor.OCEAN;
			c.menuClock = true;
		});
		context.waitTicks(5);
		context.takeScreenshot("00b3-artlyrics-menu-right-colors");
		// Right on a drum hit with heavy bass: the logo bumps, the lights swell and the sides flash.
		context.runOnClient(client -> com.artlyrics.render.Beat.fixForTests(new float[] {1f, 1f}));
		context.waitTicks(3);
		context.takeScreenshot("00b4-artlyrics-menu-on-the-beat");
		context.runOnClient(client -> com.artlyrics.render.Beat.fixForTests(new float[] {0f, 0f}));
		context.runOnClient(client -> {
			ArtlyricsConfig c = Artlyrics.get().config();
			ArtlyricsConfig d = new ArtlyricsConfig();
			c.menuLayout = d.menuLayout;
			c.menuButtons = d.menuButtons;
			c.menuBackground = d.menuBackground;
			c.menuColor = d.menuColor;
			c.menuClock = d.menuClock;
		});
		context.runOnClient(client -> com.artlyrics.screen.MainMenus.choose(ArtlyricsConfig.MenuChoice.OTHER, false));
		context.waitTicks(10);
		context.runOnClient(client -> {
			if (!(com.artlyrics.compat.Mc.screen(client) instanceof net.minecraft.client.gui.screens.TitleScreen)) {
				throw new AssertionError("Picking the other menu should leave the title screen, but it's " + com.artlyrics.compat.Mc.screen(client));
			}
			com.artlyrics.screen.MainMenus.forgetPick();
			com.artlyrics.screen.MainMenus.enabledInTests = false;
		});
		context.takeScreenshot("00c-other-menu");
	}

	/** Skywriting that follows you, falling lyrics, the armor display and looks, the PvP HUD and clear view. */
	private static void pvpShots(ClientGameTestContext context, TestSingleplayerContext world) {
		world.getServer().runCommand("time set 13000");
		// Follow: the line is written straight ahead, then you turn right round; it should glide after you.
		shot(context, "11a-follow-before-turn", 4_200, -14f, c -> c.apply(Look.STARLIGHT));
		context.runOnClient(client -> {
			client.player.setYRot(120f);
			client.player.yRotO = 120f;
		});
		context.waitTicks(60);
		context.takeScreenshot("11b-follow-after-turn");

		// A hit knocks the letters out of the sky.
		shot(context, "11c-before-hit", 4_200, -14f, c -> c.apply(Look.STARLIGHT));
		context.runOnClient(client -> Artlyrics.get().combat().attacked(true, Artlyrics.get().config(), System.nanoTime()));
		context.waitTicks(7);
		context.takeScreenshot("11d-lyrics-falling");
		shot(context, "11e-hover-before-hit", 9_300, 4f, c -> {
			c.apply(Look.NEON);
			c.displayMode = ArtlyricsConfig.DisplayMode.HOVER;
		});
		context.runOnClient(client -> Artlyrics.get().combat().attacked(false, Artlyrics.get().config(), System.nanoTime()));
		context.waitTicks(9);
		context.takeScreenshot("11f-hover-lyrics-falling");

		// Gear and effects for the HUD.
		world.getServer().runCommand("item replace entity @p armor.head with minecraft:netherite_helmet[minecraft:damage=60]");
		world.getServer().runCommand("item replace entity @p armor.chest with minecraft:netherite_chestplate[minecraft:damage=400,minecraft:trim={material:\"minecraft:amethyst\",pattern:\"minecraft:silence\"}]");
		world.getServer().runCommand("item replace entity @p armor.legs with minecraft:diamond_leggings[minecraft:damage=150]");
		world.getServer().runCommand("item replace entity @p armor.feet with minecraft:diamond_boots[minecraft:damage=380]");
		world.getServer().runCommand("item replace entity @p weapon.mainhand with minecraft:netherite_sword[minecraft:damage=500]");
		world.getServer().runCommand("item replace entity @p weapon.offhand with minecraft:totem_of_undying");
		// (Hiding an effect's particles also hides its icon, so these show their particles.)
		world.getServer().runCommand("effect give @p minecraft:speed 120 1");
		world.getServer().runCommand("effect give @p minecraft:strength 30 0");
		world.getServer().runCommand("effect give @p minecraft:fire_resistance 9 0");
		context.waitTicks(10);
		for (ArtlyricsConfig.ArmorHudStyle style : ArtlyricsConfig.ArmorHudStyle.values()) {
			shot(context, "12-armor-hud-" + style.name().toLowerCase(java.util.Locale.ROOT), 4_200, -14f, c -> {
				c.apply(Look.STARLIGHT);
				c.armorHud = true;
				c.armorStyle = style;
				c.statsHud = true;
				c.keysHud = true;
				c.potionHud = true;
			});
		}

		// Armor looks, seen from the front.
		context.runOnClient(client -> client.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT));
		shot(context, "13a-armor-plain", 4_200, 10f, c -> c.apply(Look.STARLIGHT));
		shot(context, "13b-armor-amethyst-glow", 4_200, 10f, c -> {
			c.apply(Look.STARLIGHT);
			c.armorTint = ArtlyricsConfig.ArmorTint.AMETHYST;
			c.armorGlow = true;
		});
		shot(context, "13c-armor-ember-shimmer", 4_200, 10f, c -> {
			c.apply(Look.STARLIGHT);
			c.armorTint = ArtlyricsConfig.ArmorTint.EMBER;
			c.armorShimmer = true;
		});
		context.runOnClient(client -> client.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON));

		// Clear view: a smaller totem in the hand, lower fire and a smaller totem pop.
		shot(context, "14a-totem-in-hand-normal", 4_200, -14f, c -> c.apply(Look.STARLIGHT));
		shot(context, "14b-totem-in-hand-small", 4_200, -14f, c -> {
			c.apply(Look.STARLIGHT);
			c.shieldSize = 0.5f;
		});
		world.getServer().runCommand("effect give @p minecraft:fire_resistance 60 0 true");
		world.getServer().runOnServer(server -> server.getPlayerList().getPlayers().get(0).setRemainingFireTicks(600));
		shot(context, "14c-fire-normal", 4_200, -14f, c -> c.apply(Look.STARLIGHT));
		shot(context, "14d-fire-lowered", 4_200, -14f, c -> {
			c.apply(Look.STARLIGHT);
			c.fireLower = 1f;
		});
		world.getServer().runOnServer(server -> server.getPlayerList().getPlayers().get(0).setRemainingFireTicks(0));
		context.runOnClient(client -> {
			Artlyrics.get().config().totemSize = 0.4f;
			client.gameRenderer.displayItemActivation(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.TOTEM_OF_UNDYING));
		});
		context.waitTicks(12);
		context.takeScreenshot("14e-totem-pop-small");

		// The new song cards and sky looks.
		int i = 0;
		for (ArtlyricsConfig.CardStyle style : new ArtlyricsConfig.CardStyle[] {ArtlyricsConfig.CardStyle.TAPE,
				ArtlyricsConfig.CardStyle.POLAROID, ArtlyricsConfig.CardStyle.NEON, ArtlyricsConfig.CardStyle.WAVE}) {
			Look look = new Look[] {Look.BONFIRE, Look.FROSTBITE, Look.NORTHERN, Look.GLITCH}[i++];
			shot(context, "16-" + style.name().toLowerCase(java.util.Locale.ROOT) + "-card-" + look.name().toLowerCase(java.util.Locale.ROOT),
					4_200, -14f, c -> {
						c.apply(look);
						c.cardStyle = style;
					});
		}

		// Countdown dots in the demo's instrumental break, the song pop-up and the screen glow.
		shot(context, "17a-countdown-sky", 36_800, -14f, c -> c.apply(Look.STARLIGHT));
		shot(context, "17b-countdown-hover", 35_900, 4f, c -> {
			c.apply(Look.NEON);
			c.displayMode = ArtlyricsConfig.DisplayMode.HOVER;
		});
		// The glow only shows while music plays.
		context.runOnClient(client -> {
			ArtlyricsConfig c = Artlyrics.get().config();
			c.apply(Look.NORTHERN);
			c.ambientGlow = true;
			c.ambientStrength = 1f;
			Artlyrics.get().settingsChanged();
			Artlyrics.get().tracker().seekDemo(8_400, false);
		});
		context.waitTicks(20);
		context.takeScreenshot("17c-screen-glow");
		context.runOnClient(client -> {
			Artlyrics.get().config().ambientGlow = false;
			com.artlyrics.render.ExtrasHud.INSTANCE.showToastAgain();
		});
		context.waitTicks(12);
		context.takeScreenshot("17d-song-pop-up");

		// Fight mode: the lyrics move up and fade, the sky dims.
		shot(context, "15a-fight-mode", 4_200, -14f, c -> {
			c.apply(Look.STARLIGHT);
			c.sky = com.artlyrics.sky.SkyTheme.AURORA;
			c.fightMode = true;
		});
		context.runOnClient(client -> Artlyrics.get().combat().hurt(Artlyrics.get().config(), System.nanoTime()));
		context.waitTicks(20);
		context.takeScreenshot("15b-fight-mode-in-fight");
		// The FPS boost turns Minecraft's particles, shadows and clouds down, and puts them back after.
		Object[] before = new Object[3];
		context.runOnClient(client -> {
			before[0] = client.options.particles().get();
			before[1] = client.options.entityShadows().get();
			before[2] = client.options.cloudStatus().get();
			Artlyrics.get().config().fpsBoost = ArtlyricsConfig.Boost.ALWAYS;
		});
		context.waitTicks(3);
		context.runOnClient(client -> {
			if (client.options.particles().get() != net.minecraft.server.level.ParticleStatus.MINIMAL
					|| client.options.entityShadows().get() || client.options.cloudStatus().get() != net.minecraft.client.CloudStatus.OFF) {
				throw new AssertionError("The FPS boost didn't turn particles, shadows and clouds down");
			}
			Artlyrics.get().config().fpsBoost = ArtlyricsConfig.Boost.OFF;
		});
		context.waitTicks(3);
		context.runOnClient(client -> {
			if (client.options.particles().get() != before[0] || !client.options.entityShadows().get().equals(before[1])
					|| client.options.cloudStatus().get() != before[2]) {
				throw new AssertionError("The FPS boost didn't put the settings back");
			}
		});

		world.getServer().runCommand("clear @p");
		world.getServer().runCommand("effect clear @p");
		world.getServer().runCommand("time set 18000");
	}

	/** Every bundled font must have loaded: text in it measures differently from Minecraft's default font. */
	private static void checkFontsLoaded(ClientGameTestContext context) {
		// Wait for resources to finish loading: until then every glyph is the 6px "missing" box ("iiii" = 24).
		context.waitFor(client -> com.artlyrics.compat.Mc.gameOverlay(client) == null && client.font.width("iiii") < 24, 20 * 120);
		context.runOnClient(client -> {
			// Texts with a "%s" gap must come back as they are, for the menu to fill in (not "Format error").
			String raw = Artlyrics.get().uiHost(() -> { }).tr("artlyrics.updates.available");
			if (!raw.equals("Version %s is available")) {
				throw new AssertionError("Menu text came back as: " + raw);
			}
			String sample = "The quick brown fox jumps over the lazy dog";
			int vanilla = client.font.width(sample);
			for (ArtlyricsConfig.TextFont font : ArtlyricsConfig.TextFont.values()) {
				if (font.bundled == null) {
					continue;
				}
				int world = client.font.width(Component.literal(sample).withStyle(Style.EMPTY.withFont(Fonts.world(font))));
				int ui = client.font.width(Component.literal(sample).withStyle(Fonts.uiStyle(font)));
				LOGGER.info("Font {}: world width {}, menu width {}, Minecraft font {}", font, world, ui, vanilla);
				if (world == vanilla || ui == vanilla) {
					throw new AssertionError("Bundled font " + font + " didn't load (same width as the default font)");
				}
			}
		});
	}

	/** Waits for the world's chunks to show (the test API moved this between Minecraft versions). */
	private static void waitForChunks(TestSingleplayerContext world, int ticks) {
		try {
			java.lang.reflect.Method get;
			try {
				get = TestSingleplayerContext.class.getMethod("getClientWorld");
			} catch (NoSuchMethodException e) {
				get = TestSingleplayerContext.class.getMethod("getConnection");
			}
			Object target = get.invoke(world);
			java.lang.reflect.Method wait = get.getReturnType().getMethod("waitForChunksRender", int.class);
			wait.invoke(target, ticks);
		} catch (java.lang.reflect.InvocationTargetException e) {
			if (e.getCause() instanceof AssertionError error) {
				throw error;
			}
			throw new RuntimeException(e.getCause());
		} catch (ReflectiveOperationException e) {
			throw new RuntimeException(e);
		}
	}

	private static void shot(ClientGameTestContext context, String name, long songMs, float pitch, Consumer<ArtlyricsConfig> setup) {
		shot(context, name, songMs, pitch, setup, 0f);
	}

	private static void shot(ClientGameTestContext context, String name, long songMs, float pitch, Consumer<ArtlyricsConfig> setup, float yaw) {
		context.runOnClient(client -> {
			Artlyrics mod = Artlyrics.get();
			ArtlyricsConfig c = mod.config();
			ArtlyricsConfig defaults = new ArtlyricsConfig();
			c.enabled = true;
			c.displayMode = defaults.displayMode;
			c.cardCorner = defaults.cardCorner;
			c.arc = defaults.arc;
			// Holiday themes off unless a shot asks for one, so screenshots don't depend on today's date.
			c.holidays = com.artlyrics.holiday.HolidayFinder.Mode.OFF;
			c.holidayPreview = "";
			c.holidayRegion = "auto";
			c.sky = com.artlyrics.sky.SkyTheme.NONE;
			c.cardStyle = defaults.cardStyle;
			c.skyLook = defaults.skyLook;
			c.uppercase = defaults.uppercase;
			c.skyHeight = defaults.skyHeight;
			c.armorHud = false;
			c.statsHud = false;
			c.keysHud = false;
			c.potionHud = false;
			c.armorTint = defaults.armorTint;
			c.armorGlow = false;
			c.armorShimmer = false;
			c.armorMusic = false;
			c.fightMode = false;
			c.fireLower = 0f;
			c.shieldSize = 1f;
			c.totemSize = 1f;
			c.ambientGlow = false;
			setup.accept(c);
			mod.settingsChanged();

			client.player.setYRot(yaw);
			client.player.yRotO = yaw;
			client.player.setXRot(pitch);
			client.player.xRotO = pitch;
			mod.tracker().seekDemo(songMs, true);
		});
		// Let the previous line leave and the new one finish animating in.
		context.waitTicks(30);
		context.takeScreenshot(name);
	}
}
