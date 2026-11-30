package com.artlyrics.pvp;

import com.artlyrics.config.ArtlyricsConfig;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.server.level.ParticleStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The FPS boost: while it's on (always, or only in fights) it turns Minecraft's particles down to the minimum and
 * entity shadows and clouds off, and puts them back afterwards. What it changed is remembered in the config, so even
 * after a crash the next start puts your own settings back.
 */
public final class FpsBoost {
	private static final Logger LOGGER = LoggerFactory.getLogger("Artlyrics");

	/** What's applied now: bit 0 particles, 1 shadows, 2 clouds; 0 = nothing. */
	private int applied;

	/** Whether the boost is on now (for Artlyrics' own effects). */
	public static boolean active(ArtlyricsConfig config, Combat combat, long now) {
		return switch (config.fpsBoost) {
			case OFF -> false;
			case ALWAYS -> true;
			case FIGHTS -> combat.inFight(config, now);
		};
	}

	/** Call every tick. */
	public void update(Minecraft mc, ArtlyricsConfig config, Combat combat, long now) {
		int want = 0;
		if (active(config, combat, now)) {
			want = (config.boostParticles ? 1 : 0) | (config.boostShadows ? 2 : 0) | (config.boostClouds ? 4 : 0);
		}
		if (want == applied) {
			return;
		}
		restore(mc, config);
		if (want != 0) {
			apply(mc, config, want);
		}
	}

	private void apply(Minecraft mc, ArtlyricsConfig config, int what) {
		Options o = mc.options;
		ArtlyricsConfig.BoostSaved saved = new ArtlyricsConfig.BoostSaved();
		saved.particles = o.particles().get().name();
		saved.shadows = o.entityShadows().get();
		saved.clouds = o.cloudStatus().get().name();
		config.boostSaved = saved;
		config.save();
		if ((what & 1) != 0) {
			o.particles().set(ParticleStatus.MINIMAL);
		}
		if ((what & 2) != 0) {
			o.entityShadows().set(false);
		}
		if ((what & 4) != 0) {
			o.cloudStatus().set(CloudStatus.OFF);
		}
		applied = what;
	}

	/** Puts back the settings the boost changed (also left over from a previous run). */
	public void restore(Minecraft mc, ArtlyricsConfig config) {
		ArtlyricsConfig.BoostSaved saved = config.boostSaved;
		applied = 0;
		if (saved == null) {
			return;
		}
		Options o = mc.options;
		try {
			o.particles().set(ParticleStatus.valueOf(saved.particles));
			o.entityShadows().set(saved.shadows);
			o.cloudStatus().set(CloudStatus.valueOf(saved.clouds));
		} catch (RuntimeException e) {
			LOGGER.warn("[Artlyrics] Couldn't put back the settings from before the FPS boost", e);
		}
		config.boostSaved = null;
		config.save();
	}
}
