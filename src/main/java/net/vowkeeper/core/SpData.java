package net.vowkeeper.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What Super Productivity said, already parsed into plain records. Built on the client (which can reach SP),
 * sent to the server, and turned into a {@link Snapshot} there. Parsing follows Taskbound's SpReader exactly.
 */
public class SpData {
	public List<Task> tasks = new ArrayList<>();
	public Map<String, String> tags = new HashMap<>();
	public Map<String, String> projects = new HashMap<>();
	public List<Counter> counters = new ArrayList<>();
	public long fetched;
	/** the player's time zone id (so days roll over at their midnight, even on a remote server) */
	public String zone;

	public static class Task {
		public String id, title = "", parent, project;
		public boolean done;
		public Long doneOn;
		public String dueDay, deadlineDay;
		public Long dueTime, deadlineTime;
		public long est, spent;
		public Integer prio;
		public List<String> tags = new ArrayList<>();
	}

	public static class Counter {
		public String id, title = "", type;
		public boolean enabled = true;
		public Map<String, Double> values = new HashMap<>();
		public Double target;
		/** index 0 = Sunday .. 6 = Saturday; null = every day */
		public boolean[] weekdays;
		public boolean stopwatch;
		/** a frequency SP itself may carry (field names undocumented): n per week/month */
		public Integer freqN;
		public String freqPeriod, mode;
	}

	// ------------------------------------------------------------------ JSON helpers

	static Double num(JsonElement v) {
		if (v == null || !v.isJsonPrimitive()) return null;
		JsonPrimitive p = v.getAsJsonPrimitive();
		if (p.isNumber()) return p.getAsDouble();
		if (p.isString()) {
			try { return Double.parseDouble(p.getAsString().trim()); } catch (NumberFormatException e) { return null; }
		}
		return null;
	}

	static Long lnum(JsonElement v) {
		Double d = num(v);
		return d == null ? null : (long) Math.floor(d);
	}

	static String str(JsonElement v) {
		if (v == null || !v.isJsonPrimitive() || !v.getAsJsonPrimitive().isString()) return null;
		return v.getAsString();
	}

	static Integer prio(JsonElement v) {
		if (v == null || !v.isJsonPrimitive()) return null;
		JsonPrimitive p = v.getAsJsonPrimitive();
		if (p.isNumber()) return (int) Math.floor(p.getAsDouble());
		if (p.isString()) {
			String l = p.getAsString().toLowerCase(Locale.ROOT);
			if (l.equals("low")) return 1;
			if (l.equals("medium")) return 2;
			if (l.equals("high")) return 3;
			try { return Integer.parseInt(l.trim()); } catch (NumberFormatException e) { return null; }
		}
		return null;
	}

	private static final Map<String, Integer> DAY_NAMES = Map.of(
		"sunday", 0, "monday", 1, "tuesday", 2, "wednesday", 3, "thursday", 4, "friday", 5, "saturday", 6);

	static boolean[] parseWeekdays(JsonElement v) {
		if (v == null || v.isJsonNull()) return null;
		boolean[] days = new boolean[7];
		boolean any = false;
		if (v.isJsonArray()) {
			JsonArray a = v.getAsJsonArray();
			if (a.size() == 7 && a.get(0).isJsonPrimitive() && a.get(0).getAsJsonPrimitive().isBoolean()) {
				for (int i = 0; i < 7; i++) days[i] = a.get(i).getAsBoolean();
				return days;
			}
			for (JsonElement x : a) {
				Double n = num(x);
				if (n != null && n >= 0 && n < 7) { days[(int) Math.floor(n)] = true; any = true; }
			}
		} else if (v.isJsonObject()) {
			for (var e : v.getAsJsonObject().entrySet()) {
				JsonElement x = e.getValue();
				boolean on;
				if (x.isJsonPrimitive() && x.getAsJsonPrimitive().isBoolean()) on = x.getAsBoolean();
				else { Double n = num(x); on = n != null && n != 0; }
				Integer idx = null;
				try { idx = Integer.parseInt(e.getKey()); } catch (NumberFormatException ignored) {
					idx = DAY_NAMES.get(e.getKey().toLowerCase(Locale.ROOT));
				}
				if (idx != null && idx >= 0 && idx < 7) { days[idx] = on; any = true; }
			}
		} else return null;
		return any ? days : null;
	}

	/** task by id (for walking up from a subtask to its parents) */
	public Task task(String id) {
		if (id == null) return null;
		for (Task t : tasks) if (id.equals(t.id)) return t;
		return null;
	}

	/** how many subtasks a task has in this data */
	public int kids(String id) {
		int n = 0;
		for (Task t : tasks) if (id.equals(t.parent)) n++;
		return n;
	}

	public static Task parseTask(JsonObject t) {
		Task o = new Task();
		o.id = str(t.get("id"));
		String title = str(t.get("title"));
		o.title = Text.safe(title);
		o.parent = str(t.get("parentId"));
		o.project = str(t.get("projectId"));
		JsonElement d = t.get("isDone");
		o.done = d != null && d.isJsonPrimitive() && d.getAsJsonPrimitive().isBoolean() && d.getAsBoolean();
		o.doneOn = lnum(t.get("doneOn"));
		o.dueDay = str(t.get("dueDay"));
		o.dueTime = lnum(t.get("dueWithTime"));
		o.deadlineDay = str(t.get("deadlineDay"));
		o.deadlineTime = lnum(t.get("deadlineWithTime"));
		Long est = lnum(t.get("timeEstimate"));
		o.est = est == null ? 0 : est;
		Long spent = lnum(t.get("timeSpent"));
		o.spent = spent == null ? 0 : spent;
		o.prio = prio(t.get("priority"));
		JsonElement tags = t.get("tagIds");
		if (tags != null && tags.isJsonArray()) {
			for (JsonElement x : tags.getAsJsonArray()) { String s = str(x); if (s != null) o.tags.add(s); }
		}
		return o;
	}

	public static Counter parseCounter(JsonObject c) {
		Counter h = new Counter();
		h.id = str(c.get("id"));
		String title = str(c.get("title"));
		h.title = Text.safe(title);
		h.type = str(c.get("type"));
		JsonElement en = c.get("isEnabled");
		h.enabled = !(en != null && en.isJsonPrimitive() && en.getAsJsonPrimitive().isBoolean() && !en.getAsBoolean());
		JsonElement cod = c.get("countOnDay");
		if (cod != null && cod.isJsonObject()) {
			for (var e : cod.getAsJsonObject().entrySet()) {
				Double n = num(e.getValue());
				h.values.put(e.getKey(), n == null ? 0.0 : n);
			}
		}
		// streak settings aren't documented, so look for them by name (as Taskbound does)
		for (var e : c.entrySet()) {
			String n = e.getKey().toLowerCase(Locale.ROOT);
			if (!n.contains("streak")) continue;
			JsonElement v = e.getValue();
			boolean isNum = v.isJsonPrimitive() && v.getAsJsonPrimitive().isNumber();
			if ((n.contains("min") || n.contains("value") || n.contains("target")) && isNum) h.target = v.getAsDouble();
			else if (n.contains("day")) h.weekdays = parseWeekdays(v);
		}
		// non-daily habits set up in SP itself: look for a frequency number and a mode word (e.g. streakMode).
		// The habit's name ("Gym (3/week)") always wins over these.
		for (var e : c.entrySet()) {
			String n = e.getKey().toLowerCase(Locale.ROOT);
			JsonElement v = e.getValue();
			boolean isNum = v.isJsonPrimitive() && v.getAsJsonPrimitive().isNumber();
			if (isNum && (n.contains("freq") || (n.contains("times") && n.contains("week")))) h.freqN = (int) Math.floor(v.getAsDouble());
			else if (n.equals("streakmode") && v.isJsonPrimitive() && v.getAsJsonPrimitive().isString()) h.mode = v.getAsString();
		}
		if (h.freqN != null && h.freqN >= 1)
			h.freqPeriod = h.mode != null && h.mode.toLowerCase(Locale.ROOT).contains("month") ? "month" : "week";
		h.stopwatch = h.type != null && h.type.toLowerCase(Locale.ROOT).contains("stop");
		return h;
	}

	/** Builds SpData from the four API answers (each is the {@code data} part of SP's {ok, data} reply). */
	public static SpData fromApi(JsonElement tasks, JsonElement tags, JsonElement projects, JsonElement counters, long now) {
		SpData out = new SpData();
		if (tasks != null && tasks.isJsonArray()) {
			for (JsonElement t : tasks.getAsJsonArray()) {
				if (!t.isJsonObject()) continue;
				Task p = parseTask(t.getAsJsonObject());
				// keep the payload small: skip subtasks and anything finished more than 14 days ago
				// subtasks are kept: they're tasks of their own (and can have subtasks themselves)
				if (p.id == null) continue;
				if (p.done && p.doneOn != null && p.doneOn < now - 14 * Days.DAY) continue;
				out.tasks.add(p);
			}
		}
		idTitles(tags, out.tags);
		idTitles(projects, out.projects);
		if (counters != null && counters.isJsonArray()) {
			for (JsonElement c : counters.getAsJsonArray()) if (c.isJsonObject()) out.counters.add(parseCounter(c.getAsJsonObject()));
		}
		out.fetched = now;
		return out;
	}

	private static void idTitles(JsonElement list, Map<String, String> into) {
		if (list == null || !list.isJsonArray()) return;
		for (JsonElement e : list.getAsJsonArray()) {
			if (!e.isJsonObject()) continue;
			String id = str(e.getAsJsonObject().get("id"));
			String title = str(e.getAsJsonObject().get("title"));
			if (id != null) into.put(id, Text.safe(title));
		}
	}
}
