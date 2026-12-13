package com.artlyrics;

import com.artlyrics.compat.Mc;
import com.artlyrics.compat.SkyGpu;
import com.artlyrics.compat.SkyTextGpu;
import com.artlyrics.config.ArtlyricsConfig;
import com.artlyrics.config.TimingOffsets;
import com.artlyrics.cover.CoverArt;
import com.artlyrics.lyrics.LocalLyrics;
import com.artlyrics.lyrics.LrclibClient;
import com.artlyrics.lyrics.LyricsFinder;
import com.artlyrics.lyrics.LyricsManager;
import com.artlyrics.lyrics.NeteaseClient;
import com.artlyrics.nowplaying.MediaSource;
import com.artlyrics.nowplaying.MediaSources;
import com.artlyrics.nowplaying.PlaybackTracker;
import com.artlyrics.render.SkyArtRenderer;
import com.artlyrics.render.SkyLyricsRenderer;
import com.artlyrics.render.SongCardHud;
import com.artlyrics.screen.ArtlyricsScreen;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.metadata.ModOrigin;
import com.artlyrics.update.Updater;
import com.artlyrics.nowplaying.MediaCommand;
import com.artlyrics.spotify.SpotifyAccount;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

public final class ArtlyricsClient implements ClientModInitializer {
	private static final Logger LOGGER = LoggerFactory.getLogger("Artlyrics");

	private static final KeyMapping.Category CATEGORY = Mc.keyCategory("main");
	private static KeyMapping openMenu;
	private static KeyMapping toggleLyrics;
	private static KeyMapping toggleMode;
	private static KeyMapping earlier;
	private static KeyMapping later;
	private static KeyMapping playPause;
	private static KeyMapping nextSong;
	private static KeyMapping previousSong;
	private static KeyMapping likeSong;
	private static KeyMapping cardSize;
	/** How much one press of the "earlier / later" keys moves this song's lyrics. */
	private static final int NUDGE_MS = 250;

	@Override
	public void onInitializeClient() {
		Path configDir = FabricLoader.getInstance().getConfigDir();
		ArtlyricsConfig config = ArtlyricsConfig.load(configDir.resolve("artlyrics.json"));

		String version = FabricLoader.getInstance().getModContainer(Artlyrics.MOD_ID)
				.map(c -> c.getMetadata().getVersion().getFriendlyString())
				.orElse("dev");
		Path dataDir = configDir.resolve(Artlyrics.MOD_ID);
		String userAgent = "Artlyrics/" + version + " (Minecraft Fabric mod)";
		LocalLyrics folder = new LocalLyrics(dataDir.resolve("lyrics"));
		folder.createFolder();
		LyricsFinder finder = new LyricsFinder(folder, new LrclibClient(userAgent),
				new NeteaseClient("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"),
				() -> new LyricsFinder.Settings(config.sourceFolder, config.sourceLrclib, config.sourceNetease, config.estimateUnsynced));

		MediaSource source = MediaSources.forThisComputer(dataDir);
		source.setPreferredPlayer(config.preferredPlayer);
		PlaybackTracker tracker = new PlaybackTracker(source);
		LyricsManager lyrics = new LyricsManager(finder);
		CoverArt covers = new CoverArt(dataDir.resolve("covers"), userAgent,
				() -> new CoverArt.Settings(config.songCard && config.cardCover, config.coverOnline));
		covers.createFolder();
		Artlyrics mod = new Artlyrics(config, tracker, lyrics, new TimingOffsets(dataDir.resolve("song-timing.json")), covers, version);

		if (Boolean.getBoolean("artlyrics.demo")) {
			tracker.setDemoActive(true); // handy for development and screenshots
		}

		SkyLyricsRenderer renderer = new SkyLyricsRenderer();
		SkyArtRenderer sky = new SkyArtRenderer();
		SkyGpu.register();
		SkyTextGpu.register();
		Mc.onSkyStage(() -> {
			sky.renderSkyStage();
			renderer.renderSkyStage(); // skywriting goes into the sky, in front of it
		});
		Mc.onWorldRender((pose, out) -> {
			sky.render(pose, out); // behind the lyrics
			renderer.render(pose, out);
		});
		Mc.addCanvasHud("extras", com.artlyrics.render.ExtrasHud.INSTANCE::draw); // under the song card
		Mc.addHudElementBeforeChat("song_card", new SongCardHud());
		Mc.addCanvasHud("pvp_hud", com.artlyrics.render.PvpHud.INSTANCE::draw);
		com.artlyrics.pvp.FpsBoost boost = new com.artlyrics.pvp.FpsBoost();
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> renderer.reset());
		// Hits you give: falling lyrics and fight mode. The event also runs on the built-in server; only the client counts.
		net.fabricmc.fabric.api.event.player.AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (world.isClientSide() && player == Minecraft.getInstance().player && entity instanceof net.minecraft.world.entity.LivingEntity) {
				mod.combat().attacked(entity instanceof net.minecraft.world.entity.player.Player, config, System.nanoTime());
			}
			return net.minecraft.world.InteractionResult.PASS;
		});

		openMenu = Mc.registerKey(new KeyMapping("key.artlyrics.menu", GLFW.GLFW_KEY_K, CATEGORY));
		toggleLyrics = Mc.registerKey(new KeyMapping("key.artlyrics.toggle", InputConstants.UNKNOWN.getValue(), CATEGORY));
		toggleMode = Mc.registerKey(new KeyMapping("key.artlyrics.mode", InputConstants.UNKNOWN.getValue(), CATEGORY));
		earlier = Mc.registerKey(new KeyMapping("key.artlyrics.earlier", GLFW.GLFW_KEY_LEFT_BRACKET, CATEGORY));
		later = Mc.registerKey(new KeyMapping("key.artlyrics.later", GLFW.GLFW_KEY_RIGHT_BRACKET, CATEGORY));
		playPause = Mc.registerKey(new KeyMapping("key.artlyrics.play_pause", InputConstants.UNKNOWN.getValue(), CATEGORY));
		nextSong = Mc.registerKey(new KeyMapping("key.artlyrics.next", InputConstants.UNKNOWN.getValue(), CATEGORY));
		previousSong = Mc.registerKey(new KeyMapping("key.artlyrics.previous", InputConstants.UNKNOWN.getValue(), CATEGORY));
		likeSong = Mc.registerKey(new KeyMapping("key.artlyrics.like", InputConstants.UNKNOWN.getValue(), CATEGORY));
		cardSize = Mc.registerKey(new KeyMapping("key.artlyrics.card_size", InputConstants.UNKNOWN.getValue(), CATEGORY));

		Updater updater = new Updater(version, installedJar(), config.updateRepository, config.updateBranches, userAgent);
		updater.resumePending();
		mod.setUpdater(updater);
		SpotifyAccount spotify = new SpotifyAccount(dataDir.resolve("spotify.json"), Mc::openUrl);
		if (!config.spotifyClientId.isBlank()) {
			spotify.setClientId(config.spotifyClientId);
		}
		mod.setSpotify(spotify);
		com.artlyrics.audio.SystemAudio audio = new com.artlyrics.audio.SystemAudio(dataDir);
		mod.setAudio(audio);

		ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
			boost.restore(client, config); // left over if the game didn't close properly while boosted
			tracker.start();
			if (config.updates != ArtlyricsConfig.UpdateMode.OFF) {
				updater.check(config.updates == ArtlyricsConfig.UpdateMode.AUTOMATIC);
			}
		});
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
			boost.restore(client, config);
			client.options.save();
			tracker.close();
			audio.close();
			lyrics.close();
			covers.close();
			config.save();
		});

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			long now = System.nanoTime();
			tracker.frame(now);
			lyrics.update(tracker.track(), now);
			covers.update(tracker.track(), now);
			mod.updateHoliday();
			tellAboutUpdate(client, mod);
			mod.songTick();
			mod.audioTick(now);
			watchHurt(client, mod, now);
			boost.update(client, config, mod.combat(), now);
			com.artlyrics.render.PvpHud.INSTANCE.poll(client, now);
			handleKeys(client, mod);
		});

		LOGGER.info("[Artlyrics] Ready ({}).", version);
	}

	private static void mediaKey(Minecraft client, Artlyrics mod, KeyMapping key, MediaCommand command, String toast) {
		while (key.consumeClick()) {
			if (!mod.config().mediaControls) {
				Mc.overlay(client, Component.translatable("artlyrics.toast.controls_off"));
			} else if (mod.tracker().send(command)) {
				Mc.overlay(client, Component.translatable(toast));
			}
		}
	}

	private static int lastHurtTime;

	/** Hits you take from someone (not falls or fire) count as fighting. */
	private static void watchHurt(Minecraft client, Artlyrics mod, long now) {
		net.minecraft.client.player.LocalPlayer player = client.player;
		if (player == null) {
			lastHurtTime = 0;
			return;
		}
		int hurtTime = player.hurtTime;
		if (hurtTime > lastHurtTime) {
			net.minecraft.world.damagesource.DamageSource source = player.getLastDamageSource();
			if (source != null && source.getEntity() != null && source.getEntity() != player) {
				mod.combat().hurt(mod.config(), now);
			}
		}
		lastHurtTime = hurtTime;
	}

	private static Updater.State toldState;

	/** Once per news, in chat when playing: a new version is ready, or available to install from the menu. */
	private static void tellAboutUpdate(Minecraft client, Artlyrics mod) {
		Updater u = mod.updater();
		if (u == null || client.player == null || mod.config().updates == ArtlyricsConfig.UpdateMode.OFF) {
			return;
		}
		Updater.State state = u.state();
		if (state == toldState || (state != Updater.State.READY && state != Updater.State.AVAILABLE) || u.latest() == null) {
			return;
		}
		toldState = state;
		String key = state == Updater.State.READY ? "artlyrics.chat.update_ready" : "artlyrics.chat.update_available";
		Mc.chat(client, Component.translatable(key, u.latest().version()));
	}

	/** The jar file this mod was loaded from, or null when running from a development build. */
	private static Path installedJar() {
		return FabricLoader.getInstance().getModContainer(Artlyrics.MOD_ID).flatMap(c -> {
			ModOrigin origin = c.getOrigin();
			if (origin.getKind() != ModOrigin.Kind.PATH) {
				return java.util.Optional.empty();
			}
			return origin.getPaths().stream()
					.filter(p -> p.getFileName() != null && p.getFileName().toString().endsWith(".jar") && java.nio.file.Files.isRegularFile(p))
					.findFirst();
		}).orElse(null);
	}

	private static void handleKeys(Minecraft client, Artlyrics mod) {
		while (openMenu.consumeClick()) {
			Mc.setScreen(client, new ArtlyricsScreen(Mc.screen(client)));
		}
		while (toggleLyrics.consumeClick()) {
			ArtlyricsConfig config = mod.config();
			config.enabled = !config.enabled;
			mod.settingsChanged();
			config.save();
			Mc.overlay(client, Component.translatable(config.enabled ? "artlyrics.toast.on" : "artlyrics.toast.off"));
		}
		while (toggleMode.consumeClick()) {
			ArtlyricsConfig config = mod.config();
			config.displayMode = config.displayMode == ArtlyricsConfig.DisplayMode.SKYWRITING
					? ArtlyricsConfig.DisplayMode.HOVER
					: ArtlyricsConfig.DisplayMode.SKYWRITING;
			mod.settingsChanged();
			config.save();
			Mc.overlay(client, Component.translatable(config.displayMode.translationKey()));
		}
		while (cardSize.consumeClick()) {
			// Mini -> Compact -> Expanded -> Mini
			ArtlyricsConfig config = mod.config();
			ArtlyricsConfig.CardStyle[] styles = ArtlyricsConfig.CardStyle.values();
			config.cardStyle = styles[(config.cardStyle.ordinal() + 1) % styles.length];
			config.songCard = true;
			mod.settingsChanged();
			config.save();
			Mc.overlay(client, Component.translatable(config.cardStyle.translationKey()));
		}
		mediaKey(client, mod, playPause, MediaCommand.PLAY_PAUSE, "artlyrics.toast.play_pause");
		mediaKey(client, mod, nextSong, MediaCommand.NEXT, "artlyrics.toast.next");
		mediaKey(client, mod, previousSong, MediaCommand.PREVIOUS, "artlyrics.toast.previous");
		while (likeSong.consumeClick()) {
			SpotifyAccount spotify = mod.spotify();
			if (!mod.config().mediaControls) {
				Mc.overlay(client, Component.translatable("artlyrics.toast.controls_off"));
			} else if (spotify == null || !spotify.connected()) {
				Mc.overlay(client, Component.translatable("artlyrics.toast.connect_spotify"));
			} else {
				spotify.toggleLike();
			}
		}
		int nudge = 0;
		while (earlier.consumeClick()) {
			nudge += NUDGE_MS;
		}
		while (later.consumeClick()) {
			nudge -= NUDGE_MS;
		}
		if (nudge != 0) {
			String key = mod.lyrics().trackKey();
			if (key == null) {
				Mc.overlay(client, Component.translatable("artlyrics.toast.no_song"));
			} else {
				int value = mod.songTiming().adjust(key, nudge);
				String shown = (value > 0 ? "+" : "") + String.format(java.util.Locale.ROOT, "%.2f", value / 1000f) + " s";
				Mc.overlay(client, Component.translatable("artlyrics.toast.song_timing", shown));
			}
		}
	}
}
