package com.artlyrics.compat.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Reads the field of view Minecraft draws the world with, which it keeps to itself in this version. */
@Mixin(GameRenderer.class)
public interface GameRendererAccessor {
	@Invoker("getFov")
	float artlyrics$getFov(Camera camera, float partialTick, boolean useFovSetting);
}
