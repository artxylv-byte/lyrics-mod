package com.artlyrics.audio;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SystemAudioTest {
	/** Chunks as the Windows helper writes them, with some stray text in front, come through as a hop every 10 ms. */
	@Test
	void readsTheWindowsHelpersChunks() throws Exception {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		out.write("WARNING: something PowerShell said\r\nAL".getBytes(StandardCharsets.US_ASCII));
		int rate = 12_000;
		for (int chunk = 0; chunk < 50; chunk++) {
			int count = 120; // 10 ms
			ByteBuffer b = ByteBuffer.allocate(12 + count * 2).order(ByteOrder.LITTLE_ENDIAN);
			b.put("ALP1".getBytes(StandardCharsets.US_ASCII)).putInt(rate).putInt(count);
			for (int i = 0; i < count; i++) {
				double t = (chunk * count + i) / (double) rate;
				b.putShort((short) Math.round(Math.sin(2 * Math.PI * 60 * t) * 16000));
			}
			out.write(b.array());
		}
		int[] hops = {0};
		float[] bass = {0};
		boolean heard = SystemAudio.readFrames(new DataInputStream(new ByteArrayInputStream(out.toByteArray())), (b, f) -> {
			hops[0]++;
			bass[0] = Math.max(bass[0], b);
		}, () -> true);
		assertTrue(heard);
		assertEquals(50, hops[0]);
		// A 60 Hz hum at half volume: nearly all of it is bass.
		assertTrue(bass[0] > 0.3f, "bass " + bass[0]);
	}
}
