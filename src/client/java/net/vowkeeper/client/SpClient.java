package net.vowkeeper.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.vowkeeper.core.Grading;
import net.vowkeeper.core.SpData;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;

/**
 * Read-only client for Super Productivity's Local REST API. Only ever sends GET requests, never through a proxy
 * (so a system proxy never sees the token), off the render thread.
 */
public final class SpClient {
	private SpClient() {}

	public static volatile String error;
	public static volatile String tokenSource = "none";
	public static volatile long lastOk;
	public static volatile boolean busy;

	private static final HttpClient HTTP = HttpClient.newBuilder()
		.proxy(HttpClient.Builder.NO_PROXY)
		.connectTimeout(Duration.ofSeconds(5))
		.build();

	public static String url() { return ClientConfig.get().spUrl.replaceAll("/+$", ""); }

	// ------------------------------------------------------------------ token

	public static List<Path> candidatePaths() {
		String f = "local-rest-api-token";
		String home = System.getProperty("user.home", "");
		String appdata = System.getenv("APPDATA");
		List<Path> list = new ArrayList<>();
		if (appdata != null) list.add(Path.of(appdata, "superProductivity", f));
		list.add(Path.of(home, ".config", "superProductivity", f));
		list.add(Path.of(home, "Library", "Application Support", "superProductivity", f));
		list.add(Path.of(home, ".var", "app", "com.super_productivity.SuperProductivity", "config", "superProductivity", f));
		list.add(Path.of(home, "snap", "superproductivity", "common", ".config", "superProductivity", f));
		list.add(Path.of(home, "snap", "superproductivity", "current", ".config", "superProductivity", f));
		return list;
	}

	public static String resolveToken() {
		String saved = ClientConfig.get().token == null ? "" : ClientConfig.get().token.trim();
		if (!saved.isEmpty()) { tokenSource = "pasted in Vowkeeper"; return saved; }
		String env = System.getenv("SP_LOCAL_REST_TOKEN");
		if (env != null && !env.isBlank()) { tokenSource = "SP_LOCAL_REST_TOKEN"; return env.trim(); }
		for (Path p : candidatePaths()) {
			try {
				if (Files.isRegularFile(p)) {
					String t = Files.readString(p).replaceAll("\\s+", "");
					if (!t.isEmpty()) { tokenSource = p.toString(); return t; }
				}
			} catch (Exception ignored) { }
		}
		tokenSource = "none";
		return null;
	}

	// ------------------------------------------------------------------ HTTP

	static final class SpException extends Exception {
		SpException(String m) { super(m); }
	}

	static JsonElement get(String path, String token) throws SpException {
		HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url() + path)).timeout(Duration.ofSeconds(8)).GET();
		if (token != null) b.header("Authorization", "Bearer " + token);
		HttpResponse<String> res;
		try {
			res = HTTP.send(b.build(), HttpResponse.BodyHandlers.ofString());
		} catch (java.net.http.HttpTimeoutException e) {
			throw new SpException("Super Productivity didn't answer in time.");
		} catch (Exception e) {
			throw new SpException("Super Productivity isn't reachable at " + url() + ". Is the desktop app open with the Local REST API on?");
		}
		if (res.statusCode() == 401) throw new SpException("Super Productivity refused the token (401). Paste the token from SP: Settings > Misc > Local REST API.");
		if (res.statusCode() < 200 || res.statusCode() >= 300) throw new SpException(path + ": HTTP " + res.statusCode());
		JsonElement root;
		try { root = JsonParser.parseString(res.body()); } catch (Exception e) { throw new SpException(path + ": the answer wasn't JSON"); }
		if (root.isJsonObject() && root.getAsJsonObject().has("ok")) {
			JsonObject o = root.getAsJsonObject();
			if (!o.get("ok").getAsBoolean()) {
				String msg = o.has("error") && o.get("error").isJsonObject() && o.getAsJsonObject("error").has("message")
					? o.getAsJsonObject("error").get("message").getAsString() : "error";
				throw new SpException(path + ": " + msg);
			}
			return o.get("data");
		}
		return root;
	}

	/** Reads tasks, tags, projects and habits in the background. */
	public static CompletableFuture<SpData> fetch() {
		if (busy) return CompletableFuture.completedFuture(null);
		busy = true;
		return CompletableFuture.supplyAsync(() -> {
			try {
				String token = resolveToken();
				if (token == null) {
					error = "No Super Productivity token found. In SP: Settings > Misc > enable the Local REST API, then copy the token into Vowbook > Settings.";
					return null;
				}
				JsonElement tasks = get("/tasks?includeDone=true&source=all", token);
				JsonElement tags = get("/tags", token);
				JsonElement projects;
				try { projects = get("/projects", token); } catch (SpException e) { projects = null; }
				JsonElement counters = get("/simple-counters", token);
				SpData d = SpData.fromApi(tasks, tags, projects, counters, System.currentTimeMillis());
				d.zone = ZoneId.systemDefault().getId();
				error = null;
				lastOk = System.currentTimeMillis();
				return d;
			} catch (SpException e) {
				error = e.getMessage();
				return null;
			} catch (Exception e) {
				error = "Reading Super Productivity failed: " + e;
				return null;
			} finally {
				busy = false;
			}
		});
	}

	// ------------------------------------------------------------------ diagnostics (/vow check)

	/** Answers Taskbound's open questions about SP. Never prints task titles. */
	public static CompletableFuture<List<String>> check() {
		return CompletableFuture.supplyAsync(() -> {
			List<String> o = new ArrayList<>();
			o.add("== Vowkeeper check ==");
			String token = resolveToken();
			o.add("Token source: " + tokenSource);
			try {
				get("/health", null);
				o.add("SP reachable: yes (" + url() + ")");
			} catch (SpException e) {
				o.add("SP reachable: NO (" + e.getMessage() + ")");
				return o;
			}
			if (token == null) { o.add("Stopping: no token."); return o; }
			try {
				JsonElement tasks = get("/tasks?includeDone=true&source=all", token);
				int n = 0, done = 0, withDoneOn = 0;
				JsonObject sample = null;
				boolean literal = false;
				for (JsonElement t : tasks.getAsJsonArray()) {
					n++;
					JsonObject to = t.getAsJsonObject();
					if (to.has("isDone") && to.get("isDone").getAsBoolean()) {
						done++;
						if (to.has("doneOn") && to.get("doneOn").isJsonPrimitive()) withDoneOn++;
						if (sample == null) sample = to;
					}
					if (to.has("title") && to.get("title").getAsString().contains("#zzgrade")) literal = true;
				}
				o.add(String.format(Locale.ROOT, "Q1 doneOn: %d tasks, %d done, %d have doneOn -> %s", n, done, withDoneOn,
					done == 0 ? "UNKNOWN (finish one task first)" : withDoneOn == done ? "YES" : withDoneOn > 0 ? "PARTLY" : "NO"));
				if (sample != null) o.add("   fields on a done task: " + String.join(", ", new TreeSet<>(sample.keySet())));
				JsonElement counters = get("/simple-counters", token);
				TreeSet<String> keys = new TreeSet<>();
				for (JsonElement c : counters.getAsJsonArray()) keys.addAll(c.getAsJsonObject().keySet());
				List<String> streak = keys.stream().filter(k -> k.toLowerCase(Locale.ROOT).contains("streak")).toList();
				o.add("Q3 habits: " + counters.getAsJsonArray().size() + "; streak fields: " + (streak.isEmpty() ? "NONE FOUND" : String.join(", ", streak)));
				o.add("   all habit fields: " + String.join(", ", keys));
				for (JsonElement c : counters.getAsJsonArray()) {
					SpData.Counter h = SpData.parseCounter(c.getAsJsonObject());
					StringBuilder days = new StringBuilder();
					if (h.weekdays == null) days.append("every day"); else for (boolean b : h.weekdays) days.append(b ? 'x' : '-');
					o.add(String.format(Locale.ROOT, "   habit grade=%d type=%s -> target %s, days %s",
						Grading.gradeFromHabitTitle(h.title), h.type, h.target == null ? "default 1" : h.target, days));
				}
				JsonElement tags = get("/tags", token);
				TreeSet<String> titles = new TreeSet<>();
				for (JsonElement t : tags.getAsJsonArray()) {
					JsonObject to = t.getAsJsonObject();
					if (to.has("title")) titles.add(to.get("title").getAsString().toLowerCase(Locale.ROOT));
				}
				List<String> missing = new ArrayList<>();
				for (String g : List.of("trivial", "easy", "medium", "hard", "epic")) if (!titles.contains(g)) missing.add(g);
				o.add("Grade tags: " + (missing.isEmpty() ? "all five found" : "missing " + String.join(", ", missing)));
				o.add("Q4 short syntax creates tags: " + (titles.contains("zzgrade") ? "YES, typing #newtag creates the tag"
					: literal ? "NO, SP left '#zzgrade' in the title (create the five tags by hand)"
					: "UNKNOWN: add a task 'Test #zzgrade 30m' in SP, then run this again"));
			} catch (Exception e) {
				o.add("Stopped: " + e.getMessage());
			}
			return o;
		});
	}
}
