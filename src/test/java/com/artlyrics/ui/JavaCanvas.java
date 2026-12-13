package com.artlyrics.ui;

import com.artlyrics.config.ArtlyricsConfig.TextFont;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

/**
 * A {@link Canvas} that draws into an image with Java2D, for previewing the UI without the game. Text uses
 * Minecraft's own bitmap glyph sheets (from the Minecraft jar on the test classpath) with the game's spacing
 * rules, and the mod's bundled TrueType fonts at the sizes from their font definitions.
 */
final class JavaCanvas implements Canvas {
	private final int width;
	private final int height;
	private final BufferedImage image;
	private final Graphics2D g;
	private final Deque<AffineTransform> stack = new ArrayDeque<>();
	private float alpha = 1f;

	private static final Map<Integer, Glyph> GLYPHS = new HashMap<>();
	private static final Map<Integer, Float> SPACES = new HashMap<>();
	private static final Map<TextFont, Font> TTF = new EnumMap<>(TextFont.class);
	private static final Map<String, BufferedImage> ICONS = new HashMap<>();
	private static final Font FALLBACK = new Font(Font.SANS_SERIF, Font.PLAIN, 8);

	/** One bitmap glyph: its pixels (cell-sized), scale from cell to font pixels, and vertical offset. */
	private record Glyph(BufferedImage sheet, int sx, int sy, int cellW, int cellH, float scale, int ascent, int advance) {
	}

	JavaCanvas(int width, int height, int pixelScale) {
		this.width = width;
		this.height = height;
		this.image = new BufferedImage(width * pixelScale, height * pixelScale, BufferedImage.TYPE_INT_ARGB);
		this.g = image.createGraphics();
		g.scale(pixelScale, pixelScale);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
		loadFonts();
	}

	/** Paints a sunset sky with a dark horizon, standing in for the world behind the UI. */
	void paintBackdrop() {
		g.setPaint(new GradientPaint(0, 0, new Color(0xFF8A3C), 0, height * 0.7f, new Color(0xFFC46A)));
		g.fillRect(0, 0, width, height);
		g.setPaint(new Color(0x3E6B2E));
		g.fillRect(0, (int) (height * 0.72), width, height);
	}

	void save(Path path) throws IOException {
		Files.createDirectories(path.getParent());
		ImageIO.write(image, "png", path.toFile());
	}

	private Color color(int argb) {
		int a = Math.round(((argb >>> 24) & 0xFF) * alpha);
		return new Color((argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF, Math.max(0, Math.min(255, a)));
	}

	@Override
	public int width() {
		return width;
	}

	@Override
	public int height() {
		return height;
	}

	@Override
	public void fill(int x0, int y0, int x1, int y1, int argb) {
		if (x1 <= x0 || y1 <= y0) {
			return;
		}
		g.setPaint(color(argb));
		g.fillRect(x0, y0, x1 - x0, y1 - y0);
	}

	@Override
	public void gradientV(int x0, int y0, int x1, int y1, int topArgb, int bottomArgb) {
		g.setPaint(new GradientPaint(0, y0, color(topArgb), 0, y1, color(bottomArgb)));
		g.fillRect(x0, y0, x1 - x0, y1 - y0);
	}

	@Override
	public void text(String text, TextFont font, int x, int y, int argb, boolean shadow) {
		if (shadow) {
			int dark = (argb & 0xFF000000) | ((((argb >> 16) & 0xFF) / 4) << 16) | ((((argb >> 8) & 0xFF) / 4) << 8) | ((argb & 0xFF) / 4);
			drawText(text, font, x + 1, y + 1, dark);
		}
		drawText(text, font, x, y, argb);
	}

	private void drawText(String text, TextFont font, float x, float y, int argb) {
		Font ttf = font == null ? null : TTF.get(font);
		Color c = color(argb);
		if (ttf != null) {
			g.setFont(ttf);
			g.setPaint(c);
			g.drawString(text, x, y + 7);
			return;
		}
		float cx = x;
		for (int cp : text.codePoints().toArray()) {
			cx += drawBitmapChar(cp, cx, y, c);
		}
	}

	/** Draws one character in Minecraft's bitmap font and returns its advance. */
	private float drawBitmapChar(int cp, float x, float y, Color c) {
		Float space = SPACES.get(cp);
		if (space != null) {
			return space;
		}
		Glyph glyph = GLYPHS.get(cp);
		if (glyph == null) {
			g.setFont(FALLBACK);
			g.setPaint(c);
			String s = new String(Character.toChars(cp));
			g.drawString(s, x, y + 7);
			return g.getFontMetrics(FALLBACK).stringWidth(s) + 1;
		}
		g.setPaint(c);
		float top = y + 7 - glyph.ascent;
		for (int py = 0; py < glyph.cellH; py++) {
			for (int px = 0; px < glyph.cellW; px++) {
				int pixel = glyph.sheet.getRGB(glyph.sx + px, glyph.sy + py);
				if ((pixel >>> 24) > 0) {
					g.fill(new java.awt.geom.Rectangle2D.Float(x + px * glyph.scale, top + py * glyph.scale, glyph.scale, glyph.scale));
				}
			}
		}
		return glyph.advance;
	}

	@Override
	public int textWidth(String text, TextFont font) {
		Font ttf = font == null ? null : TTF.get(font);
		if (ttf != null) {
			FontMetrics m = g.getFontMetrics(ttf);
			return Math.round((float) ttf.getStringBounds(text, m.getFontRenderContext()).getWidth());
		}
		float w = 0;
		for (int cp : text.codePoints().toArray()) {
			Float space = SPACES.get(cp);
			Glyph glyph = GLYPHS.get(cp);
			if (space != null) {
				w += space;
			} else if (glyph != null) {
				w += glyph.advance;
			} else {
				w += g.getFontMetrics(FALLBACK).stringWidth(new String(Character.toChars(cp))) + 1;
			}
		}
		return Math.round(w);
	}

	@Override
	public boolean cover(com.artlyrics.cover.CoverImage image, long elapsedMs, int x, int y, int size) {
		// Sharp at small sizes; big ones (a menu background) capped, as in the game.
		int side = Math.max(1, Math.min(size * 4, 512));
		int[] px = image.squareFrames(side)[image.frameAt(elapsedMs)];
		java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(side, side, java.awt.image.BufferedImage.TYPE_INT_ARGB);
		img.setRGB(0, 0, side, side, px, 0, side);
		java.awt.Composite old = g.getComposite();
		g.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, Math.max(0f, Math.min(1f, alpha()))));
		g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.drawImage(img, x, y, size, size, null);
		g.setComposite(old);
		return true;
	}

	@Override
	public void icon(String name, int x, int y, int argb) {
		BufferedImage icon = ICONS.computeIfAbsent(name, n -> readImage("/assets/artlyrics/textures/gui/sprites/icon/" + n + ".png"));
		if (icon == null) {
			return;
		}
		Color tint = color(argb);
		for (int py = 0; py < icon.getHeight(); py++) {
			for (int px = 0; px < icon.getWidth(); px++) {
				int a = icon.getRGB(px, py) >>> 24;
				if (a > 0) {
					g.setPaint(new Color(tint.getRed(), tint.getGreen(), tint.getBlue(), tint.getAlpha() * a / 255));
					g.fillRect(x + px, y + py, 1, 1);
				}
			}
		}
	}

	@Override
	public void push() {
		stack.push(g.getTransform());
	}

	@Override
	public void translate(float x, float y) {
		g.translate(x, y);
	}

	@Override
	public void scale(float s) {
		g.scale(s, s);
	}

	@Override
	public void pop() {
		g.setTransform(stack.pop());
	}

	@Override
	public void clip(int x0, int y0, int x1, int y1) {
		// Clips nest, as in the game: the new one inside the one before.
		clips.push(java.util.Optional.ofNullable(g.getClip()));
		g.clip(new java.awt.Rectangle(x0, y0, x1 - x0, y1 - y0));
	}

	@Override
	public void unclip() {
		g.setClip(clips.isEmpty() ? null : clips.pop().orElse(null));
	}

	private final java.util.ArrayDeque<java.util.Optional<java.awt.Shape>> clips = new java.util.ArrayDeque<>();

	@Override
	public float alpha() {
		return alpha;
	}

	@Override
	public void setAlpha(float alpha) {
		this.alpha = Math.max(0f, Math.min(1f, alpha));
		g.setComposite(AlphaComposite.SrcOver);
	}

	// ---- Textures, the panorama, blur ----------------------------------------------------------------------------

	private static final Map<String, java.util.Optional<BufferedImage>> TEXTURES = new HashMap<>();
	private static Map<String, String> assetIndex;

	/** A texture by id: from the jar, or (for the panorama and other downloaded assets) from Loom's asset cache. */
	static synchronized BufferedImage asset(String id) {
		return TEXTURES.computeIfAbsent(id, k -> {
			String ns = k.contains(":") ? k.substring(0, k.indexOf(':')) : "minecraft";
			String path = k.substring(k.indexOf(':') + 1);
			BufferedImage img = readImage("/assets/" + ns + "/" + path);
			if (img == null || img.getWidth() <= 1) {
				BufferedImage indexed = indexedAsset(ns + "/" + path);
				if (indexed != null) {
					img = indexed;
				}
			}
			return java.util.Optional.ofNullable(img);
		}).orElse(null);
	}

	private static BufferedImage indexedAsset(String name) {
		if (assetIndex == null) {
			assetIndex = new HashMap<>();
			Path root = Path.of(System.getProperty("user.home"), ".gradle", "caches", "fabric-loom", "assets");
			try (java.util.stream.Stream<Path> files = Files.list(root.resolve("indexes"))) {
				Path index = files.filter(f -> f.getFileName().toString().startsWith("1.21.11"))
						.findFirst().orElse(null);
				if (index != null) {
					JsonObject objects = JsonParser.parseString(Files.readString(index)).getAsJsonObject().getAsJsonObject("objects");
					for (Map.Entry<String, JsonElement> e : objects.entrySet()) {
						assetIndex.put(e.getKey(), e.getValue().getAsJsonObject().get("hash").getAsString());
					}
				}
			} catch (IOException | RuntimeException e) {
				// No asset cache: placeholders it is.
			}
		}
		String hash = assetIndex.get(name);
		if (hash == null) {
			return null;
		}
		Path file = Path.of(System.getProperty("user.home"), ".gradle", "caches", "fabric-loom", "assets", "objects", hash.substring(0, 2), hash);
		try {
			return ImageIO.read(file.toFile());
		} catch (IOException e) {
			return null;
		}
	}

	private void drawTinted(BufferedImage src, int sx, int sy, int sw, int sh, float dx, float dy, float dw, float dh, int argb) {
		sx = Math.max(0, Math.min(src.getWidth() - 1, sx));
		sy = Math.max(0, Math.min(src.getHeight() - 1, sy));
		sw = Math.max(1, Math.min(src.getWidth() - sx, sw));
		sh = Math.max(1, Math.min(src.getHeight() - sy, sh));
		BufferedImage part = new BufferedImage(sw, sh, BufferedImage.TYPE_INT_ARGB);
		int tr = (argb >> 16) & 0xFF;
		int tg = (argb >> 8) & 0xFF;
		int tb = argb & 0xFF;
		for (int y = 0; y < sh; y++) {
			for (int x = 0; x < sw; x++) {
				int p = src.getRGB(sx + x, sy + y);
				int a = p >>> 24;
				int r = ((p >> 16) & 0xFF) * tr / 255;
				int gg = ((p >> 8) & 0xFF) * tg / 255;
				int b = (p & 0xFF) * tb / 255;
				part.setRGB(x, y, (a << 24) | (r << 16) | (gg << 8) | b);
			}
		}
		float a = Math.max(0f, Math.min(1f, alpha * ((argb >>> 24) / 255f)));
		java.awt.Composite old = g.getComposite();
		g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a));
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
		AffineTransform at = new AffineTransform();
		at.translate(dx, dy);
		at.scale(dw / sw, dh / sh);
		g.drawImage(part, at, null);
		g.setComposite(old);
	}

	@Override
	public boolean texture(String id, int x, int y, int w, int h, float u, float v, int regionW, int regionH, int textureW, int textureH, int argb) {
		BufferedImage img = asset(id);
		if (img == null) {
			return false;
		}
		float fx = img.getWidth() / (float) textureW;
		float fy = img.getHeight() / (float) textureH;
		drawTinted(img, Math.round(u * fx), Math.round(v * fy), Math.round(regionW * fx), Math.round(regionH * fy), x, y, w, h, argb);
		return true;
	}

	@Override
	public boolean vanillaSprite(String path, int x, int y, int w, int h, int argb) {
		String id = "minecraft:textures/gui/sprites/" + path + ".png";
		BufferedImage img = asset(id);
		if (img == null) {
			return false;
		}
		int border = 0;
		try (InputStream in = JavaCanvas.class.getResourceAsStream("/assets/minecraft/textures/gui/sprites/" + path + ".png.mcmeta")) {
			if (in != null) {
				JsonObject scaling = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject()
						.getAsJsonObject("gui").getAsJsonObject("scaling");
				if ("nine_slice".equals(scaling.get("type").getAsString())) {
					border = scaling.get("border").getAsInt();
				}
			}
		} catch (IOException | RuntimeException e) {
			border = 0;
		}
		int iw = img.getWidth();
		int ih = img.getHeight();
		int b = Math.min(border, Math.min(w, h) / 2);
		if (b <= 0) {
			drawTinted(img, 0, 0, iw, ih, x, y, w, h, argb);
			return true;
		}
		int[] sxs = {0, border, iw - border};
		int[] sws = {border, iw - 2 * border, border};
		int[] dxs = {x, x + b, x + w - b};
		int[] dws = {b, w - 2 * b, b};
		int[] sys = {0, border, ih - border};
		int[] shs = {border, ih - 2 * border, border};
		int[] dys = {y, y + b, y + h - b};
		int[] dhs = {b, h - 2 * b, b};
		for (int j = 0; j < 3; j++) {
			for (int i = 0; i < 3; i++) {
				if (dws[i] > 0 && dhs[j] > 0) {
					drawTinted(img, sxs[i], sys[j], sws[i], shs[j], dxs[i], dys[j], dws[i], dhs[j], argb);
				}
			}
		}
		return true;
	}

	@Override
	public boolean playerFace(int x, int y, int size) {
		BufferedImage skin = asset("minecraft:textures/entity/player/wide/steve.png");
		if (skin == null) {
			return false;
		}
		int k = skin.getWidth() / 64;
		drawTinted(skin, 8 * k, 8 * k, 8 * k, 8 * k, x, y, size, size, 0xFFFFFFFF);
		drawTinted(skin, 40 * k, 8 * k, 8 * k, 8 * k, x, y, size, size, 0xFFFFFFFF);
		return true;
	}

	@Override
	public void rotate(float degrees) {
		g.rotate(Math.toRadians(degrees));
	}

	/** Which way the panorama looks, in degrees (the game spins it; a preview holds still). */
	float panoramaYaw = 35f;

	@Override
	public boolean panorama() {
		BufferedImage[] faces = new BufferedImage[6];
		for (int i = 0; i < 6; i++) {
			faces[i] = asset("minecraft:textures/gui/title/background/panorama_" + i + ".png");
			if (faces[i] == null || faces[i].getWidth() <= 1) {
				return false;
			}
		}
		int ow = width * 2;
		int oh = height * 2;
		BufferedImage out = new BufferedImage(ow, oh, BufferedImage.TYPE_INT_ARGB);
		double tan = Math.tan(Math.toRadians(85) / 2);
		double aspect = width / (double) height;
		double yaw = Math.toRadians(panoramaYaw);
		double pitch = Math.toRadians(10);
		double cy = Math.cos(yaw);
		double sy = Math.sin(yaw);
		double cp = Math.cos(pitch);
		double sp = Math.sin(pitch);
		for (int py = 0; py < oh; py++) {
			for (int px = 0; px < ow; px++) {
				double x = ((px + 0.5) / ow * 2 - 1) * tan * aspect;
				double y = -((py + 0.5) / oh * 2 - 1) * tan;
				double z = -1;
				// Look down by the pitch, then turn by the yaw.
				double y1 = y * cp + z * sp;
				double z1 = -y * sp + z * cp;
				double x2 = x * cy - z1 * sy;
				double z2 = x * sy + z1 * cy;
				out.setRGB(px, py, sampleCube(faces, x2, y1, z2));
			}
		}
		g.drawImage(out, 0, 0, width, height, null);
		BufferedImage overlay = asset("minecraft:textures/gui/title/background/panorama_overlay.png");
		if (overlay != null) {
			drawTinted(overlay, 0, 0, overlay.getWidth(), overlay.getHeight(), 0, 0, width, height, 0xFFFFFFFF);
		}
		return true;
	}

	private static int sampleCube(BufferedImage[] faces, double x, double y, double z) {
		double ax = Math.abs(x);
		double ay = Math.abs(y);
		double az = Math.abs(z);
		int face;
		double u;
		double v;
		if (az >= ax && az >= ay) {
			if (z < 0) {
				face = 0;
				u = x / az;
			} else {
				face = 2;
				u = -x / az;
			}
			v = -y / az;
		} else if (ax >= ay) {
			if (x > 0) {
				face = 1;
				u = z / ax;
			} else {
				face = 3;
				u = -z / ax;
			}
			v = -y / ax;
		} else if (y > 0) {
			face = 4;
			u = x / ay;
			v = z / ay;
		} else {
			face = 5;
			u = x / ay;
			v = -z / ay;
		}
		BufferedImage f = faces[face];
		int ix = (int) Math.max(0, Math.min(f.getWidth() - 1, (u * 0.5 + 0.5) * f.getWidth()));
		int iy = (int) Math.max(0, Math.min(f.getHeight() - 1, (v * 0.5 + 0.5) * f.getHeight()));
		return f.getRGB(ix, iy) | 0xFF000000;
	}

	@Override
	public void blur() {
		int iw = image.getWidth();
		int ih = image.getHeight();
		int[] px = image.getRGB(0, 0, iw, ih, null, 0, iw);
		int radius = Math.max(2, iw / width * 3);
		for (int pass = 0; pass < 3; pass++) {
			px = boxBlur(px, iw, ih, radius, true);
			px = boxBlur(px, iw, ih, radius, false);
		}
		image.setRGB(0, 0, iw, ih, px, 0, iw);
	}

	private static int[] boxBlur(int[] src, int w, int h, int r, boolean horizontal) {
		int[] dst = new int[src.length];
		int len = horizontal ? w : h;
		int lines = horizontal ? h : w;
		for (int l = 0; l < lines; l++) {
			long sr = 0;
			long sg = 0;
			long sb = 0;
			int count = 0;
			for (int i = -r; i <= r; i++) {
				int k = Math.max(0, Math.min(len - 1, i));
				int p = src[horizontal ? l * w + k : k * w + l];
				sr += (p >> 16) & 0xFF;
				sg += (p >> 8) & 0xFF;
				sb += p & 0xFF;
				count++;
			}
			for (int i = 0; i < len; i++) {
				int idx = horizontal ? l * w + i : i * w + l;
				dst[idx] = 0xFF000000 | ((int) (sr / count) << 16) | ((int) (sg / count) << 8) | (int) (sb / count);
				int out = Math.max(0, Math.min(len - 1, i - r));
				int in = Math.max(0, Math.min(len - 1, i + r + 1));
				int po = src[horizontal ? l * w + out : out * w + l];
				int pi = src[horizontal ? l * w + in : in * w + l];
				sr += ((pi >> 16) & 0xFF) - ((po >> 16) & 0xFF);
				sg += ((pi >> 8) & 0xFF) - ((po >> 8) & 0xFF);
				sb += (pi & 0xFF) - (po & 0xFF);
			}
		}
		return dst;
	}

	// --------------------------------------------------------------------------------------------------------

	private static synchronized void loadFonts() {
		if (!GLYPHS.isEmpty()) {
			return;
		}
		JsonObject include = readJson("/assets/minecraft/font/include/default.json");
		for (JsonElement el : include.getAsJsonArray("providers")) {
			JsonObject p = el.getAsJsonObject();
			if (!"bitmap".equals(p.get("type").getAsString())) {
				continue;
			}
			String file = p.get("file").getAsString().replace("minecraft:", "");
			BufferedImage sheet = readImage("/assets/minecraft/textures/" + file);
			if (sheet == null) {
				continue;
			}
			JsonArray rows = p.getAsJsonArray("chars");
			int fontHeight = p.has("height") ? p.get("height").getAsInt() : 8;
			int ascent = p.get("ascent").getAsInt();
			int rowCount = rows.size();
			int colCount = rows.get(0).getAsString().codePointCount(0, rows.get(0).getAsString().length());
			int cellW = sheet.getWidth() / colCount;
			int cellH = sheet.getHeight() / rowCount;
			float scale = fontHeight / (float) cellH;
			for (int r = 0; r < rowCount; r++) {
				int[] cps = rows.get(r).getAsString().codePoints().toArray();
				for (int col = 0; col < cps.length; col++) {
					int cp = cps[col];
					if (cp == 0 || GLYPHS.containsKey(cp)) {
						continue;
					}
					int width = 0;
					for (int px = cellW - 1; px >= 0 && width == 0; px--) {
						for (int py = 0; py < cellH; py++) {
							if ((sheet.getRGB(col * cellW + px, r * cellH + py) >>> 24) > 0) {
								width = px + 1;
								break;
							}
						}
					}
					int advance = (int) (0.5f + width * scale) + 1;
					GLYPHS.put(cp, new Glyph(sheet, col * cellW, r * cellH, cellW, cellH, scale, ascent, advance));
				}
			}
		}
		JsonObject space = readJson("/assets/minecraft/font/include/space.json");
		for (JsonElement el : space.getAsJsonArray("providers")) {
			JsonObject advances = el.getAsJsonObject().getAsJsonObject("advances");
			for (Map.Entry<String, JsonElement> e : advances.entrySet()) {
				SPACES.put(e.getKey().codePointAt(0), e.getValue().getAsFloat());
			}
		}
		for (TextFont font : TextFont.values()) {
			if (font.bundled == null) {
				continue;
			}
			try (InputStream in = JavaCanvas.class.getResourceAsStream("/assets/artlyrics/font/" + font.bundled + ".ttf")) {
				float size = readJson("/assets/artlyrics/font/" + font.bundled + "_ui.json")
						.getAsJsonArray("providers").get(0).getAsJsonObject().get("size").getAsFloat();
				TTF.put(font, Font.createFont(Font.TRUETYPE_FONT, in).deriveFont(size));
			} catch (Exception e) {
				throw new IllegalStateException("Couldn't load font " + font, e);
			}
		}
	}

	private static JsonObject readJson(String path) {
		try (InputStream in = JavaCanvas.class.getResourceAsStream(path)) {
			if (in == null) {
				throw new IllegalStateException("Missing resource " + path);
			}
			return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	private static BufferedImage readImage(String path) {
		try (InputStream in = JavaCanvas.class.getResourceAsStream(path)) {
			return in == null ? null : ImageIO.read(in);
		} catch (IOException e) {
			return null;
		}
	}
}
