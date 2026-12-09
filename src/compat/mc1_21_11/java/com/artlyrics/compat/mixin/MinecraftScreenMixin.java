package com.artlyrics.compat.mixin;

import com.artlyrics.screen.MainMenus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Minecraft 1.21.11: the main menu choice. Right before a screen is put up, Artlyrics may swap Minecraft's title screen for
 * its own menu (or the question which to use); see {@link MainMenus}.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftScreenMixin {
	/** A title screen asked for directly. */
	@ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
	private Screen artlyrics$mainMenu(Screen screen) {
		return MainMenus.replace(screen);
	}

	/** The title screen Minecraft makes itself when asked for no screen with no world loaded. */
	@ModifyVariable(method = "setScreen", at = @At("STORE"), argsOnly = true)
	private Screen artlyrics$mainMenuMade(Screen screen) {
		return MainMenus.replace(screen);
	}
}
