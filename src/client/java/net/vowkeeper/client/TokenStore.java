package net.vowkeeper.client;

import com.google.gson.reflect.TypeToken;

import net.fabricmc.loader.api.FabricLoader;

import net.vowkeeper.core.Json;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Access tokens pasted into Vowkeeper (Super Productivity now; other apps later), kept per device and encrypted.
 *
 * <ul>
 * <li><b>Which device is this?</b> Each computer gets a random device id, made once and kept in the user's own folder,
 * outside the game folder: Windows {@code %LOCALAPPDATA%\Vowkeeper\device.json}, macOS
 * {@code ~/Library/Application Support/Vowkeeper/device.json}, Linux {@code ~/.local/share/vowkeeper/device.json}.
 * A game folder synced between computers (Syncthing) therefore never mixes them up, even if two computers share a name.</li>
 * <li><b>Encrypted.</b> The same file holds a random 256-bit key. Tokens are stored in {@code config/vowkeeper-tokens.json}
 * (in the game folder, so it may be synced) only as AES-GCM ciphertext under that device's id. Another computer sees the
 * entry but can't read it. This protects tokens in a synced, shared or uploaded game folder; it does not protect against
 * someone (or a program) with access to your user account on that computer, since the key sits there too.</li>
 * <li>Losing device.json (new computer, reinstalled system) only means pasting the token again.</li>
 * <li>A token found automatically (Super Productivity's own token file) is never written here.</li>
 * </ul>
 */
public final class TokenStore {
	private TokenStore() {}

	/** the file in the game folder: { "version": 2, "devices": { id: { "name": ..., "tokens": { service: cipher } } } } */
	static final class File {
		int version = 2;
		Map<String, Device> devices = new TreeMap<>();
	}

	static final class Device {
		String name;
		Map<String, String> tokens = new TreeMap<>();
	}

	/** this computer's identity (outside the game folder) */
	static final class Identity {
		String id, key, name;
	}

	private static File file;
	private static Identity me;
	private static final SecureRandom RNG = new SecureRandom();

	private static Path path() { return FabricLoader.getInstance().getConfigDir().resolve("vowkeeper-tokens.json"); }

	/** the per-user folder for this computer's identity (not inside the game folder) */
	static Path identityDir() {
		String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
		String home = System.getProperty("user.home", ".");
		if (os.contains("win")) {
			String local = System.getenv("LOCALAPPDATA");
			return Path.of(local != null && !local.isBlank() ? local : home, "Vowkeeper");
		}
		if (os.contains("mac")) return Path.of(home, "Library", "Application Support", "Vowkeeper");
		String xdg = System.getenv("XDG_DATA_HOME");
		return (xdg != null && !xdg.isBlank() ? Path.of(xdg) : Path.of(home, ".local", "share")).resolve("vowkeeper");
	}

	/** the computer's name, for showing only ("desktop-4f2a") */
	static String hostName() {
		String d = System.getenv("COMPUTERNAME");
		if (d == null || d.isBlank()) d = System.getenv("HOSTNAME");
		if (d == null || d.isBlank()) {
			try { d = java.net.InetAddress.getLocalHost().getHostName(); } catch (Exception e) { d = null; }
		}
		return d == null || d.isBlank() ? "this computer" : d.trim().toLowerCase(Locale.ROOT);
	}

	private static Identity identity() {
		if (me != null) return me;
		Path f = identityDir().resolve("device.json");
		try {
			if (Files.exists(f)) {
				Identity i = Json.GSON.fromJson(Files.readString(f), Identity.class);
				if (i != null && i.id != null && i.key != null && Base64.getDecoder().decode(i.key).length == 32) { me = i; me.name = hostName(); return me; }
			}
		} catch (Exception ignored) { }
		Identity i = new Identity();
		byte[] idb = new byte[9];
		RNG.nextBytes(idb);
		i.id = Base64.getUrlEncoder().withoutPadding().encodeToString(idb);
		try {
			KeyGenerator kg = KeyGenerator.getInstance("AES");
			kg.init(256, RNG);
			i.key = Base64.getEncoder().encodeToString(kg.generateKey().getEncoded());
		} catch (Exception e) {
			byte[] k = new byte[32];
			RNG.nextBytes(k);
			i.key = Base64.getEncoder().encodeToString(k);
		}
		i.name = hostName();
		try {
			Files.createDirectories(f.getParent());
			Files.writeString(f, Json.PRETTY.toJson(i));
			try { Files.setPosixFilePermissions(f, PosixFilePermissions.fromString("rw-------")); } catch (Exception ignored) { }
		} catch (Exception e) {
			net.vowkeeper.Vowkeeper.LOG.warn("Vowkeeper can't save this computer's identity in {}; a pasted token lasts until the game closes", f);
		}
		me = i;
		return me;
	}

	/** a short label for this device: "desktop-4f2a (id 3KfQ…)" */
	public static String device() {
		Identity i = identity();
		return i.name + " (id " + i.id.substring(0, Math.min(4, i.id.length())) + "…)";
	}

	private static SecretKey key() { return new SecretKeySpec(Base64.getDecoder().decode(identity().key), "AES"); }

	static String encrypt(String plain) throws Exception {
		byte[] iv = new byte[12];
		RNG.nextBytes(iv);
		Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
		c.init(Cipher.ENCRYPT_MODE, key(), new GCMParameterSpec(128, iv));
		c.updateAAD(identity().id.getBytes(StandardCharsets.UTF_8));
		byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
		byte[] out = new byte[iv.length + ct.length];
		System.arraycopy(iv, 0, out, 0, iv.length);
		System.arraycopy(ct, 0, out, iv.length, ct.length);
		return Base64.getEncoder().encodeToString(out);
	}

	static String decrypt(String blob) throws Exception {
		byte[] all = Base64.getDecoder().decode(blob);
		Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
		c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, all, 0, 12));
		c.updateAAD(identity().id.getBytes(StandardCharsets.UTF_8));
		return new String(c.doFinal(all, 12, all.length - 12), StandardCharsets.UTF_8);
	}

	private static File load() {
		if (file != null) return file;
		file = new File();
		Map<String, String> oldPlain = null;
		try {
			if (Files.exists(path())) {
				String txt = Files.readString(path());
				if (txt.contains("\"devices\"")) {
					File f = Json.GSON.fromJson(txt, File.class);
					if (f != null && f.devices != null) file = f;
				} else {
					// 1.7.1 to 1.10.0: { computer name: token } in plain text
					oldPlain = Json.GSON.fromJson(txt, new TypeToken<Map<String, String>>() { }.getType());
				}
			}
		} catch (Exception ignored) { }
		boolean changed = false;
		if (oldPlain != null) {
			// this computer's old entry is encrypted now; the other computers' old entries are kept (still in plain text)
			// until each of them starts Vowkeeper 1.11.0 and moves its own
			String mine = oldPlain.remove(hostName());
			if (mine != null && !mine.isBlank()) { put("sp", mine); changed = true; }
			for (Map.Entry<String, String> e : oldPlain.entrySet()) {
				Device d = file.devices.computeIfAbsent("legacy:" + e.getKey(), k -> new Device());
				d.name = e.getKey();
				d.tokens.put("sp-plain", e.getValue());
			}
			changed = true;
		} else {
			// another computer of the same name moved its plain token already? then ours is under "legacy:<name>"
			Device legacy = file.devices.remove("legacy:" + hostName());
			if (legacy != null) {
				String t = legacy.tokens.get("sp-plain");
				if (t != null && !t.isBlank() && get("sp").isEmpty()) put("sp", t);
				changed = true;
			}
		}
		// before 1.7.1 a pasted token sat in vowkeeper-client.json, shared by every synced computer: it becomes this computer's
		ClientConfig cfg = ClientConfig.get();
		if (cfg.token != null && !cfg.token.isBlank()) {
			if (get("sp").isEmpty()) put("sp", cfg.token.trim());
			cfg.token = "";
			cfg.save();
			changed = true;
		}
		if (changed) save();
		return file;
	}

	private static void put(String service, String token) {
		Identity i = identity();
		Device d = file.devices.computeIfAbsent(i.id, k -> new Device());
		d.name = i.name;
		try { d.tokens.put(service, encrypt(token)); }
		catch (Exception e) { net.vowkeeper.Vowkeeper.LOG.error("Vowkeeper couldn't encrypt a token", e); }
	}

	/** the token pasted on this computer for a service ("sp" = Super Productivity), or "" */
	public static String get(String service) {
		File f = load();
		Device d = f.devices.get(identity().id);
		String blob = d == null ? null : d.tokens.get(service);
		if (blob == null) return "";
		try { return decrypt(blob); }
		catch (Exception e) { return ""; } // made with another key (device.json was replaced): paste it again
	}

	public static void set(String service, String token) {
		load();
		put(service, token.replaceAll("\\s+", ""));
		save();
	}

	public static void clear(String service) {
		Device d = load().devices.get(identity().id);
		if (d != null) d.tokens.remove(service);
		save();
	}

	// Super Productivity (the only service so far)
	public static String get() { return get("sp"); }
	public static void set(String token) { set("sp", token); }
	public static void clear() { clear("sp"); }

	private static void save() {
		try { Files.writeString(path(), Json.PRETTY.toJson(file)); } catch (Exception ignored) { }
	}
}
