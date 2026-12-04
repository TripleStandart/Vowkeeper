package net.vowkeeper.client;

import net.minecraft.client.Minecraft;

import net.vowkeeper.core.Ledger;
import net.vowkeeper.core.Pomodoro;
import net.vowkeeper.core.View;
import net.vowkeeper.core.Wellness;

/**
 * The break reminders' clocks, in the game window (see {@link Wellness}). Each kind counts only time the player is really
 * at the screen (window focused, mouse or keys used within 90 seconds), on its own, whatever the other reminders do.
 */
final class Breaks {
	private Breaks() {}

	static Wellness.Clocks clocks = new Wellness.Clocks();
	static long lastMs, lastInput, offeredAt;

	/** a new play session: all clocks start at zero */
	static void reset() {
		clocks = new Wellness.Clocks();
		lastMs = 0;
		lastInput = System.currentTimeMillis();
	}

	static void tick(Minecraft mc) {
		long now = System.currentTimeMillis();
		long dt = lastMs == 0 ? 0 : now - lastMs;
		lastMs = now;
		Ledger L = ClientState.ledger();
		View v = ClientState.view;
		if (mc.player == null || L == null || L.well == null || v == null || v.wellEvery == null) return;
		if (ClientCompat.inputSeen(mc)) lastInput = now;
		boolean here = ClientCompat.windowActive(mc) && now - lastInput < Wellness.IDLE_AFTER;
		boolean hold = Pomodoro.active(L.pomo) || L.habitTimer != null || PotatoLockScreen.locked()
			|| now - BreakScreen.lastDrawn < 1000 || now - ReminderScreen.lastDrawn < 1000;
		boolean[] on = {L.well.rest, L.well.move, L.well.eye};
		String offered = Wellness.tick(clocks, dt, here, hold, v.wellEvery, v.wellSeconds, on, v.breakOfferMin);
		if (offered != null) {
			offeredAt = now;
			Sfx.play("chime", 0.5f, 0.8f);
		}
	}

	/** the reminder on offer now, or null */
	static String offered() { return clocks.offered; }

	static int index() { return Wellness.index(clocks.offered); }

	/** B: take the offered break */
	static void take(Minecraft mc) {
		View v = ClientState.view;
		String k = clocks.offered;
		int i = Wellness.index(k);
		if (k == null || v == null || i < 0) return;
		Wellness.take(clocks, k);
		mc.gui.setScreen(new BreakScreen(k, v.wellSeconds[i], v.wellReward[i], Wellness.title(k), Wellness.advice(k, v.wellSeconds[i])));
	}

	/** N: not now */
	static void notNow() {
		View v = ClientState.view;
		int i = index();
		if (v == null || i < 0) return;
		Wellness.notNow(clocks, v.wellEvery[i]);
		Sfx.play("click", 0.4f, 0.9f);
	}

	/** minutes at the screen until each kind's next reminder (for the Setup tab), or -1 when it's off */
	static int minutesLeft(int i) {
		View v = ClientState.view;
		Ledger L = ClientState.ledger();
		if (v == null || L == null) return -1;
		boolean on = i == 0 ? L.well.rest : i == 1 ? L.well.move : L.well.eye;
		if (!on) return -1;
		return (int) Math.max(0, (v.wellEvery[i] * 60000L - clocks.played[i] + 59999) / 60000L);
	}
}
