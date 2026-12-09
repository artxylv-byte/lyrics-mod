package com.artlyrics.nowplaying;

import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NowPlayingTest {
	private static final long MS = 1_000_000L;

	@Test
	void extrapolatesWhilePlayingAndClampsToDuration() {
		NowPlaying np = new NowPlaying("Spotify", "T", "A", "", 10_000, 4_000, true, 0);
		assertEquals(4_500, np.positionAt(500 * MS));
		assertEquals(10_000, np.positionAt(60_000 * MS));
		NowPlaying paused = new NowPlaying("Spotify", "T", "A", "", 10_000, 4_000, false, 0);
		assertEquals(4_000, paused.positionAt(500 * MS));
	}

	@Test
	void choosesPlayingThenPreferred() {
		NowPlaying spotifyPaused = new NowPlaying("Spotify", "a", "", "", 0, 0, false, 0);
		NowPlaying chromePlaying = new NowPlaying("Chrome", "b", "", "", 0, 0, true, 0);
		NowPlaying spotifyPlaying = new NowPlaying("Spotify", "c", "", "", 0, 0, true, 0);
		assertEquals("b", PollingMediaSource.choose(List.of(spotifyPaused, chromePlaying), "spotify").title());
		assertEquals("c", PollingMediaSource.choose(List.of(chromePlaying, spotifyPlaying), "spotify").title());
		assertEquals("b", PollingMediaSource.choose(List.of(chromePlaying, spotifyPlaying), "chrome").title());
		assertNull(PollingMediaSource.choose(List.of(), "spotify"));
	}

	@Test
	void windowsPlayerNames() {
		assertEquals("Spotify", WindowsMediaSource.playerName("Spotify.exe"));
		assertEquals("Spotify", WindowsMediaSource.playerName("SpotifyAB.SpotifyMusic_zpdnekdrzrea0!Spotify"));
		assertEquals("Edge", WindowsMediaSource.playerName("MSEdge"));
		assertEquals("Chrome", WindowsMediaSource.playerName("Chrome"));
		assertEquals("vlc", WindowsMediaSource.playerName("vlc.exe"));
		// YouTube Music's desktop apps and its web app installed from Chrome.
		assertEquals("YouTube Music", WindowsMediaSource.playerName("com.github.th-ch.youtube-music"));
		assertEquals("YouTube Music", WindowsMediaSource.playerName("Chrome._crx_cinhimbnkkaeohfgghhklpknlkffjgod"));
		assertEquals("Brave", WindowsMediaSource.playerName("Brave"));
	}

	@Test
	void youTubeMusicPreferenceTakesItsAppsThenBrowsers() {
		String pref = "youtube|" + WindowsMediaSource.YOUTUBE_MUSIC_WEB_APP + "|chrom|msedge|edge|firefox|brave|opera";
		NowPlaying spotify = new NowPlaying("Spotify", "spotify song", "", "", 0, 0, true, 0);
		NowPlaying chrome = new NowPlaying("Chrome", "browser song", "", "", 0, 0, true, 0);
		NowPlaying app = new NowPlaying("YouTube Music", "app song", "", "", 0, 0, true, 0);
		NowPlaying appPaused = new NowPlaying("YouTube Music", "paused app song", "", "", 0, 0, false, 0);
		assertEquals("browser song", PollingMediaSource.choose(List.of(spotify, chrome), pref).title());
		assertEquals("app song", PollingMediaSource.choose(List.of(spotify, chrome, app), pref).title());
		// Something playing still beats the preferred app on pause.
		assertEquals("spotify song", PollingMediaSource.choose(List.of(appPaused, spotify), pref).title());
	}

	@Test
	void playersWithoutATimelineCountOnlyWhilePlaying() {
		FakeSource source = new FakeSource();
		PlaybackTracker tracker = new PlaybackTracker(source);
		source.np = new NowPlaying("Firefox", "Song", "Artist", "", 0, 0, true, 0);
		tracker.frame(0);
		for (int i = 1; i <= 100; i++) {
			tracker.frame(i * 20 * MS); // 2 s of playing
		}
		long played = tracker.positionMs();
		assertTrue(played >= 1_900 && played <= 2_100, "played " + played);
		source.np = new NowPlaying("Firefox", "Song", "Artist", "", 0, 0, false, 2_000 * MS);
		for (int i = 101; i <= 300; i++) {
			tracker.frame(i * 20 * MS); // 4 s paused
		}
		long paused = tracker.positionMs();
		assertTrue(Math.abs(paused - played) < 60, "moved while paused: " + played + " -> " + paused);
	}

	@Test
	void trackerSmoothsSmallJitterAndSnapsOnSeek() {
		FakeSource source = new FakeSource();
		PlaybackTracker tracker = new PlaybackTracker(source);

		source.np = new NowPlaying("Spotify", "Song", "Artist", "", 200_000, 10_000, true, 0);
		tracker.frame(0);
		assertEquals(10_000, tracker.positionMs());

		// 16 ms later the player re-samples 40 ms ahead: the clock moves forward smoothly, never backwards.
		source.np = new NowPlaying("Spotify", "Song", "Artist", "", 200_000, 10_056, true, 16 * MS);
		tracker.frame(16 * MS);
		long p = tracker.positionMs();
		assertTrue(p >= 10_016 && p <= 10_056, "smoothed position " + p);

		// A seek of several seconds is applied immediately.
		source.np = new NowPlaying("Spotify", "Song", "Artist", "", 200_000, 60_000, true, 32 * MS);
		tracker.frame(32 * MS);
		assertEquals(60_000, tracker.positionMs());

		// Nothing playing.
		source.np = null;
		tracker.frame(48 * MS);
		assertNull(tracker.track());
	}

	@Test
	void demoCanBeFrozen() {
		PlaybackTracker tracker = new PlaybackTracker(new FakeSource());
		tracker.seekDemo(12_345, true);
		tracker.frame(System.nanoTime());
		assertTrue(DemoMediaSource.isDemo(tracker.track()));
		assertEquals(12_345, tracker.positionMs());
	}

	private static final class FakeSource implements MediaSource {
		@Nullable NowPlaying np;

		@Override
		public void start() {
		}

		@Override
		public @Nullable NowPlaying current() {
			return np;
		}

		@Override
		public @Nullable String problem() {
			return null;
		}

		@Override
		public void close() {
		}
	}

	@org.junit.jupiter.api.Test
	void windowsCoverFilesBecomeFileAddresses() {
		String url = WindowsMediaSource.coverUrl("/tmp/artlyrics/player-covers/cover-1.img");
		org.junit.jupiter.api.Assertions.assertTrue(url.startsWith("file:"), url);
		org.junit.jupiter.api.Assertions.assertEquals("", WindowsMediaSource.coverUrl(""));
		org.junit.jupiter.api.Assertions.assertEquals("", new NowPlaying("p", "t", "a", "", 0, 0, true, 0).artUrl());
	}
}
