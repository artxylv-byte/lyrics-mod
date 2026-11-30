package com.artlyrics.pvp;

import com.artlyrics.Artlyrics;
import com.artlyrics.config.ArtlyricsConfig;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** "Clear view" settings, read by the small hooks into Minecraft's drawing (see the mixins in each version's compat). */
public final class PvpTweaks {
	private PvpTweaks() {
	}

	private static ArtlyricsConfig config() {
		Artlyrics mod = Artlyrics.get();
		return mod == null ? null : mod.config();
	}

	/** How far down to move the fire drawn over the screen when you burn. */
	public static float fireOffset() {
		ArtlyricsConfig c = config();
		return c == null ? 0f : c.fireLower * 0.34f;
	}

	/** Scale for the totem that pops up when it saves you. */
	public static float totemScale() {
		ArtlyricsConfig c = config();
		return c == null ? 1f : c.totemSize;
	}

	/** Scale for an item held in first person: shields and totems can be made smaller. 1 = unchanged. */
	public static float handScale(ItemStack stack, ItemDisplayContext context) {
		ArtlyricsConfig c = config();
		if (c == null || c.shieldSize >= 0.999f || !context.firstPerson()) {
			return 1f;
		}
		return stack.is(Items.SHIELD) || stack.is(Items.TOTEM_OF_UNDYING) ? c.shieldSize : 1f;
	}
}
