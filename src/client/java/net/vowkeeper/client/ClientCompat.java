package net.vowkeeper.client;

import net.minecraft.client.Minecraft;

/** Client calls that may change between Minecraft versions, kept in one place. */
final class ClientCompat {
	private ClientCompat() {}

	/** the player is in the world with no screen open (the mouse steers the camera) */
	static boolean inGame(Minecraft mc) {
		try { return mc.player != null && mc.mouseHandler.isMouseGrabbed(); } catch (Throwable t) { return false; }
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
