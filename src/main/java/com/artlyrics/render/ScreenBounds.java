package com.artlyrics.render;

import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * The part of the screen the skywriting covers this frame, so the shader that lays it into the sky only runs there
 * instead of over the whole screen. Words report their corners as they're drawn; anything that can't be placed
 * reliably (behind the camera, falling letters) makes it the whole screen.
 */
final class ScreenBounds {
	private final Matrix4f view = new Matrix4f();
	private final Vector4f p = new Vector4f();
	private float tanY;
	private float tanX;
	private boolean full;
	private boolean any;
	private float minX;
	private float minY;
	private float maxX;
	private float maxY;

	/** Starts a frame: {@code view} is the camera's rotation, {@code fovDeg} the vertical field of view. */
	void begin(Matrix4f view, float fovDeg, float aspect) {
		this.view.set(view);
		tanY = (float) Math.tan(Math.toRadians(Math.max(1f, fovDeg)) / 2.0);
		tanX = tanY * aspect;
		full = false;
		any = false;
		minX = minY = Float.MAX_VALUE;
		maxX = maxY = -Float.MAX_VALUE;
	}

	void addFull() {
		full = true;
	}

	/** Adds the rectangle (x0, y0)–(x1, y1) of {@code model}'s space (camera-relative world space after it). */
	void add(Matrix4f model, float x0, float y0, float x1, float y1) {
		if (full) {
			return;
		}
		corner(model, x0, y0);
		corner(model, x1, y0);
		corner(model, x0, y1);
		corner(model, x1, y1);
	}

	private void corner(Matrix4f model, float x, float y) {
		p.set(x, y, 0f, 1f);
		model.transform(p);
		view.transform(p);
		if (p.z > -0.05f) {
			full = true; // at or behind the camera: no reliable spot on screen
			return;
		}
		float nx = (p.x / -p.z) / tanX;
		float ny = (p.y / -p.z) / tanY;
		minX = Math.min(minX, nx);
		maxX = Math.max(maxX, nx);
		minY = Math.min(minY, ny);
		maxY = Math.max(maxY, ny);
		any = true;
	}

	/**
	 * The area as {x, y, width, height} in pixels from the bottom-left of a {@code w × h} picture, grown by
	 * {@code marginPx}; null for the whole screen (also when the area would be most of it anyway).
	 */
	int[] pixels(int w, int h, float marginPx) {
		if (full || !any) {
			return null;
		}
		float x0 = (minX * 0.5f + 0.5f) * w - marginPx;
		float x1 = (maxX * 0.5f + 0.5f) * w + marginPx;
		float y0 = (minY * 0.5f + 0.5f) * h - marginPx;
		float y1 = (maxY * 0.5f + 0.5f) * h + marginPx;
		int ix0 = Math.max(0, (int) Math.floor(x0));
		int iy0 = Math.max(0, (int) Math.floor(y0));
		int ix1 = Math.min(w, (int) Math.ceil(x1));
		int iy1 = Math.min(h, (int) Math.ceil(y1));
		if (ix1 <= ix0 || iy1 <= iy0) {
			return new int[] {0, 0, 0, 0}; // nothing on screen
		}
		if ((long) (ix1 - ix0) * (iy1 - iy0) > 0.8 * w * h) {
			return null;
		}
		return new int[] {ix0, iy0, ix1 - ix0, iy1 - iy0};
	}
}
