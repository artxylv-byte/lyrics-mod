package com.artlyrics.ui;

import com.artlyrics.cover.CoverImage;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Something else in the game that brings its own main menu: a mod (like Toad's Visuals) or a resource pack that
 * repaints Minecraft's title screen.
 *
 * @param id      stable id for remembering, {@code "mod:<mod id>"} or {@code "pack:<pack id>"}
 * @param name    what to call it, e.g. "Toad's Visuals"
 * @param version the mod's version, or empty
 * @param icon    its icon (the mod's icon or the pack's pack.png), if it has one
 */
public record MenuSource(Kind kind, String id, String name, String version, @Nullable CoverImage icon) {
	public enum Kind {
		MOD, PACK
	}

	/**
	 * What to call the other menu: the mods' names when there are mods (they replace the title screen), otherwise
	 * the resource pack's, otherwise {@code minecraft}.
	 */
	public static String displayName(List<MenuSource> sources, String minecraft) {
		List<String> mods = new ArrayList<>();
		List<String> packs = new ArrayList<>();
		for (MenuSource s : sources) {
			(s.kind == Kind.MOD ? mods : packs).add(s.name);
		}
		if (!mods.isEmpty()) {
			return mods.size() == 1 ? mods.get(0) : mods.get(0) + " + " + (mods.size() - 1);
		}
		if (!packs.isEmpty()) {
			return packs.get(packs.size() - 1);
		}
		return minecraft;
	}

	/** The ids, sorted and comma separated, for {@code menuSourcesSeen}. */
	public static String signature(List<MenuSource> sources) {
		return String.join(",", sources.stream().map(MenuSource::id).sorted().distinct().toList());
	}

	/** The sources in {@code sources} that {@code seen} (a {@link #signature}) didn't have. */
	public static List<MenuSource> unseen(List<MenuSource> sources, String seen) {
		// Matched as ",id," inside ",seen,", so a pack file name with a comma in it still matches itself.
		String known = "," + (seen == null ? "" : seen) + ",";
		return sources.stream().filter(s -> !known.contains("," + s.id + ",")).toList();
	}

	/** A pack's file name without ".zip", which is how the game lists folder packs. */
	public static String packName(String title) {
		String t = title.strip();
		return t.toLowerCase(Locale.ROOT).endsWith(".zip") ? t.substring(0, t.length() - 4) : t;
	}
}
