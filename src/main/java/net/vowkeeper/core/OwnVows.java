package net.vowkeeper.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Vowkeeper's own to-do list: vows (tasks, with subtasks) and routines (habits) made in the game, for players who don't
 * use Super Productivity. They are turned into the same {@link SpData} that Super Productivity provides, so every rule
 * (grades, deadlines, the Collector, habits with periods, timers, Task Flow) works on them unchanged.
 *
 * Fair play, since everything here is in the player's own hands:
 * - a vow can be ticked off only after it has settled (10 minutes by default), so making and ticking can't farm Favor;
 * - in the last 24 hours before its deadline a vow can't be deleted and its deadline can't be moved later or removed;
 * - a deadline must lie in the future when it's set.
 */
public class OwnVows {
	public List<Vow> vows = new ArrayList<>();
	public List<Routine> routines = new ArrayList<>();
	public int nextId = 1;

	public static class Vow {
		public String id, title = "", parent;
		/** 1..5 when made; afterwards the in-game grade (Ledger.grades) is the one that counts */
		public int grade;
		/** time estimate in minutes (0 = none) */
		public int estMin;
		/** a real deadline (ms), or null */
		public Long deadline;
		/** scheduled for a time (ms): a plan and a reminder, never a deadline; or null */
		public Long scheduled;
		/** a list or a note (never paid or punished) */
		public boolean note;
		public boolean done;
		public Long doneOn;
		public long created;
	}

	public static class Routine {
		public String id, title = "";
		public int grade;
		/** "daily" | "week" | "month" | "days" */
		public String period = "daily";
		/** times per week or month */
		public int n = 1;
		/** "days": once every this many days */
		public int every = 2;
		/** daily: index 0 = Sunday .. 6 = Saturday; null = every day */
		public boolean[] weekdays;
		/** day keys on which it was done */
		public List<String> doneDays = new ArrayList<>();
		public boolean paused;
		/** timed routine: its usual length in minutes (0 = not timed); the reward follows the time actually spent */
		public int propMin;
		public long created;
	}

	public static final long MIN = 60000L, HOUR = 60 * MIN;
	public static final int MAX_OPEN = 300, MAX_DEPTH = 3, MAX_ROUTINES = 60, MAX_TITLE = 120;
	public static final String[] GRADE_WORDS = {"", "trivial", "easy", "medium", "hard", "epic"};

	// ------------------------------------------------------------------ finding

	public Vow vow(String id) {
		if (id == null) return null;
		for (Vow v : vows) if (id.equals(v.id)) return v;
		return null;
	}

	public Routine routine(String id) {
		if (id == null) return null;
		for (Routine r : routines) if (id.equals(r.id)) return r;
		return null;
	}

	int depth(Vow v) {
		int d = 0;
		for (Vow p = vow(v.parent); p != null && d < 10; p = vow(p.parent)) d++;
		return d;
	}

	List<Vow> withKids(Vow v) {
		List<Vow> out = new ArrayList<>();
		out.add(v);
		for (int i = 0; i < out.size(); i++) for (Vow k : vows) if (out.get(i).id.equals(k.parent) && !out.contains(k)) out.add(k);
		return out;
	}

	static String cleanTitle(String t) {
		String s = Text.safe(t == null ? "" : t).trim();
		return s.length() > MAX_TITLE ? s.substring(0, MAX_TITLE) : s;
	}

	/** last-24-hours lock: a deadline this close can't be moved later, removed or deleted */
	static boolean locked(Vow v, long now) { return !v.done && v.deadline != null && v.deadline - now < 24 * HOUR && v.deadline > now - 7 * 24 * HOUR; }

	// ------------------------------------------------------------------ changes (each returns null, or why not)

	/** make a vow; on success its id is in {@code out[0]} */
	public String make(String title, String parent, int grade, int estMin, Long deadline, Long scheduled, boolean note, long now, String[] out) {
		String t = cleanTitle(title);
		if (t.isEmpty()) return "Give the vow a name first.";
		int open = 0;
		for (Vow v : vows) if (!v.done) open++;
		if (open >= MAX_OPEN) return "You have " + MAX_OPEN + " open vows. Finish or delete some first.";
		if (parent != null) {
			Vow p = vow(parent);
			if (p == null) return "That vow is gone.";
			if (depth(p) + 1 > MAX_DEPTH) return "Subtasks can go " + MAX_DEPTH + " levels deep.";
		}
		if (deadline != null && deadline <= now) return "A deadline has to be in the future.";
		Vow v = new Vow();
		v.id = "vk" + (nextId++);
		v.title = t;
		v.parent = parent;
		v.grade = Math.max(0, Math.min(5, grade));
		v.estMin = Math.max(0, Math.min(24 * 60, estMin));
		v.deadline = note ? null : deadline;
		v.scheduled = note ? null : scheduled;
		v.note = note;
		v.created = now;
		vows.add(v);
		if (out != null && out.length > 0) out[0] = v.id;
		return null;
	}

	/** change a vow's name, estimate, dates or note mark (its difficulty goes through the normal rating) */
	public String edit(String id, String title, int estMin, Long deadline, Long scheduled, boolean note, long now) {
		Vow v = vow(id);
		if (v == null) return "That vow is gone.";
		String t = cleanTitle(title);
		if (t.isEmpty()) return "Give the vow a name first.";
		boolean sameDeadline = deadline == null ? v.deadline == null : deadline.equals(v.deadline);
		if (!sameDeadline) {
			if (locked(v, now) && (deadline == null || deadline > v.deadline || note))
				return "Its deadline is less than a day away: it can only be moved earlier now.";
			if (deadline != null && deadline <= now) return "A deadline has to be in the future.";
		}
		if (note && !v.note && locked(v, now)) return "Its deadline is less than a day away: it can't become a note now.";
		v.title = t;
		v.estMin = Math.max(0, Math.min(24 * 60, estMin));
		v.deadline = note ? null : deadline;
		v.scheduled = note ? null : scheduled;
		v.note = note;
		return null;
	}

	/** settle time in minutes left before this vow can be ticked off (0 = it can) */
	public static int settleLeft(Vow v, long now, int settleMin) {
		long left = v.created + settleMin * MIN - now;
		return left <= 0 ? 0 : (int) ((left + MIN - 1) / MIN);
	}

	public String done(String id, boolean done, long now, int settleMin) {
		Vow v = vow(id);
		if (v == null) return "That vow is gone.";
		if (done == v.done) return null;
		if (done) {
			int left = settleLeft(v, now, settleMin);
			if (left > 0) return "A vow needs " + settleMin + " minutes to settle before it can be ticked off (" + left + " min left).";
			v.done = true;
			v.doneOn = now;
		} else {
			v.done = false;
			v.doneOn = null;
		}
		return null;
	}

	/** delete a vow and its subtasks */
	public String delete(String id, long now) {
		Vow v = vow(id);
		if (v == null) return null;
		List<Vow> all = withKids(v);
		for (Vow x : all) if (locked(x, now)) return "\"" + x.title + "\" is due in less than a day: it can't be deleted now. Finish it, or let it pass.";
		vows.removeAll(all);
		return null;
	}

	public String makeRoutine(String title, int grade, String period, int n, int every, boolean[] weekdays, long now, String[] out) {
		String t = cleanTitle(title);
		if (t.isEmpty()) return "Give the routine a name first.";
		if (routines.size() >= MAX_ROUTINES) return "You have " + MAX_ROUTINES + " routines. Delete some first.";
		Routine r = new Routine();
		r.id = "vr" + (nextId++);
		r.created = now;
		String err = setRoutine(r, t, grade, period, n, every, weekdays);
		if (err != null) return err;
		routines.add(r);
		if (out != null && out.length > 0) out[0] = r.id;
		return null;
	}

	public String editRoutine(String id, String title, int grade, String period, int n, int every, boolean[] weekdays, boolean paused) {
		Routine r = routine(id);
		if (r == null) return "That routine is gone.";
		String t = cleanTitle(title);
		if (t.isEmpty()) return "Give the routine a name first.";
		String err = setRoutine(r, t, grade, period, n, every, weekdays);
		if (err == null) r.paused = paused;
		return err;
	}

	static String setRoutine(Routine r, String t, int grade, String period, int n, int every, boolean[] weekdays) {
		if (grade < 1 || grade > 5) return "Choose how hard it is first.";
		String p = period == null ? "daily" : period;
		switch (p) {
			case "week" -> { if (n < 1 || n > 7) return "1 to 7 times a week."; }
			case "month" -> { if (n < 1 || n > 31) return "1 to 31 times a month."; }
			case "days" -> { if (every < 2 || every > 60) return "Every 2 to 60 days."; }
			case "daily" -> {
				if (weekdays != null) {
					boolean any = false;
					for (boolean b : weekdays) any |= b;
					if (!any) return "Pick at least one weekday.";
				}
			}
			default -> { return "Unknown schedule."; }
		}
		r.title = t;
		r.grade = grade;
		r.period = p;
		r.n = n;
		r.every = every;
		r.weekdays = "daily".equals(p) && weekdays != null && weekdays.length == 7 ? weekdays.clone() : null;
		return null;
	}

	/** mark a routine done (or not) on a day: today, or yesterday while the day is still open to change */
	public String logRoutine(String id, String day, boolean done) {
		Routine r = routine(id);
		if (r == null) return "That routine is gone.";
		r.doneDays.remove(day);
		if (done) r.doneDays.add(day);
		// keep about two months
		if (r.doneDays.size() > 70) r.doneDays.subList(0, r.doneDays.size() - 70).clear();
		return null;
	}

	/** a routine's usual length for timing (0 = not timed) */
	public void setTiming(String id, int minutes) {
		Routine r = routine(id);
		if (r != null) r.propMin = Math.max(0, Math.min(24 * 60, minutes));
	}

	public String deleteRoutine(String id) {
		routines.removeIf(r -> r.id.equals(id));
		return null;
	}

	// ------------------------------------------------------------------ for the engine

	/** the bracket the engine reads a habit's grade and schedule from: "(medium, 3/week)" */
	public static String bracket(Routine r) {
		String g = GRADE_WORDS[Math.max(1, Math.min(5, r.grade))];
		String f = switch (r.period) {
			case "week" -> ", " + r.n + "/week";
			case "month" -> ", " + r.n + "/month";
			case "days" -> ", every " + r.every + " days";
			default -> "";
		};
		if (r.propMin > 0) f += ", proportional " + Grading.durationText(r.propMin);
		return " (" + g + f + ")";
	}

	/** the list as Super Productivity data, so the engine can judge it like SP's */
	public SpData toSpData(String zone, long now, List<String> noteTagNames) {
		SpData d = new SpData();
		d.fetched = now;
		d.zone = zone;
		String noteTag = noteTagNames != null && !noteTagNames.isEmpty() ? noteTagNames.get(0) : "note";
		d.tags.put("vk-note", noteTag);
		for (Vow v : vows) {
			SpData.Task t = new SpData.Task();
			t.id = v.id;
			t.title = v.title;
			t.parent = v.parent;
			t.done = v.done;
			t.doneOn = v.doneOn;
			t.deadlineTime = v.deadline;
			t.dueTime = v.scheduled;
			t.est = v.estMin * MIN;
			if (v.note) t.tags.add("vk-note");
			d.tasks.add(t);
		}
		for (Routine r : routines) {
			SpData.Counter c = new SpData.Counter();
			c.id = r.id;
			c.title = r.title + bracket(r);
			c.type = "ClickCounter";
			c.enabled = !r.paused;
			c.target = 1.0;
			c.weekdays = r.weekdays == null ? null : r.weekdays.clone();
			Map<String, Double> vals = new HashMap<>();
			for (String day : r.doneDays) vals.put(day, 1.0);
			c.values = vals;
			d.counters.add(c);
		}
		return d;
	}

	/** what the player decided at making, for the engine's records: no deadline = "free", a note = "note" */
	public Map<String, String> kinds() {
		Map<String, String> out = new LinkedHashMap<>();
		// a deadline set here binds by itself (like SP's deadline field), so "free" is right for both: it also stays
		// right if the deadline is removed later
		for (Vow v : vows) out.put(v.id, v.note ? "note" : "free");
		return out;
	}
}
