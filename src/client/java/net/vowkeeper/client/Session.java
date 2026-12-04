package net.vowkeeper.client;

import net.minecraft.client.Minecraft;

/**
 * "How long do you want to play?" (Setup: "Ask how long I'll play", off by default). Asked once after joining a world;
 * the status line counts down, a chime 5 minutes before the end and at the end. Leaving on time pays a little (server).
 */
final class Session {
	private Session() {}

	static long joinedAt, endAt;
	static int minutes;
	static boolean asked, warned, ended;

	static void reset() {
		joinedAt = System.currentTimeMillis();
		endAt = 0; minutes = 0; asked = false; warned = false; ended = false;
	}

	static void tick(Minecraft mc) {
		ClientConfig cfg = ClientConfig.get();
		if (mc.player == null || !cfg.sessionAsk) return;
		long now = System.currentTimeMillis();
		// ask once, a few seconds after joining, when the player is in the game
		if (!asked && joinedAt > 0 && now - joinedAt > 4000 && ClientCompat.inGame(mc) && ClientState.ledger() != null) {
			asked = true;
			mc.gui.setScreen(new SessionScreen());
		}
		if (endAt <= 0) return;
		if (!warned && cfg.sessionWarn && endAt - now <= 5 * 60000L) {
			warned = true;
			Sfx.play("chime", 0.6f, 0.9f);
			mc.player.sendSystemMessage(VowkeeperClient.msg("5 minutes of play time left."));
		}
		if (!ended && now >= endAt) {
			ended = true;
			Sfx.play("chime", 0.9f, 0.8f);
			Sfx.play("waiting", 0.6f, 1f);
			mc.player.sendSystemMessage(VowkeeperClient.msg("Your play time is up. Leave within 5 minutes to keep your word."));
		}
	}

	static void choose(int min) {
		minutes = min;
		endAt = min > 0 ? System.currentTimeMillis() + min * 60000L : 0;
		warned = false; ended = false;
		if (min > 0) { ClientConfig c = ClientConfig.get(); c.sessionMin = min; c.save(); }
		ClientState.action("session", "", min);
	}

	static String hudLine() {
		if (endAt <= 0 || !ClientConfig.get().sessionAsk) return null;
		long left = endAt - System.currentTimeMillis();
		if (left <= 0) return "Play time is up: leave within " + Math.max(0, (left + 5 * 60000L + 59999) / 60000L) + " min to keep your word";
		return "Play time left: " + net.vowkeeper.core.Pomodoro.clock(left);
	}
}
