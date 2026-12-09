package com.artlyrics.screen;

import com.artlyrics.Artlyrics;
import com.artlyrics.compat.Mc;
import com.artlyrics.config.ArtlyricsConfig;
import com.artlyrics.config.ArtlyricsConfig.MenuChoice;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import org.jetbrains.annotations.Nullable;

/**
 * Which main menu the game shows: its own (as other mods like Toad's Visuals make it) or Artlyrics'. Every time
 * Minecraft is about to show its title screen, a small hook in each version's compat code asks {@link #replace}.
 * Choosing the other menu just lets the title screen through, so whatever mod draws it does so as usual.
 */
public final class MainMenus {
	/** What was picked since the game started (null: nothing yet). */
	private static @Nullable MenuChoice picked;
	/** The automated client test keeps Minecraft's menu unless it asks for this. */
	public static volatile boolean enabledInTests;

	private MainMenus() {
	}

	/** The screen to show instead of {@code screen}: Artlyrics' menu or the chooser for the title screen. */
	public static @Nullable Screen replace(@Nullable Screen screen) {
		if (!(screen instanceof TitleScreen)) {
			return screen;
		}
		Artlyrics mod = Artlyrics.get();
		if (mod == null || (System.getProperty("fabric.client.gametest") != null && !enabledInTests)) {
			return screen;
		}
		MenuChoice choice = picked != null ? picked : mod.config().mainMenu;
		return switch (choice) {
			case OTHER -> screen;
			case ARTLYRICS -> new ArtlyricsMenuScreen(false);
			case ASK -> new ArtlyricsMenuScreen(true);
		};
	}

	/** Picks a menu for now and, with {@code remember}, for every start; then shows it. */
	public static void choose(MenuChoice choice, boolean remember) {
		picked = choice;
		Artlyrics mod = Artlyrics.get();
		if (remember && mod != null) {
			mod.config().mainMenu = choice;
			mod.config().save();
		}
		Minecraft mc = Minecraft.getInstance();
		Mc.setScreen(mc, choice == MenuChoice.ARTLYRICS ? new ArtlyricsMenuScreen(false) : new TitleScreen());
	}

	/** Forgets what was picked this time, so the setting decides again (after it's changed in the settings). */
	public static void forgetPick() {
		picked = null;
	}

	/** The other menu's name: Toad's Visuals when it's installed, otherwise Minecraft's. */
	public static String otherMenuName() {
		if (FabricLoader.getInstance().isModLoaded("toadsvisuals")) {
			return "Toad's Visuals";
		}
		Artlyrics mod = Artlyrics.get();
		return mod == null ? "Minecraft" : mod.uiHost(() -> { }).tr("artlyrics.main_menu.minecraft");
	}

	public static ArtlyricsConfig.MenuChoice current(ArtlyricsConfig config) {
		return picked != null ? picked : config.mainMenu;
	}
}
