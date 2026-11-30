package com.artlyrics.render;

import com.artlyrics.Artlyrics;
import com.artlyrics.config.ArtlyricsConfig;
import com.artlyrics.config.Palette;
import com.artlyrics.lyrics.LyricLine;
import com.artlyrics.lyrics.Lyrics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.ARGB;

/**
 * Armor looks: a color over the armor you wear, a glow, an enchanted shimmer, and "music armor" that pulses with the
 * words of the song. Only drawn on your screen. Minecraft's armor drawing calls in here through a small hook in each
 * version's compat code ({@code EquipmentLayerRendererMixin}): {@link #begin} before a piece is drawn, then
 * {@link #color}, {@link #light} and {@link #foil} for what it's drawn with.
 */
public final class ArmorLooks {
	private static final int FULL_BRIGHT = 0xF000F0;

	private static boolean active;
	private static long pulseNanos;
	private static float pulse;

	private ArmorLooks() {
	}

	private static ArtlyricsConfig config() {
		Artlyrics mod = Artlyrics.get();
		return mod == null ? null : mod.config();
	}

	/** Whether any armor look is turned on. */
	public static boolean anyOn(ArtlyricsConfig c) {
		return c.armorTint != ArtlyricsConfig.ArmorTint.NONE || c.armorGlow || c.armorShimmer || c.armorMusic;
	}

	/** A piece of armor is about to be drawn on the entity whose render state is {@code state}. */
	public static void begin(Object state) {
		ArtlyricsConfig c = config();
		active = false;
		if (c == null || !anyOn(c) || !(state instanceof AvatarRenderState avatar)) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		active = c.armorEveryone || (mc.player != null && avatar.id == mc.player.getId());
	}

	public static void end() {
		active = false;
	}

	/** The color a layer of armor is drawn with (white for most armor, the dye for leather). */
	public static int color(int color) {
		ArtlyricsConfig c = config();
		if (!active || c == null) {
			return color;
		}
		int tint = tintRgb(c);
		if (tint < 0) {
			return color;
		}
		float strength = c.armorMusic ? 0.35f + 0.6f * pulse() : 0.85f;
		int multiplier = 0xFF000000 | Palette.lerpRgb(0xFFFFFF, tint, strength);
		return ARGB.multiply(color, multiplier);
	}

	/** The light a layer of armor is drawn with: full with glow, brighter on the beat with music armor. */
	public static int light(int light) {
		ArtlyricsConfig c = config();
		if (!active || c == null) {
			return light;
		}
		if (c.armorGlow) {
			return FULL_BRIGHT;
		}
		if (c.armorMusic) {
			int boost = Math.round(15 * pulse());
			int block = Math.max((light >> 4) & 0xF, boost);
			int sky = Math.max((light >> 20) & 0xF, boost);
			return (block << 4) | (sky << 20);
		}
		return light;
	}

	/** Whether the piece gets the enchanted shimmer. */
	public static boolean foil(boolean foil) {
		ArtlyricsConfig c = config();
		return foil || (active && c != null && c.armorShimmer);
	}

	/** The tint's color now, or -1 for none. */
	private static int tintRgb(ArtlyricsConfig c) {
		double seconds = System.nanoTime() / 1e9;
		return switch (c.armorTint) {
			// Music armor without a color of its own takes the song's colors.
			case NONE -> c.armorMusic ? c.palette().colorAt(0.5f + 0.5f * (float) Math.sin(seconds * 0.6), seconds) : -1;
			case SONG -> c.palette().colorAt(0.5f + 0.5f * (float) Math.sin(seconds * 0.6), seconds);
			default -> c.armorTint.rgb;
		};
	}

	/** 1 just as a word is sung, fading over a fifth of a second; 0 when nothing is being sung. */
	static float pulse() {
		long now = System.nanoTime();
		if (now - pulseNanos < 4_000_000L) {
			return pulse; // worked out already this frame
		}
		pulseNanos = now;
		pulse = 0f;
		Artlyrics mod = Artlyrics.get();
		if (mod == null || mod.tracker().track() == null || !mod.tracker().track().playing()) {
			return pulse;
		}
		Lyrics lyrics = mod.lyrics().lyrics();
		if (lyrics == null) {
			return pulse;
		}
		long t = mod.lyricsTimeMs();
		int index = lyrics.lineIndexAt(t);
		if (index < 0) {
			return pulse;
		}
		LyricLine line = lyrics.lines().get(index);
		int word = line.wordIndexAt(t);
		long start = word >= 0 ? line.words().get(word).startMs() : line.startMs();
		long age = t - start;
		if (age >= 0 && age < 1500) {
			pulse = (float) Math.exp(-age / 200.0);
		}
		return pulse;
	}
}
