package com.artlyrics.compat.mixin;

import com.artlyrics.pvp.PvpTweaks;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Minecraft 26.2: "clear view". Lowers the fire drawn over the screen and shrinks the totem that pops up. */
@Mixin(ScreenEffectRenderer.class)
public abstract class ScreenEffectRendererMixin {
	@Inject(method = "submitFire", at = @At("HEAD"))
	private static void artlyrics$lowerFire(PoseStack poseStack, SubmitNodeCollector collector, TextureAtlasSprite sprite, CallbackInfo ci) {
		poseStack.pushPose();
		poseStack.translate(0f, -PvpTweaks.fireOffset(), 0f);
	}

	@Inject(method = "submitFire", at = @At("RETURN"))
	private static void artlyrics$fireDone(PoseStack poseStack, SubmitNodeCollector collector, TextureAtlasSprite sprite, CallbackInfo ci) {
		poseStack.popPose();
	}

	@ModifyConstant(method = "renderItemActivationAnimation", constant = @Constant(floatValue = 0.8F))
	private float artlyrics$totemSize(float scale) {
		return scale * PvpTweaks.totemScale();
	}
}
