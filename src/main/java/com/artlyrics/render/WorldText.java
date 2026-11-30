package com.artlyrics.render;

import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;

/**
 * Where lyrics text in the world goes. Each Minecraft version provides its own (its buffers, its draw queue, or the
 * sky's lyrics layer), so the lyrics code stays the same everywhere. Text is always full bright.
 */
@FunctionalInterface
public interface WorldText {
	/**
	 * Draws {@code text} with its top-left at (x, y) in the space of {@code pose} (one unit = one font pixel).
	 *
	 * @param seeThrough  drawn over everything (hover lyrics) instead of being hidden behind blocks
	 * @param outlineArgb 0 for none, or the color of an outline around the letters
	 */
	void text(Component text, float x, float y, int argb, boolean shadow, Matrix4f pose, boolean seeThrough, int outlineArgb);
}
