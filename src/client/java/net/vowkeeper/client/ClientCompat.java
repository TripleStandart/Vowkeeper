package net.vowkeeper.client;

import net.minecraft.client.Minecraft;

/** Client calls that may change between Minecraft versions, kept in one place. */
final class ClientCompat {
	private ClientCompat() {}

	/** the player is in the world with no screen open (the mouse steers the camera) */
	static boolean inGame(Minecraft mc) {
		try { return mc.player != null && mc.mouseHandler.isMouseGrabbed(); } catch (Throwable t) { return false; }
	}

	/** the game window has the focus (unknown = yes) */
	static boolean windowActive(Minecraft mc) {
		try { return mc.isWindowActive(); } catch (Throwable t) { return true; }
	}

	static double mx = Double.NaN, my = Double.NaN;
	static float yaw, pitch;

	/** the player used the mouse or a key since the last call (turned, moved the pointer, held a key) */
	static boolean inputSeen(Minecraft mc) {
		boolean seen = false;
		try {
			double x = mc.mouseHandler.xpos(), y = mc.mouseHandler.ypos();
			if (!Double.isNaN(mx) && (Math.abs(x - mx) > 0.5 || Math.abs(y - my) > 0.5)) seen = true;
			mx = x;
			my = y;
		} catch (Throwable t) { seen = true; }
		try {
			if (mc.player != null) {
				float a = mc.player.getYRot(), b = mc.player.getXRot();
				if (Math.abs(a - yaw) > 0.01f || Math.abs(b - pitch) > 0.01f) seen = true;
				yaw = a;
				pitch = b;
			}
		} catch (Throwable ignored) { }
		try {
			for (net.minecraft.client.KeyMapping k : mc.options.keyMappings) if (k.isDown()) { seen = true; break; }
		} catch (Throwable ignored) { }
		return seen;
	}

	/** the game's language setting, e.g. "de_de" */
	static String gameLanguage(Minecraft mc) {
		try { return mc.options.languageCode; } catch (Throwable t) { return "en_us"; }
	}

	/** a pause screen really stops the world: singleplayer that isn't opened to LAN */
	static boolean canPause(Minecraft mc) {
		try { return mc.hasSingleplayerServer() && mc.getSingleplayerServer() != null && !mc.getSingleplayerServer().isPublished(); }
		catch (Throwable t) { return false; }
	}
}
