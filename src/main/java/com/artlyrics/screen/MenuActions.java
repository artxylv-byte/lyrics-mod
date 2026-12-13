package com.artlyrics.screen;

import com.artlyrics.compat.Mc;
import com.artlyrics.config.ArtlyricsConfig.MenuChoice;
import com.artlyrics.ui.MainMenuUi;
import com.artlyrics.ui.MenuSource;
import com.mojang.realmsclient.RealmsMainScreen;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.CreditsAndAttributionScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.SafetyScreen;
import net.minecraft.client.gui.screens.options.AccessibilityOptionsScreen;
import net.minecraft.client.gui.screens.options.LanguageSelectScreen;
import net.minecraft.client.gui.screens.options.SkinCustomizationScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;

/** What the buttons on Artlyrics' main menu do: the same screens Minecraft's title screen opens. */
final class MenuActions implements MainMenuUi.MenuHost {
	private final Screen screen;

	MenuActions(Screen screen) {
		this.screen = screen;
	}

	private static Minecraft mc() {
		return Minecraft.getInstance();
	}

	@Override
	public void singleplayer() {
		Mc.setScreen(mc(), new SelectWorldScreen(screen));
	}

	@Override
	public void multiplayer() {
		Minecraft mc = mc();
		Mc.setScreen(mc, mc.options.skipMultiplayerWarning ? new JoinMultiplayerScreen(screen) : new SafetyScreen(screen));
	}

	@Override
	public void realms() {
		Mc.setScreen(mc(), new RealmsMainScreen(screen));
	}

	@Override
	public void options() {
		Mc.setScreen(mc(), Mc.optionsScreen(mc(), screen));
	}

	@Override
	public void artlyrics() {
		Mc.setScreen(mc(), new ArtlyricsScreen(screen));
	}

	@Override
	public void quit() {
		mc().stop();
	}

	@Override
	public boolean hasMods() {
		return FabricLoader.getInstance().isModLoaded("modmenu");
	}

	@Override
	public void mods() {
		try {
			// Mod Menu's list, without needing Mod Menu to be installed.
			Screen mods = (Screen) Class.forName("com.terraformersmc.modmenu.gui.ModsScreen").getConstructor(Screen.class).newInstance(screen);
			Mc.setScreen(mc(), mods);
		} catch (ReflectiveOperationException | LinkageError e) {
			// Mod Menu changed: nothing to open.
		}
	}

	@Override
	public void language() {
		Minecraft mc = mc();
		Mc.setScreen(mc, new LanguageSelectScreen(screen, mc.options, mc.getLanguageManager()));
	}

	@Override
	public void accessibility() {
		Mc.setScreen(mc(), new AccessibilityOptionsScreen(screen, mc().options));
	}

	@Override
	public void skin() {
		Mc.setScreen(mc(), new SkinCustomizationScreen(screen, mc().options));
	}

	@Override
	public void credits() {
		Mc.setScreen(mc(), new CreditsAndAttributionScreen(screen));
	}

	@Override
	public void useOtherMenu() {
		MainMenus.choose(MenuChoice.OTHER, false);
	}

	@Override
	public String otherMenuName() {
		return MainMenus.otherMenuName();
	}

	@Override
	public List<MenuSource> otherMenus() {
		return MenuSources.current();
	}

	@Override
	public void choose(MenuChoice choice, boolean remember) {
		MainMenus.choose(choice, remember);
	}

	@Override
	public String versionLine() {
		return Mc.versionLine(mc());
	}

	@Override
	public String playerName() {
		return mc().getUser().getName();
	}

	@Override
	public @Nullable String splash() {
		Minecraft mc = mc();
		if (mc.options.hideSplashTexts().get()) {
			return null;
		}
		Object splash = Mc.splash(mc);
		String text = splash == null ? null : splashText(splash);
		return text == null ? "" : text;
	}

	/** The words of Minecraft's splash (its renderer keeps them to itself). */
	private static @Nullable String splashText(Object splash) {
		for (Field f : splash.getClass().getDeclaredFields()) {
			if (Modifier.isStatic(f.getModifiers())) {
				continue;
			}
			try {
				f.setAccessible(true);
				Object v = f.get(splash);
				if (v instanceof Component c) {
					return c.getString();
				}
				if (v instanceof String s) {
					return s;
				}
			} catch (ReflectiveOperationException | RuntimeException e) {
				return null;
			}
		}
		return null;
	}

	@Override
	public void click() {
		mc().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
	}

	@Override
	public float beat() {
		com.artlyrics.config.ArtlyricsConfig config = com.artlyrics.Artlyrics.get().config();
		return config.beatMenu ? com.artlyrics.render.Beat.kick() * config.beatStrength : 0f;
	}

	@Override
	public float bass() {
		com.artlyrics.config.ArtlyricsConfig config = com.artlyrics.Artlyrics.get().config();
		return config.beatMenu ? com.artlyrics.render.Beat.bass() * config.beatStrength : 0f;
	}
}
