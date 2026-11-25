package net.vowkeeper.core;

/**
 * Break reminders while playing (digital wellbeing). Three kinds, each with its own toggle and its own clock:
 * <ul>
 * <li>"eye": after 20 minutes at the screen, look at something far away for 20 seconds (the 20-20-20 rule)</li>
 * <li>"move": after 45 minutes at the screen, get up and move for 2 minutes</li>
 * <li>"rest": after 2 hours at the screen, a real break of 10 minutes</li>
 * </ul>
 * A reminder is only an offer: the player takes it when it suits them (and is paid for it), says "not now", or lets it fade.
 * Nothing is ever taken away for ignoring one.
 *
 * The clocks ({@link Clocks}) run in the game window, not on the server: only the window knows whether the player is
 * really there (window focused, mouse or keys used within the last 90 seconds). A singleplayer world stands still in
 * every pause menu, so server time can't tell reading the Vowbook from being away.
 * <ul>
 * <li>Each clock counts only time at the screen, and each runs on its own: taking, skipping or missing one reminder never
 * moves another clock.</li>
 * <li>Being away resets a clock only when the time away was a real break of that kind: 2 minutes for the eyes,
 * 4 minutes for moving, 20 minutes for a long break.</li>
 * <li>Two reminders due at once are offered one after the other (the bigger first).</li>
 * </ul>
 * The server pays a claimed break only when that kind is switched on and its last payment was at least half its interval
 * ago, so the reward can't be farmed.
 */
public final class Wellness {
	private Wellness() {}

	public static final String[] KINDS = {"rest", "move", "eye"}; // biggest first
	static final long MIN = 60000L, SEC = 1000L;
	/** no mouse or key input for this long: the player isn't at the screen right now */
	public static final long IDLE_AFTER = 90 * SEC;

	public static int index(String kind) {
		return switch (kind == null ? "" : kind) { case "rest" -> 0; case "move" -> 1; case "eye" -> 2; default -> -1; };
	}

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

	public static String advice(String kind, int seconds) {
		return switch (kind) {
			case "rest" -> "You've been playing for a while. Step away for " + span(seconds) + ": drink something, get some air.";
			case "move" -> "Stand up, stretch and walk around for " + span(seconds) + ". Your blood vessels will thank you.";
			default -> "Look out of a window, at something far away, for " + span(seconds) + ".";
		};
	}

	public static String span(int seconds) {
		return seconds >= 120 ? (seconds / 60) + " minutes" : seconds >= 60 ? "a minute" : seconds + " seconds";
	}

	/** time away that counts as a break of this kind (at least 2 minutes, so a short look away doesn't count) */
	public static long awayResets(int seconds) {
		return Math.max(2 * MIN, seconds * 2 * SEC);
	}

	// ------------------------------------------------------------------ the clocks (in the game window)

	/** One clock per kind, all independent. Lives in the game window for one play session. */
	public static class Clocks {
		/** time at the screen since each kind's last break, in ms (index: rest, move, eye) */
		public final long[] played = new long[3];
		/** how long the player has been away right now */
		public long away;
		/** the reminder on offer now, or null */
		public String offered;
		/** how long it has been on offer (time at the screen) */
		public long shown;
	}

	/**
	 * Advances the clocks. Call often (every client tick) with the real time that passed.
	 * @param dt     ms since the last call; a jump of more than 10 seconds (the game froze, the computer slept) counts as away
	 * @param here   the window is focused and the mouse or keys were used within {@link #IDLE_AFTER}
	 * @param hold   don't offer anything right now (a timer session runs, a break screen is open); the clocks keep running
	 * @param every  minutes between reminders, {@code seconds} break length, {@code on} toggles: index rest, move, eye
	 * @return the kind that was just offered, or null
	 */
	public static String tick(Clocks c, long dt, boolean here, boolean hold, int[] every, int[] seconds, boolean[] on, int offerMin) {
		if (dt <= 0) return null;
		if (dt > 10 * SEC) here = false;
		if (here) {
			c.away = 0;
			for (int i = 0; i < 3; i++) c.played[i] += dt;
		} else {
			c.away += dt;
			for (int i = 0; i < 3; i++) {
				if (c.away >= awayResets(seconds[i])) {
					c.played[i] = 0;
					// they were away long enough: that was the break, it just wasn't claimed
					if (KINDS[i].equals(c.offered)) c.offered = null;
				}
			}
		}
		for (int i = 0; i < 3; i++) if (!on[i]) {
			c.played[i] = 0;
			if (KINDS[i].equals(c.offered)) c.offered = null;
		}
		if (c.offered != null) {
			if (here) c.shown += dt;
			// not taken: it fades, without reward or penalty, and only its own clock starts again
			if (c.shown >= Math.max(1, offerMin) * MIN) {
				c.played[index(c.offered)] = 0;
				c.offered = null;
			}
			return null;
		}
		if (hold || !here) return null;
		for (int i = 0; i < 3; i++) {
			if (on[i] && every[i] > 0 && c.played[i] >= every[i] * MIN) {
				c.offered = KINDS[i];
				c.shown = 0;
				return c.offered;
			}
		}
		return null;
	}

	/** the player starts the offered break: its clock (only its own) starts again */
	public static void take(Clocks c, String kind) {
		int i = index(kind);
		if (i < 0) return;
		c.played[i] = 0;
		if (kind.equals(c.offered)) c.offered = null;
	}

	/** "Not now": the same kind is offered again in a third of its interval (at least 5 minutes at the screen) */
	public static void notNow(Clocks c, int everyMin) {
		int i = index(c.offered);
		if (i < 0) return;
		long every = everyMin * MIN;
		c.played[i] = Math.max(0, every - Math.max(5 * MIN, every / 3));
		c.offered = null;
	}

	// ------------------------------------------------------------------ paying (on the server)

	/** the play session starts (join): no break can be claimed before half its interval has passed */
	public static void sessionStart(Ledger L, long now) {
		L.well.since = now;
	}

	static long paidAt(Ledger.Well w, String kind) {
		return switch (kind) { case "rest" -> w.restPaid; case "move" -> w.movePaid; default -> w.eyePaid; };
	}

	/** The player took a break. Returns the Favor paid (0 when it can't be paid: switched off, or too soon). */
	public static int done(Ledger L, String kind, long now, Config cfg) {
		Ledger.Well w = L.well;
		if (index(kind) < 0 || !on(w, kind)) return 0;
		long spacing = everyMin(cfg, kind) * MIN / 2;
		if (now - w.since < spacing || now - paidAt(w, kind) < spacing) return 0;
		switch (kind) { case "rest" -> w.restPaid = now; case "move" -> w.movePaid = now; default -> w.eyePaid = now; }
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
}
