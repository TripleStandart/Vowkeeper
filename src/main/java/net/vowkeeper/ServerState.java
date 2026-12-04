package net.vowkeeper;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;

import net.vowkeeper.core.Config;
import net.vowkeeper.core.Days;
import net.vowkeeper.core.Engine;
import net.vowkeeper.core.Event;
import net.vowkeeper.core.Grading;
import net.vowkeeper.core.Json;
import net.vowkeeper.core.Ledger;
import net.vowkeeper.core.Loot;
import net.vowkeeper.core.Moment;
import net.vowkeeper.core.Snapshot;
import net.vowkeeper.core.SpData;
import net.vowkeeper.core.View;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** The server half: ledgers, running the rules, events -> moments/toasts, upkeep every second. */
public final class ServerState {
	private ServerState() {}

	public static Config cfg = new Config();
	static MinecraftServer server;

	/** everything the server keeps per player */
	static final class PD {
		Ledger L;
		SpData data;
		boolean firstPending = true;
		int seq = -1;
		byte[][] chunks;
		boolean dirty;
		int pass;
		/** the break whose "session starts soon" warning was already given */
		long pomoWarned;
		/** the latest judged snapshot (for habit calls between syncs) */
		Snapshot snap;
		/** own list: changed since it was last judged, and when that was */
		boolean ownDirty;
		long ownRun;
	}

	static final Map<UUID, PD> PLAYERS = new HashMap<>();

	// ------------------------------------------------------------------ config

	public static void loadConfig() {
		Path p = FabricLoader.getInstance().getConfigDir().resolve("vowkeeper-server.json");
		try {
			if (Files.exists(p)) {
				Config c = Json.GSON.fromJson(Files.readString(p), Config.class);
				if (c != null) cfg = c;
				if (cfg.gradeTags == null || cfg.gradeTags.size() != 5) cfg.gradeTags = Config.defaultTags();
			}
			cfg.upgrade();
			Files.writeString(p, Json.PRETTY.toJson(cfg)); // writes defaults and any new settings
		} catch (Exception e) {
			Vowkeeper.LOG.error("Couldn't read {}; using defaults", p, e);
		}
	}

	// ------------------------------------------------------------------ custom Altar wares (config/vowkeeper-wares.json)

	public static final List<net.vowkeeper.core.Shop.Custom> WARES = new ArrayList<>();

	static Path waresPath() { return FabricLoader.getInstance().getConfigDir().resolve("vowkeeper-wares.json"); }

	public static void loadWares() {
		WARES.clear();
		try {
			if (Files.exists(waresPath())) {
				net.vowkeeper.core.Shop.Custom[] list = Json.GSON.fromJson(Files.readString(waresPath()), net.vowkeeper.core.Shop.Custom[].class);
				if (list != null) for (var w : list) if (w != null && w.item != null) WARES.add(w);
			}
		} catch (Exception e) {
			Vowkeeper.LOG.error("Couldn't read {}", waresPath(), e);
		}
	}

	public static void saveWares() {
		try { Files.writeString(waresPath(), Json.PRETTY.toJson(WARES)); }
		catch (Exception e) { Vowkeeper.LOG.error("Couldn't save {}", waresPath(), e); }
	}

	// ------------------------------------------------------------------ ledgers (world/vowkeeper/<uuid>.json)

	static PD pd(ServerPlayer p) {
		return PLAYERS.computeIfAbsent(p.getUUID(), u -> {
			PD d = new PD();
			d.L = load(u);
			return d;
		});
	}

	static Ledger load(UUID u) {
		try {
			Path f = McCompat.dataDir(server).resolve(u + ".json");
			if (Files.exists(f)) {
				Ledger L = Json.GSON.fromJson(Files.readString(f), Ledger.class);
				if (L != null) return L.upgrade();
			}
		} catch (Exception e) {
			Vowkeeper.LOG.error("Couldn't read the Vowkeeper ledger of {}", u, e);
		}
		return new Ledger();
	}

	static void save(UUID u, PD d) {
		try {
			Path dir = McCompat.dataDir(server);
			Files.createDirectories(dir);
			Path tmp = dir.resolve(u + ".json.tmp");
			Files.writeString(tmp, Json.GSON.toJson(d.L));
			Files.move(tmp, dir.resolve(u + ".json"), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			d.dirty = false;
		} catch (Exception e) {
			Vowkeeper.LOG.error("Couldn't save the Vowkeeper ledger of {}", u, e);
		}
	}

	public static void saveAll() {
		for (var e : PLAYERS.entrySet()) if (e.getValue().dirty) save(e.getKey(), e.getValue());
	}

	static void dirty(ServerPlayer p) { pd(p).dirty = true; }

	// ------------------------------------------------------------------ options and the game API for the engine

	/** the player uses Vowkeeper's own list instead of Super Productivity */
	static boolean own(PD d) { return d.L != null && d.L.prefs != null && "own".equals(d.L.prefs.source); }

	static ZoneId zone(PD d) {
		try { if (d.data != null && d.data.zone != null) return ZoneId.of(d.data.zone); } catch (Exception ignored) { }
		try { if (d.L != null && d.L.prefs.zone != null) return ZoneId.of(d.L.prefs.zone); } catch (Exception ignored) { }
		return ZoneId.systemDefault();
	}

	static Snapshot.Opts opts(PD d) {
		Snapshot.Opts o = new Snapshot.Opts();
		o.rollover = cfg.dayRolloverHour;
		o.graceMin = cfg.graceMinutes;
		o.gradeTags = cfg.gradeTags;
		o.grades = d.L.grades;
		o.recs = d.L.tasks;
		o.parentMode = d.L.prefs.parentMode;
		o.habitRecs = d.L.habits;
		o.propMinPct = cfg.propMinPct;
		if (cfg.noteTags != null) {
			o.noteTags = new ArrayList<>();
			for (String t : cfg.noteTags) if (t != null) o.noteTags.add(t.trim().replaceFirst("^#", "").toLowerCase(java.util.Locale.ROOT));
		}
		o.zone = zone(d);
		return o;
	}

	static String today(PD d) { return Days.dayKey(System.currentTimeMillis(), cfg.dayRolloverHour, zone(d)); }

	static Ledger.Pick roll(Ledger L, String rarity, String source, boolean boonsOnly) {
		Loot.Env env = new Loot.Env();
		env.rng = () -> ThreadLocalRandom.current().nextDouble();
		env.exists = McCompat::itemExists;
		env.options = L.level >= 10 ? 4 : 3;
		return Loot.roll(rarity, L.patron, source, env, boonsOnly);
	}

	static Engine.Api api(ServerPlayer p, PD d, String today) {
		return new Engine.Api() {
			public double rng() { return ThreadLocalRandom.current().nextDouble(); }
			public Ledger.VaultEntry take(double share, Snapshot.STask t) { return Collector.take(p, d.L, cfg, share, t, today, "the night"); }
			public void giveBack(Ledger.VaultEntry v) { Collector.giveBack(p, v); }
			public Ledger.Pick roll(String rarity, String source, boolean boonsOnly) { return ServerState.roll(d.L, rarity, source, boonsOnly); }
			public boolean online() { return true; }
			public Config cfg() { return cfg; }
			public Map<String, Integer> carried() { return Collector.carried(p); }
		};
	}

	// ------------------------------------------------------------------ snapshots from the client

	static void onChunk(ServerPlayer p, Net.SnapChunk c) {
		PD d = pd(p);
		if (c.total() <= 0 || c.total() > 64 || c.index() < 0 || c.index() >= c.total()) return;
		if (c.seq() != d.seq || d.chunks == null || d.chunks.length != c.total()) { d.seq = c.seq(); d.chunks = new byte[c.total()][]; }
		d.chunks[c.index()] = c.data();
		for (byte[] b : d.chunks) if (b == null) return;
		ByteArrayOutputStream all = new ByteArrayOutputStream();
		for (byte[] b : d.chunks) all.writeBytes(b);
		d.chunks = null;
		if (own(d)) return; // the player chose Vowkeeper's own list: Super Productivity isn't read
		try {
			SpData data = Json.GSON.fromJson(Json.gunzip(all.toByteArray()), SpData.class);
			if (data == null || data.tasks == null) return;
			d.data = data;
			run(p, c.first());
		} catch (Exception e) {
			Vowkeeper.LOG.error("Bad Super Productivity snapshot from {}", p.getName().getString(), e);
		}
	}

	/** Judge what SP says right now. */
	static void run(ServerPlayer p, boolean clientFirst) {
		PD d = pd(p);
		if (d.data == null) { sendState(p); return; }
		long now = System.currentTimeMillis();
		Snapshot.Opts o = opts(d);
		Snapshot snap = Snapshot.build(d.data, o, now);
		d.snap = snap;
		boolean first = d.firstPending || clientFirst;
		snap.first = first;
		d.firstPending = false;
		List<Event> events;
		try {
			events = Engine.process(d.L, snap, now, api(p, d, snap.today));
		} catch (Exception e) {
			Vowkeeper.LOG.error("Vowkeeper rules failed", e);
			McCompat.message(p, "Something went wrong while judging (details in the log; please send latest.log along).", 0xEF7A68);
			return;
		}
		d.L.protectedNow = Engine.isProtected(d.L, snap.today, now);
		handleEvents(p, d, events, first);
		// a Task Flow follows its tasks in SP
		try {
			timerEvents(p, d, net.vowkeeper.core.Pomodoro.flowCheck(d.L, snap, now, cfg, api(p, d, snap.today)));
		} catch (Exception e) {
			Vowkeeper.LOG.error("Task Flow failed", e);
		}
		d.dirty = true;
		sendState(p);
	}

	// ------------------------------------------------------------------ Vowkeeper's own list

	/** judge the player's own list (instead of a Super Productivity snapshot) */
	static void runOwn(ServerPlayer p) {
		PD d = pd(p);
		if (!own(d)) return;
		long now = System.currentTimeMillis();
		String zone = d.L.prefs.zone != null ? d.L.prefs.zone : ZoneId.systemDefault().getId();
		d.data = d.L.own.toSpData(zone, now, cfg.noteTags);
		d.ownDirty = false;
		d.ownRun = now;
		run(p, false);
		// what the player decided when making each vow (no deadline = free, a list = note): never asked again
		for (Map.Entry<String, String> k : d.L.own.kinds().entrySet()) {
			Ledger.TaskRec r = d.L.tasks.get(k.getKey());
			if (r != null && r.kind == null) Engine.decide(d.L, k.getKey(), k.getValue(), now);
		}
	}

	/** switch between Super Productivity and the own list */
	static void setSource(ServerPlayer p, boolean ownList) {
		PD d = pd(p);
		String want = ownList ? "own" : "sp";
		if (want.equals(d.L.prefs.source)) return;
		d.L.prefs.source = want;
		d.data = null;
		d.firstPending = true;
		d.dirty = true;
		if (ownList) runOwn(p); else sendState(p);
	}

	// ------------------------------------------------------------------ events -> moments, toasts, sounds

	record Good(String label, int color, String icon) {}

	static final Map<String, Good> GOOD = Map.of(
		"done", new Good("Vow kept", 0xFFFFD86A, "minecraft:writable_book"),
		"redeem", new Good("Redeemed", 0xFF6FB0FF, "minecraft:recovery_compass"),
		"habit", new Good("Habit kept", 0xFF8FD27A, "minecraft:oak_sapling"),
		"levelup", new Good("Level up", 0xFFC58CFF, "minecraft:experience_bottle"),
		"deed", new Good("Deed unlocked", 0xFFFFD86A, "minecraft:gold_ingot"),
		"trial", new Good("Trial complete", 0xFF6FB0FF, "minecraft:paper"),
		"milestone", new Good("Streak milestone", 0xFFF0B860, "minecraft:blaze_powder"),
		"habit-goal", new Good("Habit goal reached", 0xFF8FD27A, "minecraft:oak_sapling"),
		"plan-kept", new Good("Promise kept", 0xFF6FB0FF, "minecraft:filled_map"));

	static void cue(ServerPlayer p, Net.Juice j) { ServerPlayNetworking.send(p, new Net.Cue(Json.GSON.toJson(j))); }

	static void toast(ServerPlayer p, String text, int color, String icon) { cue(p, Net.Juice.toast(text, color, icon)); }

	static void sound(ServerPlayer p, String name, float vol, float pitch) { cue(p, Net.Juice.sound(name, vol, pitch)); }

	/** the language this player's client shows (for chat lines) */
	static String lang(ServerPlayer p) {
		PD d = PLAYERS.get(p.getUUID());
		return d == null || d.L == null || d.L.prefs == null || d.L.prefs.lang == null ? "en" : d.L.prefs.lang;
	}

	static void chat(ServerPlayer p, Ledger L, String text, int rgb, boolean always) {
		if (!always && !L.prefs.chat) return;
		McCompat.message(p, text, rgb);
	}

	static void handleEvents(ServerPlayer p, PD d, List<Event> events, boolean first) {
		Ledger L = d.L;
		int goodN = 0;
		int sumDone = 0, sumFavor = 0, sumMissed = 0, sumDebt = 0;
		List<String> sumItems = new ArrayList<>();
		boolean bad = false;
		for (Event e : events) {
			Moment m = Moment.fromEvent(e);
			if (m != null) Moment.push(L, m, ThreadLocalRandom.current().nextDouble());
			if (e.title != null && (e.kind.equals("done") || e.kind.equals("redeem"))) L.lastTitle = e.title;
			Good g = GOOD.get(e.kind);
			if (g != null) {
				goodN++;
				if (!first) toast(p, g.label + ": " + nz(e.title) + "  -  reward waiting [K]", g.color, g.icon);
				if (e.kind.equals("done") || e.kind.equals("redeem") || e.kind.equals("habit") || e.kind.equals("habit-goal")) sumDone++;
				sumFavor += e.favor;
				continue;
			}
			switch (e.kind) {
				case "miss" -> {
					bad = true;
					sumMissed++;
					sumDebt += e.debt;
					sumItems.addAll(e.items);
					chat(p, L, e.text, 0xEF9A80, true);
					sound(p, "miss", 1f, 1f);
					if (!e.items.isEmpty()) sound(p, "collector", 0.9f, 1f);
					toast(p, "Missed: " + nz(e.title) + "  -  +" + e.debt + " Debt", 0xFFEF7A68, "minecraft:wither_rose");
				}
				case "miss-pending" -> {
					chat(p, L, e.text, 0xEF9A80, true);
					sound(p, "tick", 0.8f, 1f);
					sound(p, "whisper", 0.6f, 1f);
					toast(p, "Deadline passed: " + nz(e.title) + "  -  rate it [K]", 0xFFEF7A68, "minecraft:clock");
				}
				case "plan-missed" -> {
					sumDebt += e.debt;
					chat(p, L, e.text, 0xEF9A80, true);
					sound(p, "miss", 0.6f, 1.15f);
					toast(p, "Promise broken: " + nz(e.title) + " still has no date", 0xFFEF7A68, "minecraft:map");
				}
				case "linger", "habit-miss" -> {
					sumDebt += e.debt;
					if (e.kind.equals("habit-miss")) sumMissed++;
					chat(p, L, e.text, 0xEF9A80, true);
					if (!first) { sound(p, "miss", 0.5f, 1.2f); toast(p, e.text, 0xFFEF7A68, "minecraft:wither_rose"); }
				}
				case "forfeit" -> {
					chat(p, L, e.text, 0xEF9A80, true);
					sound(p, "collector", 0.7f, 0.8f);
					toast(p, "Lost forever: " + String.join(", ", e.items), 0xFFEF7A68, "minecraft:lava_bucket");
				}
				case "reverse" -> { chat(p, L, e.text, 0xC8B88A, true); toast(p, e.text, 0xFFC8B88A, "minecraft:gold_nugget"); }
				case "streak-lost" -> {
					chat(p, L, e.text, 0xF0B860, false);
					sound(p, "fizzle", 0.7f, 1f);
					toast(p, "Your streak went out", 0xFFF0B860, "minecraft:gunpowder");
				}
				case "shield" -> { chat(p, L, e.text, 0x6FB0FF, false); sound(p, "shield", 0.8f, 1f); toast(p, e.text, 0xFF6FB0FF, "minecraft:blaze_powder"); }
				case "bounty" -> {
					chat(p, L, e.text, 0xFFD86A, false);
					if (!first) toast(p, "Today's Bounty: " + nz(e.title), 0xFFFFD86A, "minecraft:crossbow");
				}
				case "fortune" -> { chat(p, L, e.text, 0xC58CFF, false); toast(p, e.text, 0xFFC58CFF, "minecraft:amethyst_shard"); }
				case "hello" -> {
					chat(p, L, e.text, 0x8FD27A, true);
					sound(p, "open", 0.7f, 1f);
					toast(p, "Connected: " + e.open + " tasks, " + e.habits + " habits", 0xFF8FD27A, "minecraft:lime_dye");
				}
				default -> chat(p, L, e.text, 0xC8B88A, false); // info, habit-partial
			}
		}
		if (goodN > 0) {
			sound(p, "waiting", 0.7f, 1f);
			cue(p, Net.Juice.flash(false));
			McCompat.particles(p, ParticleTypes.HAPPY_VILLAGER, 12, 0.6, 0.05);
		}
		if (bad) {
			cue(p, Net.Juice.flash(true));
			McCompat.particles(p, ParticleTypes.SMOKE, 30, 0.5, 0.02);
		}
		// coming back after time away: one summary moment at the front
		if (first && sumDone + sumMissed > 0) {
			Moment w = new Moment();
			w.kind = "welcome"; w.id = "welcome_" + System.currentTimeMillis(); w.headline = "WHILE YOU WERE AWAY"; w.title = "Here's what happened";
			w.sumDone = sumDone; w.sumFavor = sumFavor; w.sumMissed = sumMissed; w.sumDebt = sumDebt; w.items = sumItems;
			L.moments.removeIf(x -> "welcome".equals(x.kind));
			L.moments.add(0, w);
			toast(p, "While you were away: " + sumDone + " kept, " + sumMissed + " missed  -  [K]", 0xFFF0B860, "minecraft:clock");
		}
	}

	static String nz(String s) { return s == null ? "" : s; }

	// ------------------------------------------------------------------ the view for the client

	static View view(ServerPlayer p, PD d) {
		Snapshot.Opts o = opts(d);
		String today = today(d);
		View v = View.build(d.L, d.data, o, cfg, System.currentTimeMillis(),
			grade -> Collector.preview(p, d.L, cfg, cfg.share(grade), today));
		v.customWares = WARES;
		v.canEditWares = McCompat.canEditWares(p, cfg.wareEditors);
		return v;
	}

	public static void sendState(ServerPlayer p) {
		PD d = pd(p);
		byte[] gz = Json.gzip(Json.GSON.toJson(view(p, d)));
		ServerPlayNetworking.send(p, new Net.State(gz));
	}

	// ------------------------------------------------------------------ upkeep

	static int ticks = 0;

	public static void onServerTick(MinecraftServer s) {
		if (++ticks % 20 != 0) return;
		for (ServerPlayer p : s.getPlayerList().getPlayers()) {
			PD d = PLAYERS.get(p.getUUID());
			if (d == null) continue;
			try {
				pomoTick(p, d); // the Potato Timer works without Super Productivity too
			} catch (Exception e) {
				Vowkeeper.LOG.error("Potato Timer failed", e);
			}
			// the own list is judged every 30 seconds (deadlines, the day's end) and right after each change
			if (own(d) && (d.ownDirty || System.currentTimeMillis() - d.ownRun >= 30000)) {
				try { runOwn(p); } catch (Exception e) { Vowkeeper.LOG.error("Vowkeeper own list failed", e); }
			}
			if (d.L.created == 0) continue; // not linked to SP (yet)
			try {
				secondTick(p, d);
			} catch (Exception e) {
				Vowkeeper.LOG.error("Vowkeeper upkeep failed", e);
			}
		}
		if (ticks % (20 * 30) == 0) saveAll();
	}

	/** the Potato Timer: runs on real time; a finished session pays the moment its break starts */
	static void pomoTick(ServerPlayer p, PD d) {
		Ledger L = d.L;
		Ledger.Pomo pm = L.pomo;
		if (!net.vowkeeper.core.Pomodoro.active(pm)) return;
		long now = System.currentTimeMillis();
		if (!"work".equals(pm.phase) && pm.phaseEnd - now <= 10000 && pm.phaseEnd - now > 0 && d.pomoWarned != pm.phaseEnd) {
			d.pomoWarned = pm.phaseEnd;
			toast(p, "Break's almost over: session " + (pm.done + 1) + " starts in 10 seconds" + (pm.lock ? " (the game will lock)" : ""), 0xFFF0B860, "vowkeeper:potato_timer");
			sound(p, "tick", 0.8f, 1f);
		}
		timerEvents(p, d, net.vowkeeper.core.Pomodoro.tick(L, now, cfg, api(p, d, today(d))));
	}

	/** what the Potato Timer or a Task Flow decided: moments, toasts, sounds */
	static void timerEvents(ServerPlayer p, PD d, List<Event> ev) {
		if (ev.isEmpty()) return;
		Ledger L = d.L;
		Ledger.Pomo pm = L.pomo;
		for (Event e : ev) {
			Moment m = Moment.fromEvent(e);
			if (m != null) Moment.push(L, m, ThreadLocalRandom.current().nextDouble());
			switch (e.kind) {
				case "pomo" -> {
					toast(p, e.title + " done" + (e.favor > 0 ? ": +" + e.favor + " Favor  -  reward waiting [K]" : ""), 0xFFFFD86A, "vowkeeper:potato_timer");
					sound(p, "levelup", 0.7f, 1.3f);
					sound(p, "waiting", 0.7f, 1f);
					cue(p, Net.Juice.flash(false));
					McCompat.particles(p, ParticleTypes.HAPPY_VILLAGER, 16, 0.6, 0.05);
					if (net.vowkeeper.core.Pomodoro.active(pm)) chat(p, L, "Session done. Take your " + ("long".equals(pm.phase) ? "long " : "") + "break: "
						+ ("long".equals(pm.phase) ? pm.longMin : pm.shortMin) + " minutes.", 0x8FD27A, true);
				}
				case "pomo-flow" -> {
					toast(p, "Potato run complete!" + (e.rarity != null ? " A Loot Cache is waiting [K]" : ""), 0xFFC58CFF, "minecraft:baked_potato");
					sound(p, "deed", 0.8f, 1f);
					chat(p, L, e.text, 0xC58CFF, true);
				}
				case "flow-est" -> {
					boolean good = e.favor > 0;
					toast(p, e.text, good ? 0xFFFFD86A : 0xFFC8B88A, "minecraft:clock");
					sound(p, good ? "coin" : "tick", 0.7f, good ? 1.2f : 1f);
					chat(p, L, e.text, good ? 0xFFD86A : 0xC8B88A, false);
				}
				case "flow-done" -> {
					toast(p, "Task Flow complete: +" + e.favor + " Favor  -  reward waiting [K]", 0xFFC58CFF, "vowkeeper:flow_glass");
					sound(p, "deed", 0.8f, 1f);
					cue(p, Net.Juice.flash(false));
					McCompat.particles(p, ParticleTypes.HAPPY_VILLAGER, 24, 0.7, 0.05);
					chat(p, L, e.text, 0xC58CFF, true);
				}
				case "pomo-start" -> { toast(p, e.text, 0xFF8FD27A, "vowkeeper:potato_timer"); sound(p, "chime", 0.8f, 0.9f); }
				case "deed" -> toast(p, "Deed unlocked: " + nz(e.title) + "  -  reward waiting [K]", 0xFFFFD86A, "minecraft:gold_ingot");
				default -> toast(p, e.text, 0xFFC8B88A, "vowkeeper:potato_timer");
			}
		}
		d.dirty = true;
		Actions.afterFavorChange(p, d);
		sendState(p);
	}

	static void secondTick(ServerPlayer p, PD d) {
		Ledger L = d.L;
		if (!L.boons.isEmpty()) d.dirty = true; // boon time left is saved
		for (String id : Effects.tick(p, L, 1.0)) toast(p, "Boon faded: " + Effects.boonLabel(id), 0xFF9A8F74, "minecraft:glass_bottle");
		d.pass++;
		// habit calls: checked every 15 seconds; not while a timer session runs
		if (d.pass % 15 == 0 && d.snap != null) {
			boolean busy = net.vowkeeper.core.Pomodoro.working(L.pomo);
			boolean hadCall = L.call != null;
			Event call = net.vowkeeper.core.HabitCall.tick(L, d.snap, System.currentTimeMillis(), cfg, ThreadLocalRandom.current().nextDouble(), busy);
			if (call != null) {
				toast(p, "Habit call: " + call.title + "  -  +" + call.level + " % if done within " + cfg.habitCallWindowMin + " min", 0xFF8FD27A, "minecraft:bell");
				sound(p, "chime", 0.7f, 1.3f);
				chat(p, L, call.text, 0x8FD27A, false);
				d.dirty = true;
				sendState(p);
			} else if (hadCall != (L.call != null)) { d.dirty = true; sendState(p); }
		}
		if (d.pass % 5 == 0) {
			warnings(p, d);
			night(p, d);
			if (d.pass % 10 == 0) sendState(p);
		}
		if (d.pass % 30 == 0) {
			// vault forfeits happen even when SP is closed
			int before = L.vault.size();
			List<Event> ev = new ArrayList<>();
			Engine.tick(L, System.currentTimeMillis(), ev);
			if (!ev.isEmpty()) { handleEvents(p, d, ev, false); sendState(p); }
			if (before != L.vault.size()) d.dirty = true;
		}
	}

	/** deadline warnings (24 h and 2 h) and the anti-dodge stake peak */
	static void warnings(ServerPlayer p, PD d) {
		if (d.data == null) return;
		Ledger L = d.L;
		long now = System.currentTimeMillis();
		View v = view(p, d);
		for (View.Row r : v.rows) {
			if (r.done || r.deadline == null) continue;
			long left = r.deadline + r.grace - now;
			Ledger.TaskRec rec = L.tasks.get(r.id);
			if (rec != null && left > 0 && left < Days.DAY && r.stakeTotal > rec.stakePeak) { rec.stakePeak = r.stakeTotal; d.dirty = true; }
			String k24 = r.id + ":24", k2 = r.id + ":2";
			if (left > 0 && left < Days.DAY && !L.warned.containsKey(k24)) {
				L.warned.put(k24, now);
				toast(p, "Due within a day: " + r.title, 0xFFF0B860, "minecraft:clock");
				sound(p, "tick", 0.6f, 1f);
			}
			if (left > 0 && left < 2 * Days.HOUR && !L.warned.containsKey(k2) && r.grade == 0) {
				L.warned.put(k2, now);
				chat(p, L, r.title + " is due " + Days.countdown(left) + " and has no difficulty yet. Rate it in the Vowbook [K].", 0xF0B860, true);
				sound(p, "tick", 0.8f, 1f);
			}
			if (left > 0 && left < 2 * Days.HOUR && !L.warned.containsKey(k2)) {
				L.warned.put(k2, now);
				String stake = r.stake.isEmpty() ? "" : " At stake: " + String.join(", ", r.stake) + ".";
				chat(p, L, "The Collector stirs... " + r.title + " is due " + Days.countdown(left) + "." + stake, 0xEF9A80, true);
				sound(p, "whisper", 0.9f, 1f);
				toast(p, "The Collector stirs: " + r.title + " " + Days.countdown(left), 0xFFEF7A68, "minecraft:ender_eye");
			}
		}
		for (var pr : v.promises) {
			long left = pr.until() - now;
			String k24 = "plan:" + pr.id() + ":24", k2 = "plan:" + pr.id() + ":2";
			if (left > 0 && left < Days.DAY && !L.warned.containsKey(k24)) {
				L.warned.put(k24, now);
				toast(p, "Give it a deadline in SP: " + pr.title() + " " + Days.countdown(left), 0xFFF0B860, "minecraft:map");
				sound(p, "tick", 0.6f, 1f);
			}
			if (left > 0 && left < 2 * Days.HOUR && !L.warned.containsKey(k2)) {
				L.warned.put(k2, now);
				chat(p, L, "You promised to give \"" + pr.title() + "\" a deadline in Super Productivity. Time runs out " + Days.countdown(left) + ".", 0xF0B860, true);
			}
		}
		L.warned.values().removeIf(t -> now - t > 10 * Days.DAY);
	}

	/** Haunted nights: once per night the Collector raids the pack; its Hound may hunt a healthy player */
	static void night(ServerPlayer p, PD d) {
		Ledger L = d.L;
		var level = McCompat.level(p);
		if (!McCompat.isNight(level) || Grading.tierIndex(L.debt) < 3 || L.protectedNow) return;
		String key = today(d) + ":" + McCompat.dayCount(level);
		if (!key.equals(L.raidNight)) {
			L.raidNight = key;
			d.dirty = true;
			Ledger.VaultEntry v = Collector.take(p, L, cfg, cfg.nightRaidShare, null, today(d), "the night");
			if (v != null) {
				v.forfeit = System.currentTimeMillis() + (cfg.harsh ? 24 : cfg.vaultHours) * Days.HOUR;
				v.ransom = Math.max(10, v.count * 3);
				L.vault.add(v);
				Event e = new Event("raid", "The Collector came in the night and took " + String.join(", ", v.labels) + ". Pay off your Debt to make it stop.");
				e.items = v.labels; e.itemNames = v.names;
				Moment m = Moment.fromEvent(e);
				Moment.push(L, m, ThreadLocalRandom.current().nextDouble());
				chat(p, L, e.text, 0xEF9A80, true);
				sound(p, "collector", 1f, 0.8f);
				cue(p, Net.Juice.flash(true));
				toast(p, "The Collector came in the night", 0xFFEF7A68, "minecraft:ender_eye");
				sendState(p);
			}
			return;
		}
		if (cfg.hauntedMobs && !key.equals(L.houndNight) && p.getHealth() >= p.getMaxHealth() * 0.5f
			&& ThreadLocalRandom.current().nextDouble() < 0.08) {
			L.houndNight = key;
			d.dirty = true;
			if (McCompat.spawnHound(p)) {
				sound(p, "whisper", 1f, 0.7f);
				toast(p, "Something hunts you in the dark...", 0xFFEF7A68, "minecraft:zombie_head");
			}
		}
	}

	// ------------------------------------------------------------------ joining and leaving

	public static void onJoin(ServerPlayer p) {
		PD d = pd(p);
		d.firstPending = true;
		net.vowkeeper.core.Wellness.sessionStart(d.L, System.currentTimeMillis());
	}

	public static void onLeave(ServerPlayer p) {
		PD d0 = PLAYERS.get(p.getUUID());
		if (d0 != null && d0.L != null) {
			try {
				net.vowkeeper.core.Event e = Engine.sessionLeave(d0.L, System.currentTimeMillis(), cfg, today(d0));
				Moment m = e == null ? null : Moment.fromEvent(e);
				if (m != null) Moment.push(d0.L, m, Math.random());
			} catch (Exception ex) { Vowkeeper.LOG.error("Vowkeeper session time failed", ex); }
		}
		PD d = PLAYERS.remove(p.getUUID());
		if (d != null) save(p.getUUID(), d);
		Effects.clear(p);
	}

	public static void onStop() {
		saveAll();
		PLAYERS.clear();
		server = null;
	}

	static byte[] utf8(String s) { return s.getBytes(StandardCharsets.UTF_8); }
}
