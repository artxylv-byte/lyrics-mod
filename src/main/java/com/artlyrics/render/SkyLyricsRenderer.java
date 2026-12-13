package com.artlyrics.render;

import com.artlyrics.Artlyrics;
import com.artlyrics.compat.Mc;
import com.artlyrics.compat.SkyTextGpu;
import com.artlyrics.sky.SkyTheme;
import com.artlyrics.config.ArtlyricsConfig;
import com.artlyrics.config.Palette;
import com.artlyrics.holiday.Decorations;
import com.artlyrics.holiday.HolidayFinder;
import com.artlyrics.lyrics.LyricLine;
import com.artlyrics.lyrics.LyricWord;
import com.artlyrics.lyrics.Lyrics;
import com.artlyrics.nowplaying.NowPlaying;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Draws the lyrics as 3D text in the world.
 *
 * <p>Skywriting: each line is written out in the sky in the direction you were looking when it started, at a
 * set angle above the horizon, and slowly rises while it's up. Positions are relative to the camera (like the
 * sky itself), so the text never gets closer as you walk, but terrain can still cover it. Every word faces the
 * camera on its own, so lines curve around you.
 *
 * <p>Hover: lines hang a few blocks away above the crosshair, trail your view smoothly and are drawn on top
 * of everything.
 *
 * <p>Where the graphics card can, skywriting is drawn into a layer of its own and then laid into the sky by a
 * shader ({@link SkyTextGpu}), right after the sky and before the land and clouds: the words get light around
 * them and sink into the haze near the horizon, and hills, trees and clouds pass in front of them.
 */
public final class SkyLyricsRenderer {
	private static final long EXIT_NANOS = 750_000_000L;
	private static final int MAX_SHOWN = 4;
	/**
	 * Words start appearing this long before they're sung, so the fade-in is already visible on the beat instead of
	 * trailing behind the voice.
	 */
	private static final float LEAD_MS = 120f;
	/** Skywriting rises at most this many degrees while a line is shown. */
	private static final float MAX_DRIFT_DEG = 4f;
	private static final float PREVIEW_SCALE = 0.8f;

	/** Angular size of one font pixel, in radians, at size 1.0. */
	private static final float SKY_RADIANS_PER_PX = 0.0072f;
	private static final float HOVER_RADIANS_PER_PX = 0.0068f;

	/**
	 * With "soft" follow, a line stays put while it's within this many degrees of where you look, and glides after you
	 * when you turn further.
	 */
	private static final float SOFT_LEASH_DEG = 22f;
	/** How long the letters of a line knocked down by a hit take to fall away, and when the line starts coming back. */
	private static final float FALL_S = 1.6f;
	private static final float REFORM_AT_S = 0.85f;
	private static final float REFORM_S = 0.55f;
	/** Countdown dots: shown this long before a line, after a break in the singing at least {@link #BREAK_MS} long. */
	private static final long COUNTDOWN_MS = 3000;
	private static final long BREAK_MS = 5000;

	private static final int[][] RING_1 = {{-1, -1}, {0, -1}, {1, -1}, {-1, 0}, {1, 0}, {-1, 1}, {0, 1}, {1, 1}};
	private static final float[][] RING_2 = {{-2, 0}, {2, 0}, {0, -2}, {0, 2}, {-1.4f, -1.4f}, {1.4f, -1.4f}, {-1.4f, 1.4f}, {1.4f, 1.4f}};

	private final List<ShownLine> shown = new ArrayList<>();
	private float hoverYaw;
	private float hoverElev;
	private float hoverYawVel;
	private float hoverElevVel;
	private boolean hoverInitialized;
	private long lastFrameNanos;
	private boolean hasFrame;
	/** Whether this frame's skywriting was already drawn into the sky. */
	private boolean drawnInSky;
	/** Hits already handled (see {@link com.artlyrics.pvp.Combat#falls}). */
	private int seenFalls;
	/** How far into a fight we are, this frame (0..1). */
	private float fight;
	/** The FPS boost is turning Artlyrics' own effects down. */
	private boolean lightEffects;
	/** Where on screen the skywriting is this frame, so the sky shader only works there. */
	private final ScreenBounds bounds = new ScreenBounds();
	private boolean collectBounds;
	/** Whether countdown dots were drawn this frame. */
	private boolean countdownShown;
	/** This frame's drum kick and bass (see {@link Beat}), times the strength picked; 0 when the lyrics don't move with it. */
	private float beatKick;
	private float beatBass;

	private static final class ShownLine {
		final Lyrics lyrics;
		final int index;
		final LyricLine line;
		/** Where the line sits; it moves when it follows your view. */
		float anchorYaw;
		float yawVel;
		/** The line's little offset from straight ahead, kept while it follows you. */
		final float jitterYaw;
		final float anchorElev;
		/** When a hit knocked the line's letters down (0 = not falling), and what scatters them. */
		long fallNanos;
		int fallSeed;
		/** Song time when the hit came: only the words showing then fall. */
		long fallTimeMs;
		long exitStartNanos;
		LineLayout layout;
		ArtlyricsConfig.DisplayMode layoutMode;
		/** The next line, shown small underneath when the preview is on. */
		LineLayout previewLayout;
		int previewIndex = -1;

		ShownLine(Lyrics lyrics, int index, LyricLine line, float anchorYaw, float jitterYaw, float anchorElev) {
			this.lyrics = lyrics;
			this.index = index;
			this.line = line;
			this.anchorYaw = anchorYaw;
			this.jitterYaw = jitterYaw;
			this.anchorElev = anchorElev;
		}

		boolean leaving() {
			return exitStartNanos != 0;
		}
	}

	/** Everything needed to draw the words of one line this frame. */
	private static final class Frame {
		boolean sky;
		float yaw;
		float elev;
		float distance;
		float radPerPx;
		float bendPx;
		ArtlyricsConfig.TextEffect effect;
		float glow;
		ArtlyricsConfig.EffectColor effectColor;
		int accentRgb;
		PoseStack poseStack;
		WorldText out;
		Font font;
		/** The shader adds the glow, so the letters are drawn without their glow copies. */
		boolean shaderGlow;
	}

	/** Draws skywriting into the sky; called after the sky, before any land is drawn. */
	public void renderSkyStage() {
		Artlyrics mod = Artlyrics.get();
		Minecraft mc = Minecraft.getInstance();
		drawnInSky = false;
		if (mod == null || mc.level == null) {
			return;
		}
		ArtlyricsConfig config = mod.config();
		if (config.displayMode != ArtlyricsConfig.DisplayMode.SKYWRITING || !SkyTextGpu.available()) {
			return;
		}
		drawnInSky = true;
		int[] size = SkyTextGpu.screenSize();
		float fov = Mc.fovDegrees(mc);
		bounds.begin(SkyTextGpu.viewMatrix(), fov, size[0] / (float) Math.max(1, size[1]));
		if (mc.player != null && (mc.player.hurtTime > 0 || mc.player.hasEffect(net.minecraft.world.effect.MobEffects.NAUSEA))) {
			bounds.addFull(); // the view tilts and wobbles in ways the area can't follow
		}
		collectBounds = true;
		WorldText layer = SkyTextGpu.begin();
		try {
			draw(new PoseStack(), layer, true);
		} finally {
			SkyTextGpu.end();
			collectBounds = false;
		}
		if (shown.isEmpty() && !countdownShown) {
			return;
		}
		// Room around the words for their light (and Ember's flames, Aurora's curtains), plus the view's bobbing.
		float tanY = (float) Math.tan(Math.toRadians(Math.max(1f, fov)) / 2.0);
		float screenPxPerFontPx = SKY_RADIANS_PER_PX * config.size * size[1] * 0.5f / tanY;
		float margin = 16f * screenPxPerFontPx * 1.3f + 0.04f * Math.max(size[0], size[1]);
		int[] area = bounds.pixels(size[0], size[1], margin);
		float glow = config.textEffect == ArtlyricsConfig.TextEffect.GLOW ? config.glowStrength : 0.3f;
		// The light around the words swells with the bass, but never past the glow slider's top: brighter than that
		// and the separate rings the shader builds the light from start to show as copies of the words.
		glow = Math.min(Math.max(glow, 1f), glow * (1f + 0.6f * beatBass + 0.3f * beatKick));
		float daylight = 1f - SkyTheme.nightAmount(Mc.dayTime(mc.level));
		double seconds = (System.nanoTime() / 1e9) % 3600.0;
		float shadow = config.textEffect == ArtlyricsConfig.TextEffect.SHADOW ? 1f : 0f;
		SkyTextGpu.composite((float) seconds, config.skyLook.ordinal(), glow, daylight, SKY_RADIANS_PER_PX * config.size, shadow, area);
	}

	/** Draws the lyrics; called from the main world pass with camera-relative positions. */
	public void render(PoseStack poseStack, Mc.WorldOut out) {
		if (drawnInSky) {
			return; // already in the sky this frame
		}
		draw(poseStack, Mc.worldText(out), false);
	}

	private void draw(PoseStack poseStack, WorldText out, boolean intoSky) {
		countdownShown = false;
		Artlyrics mod = Artlyrics.get();
		Minecraft mc = Minecraft.getInstance();
		if (mod == null || mc.level == null) {
			shown.clear();
			return;
		}
		ArtlyricsConfig config = mod.config();
		long now = System.nanoTime();
		mod.tracker().frame(now);

		Camera camera = Mc.camera(mc);
		float dt = hasFrame ? Math.min(0.25f, (now - lastFrameNanos) / 1e9f) : 0f;
		lastFrameNanos = now;
		hasFrame = true;
		followCamera(camera, dt, config);

		if (!config.enabled) {
			shown.clear();
			return;
		}

		long timeMs = mod.lyricsTimeMs();
		updateShownLines(mod, config, camera, timeMs, now);
		int falls = mod.combat().falls();
		if (falls != seenFalls) {
			seenFalls = falls;
			knockDown(now, timeMs);
		}
		fight = config.fightMode ? mod.combat().fightAmount(config, now) : 0f;
		lightEffects = mod.lightEffects(now);
		float beatStrength = config.beatLyrics ? config.beatStrength * (1f - 0.6f * fight) : 0f;
		beatKick = Beat.kick() * beatStrength;
		beatBass = Beat.bass() * beatStrength;
		if (config.displayMode == ArtlyricsConfig.DisplayMode.SKYWRITING) {
			followView(camera, dt, config);
		}
		countdownShown = drawCountdown(mod, config, camera, timeMs, poseStack, out, mc.font, intoSky, now / 1e9);
		if (shown.isEmpty()) {
			return;
		}

		Frame f = new Frame();
		f.poseStack = poseStack;
		f.out = out;
		f.font = mc.font;
		f.shaderGlow = intoSky;
		double seconds = now / 1e9;
		ShownLine newest = null;
		for (ShownLine line : shown) {
			if (!line.leaving()) {
				newest = line;
			}
		}
		for (ShownLine line : shown) {
			drawLine(line, config, mod.settingsRevision(), f, timeMs, now, seconds, line == newest);
		}
	}

	/** Hover anchor: eases towards where the camera looks, so text trails your view a little. */
	private void followCamera(Camera camera, float dt, ArtlyricsConfig config) {
		float targetYaw = Mc.cameraYaw(camera) + config.hoverSide;
		float targetElev = -Mc.cameraPitch(camera) + config.hoverRaise;
		if (!hoverInitialized) {
			hoverYaw = targetYaw;
			hoverElev = targetElev;
			hoverInitialized = true;
			return;
		}
		if (Math.abs(Mth.wrapDegrees(targetYaw - hoverYaw)) > 150f) {
			// Turned right around (or respawned): jump instead of sweeping across the screen.
			hoverYaw = targetYaw;
			hoverElev = targetElev;
			hoverYawVel = 0;
			hoverElevVel = 0;
			return;
		}
		// A critically damped spring: the text starts moving gently, glides, and settles without overshooting or
		// the small jerks a plain "move part of the way each frame" gives at uneven frame times.
		float omega = config.followSpeed * 1.6f;
		float remaining = dt;
		while (remaining > 1e-5f) {
			float h = Math.min(remaining, 1f / 240f);
			remaining -= h;
			float dy = Mth.wrapDegrees(targetYaw - hoverYaw);
			hoverYawVel += (omega * omega * dy - 2f * omega * hoverYawVel) * h;
			hoverYaw += hoverYawVel * h;
			float de = targetElev - hoverElev;
			hoverElevVel += (omega * omega * de - 2f * omega * hoverElevVel) * h;
			hoverElev += hoverElevVel * h;
		}
	}

	/**
	 * Skywriting stays where it was written while you look around near it; when you turn away (running around, say)
	 * it glides after your view, so it doesn't end up behind you.
	 */
	private void followView(Camera camera, float dt, ArtlyricsConfig config) {
		if (config.skyFollow == ArtlyricsConfig.SkyFollow.OFF || dt <= 0f) {
			return;
		}
		boolean always = config.skyFollow == ArtlyricsConfig.SkyFollow.ALWAYS;
		float leash = always ? 0f : SOFT_LEASH_DEG;
		// The same critically damped spring as hover mode, slower: lines drift after you rather than chase you.
		float omega = always ? 2.4f : 3.2f;
		float view = Mc.cameraYaw(camera);
		for (ShownLine s : shown) {
			float remaining = dt;
			while (remaining > 1e-5f) {
				float h = Math.min(remaining, 1f / 120f);
				remaining -= h;
				float d = Mth.wrapDegrees(view + s.jitterYaw - s.anchorYaw);
				float excess = Math.abs(d) > leash ? d - Math.copySign(leash, d) : 0f;
				s.yawVel += (omega * omega * excess - 2f * omega * s.yawVel) * h;
				s.anchorYaw += s.yawVel * h;
			}
		}
	}

	/**
	 * The line that starts within {@link #COUNTDOWN_MS} of {@code timeMs} after a break in the singing of at least
	 * {@link #BREAK_MS} (or the song's intro), or -1.
	 */
	static int nextAfterBreak(Lyrics lyrics, long timeMs) {
		List<LyricLine> lines = lyrics.lines();
		int next = -1;
		for (int i = Math.max(0, lyrics.lineIndexAt(timeMs)); i < lines.size(); i++) {
			if (!lines.get(i).isBlank() && lines.get(i).startMs() > timeMs) {
				next = i;
				break;
			}
		}
		if (next < 0) {
			return -1;
		}
		long nextStart = lines.get(next).startMs();
		long left = nextStart - timeMs - (long) LEAD_MS;
		if (left <= 0 || left > COUNTDOWN_MS) {
			return -1;
		}
		long breakStart = 0;
		for (int i = next - 1; i >= 0; i--) {
			if (!lines.get(i).isBlank()) {
				breakStart = lines.get(i).endMs();
				break;
			}
		}
		return nextStart - breakStart < BREAK_MS ? -1 : next;
	}

	/** Small, repeatable variation so consecutive lines don't stack exactly on top of each other. */
	private static float jitterYaw(ArtlyricsConfig config, int index) {
		return config.scatter ? ((index * 37) % 17 - 8) * 0.9f : 0f;
	}

	private static float jitterElev(ArtlyricsConfig config, int index) {
		return config.scatter ? ((index * 53) % 9 - 4) * 0.7f : 0f;
	}

	/**
	 * After a long break in the singing (or the song's intro), three dots where the next line will be written, going
	 * out one by one as it comes, like a karaoke countdown. Returns whether they were drawn.
	 */
	private boolean drawCountdown(Artlyrics mod, ArtlyricsConfig config, Camera camera, long timeMs, PoseStack poseStack, WorldText out,
								  Font font, boolean intoSky, double seconds) {
		Lyrics lyrics = mod.lyrics().lyrics();
		if (!config.countdown || lyrics == null || mod.tracker().track() == null || config.animation == ArtlyricsConfig.Animation.SPOTLIGHT) {
			return false;
		}
		for (ShownLine s : shown) {
			if (!s.leaving()) {
				return false; // a line is up
			}
		}
		int next = nextAfterBreak(lyrics, timeMs);
		if (next < 0) {
			return false;
		}
		long left = lyrics.lines().get(next).startMs() - timeMs - (long) LEAD_MS;

		boolean sky = config.displayMode == ArtlyricsConfig.DisplayMode.SKYWRITING;
		Frame f = new Frame();
		f.sky = sky;
		f.poseStack = poseStack;
		f.out = out;
		f.font = font;
		f.shaderGlow = intoSky;
		f.radPerPx = (sky ? SKY_RADIANS_PER_PX : HOVER_RADIANS_PER_PX) * config.size;
		f.yaw = sky ? Mc.cameraYaw(camera) + jitterYaw(config, next) : hoverYaw;
		f.elev = (sky ? config.skyHeight + jitterElev(config, next) : hoverElev) + fight * (sky ? 16f : 11f);
		f.distance = sky ? skyDistance(config) : config.hoverDistance;
		f.effect = config.textEffect;
		f.glow = config.glowStrength;
		f.effectColor = config.effectColor;
		Palette palette = config.palette();
		f.accentRgb = palette.accent();

		float remaining = left / 1000f; // 3 .. 0
		float appear = Easing.inOutSine(Easing.clamp01((COUNTDOWN_MS - left) / 350f));
		Component dot = Component.literal("●");
		float dotW = font.width(dot);
		for (int k = 0; k < 3; k++) {
			// The right-hand dot goes out first, the left one just as the singing starts.
			float life = Easing.clamp01(remaining - k);
			if (life <= 0f) {
				continue;
			}
			float beat = 1f + 0.22f * (float) Math.pow(1f - (remaining % 1f), 3);
			float scale = 2.1f * (0.6f + 0.4f * Easing.outCubic(life)) * beat;
			Matrix4f matrix = SkyGeometry.wordMatrix(poseStack.last().pose(), f.yaw, f.elev, f.distance, 0f, f.distance * f.radPerPx)
					.translate((k - 1) * 20f, 0f, 0f)
					.scale(scale, scale, 1f);
			if (collectBounds) {
				bounds.add(matrix, -dotW, -10f, dotW, 10f);
			}
			int rgb = palette.colorAt(k / 2f, seconds);
			emit(f, dot, -dotW / 2f, -4.5f, matrix, Easing.inOutSine(life) * appear * config.opacity * (1f - 0.55f * fight), rgb);
		}
		return true;
	}

	/** A hit: the letters of the lines being shown fall out of the sky, and the lines build up again after. */
	private void knockDown(long now, long timeMs) {
		for (ShownLine s : shown) {
			if (!s.leaving()) {
				s.fallNanos = now;
				s.fallSeed++;
				s.fallTimeMs = timeMs;
			}
		}
	}

	private void updateShownLines(Artlyrics mod, ArtlyricsConfig config, Camera camera, long timeMs, long now) {
		Lyrics lyrics = mod.lyrics().lyrics();
		NowPlaying track = mod.tracker().track();
		long lingerMs = Math.round(config.lingerSeconds * 1000);

		int index = -1;
		LyricLine line = null;
		if (lyrics != null && track != null) {
			index = lyrics.lineIndexAt(timeMs);
			if (index >= 0) {
				line = lyrics.lines().get(index);
				if (line.isBlank() || timeMs >= lyrics.visibleEnd(index, lingerMs)) {
					line = null;
				}
			}
		}

		boolean alreadyShown = false;
		for (ShownLine s : shown) {
			if (s.leaving()) {
				continue;
			}
			if (line != null && s.lyrics == lyrics && s.index == index) {
				alreadyShown = true;
			} else {
				s.exitStartNanos = now;
			}
		}

		if (line != null && !alreadyShown) {
			float jitterYaw = jitterYaw(config, index);
			float jitterElev = jitterElev(config, index);
			shown.add(new ShownLine(lyrics, index, line, Mc.cameraYaw(camera) + jitterYaw, jitterYaw, config.skyHeight + jitterElev));
		}

		long exitNanos = (long) (EXIT_NANOS / config.animationSpeed);
		Iterator<ShownLine> it = shown.iterator();
		while (it.hasNext()) {
			ShownLine s = it.next();
			if (s.leaving() && now - s.exitStartNanos > exitNanos) {
				it.remove();
			}
		}
		while (shown.size() > MAX_SHOWN) {
			shown.remove(0);
		}
	}

	/** How far skywriting has risen after {@code ms}: starts at {@code speed} degrees per second and eases to a stop. */
	static float driftDegrees(long ms, float speed) {
		if (speed <= 0f || ms <= 0) {
			return 0f;
		}
		return MAX_DRIFT_DEG * (1f - (float) Math.exp(-(ms / 1000f) * speed / MAX_DRIFT_DEG));
	}

	private void drawLine(ShownLine shownLine, ArtlyricsConfig config, int revision, Frame f, long timeMs, long now, double seconds,
						  boolean newest) {
		boolean sky = config.displayMode == ArtlyricsConfig.DisplayMode.SKYWRITING;
		if (shownLine.layout == null || shownLine.layout.revision != revision || shownLine.layoutMode != config.displayMode) {
			float maxRow = sky ? config.lineWidth : config.lineWidth * 0.9f;
			shownLine.layout = LineLayout.build(shownLine.line, f.font, config, maxRow, revision);
			shownLine.layoutMode = config.displayMode;
		}
		LyricLine line = shownLine.line;
		float speed = config.animationSpeed;

		// Leaving: 1 while shown, easing down to 0 as the line exits.
		float exit = 1f;
		if (shownLine.leaving()) {
			float t = Easing.clamp01((now - shownLine.exitStartNanos) * speed / (float) EXIT_NANOS);
			exit = 1f - Easing.inOutSine(t);
		}
		float gone = 1f - exit;
		float lineScale = config.exitStyle == ArtlyricsConfig.ExitStyle.SHRINK ? 0.6f + 0.4f * exit : 1f;
		// Skywriting rises slowly while it's up, like a trail drifting off, and eases to a stop.
		float drift = sky ? driftDegrees(timeMs - line.startMs(), config.driftSpeed) : 0f;
		// Angular size per font pixel: the same however far away the text is placed.
		f.radPerPx = (sky ? SKY_RADIANS_PER_PX : HOVER_RADIANS_PER_PX) * config.size;
		// A leaving line glides up by its own height, so it never sits under the line that replaces it.
		float heightDeg = (shownLine.layout.height() + 4f) * f.radPerPx * Mth.RAD_TO_DEG;
		float lift;
		if (config.exitStyle == ArtlyricsConfig.ExitStyle.FLOAT) {
			lift = gone * Math.max(heightDeg, sky ? 3.5f : 2f);
		} else {
			lift = sky ? 0f : gone * heightDeg; // hover lines share one spot, so they always make room
		}
		if (!sky && !shownLine.leaving()) {
			// A new hover line rises into place from just below, like lyrics scrolling up.
			float enter = Easing.outCubic(Easing.clamp01((timeMs + LEAD_MS - line.startMs()) * speed / 420f));
			lift -= (1f - enter) * heightDeg * 0.6f;
		}

		// Fight mode: the lines rise out of the way.
		float fightLift = fight * (sky ? 16f : 11f);

		f.sky = sky;
		f.yaw = sky ? shownLine.anchorYaw : hoverYaw;
		f.elev = (sky ? shownLine.anchorElev : hoverElev) + drift + lift + fightLift;
		f.distance = sky ? skyDistance(config) : config.hoverDistance;
		f.bendPx = config.arc ? (sky ? 16f : 8f) * config.arcAmount : 0f;
		f.effect = config.textEffect;
		f.glow = config.glowStrength;
		f.effectColor = config.effectColor;
		// The line being sung moves with the music: a little hop and pop on every drum hit, glowing with the bass.
		float kick = newest ? beatKick : 0f;
		float bass = newest ? beatBass : 0f;
		if (kick > 0.005f || bass > 0.005f) {
			lineScale *= 1f + 0.045f * kick;
			f.elev += (sky ? 0.22f : 0.12f) * kick;
			f.glow = Math.min(Math.max(f.glow, 1f), f.glow * (1f + 0.7f * bass));
		}
		float wordPop = 1f + 0.08f * kick;

		List<LyricWord> words = line.words();
		int n = words.size();
		Palette palette = config.palette();
		LineLayout layout = shownLine.layout;
		float baseAlpha = exit * config.opacity * (1f - 0.55f * fight);
		f.accentRgb = palette.accent();

		// Knocked down by a hit: the letters fall away, then the line fades back in.
		if (shownLine.fallNanos != 0) {
			float t = (now - shownLine.fallNanos) / 1e9f;
			if (t >= FALL_S) {
				shownLine.fallNanos = 0;
			} else {
				drawFallingLetters(shownLine, config, f, t, baseAlpha, palette, seconds, lineScale);
				baseAlpha *= Easing.inOutSine(Easing.clamp01((t - REFORM_AT_S) / REFORM_S));
				if (baseAlpha <= 0.01f) {
					return;
				}
			}
		}

		if (newest && config.nextLinePreview) {
			drawPreview(shownLine, config, revision, f, timeMs, baseAlpha, palette, seconds);
		}
		if (newest && config.holidayDecorations && config.activeHoliday != null && !lightEffects) {
			drawDecorations(config.activeHoliday, layout, f, baseAlpha, seconds);
		}

		if (config.animation == ArtlyricsConfig.Animation.SPOTLIGHT) {
			int wi = line.wordIndexAt(timeMs);
			LineLayout.WordBox box = wi < 0 ? null : findBox(layout, wi);
			if (box == null) {
				return;
			}
			float in = Easing.clamp01((timeMs - words.get(wi).startMs()) * speed / 260f);
			float scale = 2.2f * (0.85f + 0.15f * Easing.outCubic(in)) * lineScale * wordPop;
			int rgb = beatRgb(Palette.lerpRgb(palette.colorAt(n > 1 ? wi / (float) (n - 1) : 0.5f, seconds), palette.accent(), 0.3f), palette, bass);
			drawWord(f, box, box.text(), 0f, 0f, 1f, scale, 0f, Easing.outCubic(in) * baseAlpha, rgb);
			return;
		}

		boolean whole = config.wholeLine;
		for (LineLayout.WordBox box : layout.words) {
			LyricWord w = words.get(box.index());
			int base = palette.colorAt(n > 1 ? box.index() / (float) (n - 1) : 0.5f, seconds);
			// With "whole line" every word counts as starting with the line.
			long wordStart = whole ? line.startMs() : w.startMs();
			long wordEnd = whole ? Math.max(line.startMs() + 1, line.endMs()) : w.endMs();
			boolean sung = timeMs + LEAD_MS >= wordStart;
			boolean active = !whole && w.isActiveAt(timeMs);
			float since = (timeMs + LEAD_MS - wordStart) * speed;
			// The word being sung pops most and takes on the bass's light.
			float pop = active ? wordPop : 1f;
			if (active) {
				base = beatRgb(base, palette, bass);
			}

			switch (config.animation) {
				case FADE -> {
					if (!sung) {
						continue;
					}
					// A long, gentle fade with a tiny settle from below.
					float in = Easing.clamp01(since / 550f);
					int rgb = active ? Palette.lerpRgb(base, palette.accent(), 0.25f * (1f - Easing.clamp01(since / 900f))) : base;
					drawWord(f, box, box.text(), box.xCenter(), box.y(), box.rowHalfWidth(), lineScale * pop,
							(1f - Easing.outCubic(in)) * 2.5f, Easing.inOutSine(in) * baseAlpha, rgb);
				}
				case RISE -> {
					if (!sung) {
						continue;
					}
					drawRisingLetters(f, box, since, w, lineScale * pop, baseAlpha, base, palette, active);
				}
				case BLOOM -> {
					if (!sung) {
						continue;
					}
					float in = Easing.clamp01(since / 380f);
					int rgb = Palette.lerpRgb(palette.accent(), base, Easing.clamp01(since / 600f));
					drawWord(f, box, box.text(), box.xCenter(), box.y(), box.rowHalfWidth(),
							(0.6f + 0.4f * Easing.outBack(in)) * lineScale * pop, 0f, Easing.outCubic(in) * baseAlpha, rgb);
				}
				case TYPEWRITER -> {
					if (!sung) {
						continue;
					}
					int letters = box.letters().length;
					float perLetter = Math.max(25f, Math.min(90f, (wordEnd - wordStart) / (float) Math.max(1, letters)));
					int visible = (int) Math.min(letters, 1 + since / perLetter);
					Component text = box.text();
					if (visible < letters) {
						int cut = box.raw().offsetByCodePoints(0, visible);
						text = Component.literal(box.raw().substring(0, cut)).withStyle(layout.style);
					}
					int rgb = active ? Palette.lerpRgb(base, palette.accent(), 0.4f) : base;
					drawWord(f, box, text, box.xCenter(), box.y(), box.rowHalfWidth(), lineScale * pop, 0f, baseAlpha, rgb);
				}
				default -> { // SWEEP: a karaoke fill that runs smoothly through each word as it's sung
					float lineIn = Easing.inOutSine(Easing.clamp01((timeMs + LEAD_MS - line.startMs()) * speed / 400f));
					float fill = Easing.clamp01((timeMs - wordStart) / (float) Math.max(1, wordEnd - wordStart));
					int unsungRgb = Palette.lerpRgb(base, 0x7C7F8C, 0.5f);
					// Just-sung words keep a little of the highlight and let it fade out.
					float afterglow = 1f - Easing.clamp01((timeMs - wordEnd) / 450f);
					int sungRgb = Palette.lerpRgb(base, palette.accent(), 0.5f * afterglow);
					if (fill <= 0f) {
						drawWord(f, box, box.text(), box.xCenter(), box.y(), box.rowHalfWidth(), lineScale, 0f, lineIn * 0.35f * baseAlpha, unsungRgb);
					} else if (fill >= 1f) {
						drawWord(f, box, box.text(), box.xCenter(), box.y(), box.rowHalfWidth(), lineScale, 0f, lineIn * baseAlpha, sungRgb);
					} else {
						drawSweepingWord(f, box, fill, lineScale * pop, lineIn * baseAlpha, unsungRgb, sungRgb);
					}
				}
			}
		}
	}

	/**
	 * The letters of a line knocked down by a hit: they burst apart, tumble and fall out of the sky, fading as they
	 * go. Every letter starts exactly where it was.
	 */
	private void drawFallingLetters(ShownLine s, ArtlyricsConfig config, Frame f, float t, float alpha, Palette palette, double seconds,
									float lineScale) {
		// Words that weren't showing yet stay out of it (Sweep shows the whole line from the start).
		boolean all = config.wholeLine || config.animation == ArtlyricsConfig.Animation.SWEEP;
		float fade = 1f - Easing.inOutSine(Easing.clamp01((t - 0.3f) / (FALL_S - 0.3f)));
		if (fade * alpha <= 0.01f) {
			return;
		}
		if (collectBounds) {
			bounds.addFull(); // letters fly all over
		}
		// A quick flash of white on the hit.
		float flash = 1f - Easing.clamp01(t / 0.2f);
		LineLayout layout = s.layout;
		int n = s.line.words().size();
		int letterIndex = 0;
		for (LineLayout.WordBox box : layout.words) {
			if (!all && s.fallTimeMs + LEAD_MS < s.line.words().get(box.index()).startMs()) {
				letterIndex += box.letters().length;
				continue;
			}
			int base = palette.colorAt(n > 1 ? box.index() / (float) (n - 1) : 0.5f, seconds);
			int rgb = Palette.lerpRgb(base, 0xFFFFFF, 0.65f * flash);
			Component[] letters = box.letters();
			float[] xs = box.letterX();
			float u = Mth.clamp(box.xCenter() / box.rowHalfWidth(), -1f, 1f);
			float arcPx = f.bendPx * (1f - u * u);
			for (int i = 0; i < letters.length; i++, letterIndex++) {
				float letterW = (i + 1 < xs.length ? xs[i + 1] : box.width()) - xs[i];
				float x0 = box.xCenter() - box.width() / 2f + xs[i] + letterW / 2f;
				float y0 = box.y() - arcPx;
				int seed = s.fallSeed * 7919 + letterIndex * 104_729 + s.index * 31;
				// Out from the middle of the line and a little up, then gravity takes over. Font y points down.
				float vx = (rand(seed, 0) - 0.5f) * 80f + x0 * 0.6f;
				float vy = -(30f + rand(seed, 1) * 70f);
				float dx = vx * t;
				float dy = vy * t + 0.5f * 340f * t * t;
				float spin = (rand(seed, 2) - 0.5f) * 10f * t;
				float scale = lineScale * (1f - 0.3f * Easing.clamp01(t / FALL_S));
				Matrix4f matrix = SkyGeometry.wordMatrix(f.poseStack.last().pose(), f.yaw, f.elev, f.distance, 0f, f.distance * f.radPerPx)
						.translate(x0 + dx, y0 + dy, rand(seed, 3) * 0.4f)
						.rotateZ(spin)
						.scale(scale, scale, 1f);
				emit(f, letters[i], -letterW / 2f, -4.5f, matrix, alpha * fade, rgb);
			}
		}
	}

	/** A repeatable random number in [0, 1) for {@code seed} and {@code k}. */
	private static float rand(int seed, int k) {
		int h = seed * 0x9E3779B1 + k * 0x85EBCA77;
		h ^= h >>> 15;
		h *= 0x2C1B3C6D;
		h ^= h >>> 12;
		h *= 0x297A2D39;
		h ^= h >>> 15;
		return (h >>> 8) / (float) (1 << 24);
	}

	/** Rise: letters float up into place one after another. */
	private void drawRisingLetters(Frame f, LineLayout.WordBox box, float since, LyricWord w, float lineScale, float baseAlpha,
								   int base, Palette palette, boolean active) {
		Component[] letters = box.letters();
		float stagger = Math.max(18f, Math.min(55f, (w.endMs() - w.startMs()) / (float) Math.max(1, letters.length)));
		float letterTime = 380f;
		int rgb = active ? Palette.lerpRgb(base, palette.accent(), 0.3f) : base;
		if (since >= stagger * (letters.length - 1) + letterTime) {
			drawWord(f, box, box.text(), box.xCenter(), box.y(), box.rowHalfWidth(), lineScale, 0f, baseAlpha, rgb);
			return;
		}
		for (int i = 0; i < letters.length; i++) {
			float in = Easing.clamp01((since - i * stagger) / letterTime);
			if (in <= 0f) {
				break;
			}
			drawGlyphs(f, box, letters[i], box.letterX()[i], box.xCenter(), box.y(), box.rowHalfWidth(), lineScale,
					(1f - Easing.outCubic(in)) * 6f, Easing.inOutSine(in) * baseAlpha, rgb);
		}
	}

	/**
	 * A word partway through being sung: letters behind the fill point are lit, the one under it is part lit, and
	 * the rest wait in the dim color, so the highlight glides instead of jumping from word to word.
	 */
	private void drawSweepingWord(Frame f, LineLayout.WordBox box, float fill, float lineScale, float alpha, int unsungRgb, int sungRgb) {
		Component[] letters = box.letters();
		float[] xs = box.letterX();
		float edge = fill * box.width();
		for (int i = 0; i < letters.length; i++) {
			float x0 = xs[i];
			float x1 = i + 1 < xs.length ? xs[i + 1] : box.width();
			float lit = Easing.clamp01((edge - x0) / Math.max(1f, x1 - x0));
			float a = alpha * (0.35f + 0.65f * lit);
			int rgb = Palette.lerpRgb(unsungRgb, sungRgb, lit);
			float rise = -1.2f * lit * (1f - Easing.clamp01((edge - x1) / 24f));
			drawGlyphs(f, box, letters[i], x0, box.xCenter(), box.y(), box.rowHalfWidth(), lineScale, rise, a, rgb);
		}
	}

	/** The holiday's decorations around the current line: snow falling past it, lanterns rising, fireworks... */
	private void drawDecorations(HolidayFinder.Active holiday, LineLayout layout, Frame f, float baseAlpha, double seconds) {
		float boxW = layout.width() + 60f;
		float boxH = layout.height() + 44f;
		if (collectBounds) {
			bounds.add(SkyGeometry.wordMatrix(f.poseStack.last().pose(), f.yaw, f.elev, f.distance, 0f, f.distance * f.radPerPx),
					-boxW / 2f - 10f, -boxH / 2f - 10f, boxW / 2f + 10f, boxH / 2f + 10f);
		}
		int count = f.sky ? 14 : 10;
		boolean seeThrough = !f.sky;
		for (Decorations.Piece p : Decorations.at(holiday.theme(), holiday.decorationColors(), count, seconds, boxW, boxH)) {
			float alpha = baseAlpha * p.alpha() * 0.75f;
			// Keep the words readable: decorations passing over the text almost disappear.
			if (Math.abs(p.x() - boxW / 2f) < layout.width() / 2f + 6f && Math.abs(p.y() - boxH / 2f) < layout.height() / 2f + 4f) {
				alpha *= 0.12f;
			}
			if (alpha <= 0.02f) {
				continue;
			}
			Matrix4f matrix = SkyGeometry.wordMatrix(f.poseStack.last().pose(), f.yaw, f.elev, f.distance, 0f, f.distance * f.radPerPx)
					.translate(p.x() - boxW / 2f, p.y() - boxH / 2f, -0.3f)
					.rotateZ(p.rotation())
					.scale(p.scale(), p.scale(), 1f);
			Component glyph = Component.literal(p.glyph());
			f.out.text(glyph, -f.font.width(glyph) / 2f, -4.5f, ARGB.color(alpha, p.color()), false, matrix, seeThrough, 0);
		}
	}

	/** The next line, small and faint under the current one. */
	private void drawPreview(ShownLine current, ArtlyricsConfig config, int revision, Frame f, long timeMs, float baseAlpha,
							 Palette palette, double seconds) {
		Lyrics lyrics = current.lyrics;
		int next = -1;
		for (int i = current.index + 1; i < lyrics.lines().size(); i++) {
			if (!lyrics.lines().get(i).isBlank()) {
				next = i;
				break;
			}
		}
		if (next < 0) {
			return;
		}
		if (current.previewLayout == null || current.previewIndex != next || current.previewLayout.revision != revision) {
			float maxRow = (f.sky ? config.lineWidth : config.lineWidth * 0.9f) / PREVIEW_SCALE;
			current.previewLayout = LineLayout.build(lyrics.lines().get(next), f.font, config, maxRow, revision);
			current.previewIndex = next;
		}
		LineLayout preview = current.previewLayout;
		float fadeIn = Easing.inOutSine(Easing.clamp01((timeMs + LEAD_MS - current.line.startMs()) / 500f));
		float alpha = baseAlpha * config.previewOpacity * fadeIn;
		if (alpha <= 0.01f) {
			return;
		}
		float offset = current.layout.height() / 2f + 5f + preview.height() * PREVIEW_SCALE / 2f;
		int rgb = Palette.lerpRgb(palette.colorAt(0.5f, seconds), 0xB8BCC8, 0.45f);
		for (LineLayout.WordBox box : preview.words) {
			drawWord(f, box, box.text(), box.xCenter() * PREVIEW_SCALE, offset + box.y() * PREVIEW_SCALE,
					box.rowHalfWidth() * PREVIEW_SCALE, PREVIEW_SCALE, 0f, alpha, rgb);
		}
	}

	private static LineLayout.WordBox findBox(LineLayout layout, int index) {
		for (LineLayout.WordBox b : layout.words) {
			if (b.index() == index) {
				return b;
			}
		}
		return null;
	}

	private void drawWord(Frame f, LineLayout.WordBox box, Component text, float xCenterPx, float yPx, float rowHalfWidth,
						  float scale, float risePx, float alpha, int rgb) {
		drawGlyphs(f, box, text, 0f, xCenterPx, yPx, rowHalfWidth, scale, risePx, alpha, rgb);
	}

	/**
	 * Draws {@code text} at a word's place, {@code dx} font pixels from the word's left edge. The word is placed by
	 * its full width, so partial words and single letters line up with the finished word.
	 */
	private void drawGlyphs(Frame f, LineLayout.WordBox box, Component text, float dx, float xCenterPx, float yPx,
							float rowHalfWidth, float scale, float risePx, float alpha, int rgb) {
		if (alpha <= 0.01f) {
			return;
		}
		// The whole line lies on one flat plane facing the camera at the line's anchor, like a banner, so rows read
		// straight. Arc: words in the middle of a row sit a little higher than the ends and tilt with the curve.
		float u = Mth.clamp(xCenterPx / rowHalfWidth, -1f, 1f);
		float arcPx = f.bendPx * (1f - u * u);
		float slope = rowHalfWidth > 1f ? -2f * u * f.bendPx / rowHalfWidth : 0f;
		Matrix4f matrix = SkyGeometry.wordMatrix(f.poseStack.last().pose(), f.yaw, f.elev, f.distance, 0f, f.distance * f.radPerPx)
				.translate(xCenterPx, yPx - arcPx, 0f);
		if (slope != 0f) {
			// Font Y points down, so a counter-clockwise tilt on screen is a negative rotation here.
			matrix.rotateZ(-(float) Math.atan(slope) * 0.8f);
		}
		matrix.scale(scale, scale, 1f);
		if (collectBounds) {
			bounds.add(matrix, -box.width() / 2f - 2f, -14f, box.width() / 2f + 2f, 10f);
		}
		emit(f, text, -box.width() / 2f + dx, -4.5f + risePx / scale, matrix, alpha, rgb);
	}

	/** Draws {@code text} at (x, y) in {@code matrix}'s space with the chosen effect (glow, outline, shadow). */
	private void emit(Frame f, Component text, float x, float y, Matrix4f matrix, float alpha, int rgb) {
		int argb = ARGB.color(alpha, rgb);
		boolean seeThrough = !f.sky;
		WorldText out = f.out;
		// Glow, shadow and outline copies sit a hair behind the letters, so however Minecraft sorts translucent
		// text, the letters always end up on top.
		Matrix4f behind = new Matrix4f(matrix).translate(0f, 0f, -0.6f);

		switch (f.effect) {
			case GLOW -> {
				// A soft halo: faint copies in a lighter tint around the letters (the sky shader makes its own).
				if (f.glow > 0.01f && !f.shaderGlow) {
					int halo = effectRgb(f, rgb, true);
					int inner = ARGB.color(alpha * f.glow * 0.16f, halo);
					int outer = ARGB.color(alpha * f.glow * 0.09f, halo);
					for (float[] o : RING_2) {
						out.text(text, x + o[0], y + o[1], outer, false, behind, seeThrough, 0);
					}
					for (int[] o : RING_1) {
						out.text(text, x + o[0], y + o[1], inner, false, behind, seeThrough, 0);
					}
				}
				out.text(text, x, y, argb, false, matrix, seeThrough, 0);
			}
			case OUTLINE -> {
				int outline = ARGB.color(alpha, effectRgb(f, rgb, false));
				if (f.sky) {
					out.text(text, x, y, argb, false, matrix, false, outline);
				} else {
					for (int[] o : RING_1) {
						out.text(text, x + o[0] * 0.75f, y + o[1] * 0.75f, outline, false, behind, seeThrough, 0);
					}
					out.text(text, x, y, argb, false, matrix, seeThrough, 0);
				}
			}
			case SHADOW -> {
				if (f.shaderGlow) {
					// The sky shader casts a soft shadow of its own.
					out.text(text, x, y, argb, false, matrix, seeThrough, 0);
				} else if (f.sky && f.effectColor == ArtlyricsConfig.EffectColor.AUTO) {
					out.text(text, x, y, argb, true, matrix, seeThrough, 0);
				} else {
					int shadow = f.effectColor == ArtlyricsConfig.EffectColor.AUTO ? ARGB.scaleRGB(argb, 0.25f) & 0xFFFFFF : effectRgb(f, rgb, false);
					out.text(text, x + 1f, y + 1f, ARGB.color(alpha * 0.8f, shadow), false, behind, seeThrough, 0);
					out.text(text, x, y, argb, false, matrix, seeThrough, 0);
				}
			}
			case NONE -> out.text(text, x, y, argb, false, matrix, seeThrough, 0);
		}
	}

	/** {@code rgb} lit up by the bass: towards a light version of the song's accent color. */
	private static int beatRgb(int rgb, Palette palette, float bass) {
		if (bass <= 0.005f) {
			return rgb;
		}
		return Palette.lerpRgb(rgb, Palette.lerpRgb(palette.accent(), 0xFFFFFF, 0.35f), 0.35f * Math.min(1f, bass));
	}

	/** Color of the glow ({@code light}) or the outline / shadow around a word of color {@code rgb}. */
	private static int effectRgb(Frame f, int rgb, boolean light) {
		return switch (f.effectColor) {
			case WHITE -> 0xFFFFFF;
			case BLACK -> 0x101014;
			case ACCENT -> f.accentRgb;
			default -> light ? Palette.lerpRgb(rgb, 0xFFFFFF, 0.3f) : Palette.lerpRgb(rgb, 0x000000, 0.78f);
		};
	}

	private static float skyDistance(ArtlyricsConfig config) {
		if (config.skyDistance > 0) {
			return config.skyDistance;
		}
		Minecraft mc = Minecraft.getInstance();
		float renderDistanceBlocks = mc.options.getEffectiveRenderDistance() * 16f;
		// Far enough to feel like part of the sky, close enough to stay out of the distance fog.
		return Mth.clamp(renderDistanceBlocks * 0.55f, 20f, 90f);
	}

	/** Clears what's on screen, e.g. after switching worlds. */
	public void reset() {
		shown.clear();
		hoverInitialized = false;
		hasFrame = false;
	}
}
