package net.vowkeeper.core;

import com.google.gson.reflect.TypeToken;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Translation at the moment text is shown. The code keeps writing English; this turns a finished English string into
 * the player's language using the table in resources/vowkeeper/lang/&lt;lang&gt;.json. A key is either a plain sentence or a
 * template with {0}, {1}, ... for the parts that change (numbers, task titles, other phrases). Text without a match
 * stays English, so a missing line never breaks anything. Task titles are never sent anywhere; this only reads them.
 */
public final class L10n {
	private L10n() {}

	/** the language the client shows ("en" or "de"), set by the client every tick */
	public static volatile String lang = "en";

	public static final String[] LANGS = {"en", "de"};

	static final class Pat {
		final Pattern re;
		final String out;
		final String frag;
		final int score;
		Pat(Pattern re, String out, String frag, int score) { this.re = re; this.out = out; this.frag = frag; this.score = score; }
	}

	static final class Table {
		final Map<String, String> exact = new HashMap<>();
		final Map<String, String> upper = new HashMap<>();
		final List<Pat> pats = new ArrayList<>();
		final Map<String, String> cache = new LinkedHashMap<>(512, 0.75f, true) {
			@Override protected boolean removeEldestEntry(Map.Entry<String, String> e) { return size() > 6000; }
		};
	}

	private static final Map<String, Table> TABLES = new HashMap<>();
	private static final Pattern PH = Pattern.compile("\\{(\\d+)\\}");

	/** the player's chosen language (the client) */
	public static String tr(String s) { return tr(lang, s); }

	/** translate a finished English string into this language */
	public static String tr(String language, String s) {
		if (s == null || language == null || language.equals("en") || s.length() < 2) return s;
		Table t = table(language);
		if (t == null) return s;
		synchronized (t) {
			String hit = t.cache.get(s);
			if (hit != null) return hit;
		}
		String out = translate(t, s, 0);
		if (language.equals("de")) out = germanDates(out);
		synchronized (t) { t.cache.put(s, out); }
		return out;
	}

	static boolean hasLetter(String s) {
		for (int i = 0; i < s.length(); i++) if (Character.isLetter(s.charAt(i))) return true;
		return false;
	}

	private static String translate(Table t, String s, int depth) {
		if (!hasLetter(s)) return s;
		String e = t.exact.get(s);
		if (e != null) return e;
		e = t.upper.get(s);
		if (e != null) return e;
		if (depth > 2) return s;
		for (Pat p : t.pats) {
			if (!p.frag.isEmpty() && !s.contains(p.frag)) continue;
			Matcher m = p.re.matcher(s);
			if (!m.matches()) continue;
			StringBuilder sb = new StringBuilder();
			Matcher o = PH.matcher(p.out);
			int last = 0;
			while (o.find()) {
				sb.append(p.out, last, o.start());
				int g = Integer.parseInt(o.group(1)) + 1;
				String cap = g <= m.groupCount() ? m.group(g) : "";
				sb.append(capture(t, cap, depth + 1));
				last = o.end();
			}
			sb.append(p.out.substring(last));
			return sb.toString();
		}
		return s;
	}

	/** a part that changes: a number stays, a known phrase is translated (titles mostly stay as they are) */
	private static String capture(Table t, String cap, int depth) {
		if (cap == null || cap.isEmpty() || !hasLetter(cap)) return cap;
		String e = t.exact.get(cap);
		if (e != null) return e;
		e = t.upper.get(cap);
		if (e != null) return e;
		if (cap.indexOf(' ') >= 0) return translate(t, cap, depth);
		return cap;
	}

	// ------------------------------------------------------------------ loading

	private static Table table(String language) {
		synchronized (TABLES) {
			if (TABLES.containsKey(language)) return TABLES.get(language);
			Table t = null;
			try (InputStream in = L10n.class.getResourceAsStream("/vowkeeper/lang/" + language + ".json")) {
				if (in != null) t = build(read(in));
			} catch (Exception ignored) { }
			if (t == null) {
				// running from the source folder (the rule-engine checks)
				Path p = Path.of("src/main/resources/vowkeeper/lang/" + language + ".json");
				try { if (Files.exists(p)) t = build(read(Files.newInputStream(p))); } catch (Exception ignored) { }
			}
			TABLES.put(language, t);
			return t;
		}
	}

	private static Map<String, String> read(InputStream in) throws Exception {
		try (InputStreamReader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
			Map<String, String> m = Json.GSON.fromJson(r, new TypeToken<Map<String, String>>() { }.getType());
			return m == null ? Map.of() : m;
		}
	}

	/** for the checks: use this table instead of the file */
	public static void load(String language, Map<String, String> entries) {
		synchronized (TABLES) { TABLES.put(language, build(entries)); }
	}

	static Table build(Map<String, String> entries) {
		Table t = new Table();
		for (Map.Entry<String, String> en : entries.entrySet()) {
			String k = en.getKey(), v = en.getValue();
			if (k == null || v == null) continue;
			if (!PH.matcher(k).find()) {
				t.exact.put(k, v);
				String up = k.toUpperCase(Locale.ROOT);
				if (!up.equals(k)) t.upper.putIfAbsent(up, v.toUpperCase(Locale.GERMAN));
				continue;
			}
			t.pats.add(compile(k, v));
		}
		// the most specific templates first
		t.pats.sort((a, b) -> b.score - a.score);
		return t;
	}

	static Pat compile(String key, String out) {
		Matcher m = PH.matcher(key);
		StringBuilder re = new StringBuilder();
		List<String> lits = new ArrayList<>();
		int last = 0;
		int letters = 0;
		boolean startsWithPh = key.startsWith("{");
		while (m.find()) {
			String lit = key.substring(last, m.start());
			lits.add(lit);
			last = m.end();
		}
		lits.add(key.substring(last));
		for (String l : lits) for (char c : l.toCharArray()) if (Character.isLetter(c)) letters++;
		// templates with hardly any words of their own ("{0}d", "{0} min") only take numbers, so they can't
		// swallow other text
		boolean numeric = letters < 2 || (startsWithPh && letters < 4);
		String cap = numeric ? "([-+?]?[0-9][^\\n]*?)" : "(.*?)";
		m.reset();
		last = 0;
		while (m.find()) {
			re.append(Pattern.quote(key.substring(last, m.start())));
			re.append(cap);
			last = m.end();
		}
		re.append(Pattern.quote(key.substring(last)));
		String frag = "";
		for (String l : lits) if (l.length() > frag.length()) frag = l;
		int score = 0;
		for (String l : lits) score += l.length();
		return new Pat(Pattern.compile(re.toString(), Pattern.DOTALL), out, frag, score);
	}

	// ------------------------------------------------------------------ dates

	private static final Pattern EN_DATE = Pattern.compile("\\b(Mon|Tue|Wed|Thu|Fri|Sat|Sun) (\\d{1,2}) (Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)\\b");
	private static final Map<String, String> DE_DAYS = Map.of("Mon", "Mo.", "Tue", "Di.", "Wed", "Mi.", "Thu", "Do.", "Fri", "Fr.", "Sat", "Sa.", "Sun", "So.");
	private static final Map<String, String> DE_MONTHS = Map.ofEntries(Map.entry("Jan", "Jan."), Map.entry("Feb", "Feb."), Map.entry("Mar", "März"),
		Map.entry("Apr", "Apr."), Map.entry("May", "Mai"), Map.entry("Jun", "Juni"), Map.entry("Jul", "Juli"), Map.entry("Aug", "Aug."),
		Map.entry("Sep", "Sept."), Map.entry("Oct", "Okt."), Map.entry("Nov", "Nov."), Map.entry("Dec", "Dez."));

	/** "Mon 16 Nov" (how Vowkeeper writes dates) becomes "Mo. 16. Nov." */
	static String germanDates(String s) {
		if (s.length() < 10) return s;
		Matcher m = EN_DATE.matcher(s);
		if (!m.find()) return s;
		StringBuilder sb = new StringBuilder();
		do {
			m.appendReplacement(sb, Matcher.quoteReplacement(DE_DAYS.get(m.group(1)) + " " + m.group(2) + ". " + DE_MONTHS.get(m.group(3))));
		} while (m.find());
		m.appendTail(sb);
		return sb.toString();
	}
}
