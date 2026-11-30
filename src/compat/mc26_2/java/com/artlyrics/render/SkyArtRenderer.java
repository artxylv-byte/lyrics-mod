package com.artlyrics.render;

import com.artlyrics.Artlyrics;
import com.artlyrics.compat.Mc;
import com.artlyrics.compat.SkyGpu;
import com.artlyrics.config.ArtlyricsConfig;
import com.artlyrics.sky.SkyTheme;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;

/**
 * Minecraft 26.2: paints the chosen animated sky with the GPU ({@link SkyGpu}), right after Minecraft's own sky
 * and before the terrain, so land, clouds and lyrics are in front of it.
 */
public final class SkyArtRenderer {
	/** The animation clock wraps after an hour; the stars turn exactly once in that time, so it doesn't show. */
	private static final double WRAP_SECONDS = 3600.0;

	private float shown;
	private long lastNanos;
	private double time;

	/** Fades the sky in and out and advances its clock; returns how strongly to show it now (0 = not at all). */
	private float update(Minecraft mc, ArtlyricsConfig config) {
		long now = System.nanoTime();
		float dt = lastNanos == 0 ? 0f : Math.min(0.25f, (now - lastNanos) / 1e9f);
		lastNanos = now;
		SkyTheme sky = config.sky;
		float want = 0f;
		if (sky != SkyTheme.NONE && mc.level.dimension() == Level.OVERWORLD && !skyHidden(mc)) {
			want = config.skyNightOnly ? SkyTheme.nightAmount(Mc.dayTime(mc.level)) : 1f;
			want *= 1f - 0.8f * mc.level.getRainLevel(1f);
		}
		// Fade the whole sky in and out over about half a second instead of switching it.
		shown += (want - shown) * Easing.approach(dt, 4f);
		time = (time + dt * config.skySpeed) % WRAP_SECONDS;
		return sky == SkyTheme.NONE ? 0f : shown;
	}

	/** Under water or lava, blinded, or in powder snow you can't see the sky. */
	private static boolean skyHidden(Minecraft mc) {
		if (Mc.camera(mc).getFluidInCamera() != net.minecraft.world.level.material.FogType.NONE) {
			return true;
		}
		return mc.player != null && (mc.player.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS)
				|| mc.player.hasEffect(net.minecraft.world.effect.MobEffects.DARKNESS));
	}

	/** Draws the sky with the GPU; called after Minecraft's sky, before the terrain. */
	public void renderSkyStage() {
		Artlyrics mod = Artlyrics.get();
		Minecraft mc = Minecraft.getInstance();
		if (mod == null || mc.level == null) {
			return;
		}
		if (!SkyGpu.worldAvailable()) {
			return;
		}
		ArtlyricsConfig config = mod.config();
		float shown = update(mc, config);
		if (shown < 0.005f) {
			return;
		}
		float daylight = 1f - SkyTheme.nightAmount(Mc.dayTime(mc.level));
		long now = System.nanoTime();
		// The FPS boost draws the sky with less detail; fight mode dims it.
		int detail = mod.lightEffects(now) ? ArtlyricsConfig.SkyDetail.LOW.ordinal() : config.skyDetail.ordinal();
		SkyGpu.drawWorld((float) time, config.sky.ordinal(), shown * config.skyIntensity * mod.skyStrength(now), config.skyStars, daylight, detail);
	}

	/** Nothing to do in 26.2: the GPU draws the sky in {@link #renderSkyStage}. */
	public void render(PoseStack poseStack, Mc.WorldOut out) {
	}
}
