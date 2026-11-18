package net.vowkeeper.client;

import com.google.gson.reflect.TypeToken;

import net.fabricmc.loader.api.FabricLoader;

import net.vowkeeper.core.Json;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Tokens pasted into Vowkeeper, one per computer: config/vowkeeper-tokens.json maps each computer's name to its token.
 * So the game folder can be synced between computers (Syncthing and the like): every computer finds its own entry and
 * the others stay untouched. A token found automatically (in Super Productivity's own folder) is never written here.
 */
public final class TokenStore {
	private TokenStore() {}

	private static Map<String, String> tokens;
	private static String device;

	private static Path path() { return FabricLoader.getInstance().getConfigDir().resolve("vowkeeper-tokens.json"); }

	/** this computer's name, e.g. "desktop-4f2a" (lower case) */
	public static String device() {
		if (device == null) {
			String d = System.getenv("COMPUTERNAME");
			if (d == null || d.isBlank()) d = System.getenv("HOSTNAME");
			if (d == null || d.isBlank()) {
				try { d = java.net.InetAddress.getLocalHost().getHostName(); } catch (Exception e) { d = null; }
			}
			device = d == null || d.isBlank() ? "this-computer" : d.trim().toLowerCase(Locale.ROOT);
		}
		return device;
	}

	private static Map<String, String> all() {
		if (tokens == null) {
			tokens = new TreeMap<>();
			try {
				if (Files.exists(path())) {
					Map<String, String> m = Json.GSON.fromJson(Files.readString(path()), new TypeToken<Map<String, String>>() { }.getType());
					if (m != null) tokens.putAll(m);
				}
			} catch (Exception ignored) { }
			// before 1.7.1 a pasted token sat in vowkeeper-client.json, shared by every synced computer: it becomes this computer's
			ClientConfig cfg = ClientConfig.get();
			if (cfg.token != null && !cfg.token.isBlank()) {
				tokens.putIfAbsent(device(), cfg.token.trim());
				cfg.token = "";
				cfg.save();
				save();
			}
		}
		return tokens;
	}

	/** the token pasted on this computer, or "" */
	public static String get() {
		String t = all().get(device());
		return t == null ? "" : t;
	}

	public static void set(String token) {
		all().put(device(), token.replaceAll("\\s+", ""));
		save();
	}

	public static void clear() {
		all().remove(device());
		save();
	}

	private static void save() {
		try { Files.writeString(path(), Json.PRETTY.toJson(tokens)); } catch (Exception ignored) { }
	}
}
