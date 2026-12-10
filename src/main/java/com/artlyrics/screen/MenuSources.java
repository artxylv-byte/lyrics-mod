package com.artlyrics.screen;

import com.artlyrics.compat.Mc;
import com.artlyrics.cover.CoverDecoder;
import com.artlyrics.cover.CoverImage;
import com.artlyrics.ui.MenuSource;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.server.packs.resources.Resource;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Finds the other main menus in this game: mods that bring their own (known ones by id, others by what they say
 * about themselves) and resource packs that repaint Minecraft's title screen (its logo, edition or panorama).
 */
public final class MenuSources {
	private static final Logger LOGGER = LoggerFactory.getLogger("Artlyrics");
	/** Menu mods we know by id, with the names to show. */
	private static final Map<String, String> KNOWN = Map.of(
			"toadsvisuals", "Toad's Visuals",
			"fancymenu", "FancyMenu");
	private static final String[] MENU_WORDS = {"main menu", "title screen", "mainmenu", "titlescreen", "title menu"};
	private static final String[] CUSTOM_WORDS = {"custom", "own ", "replace", "redesign", "new ", "better", "modern",
			"animated", "cinematic", "overhaul", "fancy", "beautiful"};
	private static final Set<String> IGNORED = Set.of("minecraft", "java", "fabricloader", "fabric-api", "fabric",
			"artlyrics", "modmenu", "vanilla");
	/** The title screen's own pictures: a pack that has its own copy of one restyles the menu. */
	private static final String[] TITLE_ASSETS = {
			"textures/gui/title/minecraft.png", "textures/gui/title/edition.png",
			"textures/gui/title/background/panorama_0.png", "textures/gui/title/background/panorama_overlay.png"};

	private static final Map<String, Optional<CoverImage>> ICONS = new HashMap<>();
	private static @Nullable List<MenuSource> current;

	private MenuSources() {
	}

	/** What was found last (looks now if it never has). */
	public static List<MenuSource> current() {
		List<MenuSource> c = current;
		return c != null ? c : refresh();
	}

	/** Looks again: resource packs can change while the game runs. */
	public static List<MenuSource> refresh() {
		List<MenuSource> found;
		try {
			found = detect();
		} catch (RuntimeException | LinkageError e) {
			LOGGER.warn("Artlyrics: couldn't look for other main menus", e);
			found = List.of();
		}
		current = found;
		return found;
	}

	private static List<MenuSource> detect() {
		Map<String, MenuSource> out = new LinkedHashMap<>();
		FabricLoader loader = FabricLoader.getInstance();
		for (ModContainer mod : loader.getAllMods()) {
			ModMetadata meta = mod.getMetadata();
			if (ignored(meta.getId()) || mod.getContainingMod().isPresent()) {
				continue;
			}
			if (KNOWN.containsKey(meta.getId()) || saysMenu(meta.getName() + " " + meta.getDescription())) {
				MenuSource s = modSource(mod);
				out.putIfAbsent(s.id(), s);
			}
		}
		for (String path : TITLE_ASSETS) {
			List<Resource> stack;
			try {
				stack = Mc.resourceStack(path);
			} catch (RuntimeException e) {
				continue;
			}
			for (Resource r : stack) {
				String packId = r.sourcePackId();
				if (packId.startsWith("file/")) {
					MenuSource s = packSource(r, packId);
					out.putIfAbsent(s.id(), s);
				} else if (!ignored(packId)) {
					// A mod that ships its own title pictures.
					loader.getModContainer(packId).ifPresent(m -> {
						MenuSource s = modSource(m);
						out.putIfAbsent(s.id(), s);
					});
				}
			}
		}
		return List.copyOf(out.values());
	}

	private static boolean ignored(String id) {
		return IGNORED.contains(id) || id.startsWith("fabric-") || id.startsWith("fabric_");
	}

	/** A mod that says it has its own main menu ("its own main menu", "a custom title screen", ...). */
	static boolean saysMenu(String text) {
		String t = text.toLowerCase(Locale.ROOT);
		boolean menu = false;
		for (String w : MENU_WORDS) {
			menu |= t.contains(w);
		}
		if (!menu) {
			return false;
		}
		for (String w : CUSTOM_WORDS) {
			if (t.contains(w)) {
				return true;
			}
		}
		return false;
	}

	private static MenuSource modSource(ModContainer mod) {
		ModMetadata meta = mod.getMetadata();
		String id = meta.getId();
		String version = meta.getVersion().getFriendlyString();
		int plus = version.indexOf('+');
		if (plus > 0) {
			version = version.substring(0, plus);
		}
		CoverImage icon = ICONS.computeIfAbsent("mod:" + id, k -> meta.getIconPath(64)
				.flatMap(mod::findPath)
				.map(MenuSources::read)
				.map(bytes -> CoverDecoder.decode(bytes, k))).orElse(null);
		return new MenuSource(MenuSource.Kind.MOD, "mod:" + id, KNOWN.getOrDefault(id, meta.getName()), version, icon);
	}

	private static MenuSource packSource(Resource r, String packId) {
		String name = MenuSource.packName(r.source().location().title().getString());
		CoverImage icon = ICONS.computeIfAbsent("pack:" + packId, k -> {
			try {
				IoSupplier<InputStream> png = r.source().getRootResource("pack.png");
				if (png == null) {
					return Optional.empty();
				}
				try (InputStream in = png.get()) {
					return Optional.ofNullable(CoverDecoder.decode(in.readAllBytes(), k));
				}
			} catch (Exception e) {
				return Optional.empty();
			}
		}).orElse(null);
		return new MenuSource(MenuSource.Kind.PACK, "pack:" + packId, name, "", icon);
	}

	private static byte @Nullable [] read(Path path) {
		try {
			return Files.readAllBytes(path);
		} catch (Exception e) {
			return null;
		}
	}
}
