package com.artlyrics.render;

import com.artlyrics.Artlyrics;
import com.artlyrics.config.ArtlyricsConfig;
import net.minecraft.client.Minecraft;

/**
 * How much detail the animated sky gets. With "Auto" it follows the frame rate: it steps down when the game runs
 * slowly and back up when there's room, waiting a few seconds between changes so it doesn't flicker back and forth.
 */
public final class AutoDetail {
	private static final long STEP_NANOS = 3_000_000_000L;
	private static int level = ArtlyricsConfig.SkyDetail.HIGH.ordinal();
	private static long changedNanos;

	private AutoDetail() {
	}

	/** The detail level for the sky shader now: 0 low, 1 medium, 2 high. */
	public static int skyLevel(Artlyrics mod, ArtlyricsConfig config, long now) {
		if (mod.lightEffects(now)) {
			return ArtlyricsConfig.SkyDetail.LOW.ordinal(); // the FPS boost
		}
		if (config.skyDetail != ArtlyricsConfig.SkyDetail.AUTO) {
			return config.skyDetail.ordinal();
		}
		if (now - changedNanos > STEP_NANOS) {
			int fps = Minecraft.getInstance().getFps();
			if (fps > 0 && fps < 45 && level > 0) {
				level--;
				changedNanos = now;
			} else if (fps > 90 && level < 2) {
				level++;
				changedNanos = now;
			}
		}
		return level;
	}
}
