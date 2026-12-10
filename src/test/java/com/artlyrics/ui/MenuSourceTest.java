package com.artlyrics.ui;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MenuSourceTest {
	private static MenuSource mod(String id, String name) {
		return new MenuSource(MenuSource.Kind.MOD, "mod:" + id, name, "1.0", null);
	}

	private static MenuSource pack(String file) {
		return new MenuSource(MenuSource.Kind.PACK, "file/" + file, MenuSource.packName(file), "", null);
	}

	@Test
	void namesTheOtherMenu() {
		assertEquals("Minecraft", MenuSource.displayName(List.of(), "Minecraft"));
		assertEquals("Toad's Visuals", MenuSource.displayName(List.of(pack("Faithful.zip"), mod("toadsvisuals", "Toad's Visuals")), "Minecraft"));
		assertEquals("Toad's Visuals + 1", MenuSource.displayName(List.of(mod("toadsvisuals", "Toad's Visuals"), mod("fancymenu", "FancyMenu")), "Minecraft"));
		assertEquals("Faithful", MenuSource.displayName(List.of(pack("Faithful.zip")), "Minecraft"));
	}

	@Test
	void asksAgainOnlyForNewMenus() {
		MenuSource toads = mod("toadsvisuals", "Toad's Visuals");
		MenuSource odd = pack("Sky, Night & Day.zip");
		String seen = MenuSource.signature(List.of(odd, toads));
		assertTrue(MenuSource.unseen(List.of(toads, odd), seen).isEmpty(), "nothing new, even with a comma in a pack's name");
		assertTrue(MenuSource.unseen(List.of(toads), seen).isEmpty(), "a menu taken away isn't news");
		MenuSource fancy = mod("fancymenu", "FancyMenu");
		assertEquals(List.of(fancy), MenuSource.unseen(List.of(toads, fancy, odd), seen));
		assertEquals(List.of(toads), MenuSource.unseen(List.of(toads), ""), "remembered before menus were tracked: ask once");
	}
}
