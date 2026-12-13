package com.artlyrics.audio;

/**
 * Follows the bass of the music: how strong it is right now (from 0 to 1, measured against the song's own loudest
 * bass of the last few seconds, so quiet and loud songs both move), and a kick each time a drum hits.
 * {@link #hop} is called a hundred times a second from the listening thread; everything else can be called from
 * the render thread at any time.
 */
public final class BeatDetector implements BassMeter.Sink {
	/** The loudest bass is forgotten slowly: halved in about four seconds. */
	private static final float PEAK_DECAY = 0.99827f;
	private static final float PEAK_FLOOR = 0.012f;
	private static final float NOISE = 0.002f;
	/** A drum hit: the bass of the last 30 ms this many times stronger than of the last second. */
	private static final float KICK_RATIO = 1.5f;
	private static final long MIN_KICK_GAP_NANOS = 270_000_000L;
	private static final float KICK_FADE_S = 0.16f;

	private final Clock clock;
	private float peak = PEAK_FLOOR;
	private float smooth;
	private float average;
	private float e1;
	private float e2;
	private boolean armed = true;
	private long lastKickHop;
	private float bpm;

	private volatile float level;
	private volatile long lastHopNanos;
	private volatile long lastSoundNanos;
	private volatile long kickNanos;
	private volatile float kickStrength;
	private volatile int kicks;

	/** Time, for tests. */
	public interface Clock {
		long nanos();
	}

	public BeatDetector() {
		this(System::nanoTime);
	}

	public BeatDetector(Clock clock) {
		this.clock = clock;
	}

	@Override
	public void hop(float bassRms, float fullRms) {
		long now = clock.nanos();
		peak = Math.max(Math.max(bassRms, peak * PEAK_DECAY), PEAK_FLOOR);
		// A little off the bottom, so faint rumble and hiss count as nothing.
		float target = Math.min(1f, Math.max(0f, bassRms - NOISE) / (peak - NOISE));
		// Up at once with a hit, down a little slower.
		smooth += (target - smooth) * (target > smooth ? 0.55f : 0.12f);
		level = smooth;

		float energy = bassRms * bassRms;
		float inst = (energy + e1 + e2) / 3f;
		e2 = e1;
		e1 = energy;
		average += (energy - average) * 0.0125f;
		if (!armed && inst < average * 1.2f) {
			armed = true; // the last hit has passed
		}
		// A hit has to stand out from the last second, be strong for this song, and be loud enough not to be hiss.
		if (armed && now - kickNanos >= MIN_KICK_GAP_NANOS && average > 0f && inst > average * KICK_RATIO && target > 0.45f
				&& inst > PEAK_FLOOR * PEAK_FLOOR) {
			armed = false;
			float strength = 0.35f + (inst / average - KICK_RATIO) * 0.35f;
			kickStrength = Math.max(0.35f, Math.min(1f, strength));
			if (lastKickHop > 0) {
				// A rough tempo from the gaps between hits, for anyone who wants it.
				float gapS = (now - lastKickHop) / 1e9f;
				if (gapS > 0.27f && gapS < 1.5f) {
					float b = 60f / gapS;
					bpm = bpm == 0f ? b : bpm + (b - bpm) * 0.2f;
				}
			}
			lastKickHop = now;
			kickNanos = now;
			kicks++;
		}
		if (fullRms > 0.002f) {
			lastSoundNanos = now;
		}
		lastHopNanos = now;
	}

	/** How strong the bass is now, 0 to 1; fades away when the sound stops coming. */
	public float bass(long now) {
		long age = now - lastHopNanos;
		if (lastHopNanos == 0 || age > 1_000_000_000L) {
			return 0f;
		}
		float l = level;
		return age > 150_000_000L ? l * (float) Math.exp(-(age - 150_000_000L) / 2e8) : l;
	}

	/** 1 just as a drum hits (less for a soft one), fading out in a fraction of a second. */
	public float kick(long now) {
		long k = kickNanos;
		if (k == 0 || now < k) {
			return 0f;
		}
		float age = (now - k) / 1e9f;
		return age > 1.5f ? 0f : kickStrength * (float) Math.exp(-age / KICK_FADE_S);
	}

	/** Whether music is being heard: sound came in the last moment and it wasn't silent lately. */
	public boolean hearing(long now) {
		return lastHopNanos != 0 && now - lastHopNanos < 500_000_000L && lastSoundNanos != 0 && now - lastSoundNanos < 3_000_000_000L;
	}

	/** How many drum hits there have been: a new number means a new hit. */
	public int kicks() {
		return kicks;
	}

	/** A rough tempo in beats a minute, or 0 before there have been a few hits. */
	public float bpm() {
		return bpm;
	}
}
