package com.artlyrics.compat;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Camera;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.ResourceLocation;

/** Minecraft 1.21.9 and 1.21.10: the few calls that differ between Minecraft versions. */
public final class Mc {
	private static final String MOD_ID = "artlyrics";

	private Mc() {
	}

	/** Called during the main world pass, after entities; positions are relative to the camera. */
	@FunctionalInterface
	public interface WorldRenderHook {
		void render(PoseStack poseStack, WorldOut out);
	}

	private static WorldRenderHook worldHook;

	/**
	 * Fabric API for 1.21.9 has no world render events, so {@code LevelRendererMixin} calls this right after the
	 * main pass submits entities, with that pass's pose stack and buffers.
	 */
	public static void onWorldRender(WorldRenderHook hook) {
		worldHook = hook;
	}

	private static Runnable skyHook;

	/** Called in the main world pass after Minecraft's sky, before any terrain is drawn (from {@code ChunkSectionsMixin}). */
	public static void onSkyStage(Runnable hook) {
		skyHook = hook;
	}

	/** Called by the mixin. */
	public static void fireSkyStage() {
		if (skyHook != null) {
			skyHook.run();
		}
	}

	/** Called by the mixin. */
	public static void fireWorldRender(PoseStack poseStack, MultiBufferSource buffers) {
		if (worldHook != null) {
			worldHook.render(poseStack, new WorldOut(buffers));
		}
	}

	public static void addHudElementBeforeChat(String path, HudElement element) {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, ResourceLocation.fromNamespaceAndPath(MOD_ID, path), element);
	}

	/** A HUD layer (under the chat) drawn with a {@link com.artlyrics.ui.Canvas}. */
	public static void addCanvasHud(String path, java.util.function.Consumer<com.artlyrics.ui.Canvas> draw) {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, ResourceLocation.fromNamespaceAndPath(MOD_ID, path),
				(graphics, delta) -> draw.accept(new com.artlyrics.ui.GuiCanvas(graphics, net.minecraft.client.Minecraft.getInstance().font)));
	}

	public static KeyMapping.Category keyCategory(String path) {
		return KeyMapping.Category.register(ResourceLocation.fromNamespaceAndPath(MOD_ID, path));
	}

	/** One of the mod's fonts ({@code assets/artlyrics/font/<path>.json}). */
	public static FontDescription modFont(String path) {
		return new FontDescription.Resource(ResourceLocation.fromNamespaceAndPath(MOD_ID, path));
	}

	/** One of Minecraft's fonts, e.g. "uniform". */
	public static FontDescription vanillaFont(String path) {
		return new FontDescription.Resource(ResourceLocation.withDefaultNamespace(path));
	}

	/** Draws a GUI sprite from {@code assets/artlyrics/textures/gui/sprites/<path>.png}, tinted. */
	public static void blitSprite(GuiGraphics graphics, String path, int x, int y, int width, int height, int argb) {
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, ResourceLocation.fromNamespaceAndPath(MOD_ID, path), x, y, width, height, argb);
	}

	/** Draws one of Minecraft's own GUI sprites, e.g. "mob_effect/speed". */
	public static void blitVanillaSprite(GuiGraphics graphics, String path, int x, int y, int width, int height, int argb) {
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, ResourceLocation.withDefaultNamespace(path), x, y, width, height, argb);
	}

	/** Camera yaw in degrees (Minecraft's yRot). */
	public static float cameraYaw(Camera camera) {
		return camera.getYRot();
	}

	/** Camera pitch in degrees (Minecraft's xRot; negative looks up). */
	public static float cameraPitch(Camera camera) {
		return camera.getXRot();
	}

	/** Opens a folder in the computer's file manager. */
	public static void openFolder(java.nio.file.Path folder) {
		net.minecraft.Util.getPlatform().openPath(folder);
	}

	/** A texture the mod made while running (cover pictures). */
	public record Tex(ResourceLocation id) {
	}

	/** Uploads a picture as a texture. Render thread only; the texture owns {@code image} afterwards. */
	public static Tex registerTexture(String path, com.mojang.blaze3d.platform.NativeImage image) {
		ResourceLocation id = ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
		net.minecraft.client.renderer.texture.DynamicTexture texture =
				new net.minecraft.client.renderer.texture.DynamicTexture(() -> "Artlyrics " + path, image);
		net.minecraft.client.Minecraft.getInstance().getTextureManager().register(id, texture);
		return new Tex(id);
	}

	/** Frees a texture made with {@link #registerTexture}. Render thread only. */
	public static void releaseTexture(Tex tex) {
		net.minecraft.client.Minecraft.getInstance().getTextureManager().release(tex.id());
	}

	/** Draws the region (u, v, regionWidth × regionHeight) of a texture into (x, y, width × height). */
	public static void blitTexture(GuiGraphics graphics, Tex tex, int x, int y, int width, int height, float u, float v,
								   int regionWidth, int regionHeight, int textureWidth, int textureHeight, int argb) {
		graphics.blit(RenderPipelines.GUI_TEXTURED, tex.id(), x, y, u, v, width, height, regionWidth, regionHeight,
				textureWidth, textureHeight, argb);
	}

	/** Opens a web page in the default browser. */
	public static void openUrl(String url) {
		net.minecraft.Util.getPlatform().openUri(url);
	}

	/** A buffer for flat, see-through colored shapes in the world (sky gradients, beams, petals). */
	public static com.mojang.blaze3d.vertex.VertexConsumer flatBuffer(WorldOut out) {
		MultiBufferSource buffers = out.buffers();
		return buffers.getBuffer(net.minecraft.client.renderer.RenderType.textBackground());
	}

	/** A buffer for pictures from {@code assets/artlyrics/<path>} drawn in the world, full bright. */
	public static com.mojang.blaze3d.vertex.VertexConsumer textureBuffer(WorldOut out, String path) {
		MultiBufferSource buffers = out.buffers();
		return buffers.getBuffer(net.minecraft.client.renderer.RenderType.text(ResourceLocation.fromNamespaceAndPath(MOD_ID, path)));
	}

	// ---- Things whose names changed in later Minecraft versions -------------------------------------------------

	/** What the world pass draws into: Minecraft's buffers. */
	public record WorldOut(MultiBufferSource buffers) {
	}

	/** World text drawn into Minecraft's buffers. */
	public static com.artlyrics.render.WorldText worldText(WorldOut out) {
		return worldText(out.buffers());
	}

	static com.artlyrics.render.WorldText worldText(MultiBufferSource buffers) {
		net.minecraft.client.gui.Font font = net.minecraft.client.Minecraft.getInstance().font;
		int light = net.minecraft.client.renderer.LightTexture.FULL_BRIGHT;
		return (text, x, y, argb, shadow, pose, seeThrough, outline) -> {
			if (outline != 0) {
				font.drawInBatch8xOutline(text.getVisualOrderText(), x, y, argb, outline, pose, buffers, light);
			} else {
				net.minecraft.client.gui.Font.DisplayMode mode = seeThrough
						? net.minecraft.client.gui.Font.DisplayMode.SEE_THROUGH : net.minecraft.client.gui.Font.DisplayMode.POLYGON_OFFSET;
				font.drawInBatch(text, x, y, argb, shadow, pose, buffers, mode, 0, light);
			}
		};
	}

	/** The day clock: 0..24000 is one day, 0 = sunrise. */
	public static long dayTime(net.minecraft.client.multiplayer.ClientLevel level) {
		return level.getDayTime();
	}

	public static Camera camera(net.minecraft.client.Minecraft mc) {
		return mc.gameRenderer.getMainCamera();
	}

	public static KeyMapping registerKey(KeyMapping key) {
		return net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper.registerKeyBinding(key);
	}

	/** A short message above the hotbar. */
	public static void overlay(net.minecraft.client.Minecraft mc, net.minecraft.network.chat.Component message) {
		mc.gui.setOverlayMessage(message, false);
	}

	public static void chat(net.minecraft.client.Minecraft mc, net.minecraft.network.chat.Component message) {
		mc.gui.getChat().addMessage(message);
	}

	public static net.minecraft.client.gui.screens.@org.jetbrains.annotations.Nullable Screen screen(net.minecraft.client.Minecraft mc) {
		return mc.screen;
	}

	public static void setScreen(net.minecraft.client.Minecraft mc, net.minecraft.client.gui.screens.@org.jetbrains.annotations.Nullable Screen screen) {
		mc.setScreen(screen);
	}

	/** F1: the HUD is hidden. */
	public static boolean hudHidden(net.minecraft.client.Minecraft mc) {
		return mc.options.hideGui;
	}

	/** The loading overlay (resource reload), if one is showing. */
	public static @org.jetbrains.annotations.Nullable Object gameOverlay(net.minecraft.client.Minecraft mc) {
		return mc.getOverlay();
	}

	/** The field of view the world is drawn with now, in degrees (with sprinting, spyglass and so on). */
	public static float fovDegrees(net.minecraft.client.Minecraft mc) {
		float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
		return ((com.artlyrics.compat.mixin.GameRendererAccessor) mc.gameRenderer).artlyrics$getFov(camera(mc), partialTick, true);
	}

	/** Minecraft's options screen, coming back to {@code parent}. */
	public static net.minecraft.client.gui.screens.Screen optionsScreen(net.minecraft.client.Minecraft mc, net.minecraft.client.gui.screens.Screen parent) {
		return new net.minecraft.client.gui.screens.options.OptionsScreen(parent, mc.options);
	}

	/** Draws part of a texture by its id ("namespace:path"), through resource packs like the game's own. */
	public static void blitResource(GuiGraphics graphics, String id, int x, int y, int width, int height, float u, float v,
									int regionWidth, int regionHeight, int textureWidth, int textureHeight, int argb) {
		graphics.blit(RenderPipelines.GUI_TEXTURED, ResourceLocation.parse(id), x, y, u, v, width, height, regionWidth, regionHeight,
				textureWidth, textureHeight, argb);
	}

	/** Every pack's copy of the resource {@code minecraft:<path>}, lowest priority first. */
	public static java.util.List<net.minecraft.server.packs.resources.Resource> resourceStack(String path) {
		return net.minecraft.client.Minecraft.getInstance().getResourceManager().getResourceStack(ResourceLocation.withDefaultNamespace(path));
	}

	private static java.util.function.@org.jetbrains.annotations.Nullable Supplier<net.minecraft.world.entity.player.PlayerSkin> skin;

	/** The signed-in player's skin (Steve or Alex until it has loaded). */
	private static net.minecraft.world.entity.player.PlayerSkin playerSkin() {
		if (skin == null) {
			net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
			skin = mc.getSkinManager().createLookup(mc.getGameProfile(), false);
		}
		return skin.get();
	}

	/** The title screen's panorama, spinning, over (0, 0, width × height). */
	public static void panorama(GuiGraphics graphics, int width, int height) {
		net.minecraft.client.Minecraft.getInstance().gameRenderer.getPanorama().render(graphics, width, height, true);
	}

	/** The signed-in player's face. */
	public static void playerFace(GuiGraphics graphics, int x, int y, int size) {
		net.minecraft.client.gui.components.PlayerFaceRenderer.draw(graphics, playerSkin(), x, y, size);
	}

	/** The version line Minecraft's title screen shows in its bottom left corner. */
	public static String versionLine(Minecraft mc) {
		String line = "Minecraft " + net.minecraft.SharedConstants.getCurrentVersion().name();
		if (mc.isDemo()) {
			line += " Demo";
		} else {
			line += "release".equalsIgnoreCase(mc.getVersionType()) ? "" : "/" + mc.getVersionType();
		}
		if (Minecraft.checkModStatus().shouldReportAsModified()) {
			line += net.minecraft.client.resources.language.I18n.get("menu.modded");
		}
		return line;
	}

	/** Today's splash (a renderer holding its words), or null. */
	public static @org.jetbrains.annotations.Nullable Object splash(Minecraft mc) {
		return mc.getSplashManager().getSplash();
	}
}
