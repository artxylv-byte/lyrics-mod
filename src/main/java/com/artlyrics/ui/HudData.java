package com.artlyrics.ui;

import java.util.List;

/**
 * What the armor and PvP HUD pieces show: read from the game while playing, made up for the settings previews and
 * tests ({@link #sample}).
 */
public interface HudData {
	/** The movement keys and mouse buttons the keystrokes display shows. */
	enum Key {
		FORWARD, LEFT, BACK, RIGHT, JUMP, ATTACK, USE
	}

	/**
	 * A worn or held item: {@code stack} is the Minecraft item (drawn with {@link Canvas#item}), {@code maxDamage} 0 for
	 * items that don't wear out.
	 */
	record Gear(Object stack, String name, int damage, int maxDamage, int count) {
		public boolean wears() {
			return maxDamage > 0;
		}

		/** How much is left, 0..1. */
		public float left() {
			return maxDamage <= 0 ? 1f : Math.max(0f, Math.min(1f, (maxDamage - damage) / (float) maxDamage));
		}

		public int remaining() {
			return Math.max(0, maxDamage - damage);
		}
	}

	/**
	 * An active potion effect. {@code sprite} is its icon in Minecraft's GUI sprites, {@code maxTicks} the longest it
	 * was seen with (for the bar), {@code rgb} the effect's color.
	 */
	record Effect(String sprite, String name, int amplifier, int ticks, int maxTicks, boolean infinite, boolean harmful, int rgb) {
		public float left() {
			return infinite || maxTicks <= 0 ? 1f : Math.max(0f, Math.min(1f, ticks / (float) maxTicks));
		}
	}

	/** Head, chest, legs, feet: only the slots that have something in them. */
	List<Gear> armor();

	/** Main hand, then off hand: only the hands holding something. */
	List<Gear> hands();

	int fps();

	/** Round trip to the server in milliseconds, or -1 when unknown (single player). */
	int pingMs();

	int leftCps();

	int rightCps();

	boolean down(Key key);

	/** The key it's bound to, e.g. "W". */
	String keyLabel(Key key);

	List<Effect> effects();

	/**
	 * Made-up values for previews: worn armor, a sword, a couple of effects, a few keys held. {@code stacks} makes the
	 * item for an item id ("netherite_helmet"), or null where there are no items (tests).
	 */
	static HudData sample(long now, java.util.function.Function<String, Object> stacks) {
		double t = now / 1e9;
		boolean pulse = (int) (t * 2.5) % 3 == 0;
		return new HudData() {
			@Override
			public List<Gear> armor() {
				return List.of(new Gear(stacks.apply("netherite_helmet"), "Helmet", 40, 407, 1),
						new Gear(stacks.apply("netherite_chestplate"), "Chestplate", 210, 592, 1),
						new Gear(stacks.apply("diamond_leggings"), "Leggings", 120, 495, 1),
						new Gear(stacks.apply("diamond_boots"), "Boots", 390, 429, 1));
			}

			@Override
			public List<Gear> hands() {
				return List.of(new Gear(stacks.apply("netherite_sword"), "Sword", 300, 2031, 1),
						new Gear(stacks.apply("golden_apple"), "Golden Apple", 0, 0, 12));
			}

			@Override
			public int fps() {
				return 144;
			}

			@Override
			public int pingMs() {
				return 38;
			}

			@Override
			public int leftCps() {
				return 11;
			}

			@Override
			public int rightCps() {
				return 3;
			}

			@Override
			public boolean down(Key key) {
				return key == Key.FORWARD || (key == Key.ATTACK && pulse) || (key == Key.RIGHT && !pulse);
			}

			@Override
			public String keyLabel(Key key) {
				return switch (key) {
					case FORWARD -> "W";
					case LEFT -> "A";
					case BACK -> "S";
					case RIGHT -> "D";
					case JUMP -> "";
					case ATTACK -> "LMB";
					case USE -> "RMB";
				};
			}

			@Override
			public List<Effect> effects() {
				return List.of(new Effect("mob_effect/speed", "Speed", 1, 1640, 3600, false, false, 0x33EBFF),
						new Effect("mob_effect/strength", "Strength", 0, 160, 1800, false, false, 0xFFC700),
						new Effect("mob_effect/poison", "Poison", 0, 300, 900, false, true, 0x87A363));
			}
		};
	}
}
