package com.artlyrics.pvp;

/** Counts clicks per second from the button states it's shown every frame. */
public final class ClickCounter {
	private static final long WINDOW_NANOS = 1_000_000_000L;
	private final long[] left = new long[64];
	private final long[] right = new long[64];
	private int leftHead;
	private int rightHead;
	private boolean leftWas;
	private boolean rightWas;

	/** Call every frame with whether each button is held. */
	public synchronized void poll(boolean leftDown, boolean rightDown, long now) {
		if (leftDown && !leftWas) {
			left[leftHead] = now;
			leftHead = (leftHead + 1) % left.length;
		}
		if (rightDown && !rightWas) {
			right[rightHead] = now;
			rightHead = (rightHead + 1) % right.length;
		}
		leftWas = leftDown;
		rightWas = rightDown;
	}

	public synchronized int left(long now) {
		return count(left, now);
	}

	public synchronized int right(long now) {
		return count(right, now);
	}

	private static int count(long[] clicks, long now) {
		int n = 0;
		for (long t : clicks) {
			if (t != 0 && now - t < WINDOW_NANOS) {
				n++;
			}
		}
		return n;
	}
}
