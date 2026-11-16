package net.vowkeeper.client;

import net.minecraft.client.Minecraft;

import net.vowkeeper.core.Ledger;
import net.vowkeeper.core.View;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Reminders for tasks that are scheduled for a time of day in Super Productivity. A heads-up some minutes before is a
 * card on the HUD. When it's time: a card and a chime, and (if the player wants it, and the world can be paused) a
 * short pause screen. Everything here happens on the client; nothing is sent anywhere.
 *
 * With the timers: the task a Task Flow is working on is never announced (you're on it). While a lock screen or a
 * break screen is up, the notice is shown on that screen instead of opening a second one.
 */
final class Reminders {
	private Reminders() {}

	static final long WINDOW = 10 * 60000L;
	static final Set<String> leadShown = new HashSet<>(), fired = new HashSet<>();
	static final Map<String, Long> snoozed = new HashMap<>();

	/** the card on the HUD */
	static String cardTitle;
	static long cardAt, cardSince, cardUntil;
	/** the task that is due now (shown on lock / break screens for a while) */
	static String nowKey, nowTitle;
	static long nowAt, nowUntil;
	/** due now, waiting for a moment when the game can be paused */
	static boolean pending;
	static long lastScan;

	static String key(View.Row r) { return r.id + "@" + r.timeAt; }

	static void tick(Minecraft mc) {
		ClientConfig cfg = ClientConfig.get();
		View v = ClientState.view;
		if (mc.player == null || v == null || !cfg.remind) { pending = false; return; }
		long now = System.currentTimeMillis();
		if (now - lastScan >= 1000) { lastScan = now; scan(mc, v, cfg, now); }
		if (pending) {
			if (now > nowUntil || !cfg.remindPause || nowTitle == null) pending = false;
			else if (ClientCompat.inGame(mc) && ClientCompat.canPause(mc)) {
				pending = false;
				mc.gui.setScreen(new ReminderScreen(nowKey, nowTitle, nowAt));
			}
		}
	}

	static void scan(Minecraft mc, View v, ClientConfig cfg, long now) {
		Ledger.FlowTask cur = ClientState.flowCurrent();
		long lead = Math.max(0, cfg.remindMinutes) * 60000L;
		for (View.Row r : v.rows) {
			if (r.timeAt == null || r.done || "note".equals(r.group) || ClientState.spDone(r.id)) continue;
			if (cur != null && cur.id.equals(r.id)) continue; // the flow is on it already
			String k = key(r);
			Long sn = snoozed.get(k);
			if (sn != null) {
				if (now >= sn) { snoozed.remove(k); fire(mc, cfg, r, now); }
				continue;
			}
			if (now >= r.timeAt) {
				if (now < r.timeAt + WINDOW && fired.add(k)) fire(mc, cfg, r, now);
			} else if (lead > 0 && now >= r.timeAt - lead && leadShown.add(k)) {
				card(r, now, 12000);
				Sfx.play("chime", 0.6f, 1.2f);
			}
		}
	}

	static void card(View.Row r, long now, long ms) {
		cardTitle = r.title; cardAt = r.timeAt; cardSince = now; cardUntil = now + ms;
	}

	static void fire(Minecraft mc, ClientConfig cfg, View.Row r, long now) {
		boolean pause = cfg.remindPause && ClientCompat.canPause(mc);
		card(r, now, pause ? 15000 : 45000);
		nowKey = key(r); nowTitle = r.title; nowAt = r.timeAt; nowUntil = now + WINDOW;
		pending = pause;
		Sfx.play("chime", 0.9f, 1f);
		Sfx.play("pling", 0.6f, 1f);
	}

	static void snooze(String key, int minutes) {
		snoozed.put(key, System.currentTimeMillis() + minutes * 60000L);
		nowTitle = null; pending = false; cardTitle = null;
	}

	static void dismiss() { nowTitle = null; pending = false; cardTitle = null; }

	static String clock(long at) {
		return java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
			.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
	}

	static String when(long at, long now) {
		long min = (at - now + 59999) / 60000;
		return at <= now ? "SCHEDULED NOW (" + clock(at) + ")" : "SCHEDULED IN " + min + " MIN (" + clock(at) + ")";
	}

	/** the HUD card: never takes the mouse or the keyboard */
	static void hudCard(Gfx g, int sw, int y) {
		long now = System.currentTimeMillis();
		if (cardTitle == null || now > cardUntil) return;
		String head = when(cardAt, now);
		int bw = Math.min(sw - 20, Math.max(200, Math.max(g.width(head), g.width(cardTitle)) + 36));
		int bh = 26, x = (sw - bw) / 2;
		float in = Math.min(1f, (now - cardSince) / 400f);
		y -= (int) ((1 - in) * 20);
		boolean due = cardAt <= now;
		g.rect(x, y, bw, bh, 0xD01C1810);
		g.rect(x, y, bw, 1, due ? 0xFFFFD86A : 0xFF6FB0FF);
		g.item("minecraft:clock", x + 5f, y + 5f, 16);
		g.text(head, x + 26, y + 4, due ? 0xFFFFD86A : 0xFF6FB0FF);
		g.text(g.fit(cardTitle, bw - 32), x + 26, y + 14, 0xFFF0E6CC, false);
	}

	/**
	 * For screens that already cover the game (the timer lock, a break): shows the task that is due now on that screen,
	 * so no second screen has to open. Returns the height used.
	 */
	static int banner(Gfx g, Ui ui, int sw, int y) {
		long now = System.currentTimeMillis();
		if (nowTitle == null || now > nowUntil) return 0;
		pending = false; // seen here
		String head = "Scheduled now (" + clock(nowAt) + "): " + nowTitle;
		int bw = Math.min(sw - 40, g.width(head) + 60);
		int x = (sw - bw) / 2;
		g.rect(x, y, bw, 18, 0xE02A2210);
		g.outline(x, y, bw, 18, 0xFFFFD86A);
		g.text(g.fit(head, bw - 50), x + 6, y + 5, 0xFFFFD86A, false);
		ui.button(g, x + bw - 40, y + 2, 38, "OK", true, Reminders::dismiss, "Hide this notice.");
		return 22;
	}
}
