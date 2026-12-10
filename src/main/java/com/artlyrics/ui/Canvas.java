package com.artlyrics.ui;

import com.artlyrics.cover.CoverImage;
import com.artlyrics.config.ArtlyricsConfig.TextFont;

/**
 * The few drawing operations the settings screen and song card need. In the game this is backed by Minecraft's
 * {@code GuiGraphics}; in tests by Java2D, so layouts can be previewed without running the game.
 * Coordinates are GUI pixels. Colors are ARGB and get multiplied by the current {@link #alpha()}.
 */
public interface Canvas {
	int width();

	int height();

	void fill(int x0, int y0, int x1, int y1, int argb);

	void gradientV(int x0, int y0, int x1, int y1, int topArgb, int bottomArgb);

	/** Draws text with its top-left at (x, y). {@code font} null means Minecraft's default font. */
	void text(String text, TextFont font, int x, int y, int argb, boolean shadow);

	int textWidth(String text, TextFont font);

	/** A 10x10 icon from {@code assets/artlyrics/textures/gui/sprites/icon/<name>.png}, tinted. */
	void icon(String name, int x, int y, int argb);

	/**
	 * Draws a cover picture into the square (x, y, size): the frame for {@code elapsedMs} when it's animated.
	 * Returns false if it can't be drawn yet.
	 */
	boolean cover(CoverImage image, long elapsedMs, int x, int y, int size);

	/**
	 * A live, animated preview of sky {@code skyId} (a {@code SkyTheme} ordinal) drawn by the GPU into the rectangle,
	 * with hills along the bottom. Returns false where that isn't possible, so the caller draws its own.
	 */
	default boolean sky(int skyId, int x, int y, int w, int h) {
		return false;
	}

	/**
	 * Draws an item (a Minecraft {@code ItemStack}), 16x16 with its top-left at (x, y). Returns false where items
	 * can't be drawn (tests), so the caller can draw something in its place.
	 */
	default boolean item(Object stack, int x, int y) {
		return false;
	}

	/** Draws a sprite from Minecraft's own GUI sprites, e.g. {@code "mob_effect/speed"}. Returns false if it can't. */
	default boolean vanillaSprite(String path, int x, int y, int w, int h, int argb) {
		return false;
	}

	/**
	 * Draws part of a texture by its resource id ({@code "minecraft:textures/gui/title/minecraft.png"}): the region
	 * (u, v, regionW × regionH) of a texture taken as {@code textureW × textureH}, into (x, y, w × h), tinted. Goes
	 * through resource packs like the game's own textures. Returns false where textures can't be drawn.
	 */
	default boolean texture(String id, int x, int y, int w, int h, float u, float v, int regionW, int regionH, int textureW, int textureH, int argb) {
		return false;
	}

	/** Minecraft's spinning title panorama over the whole screen. Returns false where it can't be drawn. */
	default boolean panorama() {
		return false;
	}

	/** Blurs everything drawn so far (Minecraft's menu blur). Once per frame at most. */
	default void blur() {
	}

	/** The signed-in player's face, {@code size} square. Returns false where it can't be drawn. */
	default boolean playerFace(int x, int y, int size) {
		return false;
	}

	void push();

	/** Rotates what's drawn next by {@code degrees} (clockwise on screen) around the current origin. */
	default void rotate(float degrees) {
	}

	void translate(float x, float y);

	void scale(float s);

	void pop();

	/** Restricts drawing to a rectangle (in current coordinates without transforms). */
	void clip(int x0, int y0, int x1, int y1);

	void unclip();

	/** Multiplier applied to the alpha of everything drawn. */
	float alpha();

	void setAlpha(float alpha);
}
