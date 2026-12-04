package net.vowkeeper.client;

import net.fabricmc.loader.api.FabricLoader;

import net.vowkeeper.core.Json;

import java.nio.file.Files;
import java.nio.file.Path;

/** config/vowkeeper-client.json: the SP connection and how Vowkeeper looks and sounds. Never sent to the server. */
public class ClientConfig {
	/** no longer used: pasted tokens are kept per computer in vowkeeper-tokens.json (an old one here is moved there) */
	public String token = "";
	public String spUrl = "http://127.0.0.1:3876";
	public int pollSeconds = 60;
	/** 0..1 */
	public float volume = 0.8f;
	/** reveals start at their final frame */
	public boolean quickReveals = false;
	public boolean particles = true;
	public boolean screenFx = true;
	/** top_left | top_right | custom | hidden */
	public String hudPosition = "top_left";
	/** for "custom": where the panel sits, as a share of the free screen space (0 = left / top, 1 = right / bottom) */
	public float hudX = 0f, hudY = 0f;
	public boolean seenGuide = false;
	/** "auto" (the game's language), "en" or "de" */
	public String language = "auto";
	/** remind of tasks that are scheduled for a time of day in SP */
	public boolean remind = true;
	/** heads-up this many minutes before (0 = only when it's time) */
	public int remindMinutes = 10;
	/** when it's time: pause the game with a short notice (singleplayer only; a server can't be paused) */
	public boolean remindPause = true;
	/** timing a habit pauses the game (singleplayer); resuming stops the timer */
	public boolean habitPause = true;
	/** ask "how long do you want to play?" when joining a world; the last answer; a warning 5 minutes before the end */
	public boolean sessionAsk = false;
	public int sessionMin = 60;
	public boolean sessionWarn = true;
	/** the Kwezt line above the hotbar (only shown while the Kwezt app's helper runs on this computer) */
	public boolean kweztHud = true;

	private static ClientConfig instance;

	private static Path path() { return FabricLoader.getInstance().getConfigDir().resolve("vowkeeper-client.json"); }

	public static ClientConfig get() {
		if (instance == null) {
			try {
				if (Files.exists(path())) instance = Json.GSON.fromJson(Files.readString(path()), ClientConfig.class);
			} catch (Exception ignored) { }
			if (instance == null) instance = new ClientConfig();
			if (instance.pollSeconds < 15) instance.pollSeconds = 15;
			instance.save();
		}
		return instance;
	}

	public void save() {
		try { Files.writeString(path(), Json.PRETTY.toJson(this)); } catch (Exception ignored) { }
	}
}
