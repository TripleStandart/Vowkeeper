package net.vowkeeper.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The Kwezt line on screen: Favor, Debt, level, buffs and the next quest from the Kwezt app, read from
 * {@code <game folder>/kwezt/kwezt_state.json}, which Kwezt's helper ({@code kwezt-games start}) writes while it runs.
 * Read-only: the file is checked every 5 seconds; nothing is shown when it's missing, older than 3 minutes
 * (Kwezt not running) or switched off (Setup: "Show Kwezt status", {@code kweztHud} in vowkeeper-client.json).
 */
public final class KweztStatus {
	private KweztStatus() {}

	static long lastRead;
	static String line;
	static boolean locked;

	static Path file() { return FabricLoader.getInstance().getGameDir().resolve("kwezt").resolve("kwezt_state.json"); }

	/** the text to show, or null */
	public static String line() {
		if (!ClientConfig.get().kweztHud) return null;
		long now = System.currentTimeMillis();
		if (now - lastRead >= 5000) {
			lastRead = now;
			line = read(now);
		}
		return line;
	}

	public static boolean locked() { return line != null && locked; }

	static String read(long now) {
		try {
			Path f = file();
			if (!Files.isRegularFile(f)) return null;
			JsonObject s = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
			long at = num(s, "updated_ms");
			if (at > 0 && now - at > 180_000) return null; // Kwezt isn't running: old numbers would mislead
			StringBuilder b = new StringBuilder("Kwezt: ");
			b.append(num(s, "favor")).append(" Favor");
			long debt = num(s, "debt");
			if (debt > 0) b.append(", ").append(debt).append(" Debt");
			long level = num(s, "level");
			if (level > 0) b.append("  |  Lv ").append(level);
			long combo = num(s, "combo");
			if (combo > 0) b.append("  |  Combo x").append(combo);
			long momentum = num(s, "momentum"), dbl = num(s, "double");
			if (momentum > 0) b.append("  |  Momentum ").append(momentum);
			if (dbl > 0) b.append("  |  Double ").append(dbl);
			String bounty = str(s, "bounty");
			if (!bounty.isEmpty()) b.append("  |  Bounty: ").append(bounty);
			JsonArray tasks = s.has("tasks") && s.get("tasks").isJsonArray() ? s.getAsJsonArray("tasks") : new JsonArray();
			if (!tasks.isEmpty()) {
				JsonObject t = tasks.get(0).getAsJsonObject();
				String time = str(t, "time");
				b.append("  |  Next: ").append(str(t, "title")).append(time.isEmpty() ? "" : " " + time);
			}
			String lock = str(s, "locked");
			locked = !lock.isEmpty();
			if (locked) b.append("  |  Games locked: ").append(lock);
			return net.vowkeeper.core.Text.safe(b.toString());
		} catch (Exception e) {
			return line; // half-written file: keep what we had
		}
	}

	static long num(JsonObject o, String k) {
		JsonElement e = o.get(k);
		try { return e == null || e.isJsonNull() ? 0 : e.getAsLong(); } catch (Exception x) { return 0; }
	}

	static String str(JsonObject o, String k) {
		JsonElement e = o.get(k);
		return e == null || e.isJsonNull() || !e.isJsonPrimitive() ? "" : e.getAsString();
	}
}
