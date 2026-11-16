package net.vowkeeper.core;

import java.util.ArrayList;
import java.util.List;

/**
 * The Potato Timer: a pomodoro timer (there are no tomatoes in Minecraft). Pure Java, driven by real time.
 * A flow is: session, short break, session, ... with a long break after every 4th session, until the planned number of
 * sessions is done. Every finished session pays Favor at the moment its break starts.
 */
public final class Pomodoro {
	private Pomodoro() {}

	public static final int LONG_EVERY = 4;
	public static final long MIN = 60000L;
	/** a phase that ended this long ago means the player was away: the flow ends there */
	public static final long STALE = 10 * MIN;

	public static boolean active(Ledger.Pomo p) { return p != null && p.phase != null; }

	public static boolean working(Ledger.Pomo p) { return p != null && "work".equals(p.phase); }

	static int clamp(int v, int a, int b) { return Math.max(a, Math.min(b, v)); }

	/** Start a run. The lock choice is made here and can't be changed until the run is over. */
	public static void start(Ledger L, int workMin, int shortMin, int longMin, int planned, boolean lock, long now) {
		if (active(L.pomo)) return;
		begin(L, workMin, shortMin, longMin, clamp(planned, 1, 12), lock, now);
	}

	private static void begin(Ledger L, int workMin, int shortMin, int longMin, int planned, boolean lock, long now) {
		Ledger.Pomo p = L.pomo == null ? (L.pomo = new Ledger.Pomo()) : L.pomo;
		p.queue = null;
		p.plannedFirst = planned;
		p.workEnd = 0;
		p.curW = 0;
		p.workMin = clamp(workMin, 10, 90);
		p.shortMin = clamp(shortMin, 1, 30);
		p.longMin = clamp(longMin, 5, 60);
		p.planned = planned;
		p.lock = lock;
		p.done = 0;
		p.flowStart = now;
		p.phase = "work";
		p.phaseStart = now;
		p.phaseEnd = now + p.workMin * MIN;
	}

	/** Stop the flow. The unfinished session pays nothing. */
	public static void stop(Ledger L) {
		if (L.pomo != null) { L.pomo.phase = null; L.pomo.phaseEnd = 0; }
	}

	/** Favor for one finished session: the setting is for 25 minutes, longer or shorter sessions scale with it */
	public static int reward(Config cfg, int workMin) {
		return (int) Math.max(1, Grading.round(cfg.pomoReward * Math.min(workMin, 60) / 25.0));
	}

	/** Advance the flow. Call about once a second while the player is online. */
	public static List<Event> tick(Ledger L, long now, Config cfg, Engine.Api api) {
		List<Event> ev = new ArrayList<>();
		Ledger.Pomo p = L.pomo;
		if (!active(p) || now < p.phaseEnd) return ev;
		boolean stale = now - p.phaseEnd > STALE;
		if (p.phase.equals("work")) {
			boolean fl = flow(p);
			p.done++;
			p.workEnd = p.phaseEnd;
			String day = String.valueOf(now / Days.DAY);
			if (!day.equals(p.day)) { p.day = day; p.rewardedToday = 0; }
			int amount = 0;
			if (p.rewardedToday < cfg.pomoDailyCap) {
				p.rewardedToday++;
				amount = fl ? flowReward(cfg, p.workMin) : reward(cfg, p.workMin);
				int paid = pay(L, amount);
				Engine.log(L, now, fl ? "Flow session " + p.done : "Potato session " + p.done + " of " + p.planned, "Focused " + p.workMin + " min", amount - paid, -paid);
			}
			L.stats.pomos++;
			Event e = new Event("pomo", (fl ? "Flow session " + p.done : "Potato session " + p.done + " of " + p.planned) + " done"
				+ (amount > 0 ? ": +" + amount + " Favor." : " (today's session rewards are used up)."));
			e.flow = fl;
			e.title = fl ? "Flow session " + p.done : "Session " + p.done + " of " + p.planned; e.favor = amount; e.done = p.done; e.goal = p.planned; e.level = p.workMin;
			ev.add(e);
			if (L.stats.pomos >= 25) Engine.grantDeed(L, "potato", now, ev);
			if (!fl && p.done >= p.planned) {
				Event f = new Event("pomo-flow", "Potato run complete: " + p.planned + " sessions, " + p.planned * p.workMin + " minutes of focus.");
				f.title = p.planned + (p.planned == 1 ? " session" : " sessions") + ", " + p.planned * p.workMin + " minutes";
				if (p.planned >= LONG_EVERY && api != null && Engine.addPick(L, api, "common", "Potato run", false) != null) f.rarity = "common";
				ev.add(f);
				p.phase = null;
			} else if (stale) {
				p.phase = null;
				ev.add(new Event("pomo-ended", "The potato run ended while you were away."));
			} else if (fl && p.done >= p.planned && p.planned >= MAX_FLOW_SESSIONS) {
				p.phase = null;
				ev.add(new Event("pomo-ended", "The Task Flow ended: " + MAX_FLOW_SESSIONS + " sessions are the most one flow can have."));
			} else {
				// a flow goes on while tasks are left: one more session
				if (fl && p.done >= p.planned) p.planned++;
				boolean lng = p.done % LONG_EVERY == 0;
				p.phase = lng ? "long" : "short";
				p.phaseStart = now;
				p.phaseEnd = now + (lng ? p.longMin : p.shortMin) * MIN;
			}
		} else {
			if (stale) {
				p.phase = null;
				ev.add(new Event("pomo-ended", "The potato run ended while you were away."));
			} else {
				p.phase = "work";
				p.phaseStart = now;
				p.phaseEnd = now + p.workMin * MIN;
				Event e = new Event("pomo-start", "Break over: potato session " + (p.done + 1) + " of " + p.planned + " starts.");
				e.done = p.done + 1; e.goal = p.planned;
				ev.add(e);
			}
		}
		return ev;
	}

	// ------------------------------------------------------------------ Task Flow: a run with a list of tasks

	public static final int MAX_FLOW_SESSIONS = 16, MAX_FLOW_TASKS = 12;
	/** a flow with this much focus time (minutes) ends with a Loot Cache */
	public static final int FLOW_CACHE_MIN = 90;

	/** a Task Flow is running */
	public static boolean flow(Ledger.Pomo p) { return active(p) && p.queue != null && !p.queue.isEmpty(); }

	/** like every reward, half of it pays off Debt first; returns the part that went to Debt */
	static int pay(Ledger L, int amount) {
		int paid = L.debt > 0 ? Math.min(L.debt, amount / 2) : 0;
		L.debt -= paid;
		L.favor += amount - paid;
		L.lifetime += amount;
		return paid;
	}

	/** an estimate in minutes, rounded up to the next 5 (at least 5, at most 8 hours) */
	public static int roundUp(long minutes) { return clamp((int) ((Math.max(1, minutes) + 4) / 5) * 5, 5, 480); }

	/** how many sessions these minutes need (rounded up) */
	public static int sessionsFor(int totalMin, int workMin) { return Math.max(1, (totalMin + workMin - 1) / Math.max(1, workMin)); }

	public static int flowReward(Config cfg, int workMin) {
		return (int) Math.max(1, Grading.round(reward(cfg, workMin) * (100 + Math.max(0, cfg.flowBonusPct)) / 100.0));
	}

	/** the task that is being worked on, or null */
	public static Ledger.FlowTask current(Ledger.Pomo p) {
		if (p == null || p.queue == null) return null;
		for (Ledger.FlowTask q : p.queue) if (!q.done) return q;
		return null;
	}

	/** "spot" (within a fifth, or 2 minutes), "close" (within 40 %, or 4 minutes), or "off" */
	public static String rate(int est, int actual) {
		int d = Math.abs(actual - est);
		if (d <= Math.max(2, est / 5)) return "spot";
		if (d * 10 <= Math.max(40, est * 4)) return "close";
		return "off";
	}

	public static int estBonus(Config cfg, String rating) {
		return "spot".equals(rating) ? Math.max(0, cfg.estBonus) : "close".equals(rating) ? (Math.max(0, cfg.estBonus) + 1) / 2 : 0;
	}

	/**
	 * Start a Task Flow: the tasks are done in this order, and their estimates (each rounded up to 5 minutes) decide
	 * how many sessions are planned. Returns false when it can't start.
	 */
	public static boolean startFlow(Ledger L, int workMin, int shortMin, int longMin, boolean lock, List<Ledger.FlowTask> queue, long now) {
		if (active(L.pomo) || queue == null || queue.isEmpty() || queue.size() > MAX_FLOW_TASKS) return false;
		int total = 0;
		for (Ledger.FlowTask q : queue) {
			q.est = roundUp(q.est);
			q.done = false; q.rating = null; q.actual = 0; q.bonus = 0;
			total += q.est;
		}
		int sessions = sessionsFor(total, clamp(workMin, 10, 90));
		if (sessions > MAX_FLOW_SESSIONS) return false;
		begin(L, workMin, shortMin, longMin, sessions, lock, now);
		L.pomo.queue = new ArrayList<>(queue);
		return true;
	}

	/** focus time (ms) of this run up to the moment t (t lies in the current session or break) */
	static long workClock(Ledger.Pomo p, long t) {
		long workMs = p.workMin * MIN;
		long w = p.done * workMs;
		if ("work".equals(p.phase)) return w + Math.max(0, Math.min(workMs, t - p.phaseStart));
		return w - Math.max(0, Math.min(workMs, p.workEnd - t));
	}

	/**
	 * Look at what SP says about the flow's tasks. A finished task is compared with its estimate (by the focus time
	 * since the task before it was finished); when all are finished the flow is complete. Call after every sync.
	 */
	public static List<Event> flowCheck(Ledger L, Snapshot snap, long now, Config cfg, Engine.Api api) {
		List<Event> ev = new ArrayList<>();
		Ledger.Pomo p = L.pomo;
		if (!flow(p) || snap == null) return ev;
		java.util.Map<String, Snapshot.STask> by = new java.util.HashMap<>();
		for (Snapshot.STask t : snap.tasks) by.put(t.id, t);
		for (Ledger.FlowTask q : p.queue) {
			if (q.done) continue;
			boolean cur = q == current(p);
			Snapshot.STask t = by.get(q.id);
			if (t != null && !t.done) continue;
			q.done = true;
			if (t == null) {
				// deleted or archived in SP: nothing to rate
				q.rating = "gone";
				if (cur) p.curW = Math.max(p.curW, workClock(p, now));
				continue;
			}
			if (!cur) { q.rating = "early"; continue; } // finished out of turn: its time can't be told apart
			long when = t.doneOn != null ? Math.min(t.doneOn, now) : now;
			long w = Math.max(p.curW, workClock(p, when));
			q.actual = (int) Math.max(1, Math.round((w - p.curW) / (double) MIN));
			p.curW = w;
			q.rating = rate(q.est, q.actual);
			q.bonus = estBonus(cfg, q.rating);
			String verdict = "spot".equals(q.rating) ? "Estimate spot on" : "close".equals(q.rating) ? "Estimate close" : "Estimate off";
			Event e = new Event("flow-est", verdict + ": \"" + q.title + "\" took " + q.actual + " min, planned " + q.est + " min"
				+ (q.bonus > 0 ? ". +" + q.bonus + " Favor." : "."));
			e.task = q.id; e.title = q.title; e.favor = q.bonus; e.rarity = q.rating; e.done = q.actual; e.goal = q.est;
			if (q.bonus > 0) {
				int paid = pay(L, q.bonus);
				Engine.log(L, now, verdict, q.title + ": " + q.actual + " of " + q.est + " min", q.bonus - paid, -paid);
			}
			if ("spot".equals(q.rating) && ++L.stats.estGood >= 15) Engine.grantDeed(L, "oracle", now, ev);
			ev.add(e);
		}
		if (current(p) == null) finishFlow(L, now, cfg, api, ev);
		return ev;
	}

	private static void finishFlow(Ledger L, long now, Config cfg, Engine.Api api, List<Event> ev) {
		Ledger.Pomo p = L.pomo;
		long workMs = p.workMin * MIN;
		int amount = 0;
		if ("work".equals(p.phase)) {
			// the session that was running pays for the part that was used
			long used = Math.max(0, Math.min(workMs, now - p.phaseStart));
			String day = String.valueOf(now / Days.DAY);
			if (!day.equals(p.day)) { p.day = day; p.rewardedToday = 0; }
			if (p.rewardedToday < cfg.pomoDailyCap) {
				amount = (int) Grading.round(flowReward(cfg, p.workMin) * used / (double) workMs);
				if (used * 2 >= workMs) p.rewardedToday++;
			}
		}
		int minutes = (int) (workClock(p, now) / MIN);
		int tasks = 0;
		for (Ledger.FlowTask q : p.queue) if (!"gone".equals(q.rating)) tasks++;
		int bonus = Math.max(0, cfg.flowFinish) * tasks;
		int total = amount + bonus;
		int paid = pay(L, total);
		Engine.log(L, now, "Task Flow complete", tasks + (tasks == 1 ? " task, " : " tasks, ") + minutes + " min of focus", total - paid, -paid);
		L.stats.flows++;
		Event f = new Event("flow-done", "Task Flow complete: " + tasks + (tasks == 1 ? " task" : " tasks") + " in " + minutes + " minutes of focus. +" + total + " Favor.");
		f.title = tasks + (tasks == 1 ? " task, " : " tasks, ") + minutes + " minutes of focus";
		f.favor = total; f.done = tasks; f.level = minutes;
		if (minutes >= FLOW_CACHE_MIN && api != null && Engine.addPick(L, api, "common", "Task Flow", false) != null) f.rarity = "common";
		ev.add(f);
		if (L.stats.flows >= 10) Engine.grantDeed(L, "flow", now, ev);
		p.phase = null;
		p.phaseEnd = 0;
	}

	/** how long until the last planned session is over (ms): the rest of this phase, then the sessions and breaks still to come */
	public static long remaining(Ledger.Pomo p, long now) {
		if (!active(p)) return 0;
		long ms = Math.max(0, p.phaseEnd - now);
		if (!working(p)) ms += p.workMin * MIN; // a break: the next session comes after it
		for (int k = p.done + 1; k < p.planned; k++) ms += ((k % LONG_EVERY == 0 ? p.longMin : p.shortMin) + p.workMin) * MIN;
		return ms;
	}

	/** "24:59" */
	public static String clock(long ms) {
		long s = Math.max(0, (ms + 999) / 1000);
		return String.format(java.util.Locale.ROOT, "%d:%02d", s / 60, s % 60);
	}
}
