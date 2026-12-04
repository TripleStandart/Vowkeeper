package net.vowkeeper.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.IntFunction;

/**
 * Everything the Vowbook and HUD show, built on the server (which knows the inventory) and sent to the client.
 * Pure Java; the game adapter supplies the "what's at stake" preview.
 */
public class View {
	public Ledger ledger;
	public List<Row> rows = new ArrayList<>();
	public List<HabitRow> habits = new ArrayList<>();
	public List<Engine.Drifting> drifting = new ArrayList<>();
	public List<Engine.Promise> promises = new ArrayList<>();
	public long now;
	public String zone;
	public String today, tomorrow;
	public long spFetched;
	/** where vows come from: "sp" or "own" (Vowkeeper's own list) */
	public String source = "sp";
	/** own list: minutes a new vow needs before it can be ticked off */
	public int vowSettleMinutes;
	public int habitCallBonusPct, habitCallWindowMin;
	public boolean punishments, collector;
	public int vaultHours;
	public int restLeft;
	public int momentum;
	public int planReward, planPenalty, driftDays, driftAsks;
	/** Favor one 25-minute Potato Timer session pays, and how many sessions can still pay today */
	public int pomoReward, pomoLeftToday;
	public int flowBonusPct, estBonus, flowFinish;
	/** break reminders, per kind (index: rest, move, eye; see Wellness.KINDS): minutes between, length, pay; how long an offer stays */
	public int[] wellEvery = new int[3], wellSeconds = new int[3], wellReward = new int[3];
	public int breakOfferMin;
	/** how the Vowbook may be opened: "relaxed" | "slight" | "full"; forced = set by the server for everyone */
	public String access = "relaxed";
	public boolean accessForced;
	/** wares the player added to the Altar (any item, also from other mods) */
	public List<Shop.Custom> customWares = new ArrayList<>();
	/** this player may add and remove custom wares */
	public boolean canEditWares;
	/** Collector share per grade (index 0..5), for the "how hard is it?" prompt */
	public double[] shares;
	/** the soonest deadline, or a date promise when that's sooner */
	public Row next;

	public static class Row {
		public String id, title, group, project;
		public boolean done, overdue, bounty, fortune, needsGrade, missPending, promise;
		/** what the player decided: null (not yet) | "deadline" | "free" | "note" */
		public String kind;
		/** the date it's planned for in SP (not a deadline), or null */
		public Long planned;
		/** its deadline comes from SP's own deadline field */
		public boolean explicit;
		/** it has waited for an answer to "does it need a deadline?" for driftDays or more */
		public boolean drifting;
		public boolean promised;
		/** a step of a task where only the main task counts; a subtask waiting for its main task's decision */
		public boolean step, waitParent;
		/** a task with subtasks: how it counts ("steps" | "parts" | "both", null = undecided); its steps done / all */
		public String count;
		public int stepsDone, stepsTotal;
		public String parentId;
		/** a subtask (of parentTitle); kids = how many subtasks it has itself */
		public boolean sub;
		public String parentTitle;
		public int kids;
		/** finished, has subtasks, and waits for "was the main task work of its own?" */
		public boolean askParent;
		/** a finished heading for subtasks: not paid */
		public boolean heading;
		/** a list or note because of its tag in SP (changed there, not in the Vowbook) */
		public boolean tagNote;
		/** its deadline is its main task's, taken over because the player said so */
		public boolean inherited;
		public Long parentDeadline;
		/** it is scheduled for this exact time in SP (a reminder; never a deadline by itself), or null */
		public Long timeAt;
		public int grade, reward, penalty;
		public Integer prio;
		public Long deadline;
		public long grace;
		public long est, spent;
		public List<String> stake = new ArrayList<>();
		public List<String> stakeIds = new ArrayList<>();
		public int stakeTotal;
	}

	public static class HabitRow {
		public String id, title;
		public int grade, streak;
		public double target;
		public boolean stopwatch;
		/** the last 7 days then today: value, scheduled */
		public List<String> days = new ArrayList<>();
		public List<Double> values = new ArrayList<>();
		public List<Boolean> scheduled = new ArrayList<>();
		public boolean keptToday, dueToday;
		public int reward;
		/** weekly / monthly / every-N-days habits: null = daily */
		public String period, periodText, periodStart, periodFinish;
		public int done, goal, daysLeft, bonus, debtIfMissed, penaltyEach, n;
		/** timed habits: usual length (0 = can't be timed), minutes timed today, being timed now */
		public int propMin, timedToday;
		public boolean timing;
	}

	/** What a miss would take right now. */
	public record Stake(List<String> labels, List<String> ids, int total) {
		public static final Stake NONE = new Stake(List.of(), List.of(), 0);
	}

	private static int groupOrder(String g) {
		return switch (g) { case "overdue" -> 1; case "today" -> 2; case "week" -> 3; case "later" -> 4; case "open" -> 5; case "note" -> 6; default -> 7; };
	}

	/** @param stakeFor share of each valuable stack (index = grade) -> preview; may return Stake.NONE */
	public static View build(Ledger L, SpData data, Snapshot.Opts opts, Config cfg, long now, IntFunction<Stake> stakeFor) {
		View v = new View();
		v.ledger = L;
		v.now = now;
		v.source = L.prefs == null || L.prefs.source == null ? "sp" : L.prefs.source;
		v.vowSettleMinutes = cfg.vowSettleMinutes;
		v.habitCallBonusPct = cfg.habitCallBonusPct;
		v.habitCallWindowMin = cfg.habitCallWindowMin;
		v.zone = opts.zone.getId();
		v.today = Days.dayKey(now, opts.rollover, opts.zone);
		v.tomorrow = Days.addDays(v.today, 1);
		v.punishments = cfg.punishments;
		v.collector = cfg.collector;
		v.vaultHours = cfg.harsh ? 24 : cfg.vaultHours;
		v.restLeft = Engine.restDaysLeft(L, Days.monthKey(v.tomorrow));
		v.momentum = Engine.momentumStacks(L, now);
		v.planReward = cfg.planReward;
		v.planPenalty = cfg.planPenalty;
		v.driftDays = cfg.driftDays;
		v.driftAsks = cfg.driftAsks;
		v.pomoReward = cfg.pomoReward;
		v.flowBonusPct = cfg.flowBonusPct;
		v.estBonus = cfg.estBonus;
		v.flowFinish = cfg.flowFinish;
		v.breakOfferMin = cfg.breakOfferMin;
		v.accessForced = cfg.accessMode != null && !cfg.accessMode.isEmpty();
		v.access = v.accessForced ? cfg.accessMode : L.prefs.access == null ? "relaxed" : L.prefs.access;
		for (int i = 0; i < 3; i++) {
			String k = Wellness.KINDS[i];
			v.wellEvery[i] = Wellness.everyMin(cfg, k);
			v.wellSeconds[i] = Wellness.seconds(cfg, k);
			v.wellReward[i] = Wellness.reward(cfg, k);
		}
		v.pomoLeftToday = L.pomo != null && String.valueOf(now / Days.DAY).equals(L.pomo.day) ? Math.max(0, cfg.pomoDailyCap - L.pomo.rewardedToday) : cfg.pomoDailyCap;
		v.shares = new double[6];
		for (int g = 0; g <= 5; g++) v.shares[g] = cfg.share(g);
		if (data == null) return v;
		v.spFetched = data.fetched;
		long endToday = Days.endOfDay(v.today, opts.rollover, opts.zone);

		for (SpData.Task t : data.tasks) {
			if (t.id == null) continue;
			Snapshot.Dates dt = Snapshot.datesOf(t, data, opts);
			long[] dl = dt.deadline == null ? null : new long[]{dt.deadline, dt.grace};
			int grade = Snapshot.gradeOf(t, data, opts);
			double w = Grading.weight(grade, t.est, t.spent, t.prio);
			Ledger.TaskRec rec = L.tasks.get(t.id);
			Row r = new Row();
			r.id = t.id; r.title = t.title; r.done = t.done; r.grade = grade; r.project = t.project; r.prio = t.prio;
			r.est = t.est; r.spent = t.spent;
			r.reward = Grading.baseReward(w);
			r.penalty = dl != null && grade > 0 ? Grading.penalty(grade, w) : 0; // unrated: "rate to see risk"
			r.bounty = t.id.equals(L.bountyId) && v.today.equals(L.bountyDay);
			if (r.bounty) r.reward *= 2;
			r.fortune = L.fortuneProject != null && v.today.equals(L.fortuneDay) && L.fortuneProject.equals(t.project);
			r.needsGrade = grade == 0;
			r.missPending = rec != null && rec.missPending;
			r.kind = rec == null ? null : rec.kind;
			r.planned = dt.planned;
			if (t.dueTime != null && t.dueTime > 0 && !t.done) r.timeAt = t.dueTime;
			r.explicit = dt.explicit;
			r.promised = rec != null && rec.plan != null;
			boolean note = Snapshot.isNote(t, data, opts);
			r.sub = t.parent != null;
			r.tagNote = note && !"note".equals(r.kind);
			r.inherited = dt.inherited;
			r.parentDeadline = dt.parentDeadline;
			SpData.Task par = data.task(t.parent);
			r.parentTitle = par == null ? null : par.title;
			r.kids = data.kids(t.id);
			r.askParent = L.askParent.contains(t.id);
			r.parentId = t.parent;
			boolean[] sw = Snapshot.stepOf(t, data, opts);
			r.step = sw[0];
			r.waitParent = sw[1];
			r.count = r.kids > 0 ? Snapshot.countOf(t, opts) : null;
			if ("steps".equals(r.count)) {
				for (SpData.Task k : data.tasks) if (t.id.equals(k.parent)) { r.stepsTotal++; if (k.done) r.stepsDone++; }
			}
			r.heading = r.kids > 0 && "parts".equals(r.count) && (rec == null || (!rec.missed && !rec.missPending));
			if (r.heading || (r.askParent && t.done)) r.needsGrade = false;
			if (r.heading) r.reward = 0;
			if (r.step || r.waitParent) { r.needsGrade = false; r.reward = 0; r.penalty = 0; r.bounty = false; r.fortune = false; }
			if (note) {
				// a list or a note: kept in its own section, never paid, punished or asked about
				if (t.done) continue;
				r.group = "note"; r.reward = 0; r.penalty = 0; r.needsGrade = false; r.bounty = false; r.fortune = false; r.missPending = false;
			} else if (t.done) {
				r.group = "done";
				if (t.doneOn != null && t.doneOn < now - 2 * Days.DAY && !L.awaiting.contains(t.id) && !r.askParent) continue; // the Done list shows the last two days
			} else if (dl != null && !r.step) {
				r.deadline = dl[0];
				r.grace = dl[1];
				long due = dl[0] + dl[1];
				if (due < now) { r.group = "overdue"; r.overdue = true; }
				else if (dl[0] <= endToday) r.group = "today";
				else if (dl[0] <= now + 7 * Days.DAY) r.group = "week";
				else r.group = "later";
				double share = cfg.share(grade);
				// while you hold a Ward, nothing is shown at stake (the Ward will block the visit)
				if (!r.overdue && r.penalty > 0 && share > 0 && due - now < Days.DAY && cfg.collector && L.wards == 0) {
					Stake s = stakeFor.apply(grade);
					r.stake = s.labels; r.stakeIds = s.ids; r.stakeTotal = s.total;
				}
			} else r.group = "open"; // no deadline: never missed
			v.rows.add(r);
		}
		v.rows.sort(Comparator.<Row>comparingInt(r -> groupOrder(r.group))
			.thenComparingLong(r -> r.deadline != null ? r.deadline : r.planned != null ? r.planned : Long.MAX_VALUE)
			.thenComparing(r -> r.title));
		// steps go right below their main task (same group), in their own order
		List<Row> steps = new ArrayList<>();
		for (Row r : v.rows) if (r.step && !"note".equals(r.group)) steps.add(r);
		if (!steps.isEmpty()) {
			v.rows.removeAll(steps);
			for (int i = 0; i < v.rows.size(); i++) {
				Row p = v.rows.get(i);
				int at = i + 1;
				for (Row st : steps) if (p.id.equals(st.parentId) && !v.rows.contains(st)) { st.group = p.group; v.rows.add(at++, st); }
			}
			for (Row st : steps) if (!v.rows.contains(st)) v.rows.add(st);
		}
		for (Row r : v.rows) {
			if (!r.done && r.deadline != null && r.deadline + r.grace > now) {
				if (v.next == null || r.deadline + r.grace < v.next.deadline + v.next.grace) v.next = r;
			}
		}

		Snapshot snap = Snapshot.build(data, opts, now);
		v.drifting = Engine.drifting(L, snap.tasks, now, cfg);
		for (Engine.Drifting d : v.drifting) { Row r = v.row(d.id()); if (r != null) r.drifting = true; }
		v.promises = Engine.promises(L, snap.tasks);
		// a promise to give a task a date counts as a deadline too
		for (Engine.Promise p : v.promises) {
			if (p.until() > now && (v.next == null || p.until() < v.next.deadline + v.next.grace)) {
				Row r = new Row();
				r.id = p.id(); r.title = "Date: " + p.title(); r.deadline = p.until(); r.promise = true;
				r.penalty = cfg.planPenalty; r.reward = cfg.planReward;
				v.next = r;
			}
		}

		for (Snapshot.SHabit h : snap.habits) {
			HabitRow hr = new HabitRow();
			hr.id = h.id; hr.title = h.title; hr.grade = h.grade; hr.target = h.target; hr.stopwatch = h.stopwatch;
			Ledger.HabitRec rec = L.habits.get(h.id);
			hr.streak = rec == null ? 0 : rec.streak;
			List<String> days = new ArrayList<>(snap.pastDays);
			days.add(snap.today);
			for (String d : days) {
				hr.days.add(d);
				hr.values.add(h.values.getOrDefault(d, 0.0));
				hr.scheduled.add(h.weekdays == null || h.weekdays[Days.dow(d)]);
			}
			hr.dueToday = hr.scheduled.get(hr.scheduled.size() - 1);
			hr.keptToday = hr.values.get(hr.values.size() - 1) >= h.target;
			hr.reward = Grading.baseReward(Grading.habitWeight(h.grade));
			hr.propMin = h.propMin;
			hr.timedToday = rec == null || rec.timed == null ? 0 : rec.timed.getOrDefault(snap.today, 0);
			hr.timing = L.habitTimer != null && h.id.equals(L.habitTimer.id);
			if (h.period != null) {
				String first = rec == null ? snap.today : rec.first;
				Engine.PeriodProgress pr = Engine.periodProgress(L, h, first, snap.today, now);
				hr.period = h.period; hr.n = h.n;
				hr.periodText = Grading.periodText(h.period, h.n, h.every);
				hr.periodStart = pr.start(); hr.periodFinish = pr.finish();
				hr.done = pr.done(); hr.goal = pr.goal();
				hr.daysLeft = Days.daysBetween(snap.today, pr.finish());
				hr.bonus = Engine.goalBonus(h, Math.max(1, pr.goal()), hr.streak + 1);
				hr.penaltyEach = Engine.goalPenaltyEach(h);
				hr.debtIfMissed = hr.penaltyEach * Math.max(0, pr.goal() - pr.done());
			}
			v.habits.add(hr);
		}
		return v;
	}

	public int overdueCount() {
		int n = 0;
		for (Row r : rows) if (!r.done && r.overdue) n++;
		return n;
	}

	/** daily habits still open today, plus weekly/monthly goals not reached yet */
	public int habitsOpenToday() {
		int n = 0;
		for (HabitRow h : habits) {
			if (h.period == null) { if (h.dueToday && !h.keptToday) n++; }
			else if (h.done < h.goal) n++;
		}
		return n;
	}

	/** unrated open tasks due within a day (asked about when the Vowbook opens) */
	public List<Row> unratedSoon() {
		List<Row> out = new ArrayList<>();
		for (Row r : rows) {
			if (r.done || r.grade > 0 || r.deadline == null || r.overdue || "note".equals(r.kind)) continue;
			long left = r.deadline + r.grace - now;
			if (left > 0 && left < Days.DAY) out.add(r);
		}
		return out;
	}

	public Row row(String id) {
		for (Row r : rows) if (r.id.equals(id)) return r;
		return null;
	}
}
