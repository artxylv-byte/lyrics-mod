package com.artlyrics.audio;

import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Hears what the computer is playing, so the lyrics and the main menu can move with the bass and the beat. On
 * Windows a small PowerShell helper uses Windows' own loopback capture; on Linux it's PulseAudio's {@code parec}
 * (or PipeWire's {@code pw-record}) on the speakers' "monitor". The sound comes in as one quiet channel, goes
 * straight through a {@link BassMeter} and is gone: nothing is recorded, saved or sent anywhere. It only listens
 * while a song is playing and listening is turned on.
 */
public final class SystemAudio implements AutoCloseable {
	private static final Logger LOGGER = LoggerFactory.getLogger("Artlyrics");
	private static final String SCRIPT_RESOURCE = "/artlyrics/audio-windows.ps1";
	private static final int RATE = 12_000;
	private static final int MAX_QUICK_FAILURES = 4;
	/** It keeps listening this long after the music stops, so a pause or the next song doesn't restart it. */
	private static final long LINGER_NANOS = 45_000_000_000L;

	private enum Os { WINDOWS, LINUX, MAC, OTHER }

	private final Path scriptPath;
	private final Os os;
	private final BeatDetector detector = new BeatDetector();
	private volatile boolean wanted;
	private volatile @Nullable Process process;
	private volatile @Nullable String problem;
	private volatile boolean gaveUp;
	private @Nullable Thread thread;
	private long lastWantedNanos;

	public SystemAudio(Path dataDir) {
		this.scriptPath = dataDir.resolve("audio-windows.ps1");
		String name = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
		if (name.contains("win")) {
			os = Os.WINDOWS;
		} else if (name.contains("mac") || name.contains("darwin")) {
			os = Os.MAC;
		} else if (name.contains("nux") || name.contains("nix") || name.contains("bsd")) {
			os = Os.LINUX;
		} else {
			os = Os.OTHER;
		}
	}

	public BeatDetector detector() {
		return detector;
	}

	/** Whether this computer lets Artlyrics hear its sound at all. */
	public boolean supported() {
		return os == Os.WINDOWS || os == Os.LINUX;
	}

	/** Why it can't hear the music, or null when it can (or hasn't tried yet). */
	public @Nullable String problem() {
		if (!supported()) {
			return os == Os.MAC ? "macOS doesn't let apps hear other apps' sound" : "Not on this computer";
		}
		return problem;
	}

	/**
	 * Called every tick: listens while {@code listen} (turned on, and a song playing), and stops a while after it
	 * isn't.
	 */
	public synchronized void update(boolean listen, long now) {
		if (!supported()) {
			return;
		}
		if (listen) {
			lastWantedNanos = now;
			if (thread == null && !gaveUp) {
				wanted = true;
				Thread t = new Thread(this::loop, "Artlyrics-Audio");
				t.setDaemon(true);
				thread = t;
				t.start();
			}
		} else if (thread != null && now - lastWantedNanos > LINGER_NANOS) {
			stop();
		}
	}

	/** Turned off in the settings: stops at once, and may try again (even after giving up) when turned back on. */
	public synchronized void turnedOff() {
		stop();
		gaveUp = false;
		problem = null;
	}

	private void stop() {
		wanted = false;
		Process p = process;
		if (p != null) {
			p.destroy();
		}
		Thread t = thread;
		thread = null;
		if (t != null) {
			t.interrupt();
		}
	}

	@Override
	public synchronized void close() {
		stop();
	}

	private void loop() {
		int quickFailures = 0;
		while (wanted) {
			long started = System.nanoTime();
			boolean heard = false;
			try {
				heard = os == Os.WINDOWS ? listenWindows() : listenLinux();
			} catch (IOException e) {
				if (wanted) {
					problem = e.getMessage();
				}
			} catch (InterruptedException e) {
				break;
			}
			if (!wanted) {
				break;
			}
			boolean quick = !heard || System.nanoTime() - started < 20_000_000_000L;
			quickFailures = quick ? quickFailures + 1 : 0;
			if (quickFailures >= MAX_QUICK_FAILURES) {
				if (problem == null) {
					problem = "Couldn't hear the music";
				}
				LOGGER.info("[Artlyrics] Not listening for the beat: {}", problem);
				gaveUp = true;
				break;
			}
			try {
				Thread.sleep(1500L * quickFailures + 500);
			} catch (InterruptedException e) {
				break;
			}
		}
		synchronized (this) {
			if (thread == Thread.currentThread()) {
				thread = null;
			}
		}
	}

	// ---- Windows ----------------------------------------------------------------------------------------------

	private boolean listenWindows() throws IOException, InterruptedException {
		writeScript();
		Process p = new ProcessBuilder(List.of(
				"powershell.exe", "-NoLogo", "-NoProfile", "-NonInteractive",
				"-ExecutionPolicy", "Bypass",
				"-File", scriptPath.toAbsolutePath().toString(),
				"-ParentPid", Long.toString(ProcessHandle.current().pid())))
				.start();
		return run(p, true);
	}

	private void writeScript() throws IOException {
		byte[] script;
		try (InputStream in = SystemAudio.class.getResourceAsStream(SCRIPT_RESOURCE)) {
			if (in == null) {
				throw new IOException("missing " + SCRIPT_RESOURCE);
			}
			script = in.readAllBytes();
		}
		Files.createDirectories(scriptPath.getParent());
		if (!Files.exists(scriptPath) || !java.util.Arrays.equals(Files.readAllBytes(scriptPath), script)) {
			Files.write(scriptPath, script);
		}
	}

	// ---- Linux ------------------------------------------------------------------------------------------------

	private boolean listenLinux() throws IOException, InterruptedException {
		List<List<String>> commands = List.of(
				// PulseAudio, and PipeWire through its PulseAudio layer: the speakers' monitor.
				List.of("parec", "--device=@DEFAULT_MONITOR@", "--format=s16le", "--rate=" + RATE, "--channels=1", "--latency-msec=20"),
				// PipeWire on its own: what goes to the default speakers.
				List.of("pw-record", "--rate", Integer.toString(RATE), "--channels", "1", "--format", "s16",
						"-P", "{ stream.capture.sink = true }", "-"));
		IOException last = null;
		for (List<String> command : commands) {
			Process p;
			try {
				p = new ProcessBuilder(command).start();
			} catch (IOException e) {
				last = e; // not installed
				continue;
			}
			if (run(p, false)) {
				return true;
			}
			if (!wanted) {
				return false;
			}
		}
		throw new IOException(last != null ? "Needs parec or pw-record to hear the music" : "Couldn't hear the music");
	}

	// ---- Both ---------------------------------------------------------------------------------------------------

	/** Reads the helper's sound until it stops; true if any came. */
	private boolean run(Process p, boolean framed) throws IOException {
		process = p;
		Thread errors = drainErrors(p);
		boolean heard = false;
		try (InputStream in = p.getInputStream()) {
			if (framed) {
				heard = readFramed(new DataInputStream(in));
			} else {
				BassMeter meter = new BassMeter(RATE, detector);
				byte[] buf = new byte[960];
				int carry = 0;
				int n;
				while (wanted && (n = in.read(buf, carry, buf.length - carry)) >= 0) {
					int total = carry + n;
					int even = total & ~1;
					meter.feedPcm16(buf, 0, even);
					carry = total - even;
					if (carry == 1) {
						buf[0] = buf[even];
					}
					if (even > 0) {
						heard = true;
						problem = null;
					}
				}
			}
		} catch (EOFException e) {
			// the helper stopped
		} catch (IOException e) {
			if (wanted) {
				throw e;
			}
		} finally {
			p.destroy();
			process = null;
			errors.interrupt();
		}
		return heard;
	}

	/** Reads the Windows helper's chunks into the detector; true if any came. */
	private boolean readFramed(DataInputStream in) throws IOException {
		boolean heard = readFrames(in, detector, () -> wanted);
		if (heard) {
			problem = null;
		}
		return heard;
	}

	/**
	 * Chunks of "ALP1", the sample rate, a count and that many 16-bit samples (all little-endian), skipping anything
	 * else in between (PowerShell might print something). True if any sound came.
	 */
	static boolean readFrames(DataInputStream in, BassMeter.Sink sink, java.util.function.BooleanSupplier keepGoing) throws IOException {
		boolean heard = false;
		BassMeter meter = null;
		int meterRate = 0;
		byte[] samples = new byte[2 * 4096];
		int matched = 0;
		while (keepGoing.getAsBoolean()) {
			int b = in.read();
			if (b < 0) {
				return heard;
			}
			matched = b == "ALP1".charAt(matched) ? matched + 1 : (b == 'A' ? 1 : 0);
			if (matched < 4) {
				continue;
			}
			matched = 0;
			int rate = Integer.reverseBytes(in.readInt());
			int count = Integer.reverseBytes(in.readInt());
			if (rate < 4000 || rate > 50_000 || count <= 0 || count > 4096) {
				continue;
			}
			in.readFully(samples, 0, count * 2);
			if (meter == null || rate != meterRate) {
				meter = new BassMeter(rate, sink);
				meterRate = rate;
			}
			meter.feedPcm16(samples, 0, count * 2);
			heard = true;
		}
		return heard;
	}

	/** Keeps the helper's error output flowing, remembering the last line as the problem. */
	private Thread drainErrors(Process p) {
		Thread t = new Thread(() -> {
			try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getErrorStream(), StandardCharsets.UTF_8))) {
				String line;
				while ((line = r.readLine()) != null) {
					if (!line.isBlank()) {
						problem = line.strip();
					}
				}
			} catch (IOException e) {
				// gone
			}
		}, "Artlyrics-Audio-Errors");
		t.setDaemon(true);
		t.start();
		return t;
	}
}
