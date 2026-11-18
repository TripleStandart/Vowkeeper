package net.vowkeeper.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Habit calls: now and then, while you play, one habit that's still open today is called. Do it within the window and
 * its reward is raised (+50 % by default). Let the window pass and the call simply ends: nothing is lost beyond the
 * bonus, and nothing is punished. Works the same with Super Productivity's habits and the own list's routines.
 *
 * Which habit is called is random, but weighted: harder habits, neglected habits and habits that are due often are
 * called more often, since they matter most.
 */
public final class HabitCall {
	private HabitCall() {}

	static final long MIN = 60000L;

	/** days from one day key to another ("2026-11-02" -> "2026-11-05" = 3) */
	static int between(String a, String b) {
		try { return (int) java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.parse(a), java.time.LocalDate.parse(b)); }
		catch (Exception e) { return 0; }
	}

	/** how likely a habit is to be called (0 = not at all) */
	public static double weight(Snapshot.SHabit h, Ledger.HabitRec hr, Snapshot s, Ledger L, long now) {
		if (!dueToday(h, hr, s, L, now)) return 0;
		double g = switch (Math.max(1, h.grade)) { case 1 -> 1.0; case 2 -> 1.5; case 3 -> 2.0; case 4 -> 3.0; default -> 4.0; };
		double freq;
		double neglect;
		if (h.period == null) {
			int sched = 0;
			for (int d = 0; d < 7; d++) if (h.weekdays == null || h.weekdays[d]) sched++;
			freq = 1 + sched / 7.0;
			// days since it was last done (on a scheduled day), up to two weeks
			neglect = 1 + Math.min(3, 0.5 * daysSinceDone(h, s));
		} else {
			freq = switch (h.period) {
				case "week" -> 1 + Math.min(7, h.n) / 7.0;
				case "month" -> 1 + Math.min(31, h.n) / 30.0;
				default -> 1 + 1.0 / Math.max(2, h.every);
			};
			// behind schedule in the running period: more of the goal left than time left
			Engine.PeriodProgress p = Engine.periodProgress(L, h, hr == null ? s.today : hr.first, s.today, now);
			double behind = 0;
			if (p.goal() > 0 && p.active() > 0) {
				int elapsed = Math.max(1, between(p.start(), s.today) + 1);
				double expected = p.goal() * Math.min(1.0, elapsed / (double) Math.max(1, between(p.start(), p.finish()) + 1));
				behind = Math.max(0, expected - p.done()) / p.goal();
			}
			neglect = 1 + 2 * behind + Math.min(1.5, 0.25 * daysSinceDone(h, s));
		}
		return g * freq * neglect;
	}

	/** still worth doing today: scheduled and not done yet (periodic: goal not reached and not done today) */
	public static boolean dueToday(Snapshot.SHabit h, Ledger.HabitRec hr, Snapshot s, Ledger L, long now) {
		if (h.values.getOrDefault(s.today, 0.0) >= h.target) return false;
		if (h.period == null) {
			Integer dow = s.dow.get(s.today);
			return dow == null || h.weekdays == null || h.weekdays[dow];
		}
		Engine.PeriodProgress p = Engine.periodProgress(L, h, hr == null ? s.today : hr.first, s.today, now);
		return p.goal() > 0 && p.done() < p.goal();
	}

	static int daysSinceDone(Snapshot.SHabit h, Snapshot s) {
		List<String> past = new ArrayList<>(s.historyDays.isEmpty() ? s.pastDays : s.historyDays);
		int n = 0;
		for (int i = past.size() - 1; i >= 0 && n < 14; i--) {
			if (h.values.getOrDefault(past.get(i), 0.0) >= h.target) return n;
			n++;
		}
		return n;
	}

	/** weighted pick; the habit called last time is much less likely to be called again */
	public static Snapshot.SHabit pick(Snapshot s, Ledger L, long now, double r) {
		List<Snapshot.SHabit> hs = new ArrayList<>();
		List<Double> ws = new ArrayList<>();
		double sum = 0;
		for (Snapshot.SHabit h : s.habits) {
			double w = weight(h, L.habits.get(h.id), s, L, now);
			if (w <= 0) continue;
			if (h.id.equals(L.lastCallId)) w *= 0.3;
			hs.add(h);
			ws.add(w);
			sum += w;
		}
		if (hs.isEmpty()) return null;
		double at = r * sum;
		for (int i = 0; i < hs.size(); i++) {
			at -= ws.get(i);
			if (at < 0) return hs.get(i);
		}
		return hs.get(hs.size() - 1);
	}

	/**
	 * Called regularly while the player is online. Ends a call whose window passed (silently), and starts a new one
	 * when it's time. Returns the "call" event of a new call, or null.
	 * @param busy something else holds the player's attention right now (a break offer, a timer session)
	 */
	public static Event tick(Ledger L, Snapshot s, long now, Config cfg, double r, boolean busy) {
		if (L.call != null && (now > L.call.until || L.call.claimed)) {
			if (!L.call.claimed && now > L.call.until) L.stats.callsMissed++;
			L.call = null;
		}
		if (!L.prefs.habitCalls || cfg.habitCallEveryMin <= 0 || s == null || L.call != null || busy) return null;
		if (L.nextCallAt == 0) { L.nextCallAt = now + cfg.habitCallEveryMin * MIN / 2; return null; }
		if (now < L.nextCallAt) return null;
		if (!s.today.equals(L.callsDay)) { L.callsDay = s.today; L.callsToday = 0; }
		if (L.callsToday >= cfg.habitCallsPerDay || Engine.isProtected(L, s.today, now)) { L.nextCallAt = now + cfg.habitCallEveryMin * MIN; return null; }
		Snapshot.SHabit h = pick(s, L, now, r);
		L.nextCallAt = now + cfg.habitCallEveryMin * MIN;
		if (h == null) return null;
		Ledger.Call c = new Ledger.Call();
		c.id = h.id;
		c.title = h.title;
		c.start = now;
		c.until = now + Math.max(5, cfg.habitCallWindowMin) * MIN;
		c.pct = Math.max(0, cfg.habitCallBonusPct);
		c.day = s.today;
		L.call = c;
		L.lastCallId = h.id;
		L.callsToday++;
		Event e = new Event("call", "Habit call: " + h.title + ". Do it within " + Math.max(5, cfg.habitCallWindowMin) + " minutes for +" + c.pct + " % reward.");
		e.task = h.id; e.title = h.title; e.level = c.pct;
		return e;
	}

	/** the extra Favor a habit gets for answering its call (0 if there's no open call for it); marks the call answered */
	public static int bonus(Ledger L, String habitId, int amount, String day, long now) {
		Ledger.Call c = L.call;
		if (c == null || c.claimed || !habitId.equals(c.id) || now > c.until || !day.equals(c.day) || c.pct <= 0) return 0;
		c.claimed = true;
		L.stats.callsAnswered++;
		return (int) Math.max(1, Grading.round(amount * c.pct / 100.0));
	}

	/** an answered call whose habit was un-logged the same day: the call is open again while its window lasts */
	public static void reopen(Ledger L, String habitId, long now) {
		Ledger.Call c = L.call;
		if (c != null && c.claimed && habitId.equals(c.id) && now <= c.until) {
			c.claimed = false;
			L.stats.callsAnswered = Math.max(0, L.stats.callsAnswered - 1);
		}
	}
}
