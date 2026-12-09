package com.artlyrics.render;

import com.artlyrics.Artlyrics;
import com.artlyrics.compat.Mc;
import com.artlyrics.ui.Canvas;
import com.artlyrics.ui.ExtrasView;
import com.artlyrics.ui.SongCardView;
import com.artlyrics.ui.UiHost;
import net.minecraft.client.Minecraft;

/** The song pop-up and the screen glow on the HUD (see {@link ExtrasView}). */
public final class ExtrasHud {
	public static final ExtrasHud INSTANCE = new ExtrasHud();

	private final ExtrasView view = new ExtrasView();
	private UiHost host;

	private ExtrasHud() {
	}

	/** Shows the song pop-up again for the song playing now (the screenshot test uses it). */
	public void showToastAgain() {
		view.forgetSong();
	}

	public void draw(Canvas c) {
		Artlyrics mod = Artlyrics.get();
		Minecraft mc = Minecraft.getInstance();
		if (mod == null || Mc.hudHidden(mc) || SongCardView.hudHidden) {
			return;
		}
		if (host == null) {
			host = mod.uiHost(() -> { });
		}
		long now = System.nanoTime();
		mod.tracker().frame(now);
		view.drawHud(c, host, Beat.pulse(), now);
	}
}
