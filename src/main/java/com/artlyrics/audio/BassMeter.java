package com.artlyrics.audio;

/**
 * Turns sound into how loud its low end is: every hundredth of a second it reports the strength of everything under
 * about 120 Hz (kick drums, bass lines) and of the sound as a whole. Nothing is kept: each sample is measured and
 * dropped.
 */
public final class BassMeter {
	/** Where each hundredth of a second's numbers go. */
	public interface Sink {
		void hop(float bassRms, float fullRms);
	}

	private static final float CUTOFF_HZ = 120f;

	private final Sink sink;
	private final int hop;
	// Two low-pass stages one after the other: a steep cut, so voices and guitars barely count.
	private final float b0;
	private final float b1;
	private final float b2;
	private final float a1;
	private final float a2;
	private float x1;
	private float x2;
	private float y1;
	private float y2;
	private float u1;
	private float u2;
	private float v1;
	private float v2;
	private int count;
	private double bassSum;
	private double fullSum;

	public BassMeter(int sampleRate, Sink sink) {
		this.sink = sink;
		this.hop = Math.max(1, sampleRate / 100);
		double w0 = 2 * Math.PI * CUTOFF_HZ / sampleRate;
		double cos = Math.cos(w0);
		double alpha = Math.sin(w0) / (2 * Math.sqrt(0.5));
		double a0 = 1 + alpha;
		b0 = (float) ((1 - cos) / 2 / a0);
		b1 = (float) ((1 - cos) / a0);
		b2 = b0;
		a1 = (float) (-2 * cos / a0);
		a2 = (float) ((1 - alpha) / a0);
	}

	/** One sample, from -1 to 1. */
	public void feed(float x) {
		float y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
		x2 = x1;
		x1 = x;
		y2 = y1;
		y1 = y;
		float v = b0 * y + b1 * u1 + b2 * u2 - a1 * v1 - a2 * v2;
		u2 = u1;
		u1 = y;
		v2 = v1;
		v1 = v;
		bassSum += v * v;
		fullSum += x * x;
		if (++count >= hop) {
			sink.hop((float) Math.sqrt(bassSum / count), (float) Math.sqrt(fullSum / count));
			count = 0;
			bassSum = 0;
			fullSum = 0;
		}
	}

	/** 16-bit little-endian samples, as they come from a sound helper. */
	public void feedPcm16(byte[] data, int offset, int length) {
		for (int i = offset; i + 1 < offset + length; i += 2) {
			feed((short) ((data[i] & 0xFF) | (data[i + 1] << 8)) / 32768f);
		}
	}
}
