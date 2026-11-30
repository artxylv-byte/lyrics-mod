package com.artlyrics.compat.mixin;

import com.artlyrics.render.ArmorLooks;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.resources.model.EquipmentClientInfo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.EquipmentAsset;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Minecraft 1.21.9: armor looks ({@link ArmorLooks}). Around each piece of armor drawn, tells Artlyrics whose it is,
 * and lets it change the color, light and enchanted shimmer the layers are drawn with.
 */
@Mixin(EquipmentLayerRenderer.class)
public abstract class EquipmentLayerRendererMixin {
	private static final String RENDER_LAYERS = "renderLayers(Lnet/minecraft/client/resources/model/EquipmentClientInfo$LayerType;"
			+ "Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lnet/minecraft/world/item/ItemStack;"
			+ "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/ResourceLocation;II)V";
	private static final String SUBMIT_MODEL = "Lnet/minecraft/client/renderer/OrderedSubmitNodeCollector;submitModel("
			+ "Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/RenderType;IIILnet/minecraft/client/renderer/texture/TextureAtlasSprite;"
			+ "ILnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;)V";

	@Inject(method = RENDER_LAYERS, at = @At("HEAD"))
	private void artlyrics$begin(EquipmentClientInfo.LayerType layerType, ResourceKey<EquipmentAsset> asset, Model<?> model, Object state,
								 ItemStack stack, PoseStack poseStack, SubmitNodeCollector collector, int light, @Nullable ResourceLocation texture,
								 int outline, int order, CallbackInfo ci) {
		ArmorLooks.begin(state);
	}

	@Inject(method = RENDER_LAYERS, at = @At("RETURN"))
	private void artlyrics$end(EquipmentClientInfo.LayerType layerType, ResourceKey<EquipmentAsset> asset, Model<?> model, Object state,
							   ItemStack stack, PoseStack poseStack, SubmitNodeCollector collector, int light, @Nullable ResourceLocation texture,
							   int outline, int order, CallbackInfo ci) {
		ArmorLooks.end();
	}

	@ModifyArg(method = RENDER_LAYERS, at = @At(value = "INVOKE", target = SUBMIT_MODEL), index = 4)
	private int artlyrics$light(int light) {
		return ArmorLooks.light(light);
	}

	@ModifyArg(method = RENDER_LAYERS, at = @At(value = "INVOKE", target = SUBMIT_MODEL), index = 6)
	private int artlyrics$color(int color) {
		return ArmorLooks.color(color);
	}

	@Redirect(method = RENDER_LAYERS, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;hasFoil()Z"))
	private boolean artlyrics$foil(ItemStack stack) {
		return ArmorLooks.foil(stack.hasFoil());
	}
}
