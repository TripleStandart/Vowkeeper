package net.vowkeeper.core;

/**
 * Grading maths. Pure Java, no game calls (same rules as Taskbound / Oathbound).
 * W = D x T x S ; reward = 10 x W Favor ; missed = 6 x W Debt (untagged vows are never punished).
 */
public final class Grading {
	private Grading() {}

	public static final String[] NAMES = {"untagged", "trivial", "easy", "medium", "hard", "epic"};
	public static final String[] TITLES = {"Untagged", "Trivial", "Easy", "Medium", "Hard", "Epic"};
	/** index 0 = untagged, which pays like easy */
	private static final double[] D = {1.0, 0.5, 1.0, 1.5, 2.25, 3.25};

	public static int clamp(int v, int a, int b) { return v < a ? a : Math.min(v, b); }

	/** round half away from zero (like the Lua version) */
	public static long round(double x) {
		return x >= 0 ? (long) Math.floor(x + 0.5) : -(long) Math.floor(-x + 0.5);
	}

	public static double difficulty(int grade) { return D[clamp(grade, 0, 5)]; }

	public static double timeFactor(long estimateMs) {
		double hours = estimateMs > 0 ? estimateMs / 3600000.0 : 0.5;
		return Math.min(3.0, Math.max(0.5, Math.sqrt(hours)));
	}

	/** SP priority: 1 low, 2 medium, 3 high (null = none) */
	public static double stakes(Integer priority) {
		if (priority == null) return 1.0;
		if (priority == 3) return 1.25;
		if (priority == 2) return 1.1;
		return 1.0;
	}

	/** finishing in under 25 % of the estimate pays by the time actually tracked */
	public static long effectiveEstimate(long estimateMs, long spentMs) {
		if (spentMs > 0 && estimateMs > 0 && spentMs < estimateMs / 4.0) return spentMs;
		return estimateMs;
	}

	public static double weight(int grade, long estimateMs, long spentMs, Integer priority) {
		return difficulty(grade) * timeFactor(effectiveEstimate(estimateMs, spentMs)) * stakes(priority);
	}

	public static int baseReward(double w) { return (int) Math.max(1, round(10 * w)); }

	/** untagged counts as easy for penalties too (Oathbound 1.1.1); only undated tasks can never be missed */
	public static int penalty(int grade, double w) {
		return (int) Math.max(1, round(6 * w));
	}

	/** a habit hit pays like a 30-minute task of its grade */
	public static double habitWeight(int grade) { return difficulty(grade) * timeFactor(1800000); }

	// ------------------------------------------------------------------ habit titles
	// The end of a habit's name can carry its grade and how often it's due, in brackets:
	//   "Meditate (medium)"            daily (or SP's own weekdays), medium
	//   "Gym (hard, 3/week)"           three times a week (Monday to Sunday)
	//   "Call mom (easy) (2/month)"    twice a calendar month
	//   "Water plants (every 2 days)"  once in every 2-day stretch; also "every other day"
	//   "Read (hard, 2/week, proportional 1h10m)"  can be timed in the game; 1 h 10 min is its usual length, and the
	//                                  reward follows the time actually spent (see Engine: timed habits)
	// Also understood: "3x week", "3 times a week", "3 per week", "weekly", "monthly", "daily".
	// A bracket group with anything else in it is left alone (it's part of the name).

	/** grade 0..5; period null (daily) | "week" | "month" | "days"; n times per period; every = days per stretch */
	public static final class HabitSpec {
		public int grade;
		public String period;
		public int n, every;
		/** "proportional 1h10m": the habit can be timed, and this is its usual length in minutes (0 = not timed) */
		public int propMin;
		public String clean;
		boolean periodSet;
	}

	private static final java.util.Map<String, String> UNITS = java.util.Map.of(
		"week", "week", "weeks", "week", "wk", "week", "w", "week",
		"month", "month", "months", "month", "mo", "month", "m", "month");
	private static final java.util.regex.Pattern[] COUNT_FORMS = {
		java.util.regex.Pattern.compile("^(\\d+)\\s*[/x]\\s*([a-z]+)$"),
		java.util.regex.Pattern.compile("^(\\d+)\\s+x\\s+([a-z]+)$"),
		java.util.regex.Pattern.compile("^(\\d+)\\s+times?\\s+an?\\s+([a-z]+)$"),
		java.util.regex.Pattern.compile("^(\\d+)\\s+times?\\s+per\\s+([a-z]+)$"),
		java.util.regex.Pattern.compile("^(\\d+)\\s+per\\s+([a-z]+)$"),
	};
	private static final java.util.regex.Pattern EVERY_K = java.util.regex.Pattern.compile("^every\\s+(\\d+)\\s+days?$");
	private static final java.util.regex.Pattern LAST_GROUP = java.util.regex.Pattern.compile("\\s*\\(([^()]*)\\)\\s*$");

	private static final java.util.regex.Pattern PROP = java.util.regex.Pattern.compile("^(?:proportional|prop|timed)\\s*:?\\s*(.+)$");

	/** "1h10m", "1h 10m", "70m", "70 min", "70", "1:10", "1.5h", "2 hours" -> minutes (0 = not understood) */
	public static int parseDuration(String s) {
		if (s == null) return 0;
		String t = s.toLowerCase(java.util.Locale.ROOT).trim().replace(",", ".");
		try {
			var hm = java.util.regex.Pattern.compile("^(\\d+):(\\d{1,2})$").matcher(t);
			if (hm.find()) return Integer.parseInt(hm.group(1)) * 60 + Integer.parseInt(hm.group(2));
			if (t.matches("^\\d+$")) return Integer.parseInt(t);
			var m = java.util.regex.Pattern.compile("^(?:(\\d+(?:\\.\\d+)?)\\s*(?:h|hr|hrs|hour|hours|std|stunden?))?\\s*(?:(\\d+)\\s*(?:m|min|mins|minutes?|minuten?))?$").matcher(t);
			if (m.find() && (m.group(1) != null || m.group(2) != null)) {
				double h = m.group(1) == null ? 0 : Double.parseDouble(m.group(1));
				int mins = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
				return (int) Math.round(h * 60) + mins;
			}
		} catch (Exception ignored) { }
		return 0;
	}

	/** 70 -> "1h10m", 45 -> "45m", 120 -> "2h" */
	public static String durationText(int min) {
		int h = min / 60, m = min % 60;
		return h == 0 ? m + "m" : m == 0 ? h + "h" : h + "h" + m + "m";
	}

	private static boolean parseToken(String tok, HabitSpec out) {
		tok = tok.toLowerCase(java.util.Locale.ROOT).trim();
		if (tok.isEmpty()) return true;
		var pm = PROP.matcher(tok);
		if (pm.find()) {
			int min = parseDuration(pm.group(1));
			if (min < 1 || min > 24 * 60) return false;
			out.propMin = min;
			return true;
		}
		for (int i = 1; i <= 5; i++) if (tok.equals(NAMES[i])) { out.grade = i; return true; }
		if (tok.equals("daily") || tok.equals("every day")) { out.period = null; return true; }
		if (tok.equals("weekly")) { out.period = "week"; out.n = 1; return true; }
		if (tok.equals("monthly")) { out.period = "month"; out.n = 1; return true; }
		if (tok.equals("every other day")) { out.period = "days"; out.n = 1; out.every = 2; return true; }
		var ek = EVERY_K.matcher(tok);
		if (ek.find()) {
			int k = Integer.parseInt(ek.group(1));
			if (k <= 1) out.period = null; else { out.period = "days"; out.n = 1; out.every = Math.min(k, 60); }
			return true;
		}
		for (var p : COUNT_FORMS) {
			var m = p.matcher(tok);
			if (!m.find()) continue;
			String unit = UNITS.get(m.group(2));
			if (unit == null) return false;
			int n = Integer.parseInt(m.group(1));
			int max = unit.equals("week") ? 7 : 31;
			if (n >= 1 && n <= max) { out.period = unit; out.n = n; return true; }
			return false;
		}
		return false;
	}

	public static HabitSpec parseHabitTitle(String title) {
		HabitSpec out = new HabitSpec();
		String rest = title == null ? "" : title;
		while (true) {
			var m = LAST_GROUP.matcher(rest);
			if (!m.find()) break;
			String inner = m.group(1);
			HabitSpec trial = new HabitSpec();
			trial.grade = out.grade; trial.period = out.period; trial.n = out.n; trial.every = out.every; trial.propMin = out.propMin;
			boolean ok = true;
			for (String tok : (inner + ",").split("[,;]", -1)) {
				if (!parseToken(tok, trial)) { ok = false; break; }
			}
			if (!ok) break;
			// a bracket group further left never overrides one further right
			if (out.grade == 0) out.grade = trial.grade;
			if (out.propMin == 0) out.propMin = trial.propMin;
			String low = inner.toLowerCase(java.util.Locale.ROOT);
			if (!out.periodSet && (trial.period != null || low.contains("daily") || low.contains("every day"))) {
				out.period = trial.period; out.n = trial.n; out.every = trial.every; out.periodSet = true;
			}
			rest = rest.substring(0, m.start());
		}
		out.clean = rest;
		return out;
	}

	/** "Meditate (medium)" -> 3 ; no bracket word -> 0 */
	public static int gradeFromHabitTitle(String title) { return parseHabitTitle(title).grade; }

	public static String stripHabitGrade(String title) { return parseHabitTitle(title).clean; }

	/** "3 times a week", "every other day" ... */
	public static String periodText(String period, int n, int every) {
		if ("week".equals(period)) return n == 1 ? "once a week" : n + " times a week";
		if ("month".equals(period)) return n == 1 ? "once a month" : n + " times a month";
		if ("days".equals(period)) return every == 2 ? "every other day" : "every " + every + " days";
		return "daily";
	}

	public static String tier(int debt) {
		if (debt >= 150) return "Haunted";
		if (debt >= 50) return "Unsettled";
		if (debt >= 1) return "Restless";
		return "None";
	}

	public static int tierIndex(int debt) {
		return debt >= 150 ? 3 : debt >= 50 ? 2 : debt >= 1 ? 1 : 0;
	}

	public static String tierEffects(String tier) {
		return switch (tier) {
			case "Restless" -> "+10 % hunger, Loot Caches half as likely, Momentum capped at 3.";
			case "Unsettled" -> "+20 % hunger, the world loses its colour, no Loot Caches by luck, slower healing.";
			case "Haunted" -> "All of that, -10 % walk speed, and each night the Collector raids your pack and its Hound hunts you.";
			default -> "No debuffs.";
		};
	}

	public static double streakMult(int days) { return 1 + 0.05 * Math.min(days, 10); }

	public static double comboMult(int nth) {
		if (nth <= 1) return 1.0;
		if (nth == 2) return 1.1;
		if (nth == 3) return 1.2;
		if (nth == 4) return 1.3;
		return 1.4;
	}

	/** Diligence level n needs 50 * n * (n + 1) lifetime Favor */
	public static long levelThreshold(int n) { return 50L * n * (n + 1); }

	public static int level(long lifetime) {
		int n = 0;
		while (levelThreshold(n + 1) <= lifetime) n++;
		return n;
	}

	public static final String[] LEVEL_TITLES = {
		"Wanderer", "Initiate", "Apprentice", "Journeyman", "Steadfast", "Diligent",
		"Oathsworn", "Unwavering", "Paragon", "Exemplar", "Legend", "Mythic",
	};

	public static String levelTitle(int n) { return LEVEL_TITLES[Math.max(0, Math.min(n, LEVEL_TITLES.length - 1))]; }
}
