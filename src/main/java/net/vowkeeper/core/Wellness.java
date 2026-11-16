package net.vowkeeper.core;

/**
 * Break reminders while playing (digital wellbeing). Pure Java, driven by real time. Three kinds, each with its own toggle:
 * <ul>
 * <li>"eye": every 20 minutes, look at something far away for 20 seconds (the 20-20-20 rule)</li>
 * <li>"move": every 45 minutes, get up and move for 2 minutes</li>
 * <li>"rest": every 2 hours, a real break of 10 minutes</li>
 * </ul>
 * A reminder is only an offer: the player takes it when it suits them (and is paid for it), says "not now", or lets it fade.
 * Nothing is ever taken away for ignoring one.
 */
public final class Wellness {
	private Wellness() {}

	public static final String[] KINDS = {"rest", "move", "eye"}; // biggest first
	static final long MIN = 60000L;

	public static int everyMin(Config c, String kind) {
		return switch (kind) { case "rest" -> c.restEveryMin; case "move" -> c.moveEveryMin; default -> c.eyeEveryMin; };
	}

	public static int seconds(Config c, String kind) {
		return switch (kind) { case "rest" -> c.restSeconds; case "move" -> c.moveSeconds; default -> c.eyeSeconds; };
	}

	public static int reward(Config c, String kind) {
		return switch (kind) { case "rest" -> c.restReward; case "move" -> c.moveReward; default -> c.eyeReward; };
	}

	public static boolean on(Ledger.Well w, String kind) {
		return switch (kind) { case "rest" -> w.rest; case "move" -> w.move; default -> w.eye; };
	}

	public static String title(String kind) {
		return switch (kind) { case "rest" -> "Time for a real break"; case "move" -> "Get up and move"; default -> "Rest your eyes"; };
	}

	public static String advice(Config c, String kind) {
		return switch (kind) {
			case "rest" -> "You've been playing for a while. Step away for " + span(c.restSeconds) + ": drink something, get some air.";
			case "move" -> "Stand up, stretch and walk around for " + span(c.moveSeconds) + ". Your blood vessels will thank you.";
			default -> "Look out of a window, at something far away, for " + span(c.eyeSeconds) + ".";
		};
	}

	public static String span(int seconds) {
		return seconds >= 120 ? (seconds / 60) + " minutes" : seconds >= 60 ? "a minute" : seconds + " seconds";
	}

	static long at(Ledger.Well w, String kind) {
		return switch (kind) { case "rest" -> w.restAt; case "move" -> w.moveAt; default -> w.eyeAt; };
	}

	/** a break of one kind also counts as the smaller ones: a walk rests the eyes too */
	static void reset(Ledger.Well w, String kind, long t) {
		if (kind.equals("rest")) { w.restAt = t; w.moveAt = t; w.eyeAt = t; }
		else if (kind.equals("move")) { w.moveAt = t; w.eyeAt = t; }
		else w.eyeAt = t;
	}

	/** the play session starts (join): all clocks start now */
	public static void sessionStart(Ledger L, long now) {
		Ledger.Well w = L.well;
		w.restAt = w.moveAt = w.eyeAt = now;
		w.due = null;
		w.lastTick = now;
	}

	/**
	 * Call about once a second while the player is online. Returns true when a reminder was just offered.
	 * @param busy true while a Potato Timer flow runs (it has its own breaks)
	 */
	public static boolean tick(Ledger L, long now, Config cfg, boolean busy) {
		Ledger.Well w = L.well;
		// the game stood still for a while (paused, or away): that was a break, just not a claimed one
		if (w.lastTick > 0 && now - w.lastTick > 5 * MIN) {
			long gap = now - w.lastTick;
			for (String k : KINDS) if (gap >= seconds(cfg, k) * 1000L) { reset(w, k, now); break; }
			w.due = null;
		}
		w.lastTick = now;
		if (busy) { w.restAt = w.moveAt = w.eyeAt = now; w.due = null; return false; }
		if (w.due != null) {
			// switched off meanwhile, or the offer faded: no reward, no penalty, the clock starts again
			if (!on(w, w.due) || now - w.dueSince > cfg.breakOfferMin * MIN) { reset(w, w.due, now); w.due = null; }
			return false;
		}
		for (String k : KINDS) {
			if (!on(w, k)) continue;
			if (now - at(w, k) >= everyMin(cfg, k) * MIN) {
				w.due = k;
				w.dueSince = now;
				w.offered = k;
				w.offeredAt = now;
				w.claimed = false;
				return true;
			}
		}
		return false;
	}

	/** The player took the break that was offered. Returns the Favor paid (0 when nothing was due). */
	public static int done(Ledger L, String kind, long now, Config cfg) {
		Ledger.Well w = L.well;
		// valid for the break that was offered, once, and for long enough to actually take it: in a paused singleplayer
		// world the claim only arrives after the break, when the offer itself may already have faded
		long window = (cfg.breakOfferMin * 60L + seconds(cfg, kind) + 600) * 1000L;
		if (w.offered == null || !w.offered.equals(kind) || w.claimed || now - w.offeredAt > window) return 0;
		w.claimed = true;
		if (kind.equals(w.due)) w.due = null;
		reset(w, kind, now);
		int amount = Math.max(0, reward(cfg, kind));
		// like every reward, half of it pays off Debt first
		int paid = L.debt > 0 ? Math.min(L.debt, amount / 2) : 0;
		L.debt -= paid;
		L.favor += amount - paid;
		L.lifetime += amount;
		L.stats.breaks++;
		Engine.log(L, now, title(kind), "Break taken", amount - paid, -paid);
		return amount;
	}

	/** "Not now": ask again in a while (a third of the usual interval, at least 5 minutes) */
	public static void notNow(Ledger L, long now, Config cfg) {
		Ledger.Well w = L.well;
		if (w.due == null) return;
		long every = everyMin(cfg, w.due) * MIN;
		long again = Math.max(5 * MIN, every / 3);
		long t = now - every + again;
		switch (w.due) { case "rest" -> w.restAt = t; case "move" -> w.moveAt = t; default -> w.eyeAt = t; }
		w.due = null;
	}
}
