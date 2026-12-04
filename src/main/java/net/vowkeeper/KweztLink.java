package net.vowkeeper;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Kwezt link: boons bought in the Kwezt app's shop arrive in Minecraft.
 *
 * Kwezt (the stand-alone task app) and this mod talk through plain files in {@code <game folder>/kwezt/}
 * (for the usual launcher {@code ~/.minecraft/kwezt}), the same "mod bridge" files every Kwezt game mod uses:
 * <ul>
 *   <li>{@code kwezt_boons.json}, written by Kwezt: the boons bought and not given yet,
 *       {@code {"version":1,"game":"Minecraft","boons":[{"ticket":"<id>","boon":"diamonds","name":"5 diamonds"}]}}</li>
 *   <li>{@code kwezt_claims.txt}, appended here: one ticket per line for each boon given.</li>
 *   <li>{@code kwezt_state.json}, written by Kwezt: Favor, Debt, level, buffs and today's quests. Only the
 *       client reads it, for the Kwezt line on screen ({@code client/KweztStatus}).</li>
 * </ul>
 * Kwezt stays the source of truth: this mod never writes to Kwezt's ledger, and nothing done in the game earns
 * Kwezt Favor. Vowkeeper's own Favor, Debt and shop are separate and unchanged.
 *
 * Single player only (a LAN-opened world counts as single player): on a dedicated server nothing happens.
 * Every given ticket is remembered in {@code kwezt/vowkeeper_given.txt}, so a boon is never given twice, not even
 * in another world.
 *
 * Adding a boon: add an entry to {@link #BOONS} and the same id, name and cost to Kwezt's
 * {@code core/packs/bridge/minecraft.json}.
 */
public final class KweztLink {
	private KweztLink() {}

	public static final String BOONS_FILE = "kwezt_boons.json";
	public static final String CLAIMS_FILE = "kwezt_claims.txt";
	public static final String GIVEN_FILE = "vowkeeper_given.txt";

	/** what each boon id gives: item stacks ("minecraft:diamond 5"), or "heal" for full health and food */
	static final Map<String, List<String>> BOONS = Map.of(
		"diamonds", List.of("minecraft:diamond 5"),
		"iron", List.of("minecraft:iron_ingot 16"),
		"food", List.of("minecraft:bread 16"),
		"torches", List.of("minecraft:torch 32"),
		"golden_apple", List.of("minecraft:golden_apple 1"),
		"xp", List.of("minecraft:experience_bottle 16"),
		"heal", List.of("heal")
	);

	static final Set<String> given = new HashSet<>();
	static boolean loaded;
	static int ticks;

	/** {@code <game folder>/kwezt}, made once so Kwezt's {@code bridge add minecraft} finds it */
	public static Path dir() {
		return FabricLoader.getInstance().getGameDir().resolve("kwezt");
	}

	public static void onStart() {
		try { Files.createDirectories(dir()); } catch (Exception e) { Vowkeeper.LOG.warn("Kwezt link: can't make {}", dir(), e); }
	}

	/** every 3 seconds: hand out the boons Kwezt lists */
	public static void onServerTick(MinecraftServer s) {
		if (++ticks % 60 != 0) return;
		if (!s.isSingleplayer()) return;
		Path boons = dir().resolve(BOONS_FILE);
		if (!Files.isRegularFile(boons)) return;
		List<ServerPlayer> players = s.getPlayerList().getPlayers();
		if (players.isEmpty()) return;
		ServerPlayer p = players.get(0); // the one playing this single-player world
		if (!p.isAlive()) return; // try again after respawning
		try {
			loadGiven();
			JsonObject root = JsonParser.parseString(Files.readString(boons, StandardCharsets.UTF_8)).getAsJsonObject();
			JsonArray list = root.has("boons") ? root.getAsJsonArray("boons") : new JsonArray();
			StringBuilder claims = new StringBuilder();
			for (JsonElement el : list) {
				JsonObject b = el.getAsJsonObject();
				String ticket = str(b, "ticket"), boon = str(b, "boon"), name = str(b, "name");
				if (ticket.isEmpty() || ticket.contains("\n")) continue;
				if (given.contains(ticket)) { claims.append(ticket).append('\n'); continue; } // Kwezt missed the claim: say it again
				List<String> what = BOONS.get(boon);
				if (what == null) continue; // a boon this version doesn't know; it waits in the file
				for (String w : what) give(p, w);
				given.add(ticket);
				Files.writeString(dir().resolve(GIVEN_FILE), ticket + "\n", StandardCharsets.UTF_8,
					StandardOpenOption.CREATE, StandardOpenOption.APPEND);
				claims.append(ticket).append('\n');
				ServerState.toast(p, "Kwezt boon: " + (name.isEmpty() ? boon : name), 0x8FD27A, "minecraft:emerald");
				ServerState.sound(p, "pling", 0.7f, 1.4f);
				McCompat.message(p, "Kwezt boon: " + (name.isEmpty() ? boon : name), 0x8FD27A);
			}
			if (claims.length() > 0)
				Files.writeString(dir().resolve(CLAIMS_FILE), claims.toString(), StandardCharsets.UTF_8,
					StandardOpenOption.CREATE, StandardOpenOption.APPEND);
		} catch (Exception e) {
			// a half-written file or a full disk: try again in 3 seconds
			Vowkeeper.LOG.debug("Kwezt link: {}", e.toString());
		}
	}

	static void give(ServerPlayer p, String what) {
		if ("heal".equals(what)) {
			p.setHealth(p.getMaxHealth());
			p.getFoodData().setFoodLevel(20);
			p.getFoodData().setSaturation(10f);
			return;
		}
		ItemStack st = McCompat.loadStack(p.level().getServer(), what);
		if (!st.isEmpty()) McCompat.give(p, st);
	}

	static void loadGiven() {
		if (loaded) return;
		loaded = true;
		try {
			Path f = dir().resolve(GIVEN_FILE);
			if (Files.exists(f)) for (String l : Files.readAllLines(f, StandardCharsets.UTF_8)) if (!l.isBlank()) given.add(l.trim());
		} catch (Exception e) {
			Vowkeeper.LOG.warn("Kwezt link: can't read {}", GIVEN_FILE, e);
		}
	}

	static String str(JsonObject o, String k) {
		JsonElement e = o.get(k);
		return e == null || e.isJsonNull() ? "" : e.getAsString();
	}
}
