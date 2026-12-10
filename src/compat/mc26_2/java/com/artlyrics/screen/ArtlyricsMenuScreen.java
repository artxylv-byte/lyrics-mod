package com.artlyrics.screen;

import com.artlyrics.Artlyrics;
import com.artlyrics.ui.GuiCanvas;
import com.artlyrics.ui.MainMenuUi;
import com.artlyrics.ui.MenuSource;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * Artlyrics' main menu (see {@link MainMenuUi}), shown instead of Minecraft's title screen when it's picked; with
 * {@code choosing} it first asks which main menu to use ({@code added}: the menus that are new since last time).
 */
public final class ArtlyricsMenuScreen extends Screen {
	private final MainMenuUi ui;

	public ArtlyricsMenuScreen(boolean choosing, List<MenuSource> added) {
		super(Component.translatable("narrator.screen.title"));
		this.ui = new MainMenuUi(Artlyrics.get().uiHost(() -> { }), new MenuActions(this), choosing, added);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		ui.render(new GuiCanvas(graphics, font), mouseX, mouseY, System.nanoTime());
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		// The menu draws its own panorama.
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		return ui.mouseClicked(event.x(), event.y(), event.button()) || super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		return ui.keyPressed(event.key(), event.hasShiftDown()) || super.keyPressed(event);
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
}
