package net.vowkeeper.core;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The plain snapshot the rule engine reads: what SP says right now, plus day keys. */
public class Snapshot {
	public String today, yesterday, week;
	public List<String> pastDays = new ArrayList<>();
	/** 40 days of history, so weekly and monthly habits can be judged even after a week away */
	public List<String> historyDays = new ArrayList<>();
	public Map<String, String> prevOf = new HashMap<>();
	public Map<String, Integer> dow = new HashMap<>();
	public List<STask> tasks = new ArrayList<>();
	public List<SHabit> habits = new ArrayList<>();
	public Map<String, String> projectNames = new HashMap<>();
	public boolean perfectToday;
	/** first snapshot of a session: caps new Debt (the Reckoning) */
	public boolean first;
	public String parentMode = "ask";

	public static class STask {
		public String id, title, project, deadlineDay;
		/** its parent task in SP (null = a main task), and how many subtasks it has itself */
		public String parent, parentTitle;
		public int kids;
		public boolean sub;
		/** a subtask of a task where only the main task counts: never paid, punished or asked about */
		public boolean step;
		/** a subtask whose main task's way of counting isn't decided yet: it waits */
		public boolean waitParent;
		/** a task with subtasks: how it counts ("steps" | "parts" | "both"), or null while undecided */
		public String count;
		/** a subtask: its main task's real deadline (offered in "does it need a deadline?"), or null */
		public Long parentDeadline;
		public boolean done, needsGrade;
		/** deadline = a real (binding) deadline only: SP's deadline field, or a planned date the player confirmed */
		public Long doneOn, deadline;
		/** the date it's planned for in SP (due day / scheduled time): a plan, never punished by itself */
		public Long planned;
		/** it has a deadline in SP's own deadline field */
		public boolean explicit;
		/** the player marked it as a list or a note: not a task */
		public boolean note;
		public String kind;
		public long grace, est, spent;
		public int grade;
		public Integer prio;
	}

	public static class SHabit {
		public String id, title;
		public int grade;
		public double target;
		public boolean[] weekdays;
		/** null = daily; "week" | "month" | "days" */
		public String period;
		public int n, every;
		public boolean stopwatch;
		/** a timed habit's usual length in minutes ("proportional 1h10m"), 0 = not timed */
		public int propMin;
		public Map<String, Double> values = new HashMap<>();
	}

	/** Options that come from the player and the server config. */
	public static class Opts {
		public int rollover;
		public int graceMin = 120;
		public Map<String, Integer> gradeTags = Config.defaultTags();
		/** in-game grades: task id -> 1..5 */
		public Map<String, Integer> grades = new HashMap<>();
		/** the ledger's task records (for what the player decided about each task) */
		public Map<String, Ledger.TaskRec> recs = new HashMap<>();
		public ZoneId zone = ZoneId.systemDefault();
		/** finished tasks with subtasks: "ask" | "always" | "never" (reward the main task too?) */
		public String parentMode = "ask";
		/** SP tag names (lower case) that mark a list or a note */
		public java.util.List<String> noteTags = java.util.List.of("note", "notes", "list", "lists");
		/** the ledger's habit records (timed minutes per day), or null */
		public Map<String, Ledger.HabitRec> habitRecs;
		/** a timed session counts as doing the habit from this share of its usual length */
		public int propMinPct = 25;
	}

	/** a day on which a timed habit was timed long enough counts as done, whatever SP says */
	public static boolean timedDone(SHabit h, Ledger.HabitRec rec, String day, int minPct) {
		if (h.propMin <= 0 || rec == null || rec.timed == null) return false;
		Integer m = rec.timed.get(day);
		return m != null && m * 100L >= (long) h.propMin * Math.max(1, minPct);
	}

	public static int tagGrade(SpData.Task task, SpData data, Map<String, Integer> gradeTags) {
		int g = 0;
		for (String id : task.tags) {
			String title = data.tags.get(id);
			if (title == null) continue;
			String key = title.trim().replaceFirst("^#", "").toLowerCase(Locale.ROOT);
			Integer v = gradeTags.get(key);
			if (v != null) g = Math.max(g, Grading.clamp(v, 1, 5));
		}
		return g;
	}

	/** the task's own difficulty: in-game stars first, then SP tags */
	public static int ownGrade(SpData.Task task, SpData data, Opts opts) {
		Integer o = opts.grades.get(task.id);
		if (o != null && o > 0) return o;
		return tagGrade(task, data, opts.gradeTags);
	}

	/** every task is rated on its own, subtasks too */
	public static int gradeOf(SpData.Task task, SpData data, Opts opts) { return ownGrade(task, data, opts); }

	/** it carries one of the "list / note" tags in SP */
	public static boolean hasNoteTag(SpData.Task task, SpData data, Opts opts) {
		if (opts.noteTags == null) return false;
		for (String id : task.tags) {
			String title = data.tags.get(id);
			if (title == null) continue;
			if (opts.noteTags.contains(title.trim().replaceFirst("^#", "").toLowerCase(Locale.ROOT))) return true;
		}
		return false;
	}

	/** the task, or a task above it, is a list or a note: marked in the Vowbook, or by a tag in SP */
	/** how a task with subtasks counts: its own answer, or the setting; null = ask */
	public static String countOf(SpData.Task t, Opts opts) {
		Ledger.TaskRec r = opts.recs == null ? null : opts.recs.get(t.id);
		if (r != null && r.count != null) return r.count;
		if (r != null && r.parentPay != null) return r.parentPay.equals("yes") ? "both" : "parts";
		String m = opts.parentMode;
		return "steps".equals(m) || "parts".equals(m) || "both".equals(m) ? m : null;
	}

	/** {step, waitParent} for a subtask: a step when a task above it counts only itself; waits while one is undecided */
	public static boolean[] stepOf(SpData.Task t, SpData data) { return stepOf(t, data, null); }

	public static boolean[] stepOf(SpData.Task t, SpData data, Opts opts) {
		boolean wait = false;
		SpData.Task a = data.task(t.parent);
		for (int depth = 0; a != null && depth < 6; depth++) {
			String c = opts == null ? null : countOf(a, opts);
			if ("steps".equals(c)) return new boolean[]{true, false};
			if (c == null) wait = true;
			a = data.task(a.parent);
		}
		return new boolean[]{false, wait};
	}

	public static boolean isNote(SpData.Task task, SpData data, Opts opts) {
		SpData.Task t = task;
		for (int depth = 0; t != null && depth < 6; depth++) {
			Ledger.TaskRec r = opts.recs.get(t.id);
			if (r != null && "note".equals(r.kind)) return true;
			if (hasNoteTag(t, data, opts)) return true;
			t = data.task(t.parent);
		}
		return false;
	}

	/** A task's dates: scheduling (a plan) and deadlines are two separate things. */
	public static final class Dates {
		/** binding deadline, or null */
		public Long deadline;
		public long grace;
		/** planned date from SP's due day / scheduled time, or null */
		public Long planned;
		public boolean explicit;
		/** a subtask: the real deadline of the task above it (what "same deadline as its main task" would mean), or null */
		public Long parentDeadline;
		public long parentGrace;
		/** the deadline is the main task's, taken over because the player said so */
		public boolean inherited;
	}

	/** with the task's parents: a subtask the player confirmed can take over its main task's deadline */
	public static Dates datesOf(SpData.Task t, SpData data, Opts opts) { return datesOf(t, data, opts, 0); }

	private static Dates datesOf(SpData.Task t, SpData data, Opts opts, int depth) {
		Dates d = datesOf(t, opts);
		SpData.Task par = data == null || depth > 5 ? null : data.task(t.parent);
		if (par == null) return d;
		Dates pd = datesOf(par, data, opts, depth + 1);
		if (pd.deadline == null) return d;
		d.parentDeadline = pd.deadline;
		d.parentGrace = pd.grace;
		Ledger.TaskRec rec = opts.recs.get(t.id);
		// no date of its own, and the player said it needs a deadline: the main task's deadline counts for it too
		if (d.deadline == null && rec != null && "deadline".equals(rec.kind) && pd.deadline > rec.boundAt) {
			d.deadline = pd.deadline;
			d.grace = pd.grace;
			d.inherited = true;
		}
		return d;
	}

	private static Long endOfDay(String day, Opts opts) {
		try { return Days.endOfDay(day, opts.rollover, opts.zone); } catch (Exception e) { return null; }
	}

	/**
	 * Only two things make a deadline: SP's own deadline field, or a planned date (due day / scheduled time) that the
	 * player confirmed in the Vowbook ("yes, that's its deadline"). A planned date alone is just a plan.
	 */
	public static Dates datesOf(SpData.Task t, Opts opts) {
		Dates d = new Dates();
		long grace = Math.max(0, opts.graceMin) * 60000L;
		Long plan = null;
		long planGrace = 0;
		if (t.dueTime != null && t.dueTime > 0) { plan = t.dueTime; planGrace = grace; }
		else if (t.dueDay != null) plan = endOfDay(t.dueDay, opts);
		if (t.deadlineTime != null && t.deadlineTime > 0) { d.deadline = t.deadlineTime; d.grace = grace; d.explicit = true; }
		else if (t.deadlineDay != null) { d.deadline = endOfDay(t.deadlineDay, opts); d.explicit = d.deadline != null; }
		if (!d.explicit && plan != null) {
			Ledger.TaskRec rec = opts.recs.get(t.id);
			// confirmed by the player, and only for dates after that moment (a date already past is never sprung on you)
			if (rec != null && "deadline".equals(rec.kind) && plan > rec.boundAt) { d.deadline = plan; d.grace = planGrace; }
		}
		if (plan != null && (d.explicit || d.deadline == null)) d.planned = plan;
		return d;
	}

	public static double habitTarget(SpData.Counter h) { return (h.target != null && h.target > 0) ? h.target : 1; }

	/** what a habit is: name, grade, target per day, and how often (name brackets first, then SP's own settings) */
	public static SHabit habitView(SpData.Counter c) {
		Grading.HabitSpec p = Grading.parseHabitTitle(c.title);
		SHabit h = new SHabit();
		h.id = c.id; h.title = p.clean; h.grade = p.grade; h.target = habitTarget(c); h.weekdays = c.weekdays;
		h.period = p.period; h.n = p.n; h.every = p.every; h.stopwatch = c.stopwatch; h.propMin = p.propMin;
		if (h.period == null && c.freqPeriod != null && c.freqN != null) { h.period = c.freqPeriod; h.n = c.freqN; }
		if (h.period != null) h.weekdays = null; // "3 times a week" means any days
		return h;
	}

	public static Snapshot build(SpData data, Opts opts, long now) {
		Snapshot s = new Snapshot();
		s.today = Days.dayKey(now, opts.rollover, opts.zone);
		s.yesterday = Days.addDays(s.today, -1);
		s.week = Days.weekKey(s.today);
		s.projectNames = data.projects;
		s.parentMode = opts.parentMode == null ? "ask" : opts.parentMode;
		for (int i = 7; i >= 1; i--) s.pastDays.add(Days.addDays(s.today, -i));
		for (int i = 40; i >= 1; i--) s.historyDays.add(Days.addDays(s.today, -i));
		for (String d : s.pastDays) { s.dow.put(d, Days.dow(d)); s.prevOf.put(d, Days.addDays(d, -1)); }
		s.dow.put(s.today, Days.dow(s.today));

		for (SpData.Task t : data.tasks) {
			if (t.id == null) continue;
			if (t.done && t.doneOn != null && t.doneOn < now - 14 * Days.DAY) continue;
			Dates dt = datesOf(t, data, opts);
			int grade = gradeOf(t, data, opts);
			Ledger.TaskRec rec = opts.recs.get(t.id);
			STask st = new STask();
			st.id = t.id; st.title = t.title; st.done = t.done; st.doneOn = t.doneOn;
			st.deadline = dt.deadline;
			st.grace = dt.deadline == null ? 0 : dt.grace;
			st.planned = dt.planned;
			st.explicit = dt.explicit;
			st.parentDeadline = dt.parentDeadline;
			st.kind = rec == null ? null : rec.kind;
			st.note = isNote(t, data, opts);
			st.parent = t.parent;
			st.sub = t.parent != null;
			SpData.Task par = data.task(t.parent);
			st.parentTitle = par == null ? null : par.title;
			st.kids = data.kids(t.id);
			boolean[] sw = stepOf(t, data, opts);
			st.step = sw[0];
			st.waitParent = sw[1];
			st.count = st.kids > 0 ? countOf(t, opts) : null;
			// minus 1 ms: a deadline at the end of a day (next day's rollover) belongs to that day, not the next
			st.deadlineDay = dt.deadline == null ? null : Days.dayKey(dt.deadline - 1, opts.rollover, opts.zone);
			st.grade = grade; st.est = t.est; st.spent = t.spent; st.prio = t.prio; st.project = t.project;
			// the difficulty is always the player's: no grade means the Vowbook asks
			st.needsGrade = grade == 0;
			s.tasks.add(st);
		}

		int sched = 0, kept = 0;
		for (SpData.Counter c : data.counters) {
			if (!c.enabled || c.id == null) continue;
			SHabit h = habitView(c);
			for (String d : s.historyDays) if (c.values.containsKey(d)) h.values.put(d, c.values.get(d));
			if (c.values.containsKey(s.today)) h.values.put(s.today, c.values.get(s.today));
			// timed in the game long enough: counts as done that day
			Ledger.HabitRec rec = opts.habitRecs == null ? null : opts.habitRecs.get(h.id);
			if (h.propMin > 0 && rec != null && rec.timed != null)
				for (String d : rec.timed.keySet()) if (timedDone(h, rec, d, opts.propMinPct)) h.values.merge(d, h.target, Math::max);
			s.habits.add(h);
			// only daily habits count toward a Perfect day
			if (h.period == null && (h.weekdays == null || h.weekdays[s.dow.get(s.today)])) {
				sched++;
				if (h.values.getOrDefault(s.today, 0.0) >= h.target) kept++;
			}
		}
		s.perfectToday = sched > 0 && kept == sched;
		return s;
	}
}
