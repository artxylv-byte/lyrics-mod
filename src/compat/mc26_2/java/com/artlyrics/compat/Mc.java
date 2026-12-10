package com.artlyrics.compat;

import com.artlyrics.render.WorldText;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

/** Minecraft 26.2: the calls that differ between Minecraft versions. */
public final class Mc {
	private static final String MOD_ID = "artlyrics";
	/** Light level that ignores the world's lighting. */
	public static final int FULL_BRIGHT = 0xF000F0;

	private Mc() {
	}

	/** What the world pass draws into: Minecraft's queue of things to draw. */
	public record WorldOut(SubmitNodeCollector collector) {
	}

	/** Called during the main world pass, after entities; positions are relative to the camera. */
	@FunctionalInterface
	public interface WorldRenderHook {
		void render(PoseStack poseStack, WorldOut out);
	}

	public static void onWorldRender(WorldRenderHook hook) {
		LevelRenderEvents.COLLECT_SUBMITS.register(context -> hook.render(context.poseStack(), new WorldOut(context.submitNodeCollector())));
	}

	/** Called in the main world pass after Minecraft's sky, before any terrain is drawn. */
	public static void onSkyStage(Runnable hook) {
		LevelRenderEvents.START_MAIN.register(context -> hook.run());
	}

	/** World text added to Minecraft's queue. */
	public static WorldText worldText(WorldOut out) {
		SubmitNodeCollector collector = out.collector();
		return (text, x, y, argb, shadow, pose, seeThrough, outline) -> {
			PoseStack stack = new PoseStack();
			stack.last().pose().set(pose);
			Font.DisplayMode mode = seeThrough ? Font.DisplayMode.SEE_THROUGH : Font.DisplayMode.POLYGON_OFFSET;
			collector.submitText(stack, x, y, text.getVisualOrderText(), shadow && outline == 0, mode, FULL_BRIGHT, argb, 0, outline);
		};
	}

	public static void addHudElementBeforeChat(String path, HudElement element) {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.fromNamespaceAndPath(MOD_ID, path), element);
	}

	/** A HUD layer (under the chat) drawn with a {@link com.artlyrics.ui.Canvas}. */
	public static void addCanvasHud(String path, java.util.function.Consumer<com.artlyrics.ui.Canvas> draw) {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.fromNamespaceAndPath(MOD_ID, path),
				(graphics, delta) -> draw.accept(new com.artlyrics.ui.GuiCanvas(graphics, net.minecraft.client.Minecraft.getInstance().font)));
	}

	public static KeyMapping.Category keyCategory(String path) {
		return KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, path));
	}

	public static KeyMapping registerKey(KeyMapping key) {
		return KeyMappingHelper.registerKeyMapping(key);
	}

	/** One of the mod's fonts ({@code assets/artlyrics/font/<path>.json}). */
	public static FontDescription modFont(String path) {
		return new FontDescription.Resource(Identifier.fromNamespaceAndPath(MOD_ID, path));
	}

	/** One of Minecraft's fonts, e.g. "uniform". */
	public static FontDescription vanillaFont(String path) {
		return new FontDescription.Resource(Identifier.withDefaultNamespace(path));
	}

	/** Draws a GUI sprite from {@code assets/artlyrics/textures/gui/sprites/<path>.png}, tinted. */
	public static void blitSprite(GuiGraphicsExtractor graphics, String path, int x, int y, int width, int height, int argb) {
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, Identifier.fromNamespaceAndPath(MOD_ID, path), x, y, width, height, argb);
	}

	/** Draws one of Minecraft's own GUI sprites, e.g. "mob_effect/speed". */
	public static void blitVanillaSprite(GuiGraphicsExtractor graphics, String path, int x, int y, int width, int height, int argb) {
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, Identifier.withDefaultNamespace(path), x, y, width, height, argb);
	}

	/** Camera yaw in degrees (Minecraft's yRot). */
	public static float cameraYaw(Camera camera) {
		return camera.yRot();
	}

	/** Camera pitch in degrees (Minecraft's xRot; negative looks up). */
	public static float cameraPitch(Camera camera) {
		return camera.xRot();
	}

	public static Camera camera(Minecraft mc) {
		return mc.gameRenderer.mainCamera();
	}

	/** The day clock: 0..24000 is one day, 0 = sunrise. */
	public static long dayTime(ClientLevel level) {
		return level.getOverworldClockTime();
	}

	/** Opens a folder in the computer's file manager. */
	public static void openFolder(java.nio.file.Path folder) {
		net.minecraft.util.Util.getPlatform().openPath(folder);
	}

	/** Opens a web page in the default browser. */
	public static void openUrl(String url) {
		net.minecraft.util.Util.getPlatform().openUri(url);
	}

	/** A texture the mod made while running (cover pictures). */
	public record Tex(Identifier id) {
	}

	/** Uploads a picture as a texture. Render thread only; the texture owns {@code image} afterwards. */
	public static Tex registerTexture(String path, com.mojang.blaze3d.platform.NativeImage image) {
		Identifier id = Identifier.fromNamespaceAndPath(MOD_ID, path);
		net.minecraft.client.renderer.texture.DynamicTexture texture =
				new net.minecraft.client.renderer.texture.DynamicTexture(() -> "Artlyrics " + path, image);
		Minecraft.getInstance().getTextureManager().register(id, texture);
		return new Tex(id);
	}

	/** Frees a texture made with {@link #registerTexture}. Render thread only. */
	public static void releaseTexture(Tex tex) {
		Minecraft.getInstance().getTextureManager().release(tex.id());
	}

	/** Draws the region (u, v, regionWidth × regionHeight) of a texture into (x, y, width × height). */
	public static void blitTexture(GuiGraphicsExtractor graphics, Tex tex, int x, int y, int width, int height, float u, float v,
								   int regionWidth, int regionHeight, int textureWidth, int textureHeight, int argb) {
		graphics.blit(RenderPipelines.GUI_TEXTURED, tex.id(), x, y, u, v, width, height, regionWidth, regionHeight,
				textureWidth, textureHeight, argb);
	}

	/** A short message above the hotbar. */
	public static void overlay(Minecraft mc, Component message) {
		mc.gui.hud.setOverlayMessage(message, false);
	}

	public static void chat(Minecraft mc, Component message) {
		mc.gui.hud.getChat().addClientSystemMessage(message);
	}

	public static @Nullable Screen screen(Minecraft mc) {
		return mc.gui.screen();
	}

	public static void setScreen(Minecraft mc, @Nullable Screen screen) {
		mc.gui.setScreen(screen);
	}

	/** F1: the HUD is hidden. */
	public static boolean hudHidden(Minecraft mc) {
		return mc.gui.hud.isHidden();
	}

	/** The loading overlay (resource reload), if one is showing. */
	public static @Nullable Object gameOverlay(Minecraft mc) {
		return mc.gui.overlay();
	}

	/** The field of view the world is drawn with now, in degrees (with sprinting, spyglass and so on). */
	public static float fovDegrees(Minecraft mc) {
		return camera(mc).getFov();
	}

	/** Minecraft's options screen, coming back to {@code parent}. */
	public static net.minecraft.client.gui.screens.Screen optionsScreen(net.minecraft.client.Minecraft mc, net.minecraft.client.gui.screens.Screen parent) {
		return new net.minecraft.client.gui.screens.options.OptionsScreen(parent, mc.options, false);
	}

	/** Draws part of a texture by its id ("namespace:path"), through resource packs like the game's own. */
	public static void blitResource(GuiGraphicsExtractor graphics, String id, int x, int y, int width, int height, float u, float v,
									int regionWidth, int regionHeight, int textureWidth, int textureHeight, int argb) {
		graphics.blit(RenderPipelines.GUI_TEXTURED, Identifier.parse(id), x, y, u, v, width, height, regionWidth, regionHeight,
				textureWidth, textureHeight, argb);
	}

	/** Every pack's copy of the resource {@code minecraft:<path>}, lowest priority first. */
	public static java.util.List<net.minecraft.server.packs.resources.Resource> resourceStack(String path) {
		return net.minecraft.client.Minecraft.getInstance().getResourceManager().getResourceStack(Identifier.withDefaultNamespace(path));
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
	public static void panorama(GuiGraphicsExtractor graphics, int width, int height) {
		net.minecraft.client.renderer.Panorama panorama = net.minecraft.client.Minecraft.getInstance().gameRenderer.panorama();
		panorama.startSpin();
		panorama.extractRenderState(graphics, width, height);
	}

	/** The signed-in player's face. */
	public static void playerFace(GuiGraphicsExtractor graphics, int x, int y, int size) {
		net.minecraft.client.gui.components.PlayerFaceExtractor.extractRenderState(graphics, playerSkin(), x, y, size);
	}

	/** The version line Minecraft's title screen shows in its bottom left corner. */
	public static String versionLine(Minecraft mc) {
		String line = "Minecraft " + net.minecraft.SharedConstants.getCurrentVersion().name();
		if (mc.isDemo()) {
			line += " Demo";
		}
		if (Minecraft.checkModStatus().shouldReportAsModified()) {
			line += net.minecraft.client.resources.language.I18n.get("menu.modded");
		}
		return line;
	}

	/** Today's splash (a renderer holding its words), or null. */
	public static @org.jetbrains.annotations.Nullable Object splash(Minecraft mc) {
		return mc.gui.splashManager().getSplash();
	}
}
