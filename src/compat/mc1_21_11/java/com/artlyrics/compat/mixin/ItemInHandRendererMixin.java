package com.artlyrics.compat.mixin;

import com.artlyrics.pvp.PvpTweaks;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Minecraft 1.21.11: "clear view". A smaller shield and totem in your hand, so they cover less of the screen. */
@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererMixin {
	@Inject(method = "renderItem", at = @At("HEAD"))
	private void artlyrics$smaller(LivingEntity entity, ItemStack stack, ItemDisplayContext context, PoseStack poseStack,
								   SubmitNodeCollector collector, int light, CallbackInfo ci) {
		poseStack.pushPose();
		float scale = PvpTweaks.handScale(stack, context);
		if (scale < 0.999f) {
			// Shrink towards the hand, so it covers less of the screen.
			poseStack.scale(scale, scale, scale);
		}
	}

	@Inject(method = "renderItem", at = @At("RETURN"))
	private void artlyrics$done(LivingEntity entity, ItemStack stack, ItemDisplayContext context, PoseStack poseStack,
								SubmitNodeCollector collector, int light, CallbackInfo ci) {
		poseStack.popPose();
	}
}
