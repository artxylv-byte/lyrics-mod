package com.artlyrics.screen;

import com.artlyrics.Artlyrics;
import com.artlyrics.compat.Mc;
import com.artlyrics.config.ArtlyricsConfig;
import com.artlyrics.config.ArtlyricsConfig.MenuChoice;
import com.artlyrics.ui.MenuSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Which main menu the game shows: its own (as other mods like Toad's Visuals make it) or Artlyrics'. Every time
 * Minecraft is about to show its title screen, a small hook in each version's compat code asks {@link #replace}.
 * Choosing the other menu just lets the title screen through, so whatever mod draws it does so as usual. When a
 * menu mod or a resource pack with its own title screen turns up after the choice was remembered, it asks again.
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
		List<MenuSource> sources = MenuSources.refresh();
		MenuChoice choice = picked != null ? picked : mod.config().mainMenu;
		List<MenuSource> added = List.of();
		if (picked == null && choice != MenuChoice.ASK) {
			// A menu mod or pack was added since the choice was remembered: ask again.
			added = MenuSource.unseen(sources, mod.config().menuSourcesSeen);
			if (!added.isEmpty()) {
				choice = MenuChoice.ASK;
			}
		}
		return switch (choice) {
			case OTHER -> screen;
			case ARTLYRICS -> new ArtlyricsMenuScreen(false, List.of());
			case ASK -> new ArtlyricsMenuScreen(true, added);
		};
	}

	/** Picks a menu for now and, with {@code remember}, for every start; then shows it. */
	public static void choose(MenuChoice choice, boolean remember) {
		picked = choice;
		Artlyrics mod = Artlyrics.get();
		if (remember && mod != null) {
			mod.config().mainMenu = choice;
			mod.config().menuSourcesSeen = MenuSource.signature(MenuSources.current());
			mod.config().save();
		}
		Minecraft mc = Minecraft.getInstance();
		Mc.setScreen(mc, choice == MenuChoice.ARTLYRICS ? new ArtlyricsMenuScreen(false, List.of()) : new TitleScreen());
	}

	/** Forgets what was picked this time, so the setting decides again (after it's changed in the settings). */
	public static void forgetPick() {
		picked = null;
	}

	/** The other menu's name: the menu mod's (Toad's Visuals, ...), else the resource pack's, else Minecraft's. */
	public static String otherMenuName() {
		Artlyrics mod = Artlyrics.get();
		String minecraft = mod == null ? "Minecraft" : mod.uiHost(() -> { }).tr("artlyrics.main_menu.minecraft");
		return MenuSource.displayName(MenuSources.current(), minecraft);
	}

	public static ArtlyricsConfig.MenuChoice current(ArtlyricsConfig config) {
		return picked != null ? picked : config.mainMenu;
	}
}
