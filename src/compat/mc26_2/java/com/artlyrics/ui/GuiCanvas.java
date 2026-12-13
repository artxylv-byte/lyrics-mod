package com.artlyrics.ui;

import com.artlyrics.cover.CoverImage;
import net.minecraft.client.Minecraft;
import com.artlyrics.compat.Mc;
import com.artlyrics.config.ArtlyricsConfig.TextFont;
import com.artlyrics.render.Fonts;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** {@link Canvas} backed by Minecraft 26.2's {@link GuiGraphicsExtractor}. */
public final class GuiCanvas implements Canvas {
	private final GuiGraphicsExtractor graphics;
	private final Font font;
	private float alpha = 1f;
	/** The scale applied by {@link #scale} calls in effect, to know how many screen pixels a cover covers. */
	private float scale = 1f;
	private final java.util.ArrayDeque<Float> scales = new java.util.ArrayDeque<>();

	public GuiCanvas(GuiGraphicsExtractor graphics, Font font) {
		this.graphics = graphics;
		this.font = font;
	}

	private int mul(int argb) {
		if (alpha >= 0.999f) {
			return argb;
		}
		int a = Math.round(((argb >>> 24) & 0xFF) * alpha);
		return (a << 24) | (argb & 0xFFFFFF);
	}

	private static Component component(String text, TextFont font) {
		Component c = Component.literal(text);
		return font == null ? c : c.copy().withStyle(Fonts.uiStyle(font));
	}

	@Override
	public int width() {
		return graphics.guiWidth();
	}

	@Override
	public int height() {
		return graphics.guiHeight();
	}

	@Override
	public void fill(int x0, int y0, int x1, int y1, int argb) {
		if (x1 > x0 && y1 > y0) {
			graphics.fill(x0, y0, x1, y1, mul(argb));
		}
	}

	@Override
	public void gradientV(int x0, int y0, int x1, int y1, int topArgb, int bottomArgb) {
		graphics.fillGradient(x0, y0, x1, y1, mul(topArgb), mul(bottomArgb));
	}

	@Override
	public void text(String text, TextFont font, int x, int y, int argb, boolean shadow) {
		int color = mul(argb);
		if ((color >>> 24) < 4) {
			return;
		}
		graphics.text(this.font, component(text, font), x, y, color, shadow);
	}

	@Override
	public int textWidth(String text, TextFont font) {
		return this.font.width(component(text, font));
	}

	@Override
	public void icon(String name, int x, int y, int argb) {
		Mc.blitSprite(graphics, "icon/" + name, x, y, 10, 10, mul(argb));
	}

	@Override
	public boolean item(Object stack, int x, int y) {
		// Items can't be drawn see-through: while fading, leave them out until the rest is mostly there.
		if (!(stack instanceof net.minecraft.world.item.ItemStack itemStack) || itemStack.isEmpty() || alpha < 0.45f) {
			return false;
		}
		graphics.item(itemStack, x, y);
		return true;
	}

	@Override
	public boolean vanillaSprite(String path, int x, int y, int w, int h, int argb) {
		int color = mul(argb);
		if ((color >>> 24) < 4) {
			return true;
		}
		Mc.blitVanillaSprite(graphics, path, x, y, w, h, color);
		return true;
	}

	@Override
	public boolean texture(String id, int x, int y, int w, int h, float u, float v, int regionW, int regionH, int textureW, int textureH, int argb) {
		int color = mul(argb);
		if ((color >>> 24) >= 4 && w > 0 && h > 0) {
			Mc.blitResource(graphics, id, x, y, w, h, u, v, regionW, regionH, textureW, textureH, color);
		}
		return true;
	}

	@Override
	public boolean panorama() {
		Mc.panorama(graphics, width(), height());
		return true;
	}

	@Override
	public void blur() {
		// Minecraft blurs what's in the layers before the current one: start a new layer so what was just drawn
		// here (a cover, colors) is blurred too, not only the panorama.
		graphics.nextStratum();
		graphics.blurBeforeThisStratum();
	}

	@Override
	public boolean playerFace(int x, int y, int size) {
		if ((mul(0xFF000000) >>> 24) < 128) {
			return true;
		}
		Mc.playerFace(graphics, x, y, size);
		return true;
	}

	@Override
	public void rotate(float degrees) {
		graphics.pose().rotate((float) Math.toRadians(degrees));
	}

	@Override
	public void push() {
		graphics.pose().pushMatrix();
		scales.push(scale);
	}

	@Override
	public void translate(float x, float y) {
		graphics.pose().translate(x, y);
	}

	@Override
	public void scale(float s) {
		graphics.pose().scale(s, s);
		scale *= s;
	}

	@Override
	public void pop() {
		graphics.pose().popMatrix();
		scale = scales.isEmpty() ? 1f : scales.pop();
	}

	@Override
	public boolean cover(CoverImage image, long elapsedMs, int x, int y, int size) {
		int argb = mul(0xFFFFFFFF);
		if ((argb >>> 24) < 4) {
			return true;
		}
		int pixels = Math.round(size * scale * Minecraft.getInstance().getWindow().getGuiScale());
		return com.artlyrics.render.CoverTextures.INSTANCE.draw(graphics, image, elapsedMs, x, y, size, pixels, argb);
	}

	@Override
	public boolean sky(int skyId, int x, int y, int w, int h) {
		if (!com.artlyrics.compat.SkyGpu.guiAvailable()) {
			return false;
		}
		com.artlyrics.compat.SkyGpu.drawPreview(graphics, skyId, System.nanoTime() / 1e9, x, y, w, h, alpha);
		return true;
	}

	@Override
	public void clip(int x0, int y0, int x1, int y1) {
		graphics.enableScissor(x0, y0, x1, y1);
	}

	@Override
	public void unclip() {
		graphics.disableScissor();
	}

	@Override
	public float alpha() {
		return alpha;
	}

	@Override
	public void setAlpha(float alpha) {
		this.alpha = Math.max(0f, Math.min(1f, alpha));
	}
}
