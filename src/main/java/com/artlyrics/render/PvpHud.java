package com.artlyrics.render;

import com.artlyrics.Artlyrics;
import com.artlyrics.compat.Mc;
import com.artlyrics.config.ArtlyricsConfig;
import com.artlyrics.pvp.ClickCounter;
import com.artlyrics.ui.Canvas;
import com.artlyrics.ui.HudData;
import com.artlyrics.ui.PvpHudView;
import com.artlyrics.ui.SongCardView;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The armor display and PvP pieces on the HUD, with what the game says (see {@link PvpHudView} for the drawing). */
public final class PvpHud {
	private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
	private static final Map<String, Item> SAMPLE_ITEMS = Map.of(
			"netherite_helmet", Items.NETHERITE_HELMET, "netherite_chestplate", Items.NETHERITE_CHESTPLATE,
			"diamond_leggings", Items.DIAMOND_LEGGINGS, "diamond_boots", Items.DIAMOND_BOOTS,
			"netherite_sword", Items.NETHERITE_SWORD, "golden_apple", Items.GOLDEN_APPLE);

	public static final PvpHud INSTANCE = new PvpHud();

	private final PvpHudView view = new PvpHudView();
	private final ClickCounter clicks = new ClickCounter();
	/** The longest each effect was seen with, for its bar. */
	private final Map<String, Integer> longest = new HashMap<>();

	private PvpHud() {
	}

	/** Called every frame from the HUD. */
	public void draw(Canvas c) {
		Artlyrics mod = Artlyrics.get();
		Minecraft mc = Minecraft.getInstance();
		if (mod == null || mc.player == null) {
			return;
		}
		long now = System.nanoTime();
		poll(mc, now);
		ArtlyricsConfig config = mod.config();
		if (Mc.hudHidden(mc) || SongCardView.hudHidden || !(config.armorHud || config.statsHud || config.keysHud || config.potionHud)) {
			return;
		}
		view.drawHud(c, config, live(mc, now), now);
	}

	/** Counts clicks; called every frame. */
	public void poll(Minecraft mc, long now) {
		boolean playing = Mc.screen(mc) == null;
		clicks.poll(playing && mc.options.keyAttack.isDown(), playing && mc.options.keyUse.isDown(), now);
	}

	/** Made-up values with real items, for the settings previews and the layout editor. */
	public static HudData sample(long now) {
		return HudData.sample(now, id -> {
			Item item = SAMPLE_ITEMS.get(id);
			return item == null ? null : new ItemStack(item);
		});
	}

	/** What the player is wearing, pressing and under the effect of now. */
	public HudData live(Minecraft mc, long now) {
		LocalPlayer player = mc.player;
		List<HudData.Gear> armor = new ArrayList<>();
		List<HudData.Gear> hands = new ArrayList<>();
		List<HudData.Effect> effects = new ArrayList<>();
		if (player != null) {
			for (EquipmentSlot slot : ARMOR) {
				ItemStack stack = player.getItemBySlot(slot);
				if (!stack.isEmpty()) {
					armor.add(gear(stack));
				}
			}
			for (ItemStack stack : new ItemStack[] {player.getMainHandItem(), player.getOffhandItem()}) {
				if (!stack.isEmpty()) {
					hands.add(gear(stack));
				}
			}
			for (MobEffectInstance e : player.getActiveEffects()) {
				if (!e.showIcon()) {
					continue;
				}
				Holder<MobEffect> holder = e.getEffect();
				String key = holder.getRegisteredName();
				int max = Math.max(e.getDuration(), longest.getOrDefault(key, 0));
				longest.put(key, max);
				// Minecraft's own effects have their icon in its sprites; other mods' are drawn as a colored dot.
				String sprite = key.startsWith("minecraft:") ? "mob_effect/" + key.substring("minecraft:".length()) : null;
				MobEffect effect = holder.value();
				effects.add(new HudData.Effect(sprite, effect.getDisplayName().getString(), e.getAmplifier(), e.getDuration(), max,
						e.isInfiniteDuration(), effect.getCategory() == MobEffectCategory.HARMFUL, effect.getColor() & 0xFFFFFF));
			}
			longest.keySet().removeIf(k -> player.getActiveEffects().stream().noneMatch(e -> e.getEffect().getRegisteredName().equals(k)));
			effects.sort(Comparator.comparing(HudData.Effect::harmful).thenComparing(e -> -e.ticks()));
		}
		int ping = -1;
		ClientPacketListener connection = mc.getConnection();
		if (connection != null && player != null && !mc.isLocalServer()) {
			PlayerInfo info = connection.getPlayerInfo(player.getUUID());
			if (info != null) {
				ping = info.getLatency();
			}
		}
		int fps = mc.getFps();
		int left = clicks.left(now);
		int right = clicks.right(now);
		int pingMs = ping;
		return new HudData() {
			@Override
			public List<Gear> armor() {
				return armor;
			}

			@Override
			public List<Gear> hands() {
				return hands;
			}

			@Override
			public int fps() {
				return fps;
			}

			@Override
			public int pingMs() {
				return pingMs;
			}

			@Override
			public int leftCps() {
				return left;
			}

			@Override
			public int rightCps() {
				return right;
			}

			@Override
			public boolean down(Key key) {
				return mapping(mc, key).isDown();
			}

			@Override
			public String keyLabel(Key key) {
				return switch (key) {
					case ATTACK -> "LMB";
					case USE -> "RMB";
					case JUMP -> "";
					default -> {
						String label = mapping(mc, key).getTranslatedKeyMessage().getString().toUpperCase(Locale.ROOT);
						yield label.length() > 3 ? label.substring(0, 3) : label;
					}
				};
			}

			@Override
			public List<Effect> effects() {
				return effects;
			}
		};
	}

	private static KeyMapping mapping(Minecraft mc, HudData.Key key) {
		return switch (key) {
			case FORWARD -> mc.options.keyUp;
			case LEFT -> mc.options.keyLeft;
			case BACK -> mc.options.keyDown;
			case RIGHT -> mc.options.keyRight;
			case JUMP -> mc.options.keyJump;
			case ATTACK -> mc.options.keyAttack;
			case USE -> mc.options.keyUse;
		};
	}

	private static HudData.Gear gear(ItemStack stack) {
		boolean wears = stack.isDamageableItem();
		return new HudData.Gear(stack, stack.getHoverName().getString(), wears ? stack.getDamageValue() : 0, wears ? stack.getMaxDamage() : 0,
				stack.getCount());
	}
}
