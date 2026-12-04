package net.vowkeeper.client;

import net.minecraft.client.Minecraft;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import net.vowkeeper.Net;
import net.vowkeeper.core.Json;
import net.vowkeeper.core.Ledger;
import net.vowkeeper.core.Moment;
import net.vowkeeper.core.SpData;
import net.vowkeeper.core.View;

/** What the client knows: the latest view from the server, and the SP sync loop. */
public final class ClientState {
	private ClientState() {}

	public static View view;
	/** client clock minus server clock, so countdowns tick smoothly between updates */
	public static long clockOffset;
	/** the moment being revealed right now, and its animation time (for the HUD's climbing Favor) */
	public static Moment playing;
	public static double playingT;

	/** moments revealed and tasks rated on this client, so a state packet already on its way can't bring them back */
	public static final java.util.Set<String> revealed = new java.util.HashSet<>();
	public static final java.util.Set<String> rated = new java.util.HashSet<>();

	/** what Super Productivity said last (the client reads it; this copy also works while a singleplayer world is paused) */
	public static SpData lastData;

	static boolean spDone(String id) {
		SpData d = lastData;
		if (d == null || id == null) return false;
		SpData.Task t = d.task(id);
		return t != null && t.done;
	}

	/** Task Flow: the task being worked on right now (the first one that isn't finished in SP), or null */
	public static Ledger.FlowTask flowCurrent() {
		Ledger L = ledger();
		if (L == null || !net.vowkeeper.core.Pomodoro.flow(L.pomo)) return null;
		for (Ledger.FlowTask q : L.pomo.queue) if (!q.done && !spDone(q.id)) return q;
		return null;
	}

	/** the language last told to the server (for its chat lines) */
	static String langSent = null;

	/** which language to show: the setting, or the game's own language when it's "auto" */
	public static String resolveLanguage(Minecraft mc) {
		String pick = ClientConfig.get().language;
		if ("en".equals(pick) || "de".equals(pick)) return pick;
		String game = ClientCompat.gameLanguage(mc);
		return game != null && game.toLowerCase(java.util.Locale.ROOT).startsWith("de") ? "de" : "en";
	}

	/** every client tick: keep the display language current, and tell the server when it changes */
	static void language(Minecraft mc) {
		String l = resolveLanguage(mc);
		net.vowkeeper.core.L10n.lang = l;
		if (mc.player != null && mc.getConnection() != null && !l.equals(langSent) && ClientPlayNetworking.canSend(Net.Action.TYPE)) {
			langSent = l;
			action("pref", "lang", "de".equals(l) ? 1 : 0);
		}
	}

	static long nextPoll = 0;
	static boolean sessionFirst = true;
	static int seq = 0;
	static boolean helloSent = false;

	public static long now() { return System.currentTimeMillis() - clockOffset; }

	public static Ledger ledger() { return view == null ? null : view.ledger; }

	/** the player uses Vowkeeper's own list (the server judges it; Super Productivity isn't read) */
	public static boolean own() { return view != null && "own".equals(view.source); }

	public static boolean linked() { return view != null && view.ledger != null && view.ledger.created > 0; }

	public static void onState(byte[] gz) {
		try {
			View v = Json.GSON.fromJson(Json.gunzip(gz), View.class);
			if (v == null) return;
			if (v.ledger != null) {
				v.ledger.upgrade();
				v.ledger.moments.removeIf(m -> m.id != null && revealed.contains(m.id));
				v.ledger.awaiting.removeIf(rated::contains);
				v.ledger.askParent.removeIf(id -> rated.contains("parent:" + id));
			}
			view = v;
			clockOffset = System.currentTimeMillis() - v.now;
		} catch (Exception e) {
			net.vowkeeper.Vowkeeper.LOG.error("Bad Vowkeeper state", e);
		}
	}

	public static void onCue(String json) {
		Net.Juice j;
		try { j = Json.GSON.fromJson(json, Net.Juice.class); } catch (Exception e) { return; }
		if (j == null || j.type == null) return;
		switch (j.type) {
			case "toast" -> Hud.toast(j.text, j.color, j.icon);
			case "sound" -> Sfx.play(j.sound, j.volume, j.pitch);
			case "flash" -> Hud.flash(j.bad);
			default -> { }
		}
	}

	public static void action(String action, String arg, int num) {
		if (Minecraft.getInstance().getConnection() == null) return;
		ClientPlayNetworking.send(new Net.Action(action, arg == null ? "" : arg, num));
	}

	public static void action(String action) { action(action, "", 0); }

	/** read SP now (the next client tick) */
	public static void syncSoon() { nextPoll = 0; }

	public static void onJoin() {
		Breaks.reset();
		Session.reset();
		sessionFirst = true;
		helloSent = false;
		langSent = null;
		nextPoll = System.currentTimeMillis() + 2000;
		view = null;
		lastData = null;
		revealed.clear();
		rated.clear();
	}

	public static void onLeave() {
		view = null;
		playing = null;
	}

	/** every client tick */
	public static void tick() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.getConnection() == null) return;
		if (!ClientPlayNetworking.canSend(Net.SnapChunk.TYPE)) return; // server without Vowkeeper
		if (!helloSent) {
			helloSent = true;
			action("zone", java.time.ZoneId.systemDefault().getId(), 0);
			action("hello");
		}
		if (own()) { SpClient.error = null; return; } // the own list needs no Super Productivity
		long t = System.currentTimeMillis();
		if (t < nextPoll || SpClient.busy) return;
		// during a Task Flow SP is read more often, so a finished task is noticed quickly
		Ledger L = ledger();
		boolean flow = L != null && net.vowkeeper.core.Pomodoro.flow(L.pomo);
		nextPoll = t + (flow ? Math.min(20, ClientConfig.get().pollSeconds) : ClientConfig.get().pollSeconds) * 1000L;
		SpClient.fetch().thenAccept(data -> { if (data != null) mc.execute(() -> { lastData = data; send(data); }); });
	}

	/** gzip the snapshot and send it in chunks (serverbound packets are limited to 32 KiB) */
	static void send(SpData data) {
		if (Minecraft.getInstance().getConnection() == null) return;
		byte[] gz = Json.gzip(Json.GSON.toJson(data));
		int size = 30000;
		int total = Math.max(1, (gz.length + size - 1) / size);
		if (total > 64) { SpClient.error = "Your Super Productivity data is too large to send (" + gz.length / 1024 + " KiB)."; return; }
		seq++;
		for (int i = 0; i < total; i++) {
			int from = i * size, to = Math.min(gz.length, from + size);
			byte[] part = java.util.Arrays.copyOfRange(gz, from, to);
			ClientPlayNetworking.send(new Net.SnapChunk(seq, i, total, sessionFirst, part));
		}
		sessionFirst = false;
	}

	/** Favor as the HUD shows it: credited minus not yet revealed, so the number climbs during the reveal */
	public static int visibleFavor() {
		Ledger L = ledger();
		if (L == null) return 0;
		return Math.max(0, L.favor - Moment.unrevealed(L, playing, playingT));
	}

	public static int goodMoments() {
		Ledger L = ledger();
		if (L == null) return 0;
		int n = 0;
		for (Moment m : L.moments) if (!m.bad()) n++;
		return n;
	}
}
