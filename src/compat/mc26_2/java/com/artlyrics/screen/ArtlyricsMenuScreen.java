package com.artlyrics.screen;

import com.artlyrics.Artlyrics;
import com.artlyrics.compat.Mc;
import com.artlyrics.config.ArtlyricsConfig.MenuChoice;
import com.artlyrics.ui.GuiCanvas;
import com.artlyrics.ui.MainMenuUi;
import com.mojang.realmsclient.RealmsMainScreen;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.SafetyScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Artlyrics' main menu (see {@link MainMenuUi}), shown instead of Minecraft's title screen when it's picked; with
 * {@code choosing} it first asks which main menu to use.
 */
public final class ArtlyricsMenuScreen extends Screen implements MainMenuUi.MenuHost {
	private final MainMenuUi ui;

	public ArtlyricsMenuScreen(boolean choosing) {
		super(Component.translatable("narrator.screen.title"));
		this.ui = new MainMenuUi(Artlyrics.get().uiHost(() -> { }), this, choosing);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		ui.render(new GuiCanvas(graphics, font), mouseX, mouseY, System.nanoTime());
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		// The menu draws its own sky.
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		return ui.mouseClicked(event.x(), event.y(), event.button()) || super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean shouldCloseOnEsc() {
		return false;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** Whether this is the "which menu?" question (the screenshot test checks). */
	public boolean choosing() {
		return ui.choosing();
	}

	@Override
	public void singleplayer() {
		Mc.setScreen(minecraft, new SelectWorldScreen(this));
	}

	@Override
	public void multiplayer() {
		Mc.setScreen(minecraft, minecraft.options.skipMultiplayerWarning ? new JoinMultiplayerScreen(this) : new SafetyScreen(this));
	}

	@Override
	public void realms() {
		Mc.setScreen(minecraft, new RealmsMainScreen(this));
	}

	@Override
	public void options() {
		Mc.setScreen(minecraft, Mc.optionsScreen(minecraft, this));
	}

	@Override
	public void artlyrics() {
		Mc.setScreen(minecraft, new ArtlyricsScreen(this));
	}

	@Override
	public void quit() {
		minecraft.stop();
	}

	@Override
	public boolean hasMods() {
		return FabricLoader.getInstance().isModLoaded("modmenu");
	}

	@Override
	public void mods() {
		try {
			// Mod Menu's list, without needing Mod Menu to be installed.
			Screen mods = (Screen) Class.forName("com.terraformersmc.modmenu.gui.ModsScreen").getConstructor(Screen.class).newInstance(this);
			Mc.setScreen(minecraft, mods);
		} catch (ReflectiveOperationException | LinkageError e) {
			// Mod Menu changed: nothing to open.
		}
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
	public void choose(MenuChoice choice, boolean remember) {
		MainMenus.choose(choice, remember);
	}

	@Override
	public String gameVersion() {
		return FabricLoader.getInstance().getModContainer("minecraft").map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("");
	}

	@Override
	public float beat() {
		return com.artlyrics.render.Beat.pulse();
	}
}
