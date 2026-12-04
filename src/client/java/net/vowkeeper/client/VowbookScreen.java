package net.vowkeeper.client;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import net.vowkeeper.core.Days;
import net.vowkeeper.core.Engine;
import net.vowkeeper.core.Grading;
import net.vowkeeper.core.Ledger;
import net.vowkeeper.core.Loot;
import net.vowkeeper.core.Moment;
import net.vowkeeper.core.Shop;
import net.vowkeeper.core.View;

import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Vowbook. Nothing opens it but the player (K, the Vowbook item, or a Vow Altar). Rewards are revealed in here,
 * so the player is present; then "How hard was it?" for finished ungraded tasks; then the tabs.
 */
public class VowbookScreen extends Screen {
	static final String[] TABS = {"vows", "habits", "timer", "loot", "progress", "altar", "ledger", "settings"};
	static final String[] TAB_LABELS = {"Vows", "Habits", "Timer", "Loot", "Level", "Altar", "Ledger", "Setup"};
	static final String[] TAB_ICONS = {"minecraft:writable_book", "minecraft:oak_sapling", "vowkeeper:potato_timer", "minecraft:chest",
		"minecraft:experience_bottle", "minecraft:emerald", "minecraft:ender_eye", "minecraft:comparator"};
	static String tab = "vows";
	/** how the Vowbook was opened: "key" (K or /vow), "book", "altar", "timer" */
	static String via = "key";

	/** the access setting in force: "relaxed" | "slight" | "full" */
	static String access() {
		View v = ClientState.view;
		return v == null || v.access == null ? "relaxed" : v.access;
	}

	/** in "fully immersive", each item opens only its own part */
	static boolean allowed(String t) {
		if (!"full".equals(access()) || "key".equals(via)) return true;
		return switch (via) {
			case "altar" -> t.equals("altar") || t.equals("loot");
			case "timer" -> t.equals("timer");
			default -> !(t.equals("altar") || t.equals("loot") || t.equals("timer"));
		};
	}

	static int[] shownTabs() {
		int[] out = new int[TABS.length];
		int n = 0;
		for (int i = 0; i < TABS.length; i++) if (allowed(TABS[i])) out[n++] = i;
		return java.util.Arrays.copyOf(out, n);
	}
	static final Map<String, Integer> SCROLL = new HashMap<>();

	public static final int GOLD = 0xFFFFD86A, PARCH = 0xFFF0E6CC, DIM = 0xFF9A8F74, FAINT = 0xFF6A6052, RED = 0xFFEF7A68,
		GREEN = 0xFF8FD27A, BLUE = 0xFF6FB0FF, PURPLE = 0xFFC58CFF, ORANGE = 0xFFF0B860, BRASS = 0xFFB8925A;

	final Ui ui = new Ui();
	final Fx fx = new Fx();
	final MomentPlayer player = new MomentPlayer(fx);
	final CardTable cards = new CardTable(fx);
	long lastNanos = 0;
	int px, py, pw, ph;
	int contentTop, contentBottom, maxScroll;
	boolean gradeLater = false;
	boolean playedMoments = false;
	/** questions answered or passed over during this opening of the Vowbook */
	final java.util.Set<String> asked = new java.util.HashSet<>();
	final java.util.Set<String> askedDrift = new java.util.HashSet<>();
	boolean driftLater = false;
	/** a question the player asked for by clicking a row ("rate it", "Decide") */
	String forcedGrade, forcedDrift;
	/** a task with subtasks whose "how does it count?" was opened from its row */
	static String forcedParent;
	long confirmResetUntil = 0;
	/** the "add the item in my hand to the Altar" controls */
	int warePrice = 50, wareCount = 1;
	/** Potato Timer setup (filled from the last flow's settings the first time the tab is drawn) */
	int pWork = -1, pShort, pLong, pPlanned;
	/** the Timer tab shows the plain Potato Timer or the Task Flow */
	static String timerMode = "potato";
	/** Task Flow setup: the tasks lined up (in order), and the player's own estimates in minutes for tasks without one */
	static final java.util.List<String> flowIds = new java.util.ArrayList<>();
	static final java.util.Map<String, Integer> flowEst = new java.util.HashMap<>();
	boolean pLock;
	long confirmStopUntil = 0;
	String checkResult;

	public VowbookScreen() { super(Component.literal("Vowbook")); }

	@Override
	protected void init() {
		pw = Math.min(width - 16, 480);
		ph = Math.min(height - 16, 286);
		px = (width - pw) / 2;
		py = (height - ph) / 2;
		ClientState.action("hello");
		if (System.currentTimeMillis() - SpClient.lastOk > 15000) ClientState.syncSoon();
		Sfx.play("open", 0.7f, 1f);
	}

	@Override
	public boolean isPauseScreen() { return false; }

	// ------------------------------------------------------------------ drawing

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		long nanos = System.nanoTime();
		float dt = lastNanos == 0 ? 0 : Math.min(0.1f, (nanos - lastNanos) / 1e9f);
		lastNanos = nanos;
		Gfx g = new Gfx(graphics);
		ui.begin(mouseX, mouseY);
		Ledger L = ClientState.ledger();

		frame(g);

		// 1. reveals  2. loot cards  3. "how hard was it?"  4. the tabs
		Moment next = MomentPlayer.nextOf(L);
		if (player.m == null && next != null) { player.start(next); playedMoments = true; }
		if (player.m != null) {
			int remaining = L == null ? 1 : L.moments.size();
			player.draw(g, ui, px + 4, py + 4, pw - 8, ph - 8, dt, remaining, this::collect, this::collectAll);
		} else if (cards.active() && allowed("loot")) {
			refreshCards(L);
			if (cards.active()) cards.draw(g, ui, px + 4, py + 4, pw - 8, ph - 8, dt, L == null ? 0 : L.rerolls, cards::close);
		} else if (L != null && allowed("vows") && nextParentQuestion(L) != null) {
			parentPrompt(g, L, nextParentQuestion(L));
		} else if (L != null && allowed("vows") && nextGradeQuestion(L) != null) {
			String id = nextGradeQuestion(L);
			gradePrompt(g, L, id, gradeMode(L, id));
		} else if (L != null && allowed("vows") && nextDriftQuestion() != null) {
			driftPrompt(g, L, nextDriftQuestion());
		} else {
			if (playedMoments && L != null && !L.picks.isEmpty() && allowed("loot")) { playedMoments = false; cards.open(L.picks.get(0)); }
			if (!allowed(tab)) tab = TABS[shownTabs()[0]];
			playedMoments = false;
			header(g, L);
			tabs(g, L);
			content(g, L);
		}
		ui.drawTooltip(g, width, height);
	}

	void frame(Gfx g) {
		g.rect(px - 2, py - 2, pw + 4, ph + 4, 0xFF0C0906);
		g.rect(px - 1, py - 1, pw + 2, ph + 2, BRASS);
		g.grad(px, py, px + pw, py + ph, 0xFA211A12, 0xFA15100B);
		// brass corners
		for (int[] c : new int[][]{{px, py}, {px + pw - 6, py}, {px, py + ph - 6}, {px + pw - 6, py + ph - 6}}) {
			g.rect(c[0], c[1], 6, 6, 0xFF8A6A3A);
			g.rect(c[0] + 1, c[1] + 1, 4, 4, 0xFFD4B070);
		}
	}

	void header(Gfx g, Ledger L) {
		int y = py + 6;
		g.text("VOWBOOK", px + 10, y, GOLD);
		String status;
		int sc;
		if (ClientState.own()) { status = "Your own list"; sc = FAINT; }
		else if (SpClient.error != null) { status = "SP: " + SpClient.error; sc = RED; }
		else if (SpClient.lastOk > 0) { status = "SP read " + Days.span(System.currentTimeMillis() - SpClient.lastOk) + " ago"; sc = FAINT; }
		else { status = "Reading Super Productivity..."; sc = DIM; }
		String st = g.fit(status, pw - 90);
		g.textRight(st, px + pw - 10, y, sc, false);
		if (ClientState.own()) ui.tip(px + pw - 10 - g.width(st), y, g.width(st), 9, "Vowkeeper's own list", "Your vows and routines are made here in the Vowbook.", "Setup tab: switch to Super Productivity.");
		else ui.tip(px + pw - 10 - g.width(st), y, g.width(st), 9, "Super Productivity", status, "Token: " + SpClient.tokenSource);
		if (L == null) return;

		// four fixed columns, each icon on the same round plate (lessons 2 and 5)
		int cy = py + 32;
		int colW = (pw - 16) / 4;
		int x0 = px + 8;
		int fav = ClientState.visibleFavor();
		stat(g, x0, cy, colW, "minecraft:gold_nugget", String.valueOf(fav), "Favor", GOLD,
			"Favor", "Earned by keeping vows and habits. Spend it at the Vow Altar.", "Lifetime: " + L.lifetime);
		String tier = Grading.tier(L.debt);
		stat(g, x0 + colW, cy, colW, L.debt > 0 ? "minecraft:wither_rose" : "minecraft:totem_of_undying", String.valueOf(L.debt),
			L.debt > 0 ? tier : "No Debt", Hud.tierColor(L.debt), "Debt: " + tier, Grading.tierEffects(tier),
			"Half of the Favor you earn pays it off. Untouched Debt fades after 14 days.");
		double sm = Grading.streakMult(L.streak);
		stat(g, x0 + 2 * colW, cy, colW, L.streak > 0 ? "minecraft:blaze_powder" : "minecraft:gunpowder", L.streak + " days",
			String.format(java.util.Locale.ROOT, "x%.2f rewards", sm), L.streak > 0 ? ORANGE : DIM,
			"Daily streak", "Finish a task or keep a habit every day. Each day adds +5 % to rewards (up to +50 %).",
			"Best: " + L.bestStreak + " days. Rest days pause it; a Streak Shield saves it once.");
		// level: title on its own line above the bar
		int lx = x0 + 3 * colW;
		long lo = Grading.levelThreshold(L.level), hi = Grading.levelThreshold(L.level + 1);
		g.plateIcon("minecraft:experience_bottle", lx + 10, cy, 10);
		g.text(g.fit("Lv " + L.level + " " + Grading.levelTitle(L.level), colW - 26), lx + 24, cy - 9, PURPLE);
		g.bar(lx + 24, cy + 2, colW - 30, 6, (L.lifetime - lo) / (double) Math.max(1, hi - lo), PURPLE, 0xFF2A2030);
		ui.tip(lx, cy - 11, colW, 22, "Diligence level " + L.level + ": " + Grading.levelTitle(L.level),
			(L.lifetime - lo) + " / " + (hi - lo) + " Favor to level " + (L.level + 1),
			"Every level gives a Loot Cache (every 5th is rare) and unlocks Altar wares. Level 10: four cards per cache.");
	}

	void stat(Gfx g, int x, int cy, int w, String icon, String value, String label, int color, String... tip) {
		g.plateIcon(icon, x + 10, cy, 10);
		g.text(g.fit(value, w - 28), x + 24, cy - 9, color);
		g.text(g.fit(label, w - 28), x + 24, cy + 1, DIM, false);
		ui.tip(x, cy - 11, w - 4, 22, tip);
	}

	void tabs(Gfx g, Ledger L) {
		int y = py + 48;
		int[] shown = shownTabs();
		int n = shown.length;
		int tw = (pw - 12) / n;
		View v = ClientState.view;
		for (int k = 0; k < n; k++) {
			int i = shown[k];
			int x = px + 6 + k * tw;
			boolean sel = TABS[i].equals(tab);
			final String id = TABS[i];
			boolean hov = ui.region(x, y, tw - 2, 18, () -> { if (!tab.equals(id)) { tab = id; Sfx.play("page", 0.6f, 1f); } }, null, tabTip(i, L, v));
			g.rect(x, y, tw - 2, 18, sel ? 0xFF3E3020 : hov ? 0xFF2E2418 : 0xFF1E1810);
			if (sel) { g.rect(x, y, tw - 2, 1, GOLD); g.rect(x, y + 17, tw - 2, 1, 0xFF3E3020); }
			else g.rect(x, y + 17, tw - 2, 1, 0xFF5A4630);
			g.item(TAB_ICONS[i], x + 3f, y + 3f, 12);
			g.text(g.fit(TAB_LABELS[i], tw - 22), x + 17, y + 5, sel ? GOLD : hov ? PARCH : DIM, false);
			int badge = badge(i, L, v);
			if (badge > 0) {
				String b = String.valueOf(badge);
				int bw = Math.max(9, g.width(b) + 4);
				int bx = x + tw - 2 - bw + 2, by = y - 4;
				g.rect(bx, by, bw, 9, TABS[i].equals("vows") || TABS[i].equals("ledger") ? 0xFFB83C2C : 0xFFB8862C);
				g.textCentered(b, bx + bw / 2 + 1, by + 1, 0xFFFFFFFF, false);
			}
		}
		g.rect(px + 6, y + 18, pw - 12, 1, 0xFF5A4630);
	}

	/** badges are counts of things waiting on that tab (lesson 3) */
	int badge(int i, Ledger L, View v) {
		if (L == null) return 0;
		return switch (TABS[i]) {
			case "vows" -> v == null ? 0 : v.overdueCount() + v.drifting.size();
			case "habits" -> v == null ? 0 : v.habitsOpenToday();
			case "loot" -> L.picks.size();
			case "ledger" -> L.vault.size();
			default -> 0;
		};
	}

	String[] tabTip(int i, Ledger L, View v) {
		int b = badge(i, L, v);
		return switch (TABS[i]) {
			case "vows" -> new String[]{"Vows", "Your Super Productivity tasks with deadlines, rewards and what's at stake.",
				b > 0 ? "Badge: " + v.overdueCount() + " overdue, " + v.drifting.size() + " without a date for a while" : ""};
			case "habits" -> new String[]{"Habits", "Your SP habits: daily ones for the last week and today, weekly and monthly goals.",
				b > 0 ? "Badge: " + b + " daily habits open today or goals not reached yet" : ""};
			case "loot" -> new String[]{"Loot", "Loot Caches, active Boons, tokens and your Patron.", b > 0 ? "Badge: " + b + " Loot Caches to open" : ""};
			case "timer" -> new String[]{"Potato Timer & Task Flow", "Focus sessions with breaks in between. Every finished session pays Favor.",
				"Task Flow: line up several tasks and do them in a row."};
			case "progress" -> new String[]{"Progress", "Diligence level, weekly trials, deeds and stats."};
			case "altar" -> new String[]{"Vow Altar", "Spend Favor on provisions, materials, services and tokens."};
			case "ledger" -> new String[]{"Ledger", "Debt, the Collector's vault, rest days and history.", b > 0 ? "Badge: " + b + " item stacks held by the Collector" : ""};
			default -> new String[]{"Settings & Guide", "Connection, looks and sounds, and how everything works."};
		};
	}

	// ------------------------------------------------------------------ the scrolling content area

	void content(Gfx g, Ledger L) {
		contentTop = py + 70;
		contentBottom = py + ph - 6;
		int x = px + 10, w = pw - 20;
		int scroll = SCROLL.getOrDefault(tab, 0);
		g.scissor(px + 4, contentTop, px + pw - 4, contentBottom);
		ui.clip = new int[]{px + 4, contentTop, px + pw - 4, contentBottom};
		int y = contentTop + 2 - scroll;
		int end;
		if (L == null && !tab.equals("settings")) end = notLinked(g, x, y, w);
		else end = switch (tab) {
			case "habits" -> Pages.habits(this, g, L, x, y, w);
			case "timer" -> Pages.timer(this, g, L, x, y, w);
			case "loot" -> Pages.loot(this, g, L, x, y, w);
			case "progress" -> Pages.progress(this, g, L, x, y, w);
			case "altar" -> Pages.altar(this, g, L, x, y, w);
			case "ledger" -> Pages.ledger(this, g, L, x, y, w);
			case "settings" -> Pages.settings(this, g, L, x, y, w);
			default -> Pages.vows(this, g, L, x, y, w);
		};
		ui.clip = null;
		g.noScissor();
		maxScroll = Math.max(0, end + scroll - contentBottom + 6);
		if (scroll > maxScroll) SCROLL.put(tab, maxScroll);
		if (maxScroll > 0) {
			int trackH = contentBottom - contentTop;
			int thumbH = Math.max(12, trackH * trackH / (trackH + maxScroll));
			int ty = contentTop + (int) ((trackH - thumbH) * (scroll / (double) maxScroll));
			g.rect(px + pw - 6, contentTop, 2, trackH, 0x40FFFFFF);
			g.rect(px + pw - 6, ty, 2, thumbH, 0xC0B8925A);
		}
	}

	int notLinked(Gfx g, int x, int y, int w) {
		y = heading(g, "NOT CONNECTED YET", x, y, w);
		String msg = SpClient.error != null ? SpClient.error : "Reading Super Productivity... (this needs the SP desktop app open with its Local REST API switched on)";
		y += g.wrapText(msg, x, y, w, PARCH, false) + 6;
		int bx = x + ui.buttonAuto(g, x, y, "Open Settings", true, () -> tab = "settings") + 6;
		ui.buttonAuto(g, bx, y, "Use Vowkeeper's own list instead", true, () -> { ClientState.action("source", "", 1); Sfx.play("page", 0.6f, 1f); },
			"No Super Productivity needed: make vows and routines here in the Vowbook.", "You can switch back in the Setup tab.");
		return y + 20;
	}

	/** section heading with the count in its text (lesson 7) */
	int heading(Gfx g, String text, int x, int y, int w) {
		g.text(text, x, y + 2, BRASS, false);
		int tw = g.width(text);
		g.rect(x + tw + 6, y + 6, w - tw - 6, 1, 0xFF4A3A28);
		return y + 14;
	}

	// ------------------------------------------------------------------ "how does this task count?"
	// A task with subtasks counts as: only the main task (subtasks are steps), each subtask, or both. Asked once per task
	// (unless the Setup tab answers for all), before "how hard was it?"; reopened by clicking the task's name.

	String nextParentQuestion(Ledger L) {
		if (forcedParent != null) return forcedParent;
		if (gradeLater) return null;
		for (String id : L.askParent) if (!asked.contains("parent:" + id)) return id;
		return null;
	}

	void parentPrompt(Gfx g, Ledger L, String id) {
		View.Row row = rowOf(id);
		String title = titleOf(id, L);
		int kids = row == null ? 0 : row.kids;
		int cx = px + pw / 2;
		int y = py + 26;
		g.item("minecraft:bundle", cx - 10f, y, 20);
		y += 26;
		g.textScaledCentered("HOW DOES THIS TASK COUNT?", cx, y, Math.min(1.5f, (pw - 30) / (float) Math.max(1, g.width("HOW DOES THIS TASK COUNT?"))), GOLD, true);
		y += 18;
		g.textCentered(g.fit(title, pw - 40), cx, y, PARCH, true);
		y += 13;
		String line = kids == 1 ? "It has 1 subtask." : kids > 1 ? "It has " + kids + " subtasks." : "It has subtasks.";
		g.textCentered(line, cx, y, DIM, false);
		y += 16;
		String cur = row == null ? null : row.count;
		int bw = Math.min(300, pw - 60);
		ui.button(g, cx - bw / 2, y, bw, ("steps".equals(cur) ? "> " : "") + "Only the main task", true, () -> answerParent(id, 1),
			"The subtasks are just steps on the way: never paid, never punished, never asked about.",
			"The main task is rated, can have a deadline, and pays when it's finished.");
		y += 18;
		ui.button(g, cx - bw / 2, y, bw, ("parts".equals(cur) ? "> " : "") + "Each subtask on its own", true, () -> answerParent(id, 2),
			"Every subtask is rated and pays on its own (and can have its own deadline).", "The main task is just the heading: it pays nothing.");
		y += 18;
		ui.button(g, cx - bw / 2, y, bw, ("both".equals(cur) ? "> " : "") + "Both", true, () -> answerParent(id, 3),
			"Every subtask pays on its own, and the main task pays too when it's finished.");
		y += 24;
		g.textCentered(g.fit("Always the same answer? Setup tab: \"Tasks with subtasks\".", pw - 30), cx, y, FAINT, false);
		y += 11;
		g.textCentered(g.fit("Until you answer, its subtasks wait: nothing about them is paid or punished.", pw - 30), cx, y, FAINT, false);
		ui.buttonAuto(g, px + pw - 60, py + ph - 22, "Later", true, () -> { if (id.equals(forcedParent)) forcedParent = null; else gradeLater = true; },
			"Ask me next time I open the Vowbook");
	}

	/** 1 = only the main task, 2 = each subtask, 3 = both */
	void answerParent(String id, int count) {
		asked.add("parent:" + id);
		if (id.equals(forcedParent)) forcedParent = null;
		Ledger L = ClientState.ledger();
		if (L != null) L.askParent.remove(id);
		ClientState.rated.add("parent:" + id);
		ClientState.action("parent", id, count);
		Sfx.play("pop", 0.7f, 1f);
	}

	// ------------------------------------------------------------------ "how hard was it?" (the difficulty is always the player's)

	/** finished unrated tasks, then held misses, then unrated tasks due within a day; each asked once per opening */
	String nextGradeQuestion(Ledger L) {
		if (forcedGrade != null) return forcedGrade;
		if (gradeLater) return null;
		for (String id : L.awaiting) if (!asked.contains(id)) return id;
		View v = ClientState.view;
		if (v != null) for (View.Row r : v.unratedSoon()) if (!asked.contains(r.id)) return r.id;
		return null;
	}

	/** "finished", "missed" (deadline passed, held), "soon" (deadline within a day) or "rate" (asked for by the player) */
	String gradeMode(Ledger L, String id) {
		View.Row row = rowOf(id);
		Ledger.TaskRec rec = L.tasks.get(id);
		if (rec != null && rec.missPending && (row == null || !row.done)) return "missed";
		if (row != null && row.done) return "finished";
		if (row != null && row.deadline != null) {
			long left = row.deadline + row.grace - ClientState.now();
			if (left > 0 && left < Days.DAY) return "soon";
		}
		return "rate";
	}

	static final String[] GRADE_DESC = {"", "No thought needed, a couple of minutes", "Routine, little effort", "Needed focus, or some dread",
		"Draining, real resistance", "The one you'd been avoiding"};

	void gradePrompt(Gfx g, Ledger L, String id, String mode) {
		String title = titleOf(id, L);
		View.Row row = rowOf(id);
		View v = ClientState.view;
		int cx = px + pw / 2;
		int y = py + 12;
		String head, line;
		int headCol;
		switch (mode) {
			case "finished" -> { head = "NICE WORK! HOW HARD WAS IT?"; line = "This decides your reward."; headCol = GOLD; }
			case "missed" -> { head = "THE DEADLINE PASSED"; line = "How hard is it? This decides the Debt and what the Collector takes."; headCol = RED; }
			case "soon" -> {
				head = "DUE " + (row != null && row.deadline != null ? Days.countdown(row.deadline + row.grace - ClientState.now()).toUpperCase(java.util.Locale.ROOT) : "SOON");
				line = "It has no difficulty yet. Rate it, then you'll know what it pays and what a miss would cost.";
				headCol = ORANGE;
			}
			default -> { head = "HOW HARD IS THIS TASK?"; line = "Harder tasks pay more and drop better loot."; headCol = GOLD; }
		}
		g.textScaledCentered(head, cx, y, Math.min(1.6f, (pw - 30) / (float) Math.max(1, g.width(head))), headCol, true);
		y += 18;
		g.textCentered(g.fit(title, pw - 40), cx, y, PARCH, true);
		y += 11;
		g.textCentered(g.fit(line, pw - 30), cx, y, DIM, false);
		y += 14;
		boolean finished = mode.equals("finished"), missed = mode.equals("missed");
		boolean hasDeadline = row != null && row.deadline != null;
		int rowH = Math.min(28, (ph - 110) / 5);
		for (int gr = 1; gr <= 5; gr++) {
			final int grade = gr;
			int by = y + (gr - 1) * (rowH + 2);
			long est = row == null ? 0 : row.est, spent = row == null ? 0 : row.spent;
			double w = Grading.weight(gr, est, spent, row == null ? null : row.prio);
			int pay = Grading.baseReward(w), pen = Grading.penalty(gr, w);
			double share = v == null || v.shares == null ? 0 : v.shares[gr];
			String risk = missed ? "-" + pen + " Debt" + (share > 0 ? ", " + Math.round(share * 100) + " % taken" : "")
				: !finished && hasDeadline ? "-" + pen + " Debt if missed"
				: gr == 5 ? "rare loot guaranteed" : gr == 4 ? "loot guaranteed" : "";
			boolean hov = ui.region(px + 20, by, pw - 40, rowH, () -> rate(id, grade), null, Grading.TITLES[gr] + ": +" + pay + " Favor before bonuses",
				gr >= 4 ? (gr == 5 ? "Always drops a rare or better Loot Cache." : "Always drops a Loot Cache.") : "May drop a Loot Cache by luck.",
				!finished && hasDeadline ? "If missed: " + pen + " Debt" + (share > 0 ? " and the Collector takes " + Math.round(share * 100) + " % of the valuables you carry." : ".") : "");
			g.rect(px + 20, by, pw - 40, rowH, hov ? 0xFF4A3820 : 0xFF2A2016);
			g.outline(px + 20, by, pw - 40, rowH, hov ? GOLD : 0xFF6A5030);
			int ty = by + rowH / 2 - 8;
			g.text(MomentPlayer.starString(gr), px + 28, ty + 4, GOLD, false);
			g.text(Grading.TITLES[gr], px + 80, ty, PARCH, true);
			g.text(g.fit(GRADE_DESC[gr], pw - 250), px + 80, ty + 9, DIM, false);
			g.item("minecraft:gold_nugget", px + pw - 150f, ty, 10);
			g.text("+" + pay, px + pw - 137, ty + 1, GOLD, true);
			g.text(g.fit(risk, 120), px + pw - 150, ty + 11, missed || (!finished && hasDeadline) ? RED : PURPLE, false);
		}
		y += 5 * (rowH + 2) + 4;
		if (row != null && row.est > 0) g.text(g.fit("Time estimate in SP: " + Days.span(row.est), pw / 2), px + 20, y + 3, FAINT, false);
		ui.buttonAuto(g, px + pw - 80, y, "Later", true, () -> {
			if (forcedGrade != null) forcedGrade = null; else gradeLater = true;
		}, "Ask me next time I open the Vowbook", missed ? "The miss waits until you rate it." : "It's never paid or punished until you rate it.");
		int more = 0;
		for (String a : L.awaiting) if (!asked.contains(a) && !a.equals(id)) more++;
		if (more > 0) g.textCentered(more + " more after this", cx, y + 18, FAINT, false);
	}

	void rate(String id, int grade) {
		ClientState.action("grade", id, grade);
		Ledger L = ClientState.ledger();
		if (L != null) L.awaiting.remove(id);
		ClientState.rated.add(id);
		asked.add(id);
		if (id.equals(forcedGrade)) forcedGrade = null;
		View.Row r = rowOf(id);
		if (r != null) { r.grade = grade; r.needsGrade = false; }
		Sfx.play("pop", 0.7f, 1f + grade * 0.08f);
	}

	// ------------------------------------------------------------------ "does it need a deadline?"
	// Scheduling and deadlines are separate. A task can only be missed when it has a real deadline: one set in SP's own
	// deadline field, or a planned date the player confirmed here. Everything else waits for the player's answer.

	Engine.Drifting nextDriftQuestion() {
		View v = ClientState.view;
		if (v == null) return null;
		if (forcedDrift != null) {
			for (Engine.Drifting d : v.drifting) if (d.id().equals(forcedDrift)) return d;
			View.Row r = v.row(forcedDrift);
			if (r != null && !r.done) return new Engine.Drifting(r.id, r.title, 0, r.planned, r.parentDeadline);
			forcedDrift = null;
		}
		if (driftLater || askedDrift.size() >= Math.max(1, v.driftAsks)) return null;
		for (Engine.Drifting d : v.drifting) if (!askedDrift.contains(d.id())) return d;
		return null;
	}

	void driftPrompt(Gfx g, Ledger L, Engine.Drifting d) {
		View v = ClientState.view;
		long now = ClientState.now();
		int cx = px + pw / 2;
		int y = py + 12;
		g.item("minecraft:clock", cx - 8f, y, 16);
		y += 20;
		boolean futurePlan = d.planned() != null && d.planned() > now;
		String when = d.planned() == null ? null : Days.shortDate(d.planned() - 1, zone());
		String sub = d.planned() == null ? (d.days() > 0 ? "No date in Super Productivity for " + d.days() + " days" : "No date in Super Productivity")
			: futurePlan ? "Planned for " + when + " in Super Productivity" : "Was planned for " + when + " in Super Productivity";
		g.textCentered(sub, cx, y, DIM, false);
		y += 11;
		g.textScaledCentered(g.fit(d.title(), (int) ((pw - 40) / 1.3f)), cx, y, 1.3f, PARCH, true);
		y += 17;
		g.textCentered("Does this task need a deadline?", cx, y, GOLD, true);
		y += 11;
		g.textCentered(g.fit("Until you say yes, it can't be missed and the Collector never touches it.", pw - 30), cx, y, DIM, false);
		y += 15;

		int bw = (pw - 60) / 3;
		g.text("Yes:", px + 20, y + 3, GREEN, false);
		y += 13;
		int reward = v == null ? 5 : v.planReward, pen = v == null ? 3 : v.planPenalty;
		boolean viaParent = !futurePlan && d.parentDeadline() != null && d.parentDeadline() > now;
		if (futurePlan) {
			ui.button(g, px + 20, y, pw - 40, "Yes: " + when + " is its deadline", true, () -> answerDrift(d.id(), "deadline", 0),
				"The date it has in Super Productivity becomes a real deadline.",
				"Missing it costs Debt, and the Collector takes a share of your valuables (by its difficulty).",
				"If you change the date in SP later, the deadline follows.");
		} else if (viaParent) {
			ui.button(g, px + 20, y, pw - 40, "Yes: same deadline as its main task (" + Days.shortDate(d.parentDeadline() - 1, zone()) + ")", true,
				() -> answerDrift(d.id(), "deadline", 0),
				"This subtask is due when its main task is due.",
				"Missing it costs Debt for the subtask too, and the Collector takes a share of your valuables (by its difficulty).",
				"If it later gets a date of its own in Super Productivity, that date counts instead.");
		} else {
			int[] days = {1, 3, 7};
			String[] labels = {"Yes, within a day", "Yes, within 3 days", "Yes, within a week"};
			for (int i = 0; i < 3; i++) {
				final int dd = days[i];
				ui.button(g, px + 20 + i * (bw + 10), y, bw, labels[i], true, () -> answerDrift(d.id(), "promise", dd),
					"Promise to give it a deadline (or a due date) in Super Productivity within " + (dd == 1 ? "a day" : dd == 3 ? "3 days" : "a week") + ".",
					"That date then counts as a real deadline.",
					"In time: +" + reward + " Favor. Time runs out: " + pen + " Debt, and you're asked again 3 days later.");
			}
		}
		y += 22;
		g.text("No:", px + 20, y + 3, BLUE, false);
		y += 13;
		int bw2 = (pw - 50) / 2;
		ui.button(g, px + 20, y, bw2, "No deadline needed", true, () -> answerDrift(d.id(), "free", 0),
			"A task that can wait: it can never be missed, and still pays when you finish it.", "It moves to the \"No deadline\" section and you're not asked again.");
		ui.button(g, px + 30 + bw2, y, bw2, "It's a list or a note", true, () -> answerDrift(d.id(), "note", 0),
			"Not really a task: a shopping list, ideas, things to remember.", "No rewards, no penalties, no questions. It's kept under \"Lists & notes\".");
		y += 22;
		g.text("Not now:", px + 20, y + 3, DIM, false);
		y += 13;
		ui.button(g, px + 20, y, bw2, "Ask again in 2 weeks", true, () -> answerDrift(d.id(), "snooze", 14), "Vowkeeper asks again in 14 days.");
		ui.button(g, px + 30 + bw2, y, bw2, "Ask me later", true, () -> answerDrift(d.id(), "later", 0), "Decide next time you open the Vowbook. It waits on the Vows tab.");
		y += 22;
		g.wrapText("Vowkeeper never changes your tasks: dates are set in Super Productivity, and Vowkeeper notices within a minute.",
			px + 20, y, pw - 140, FAINT, false);
		ui.buttonAuto(g, px + pw - 124, py + ph - 22, "Back to the Vowbook", true, () -> { driftLater = true; forcedDrift = null; }, "Skip the remaining questions for now");
	}

	void answerDrift(String id, String what, int days) {
		askedDrift.add(id);
		if (id.equals(forcedDrift)) forcedDrift = null;
		View v = ClientState.view;
		switch (what) {
			case "later" -> { }
			case "deadline" -> ClientState.action("decide", id, 1);
			case "free" -> ClientState.action("decide", id, 2);
			case "note" -> ClientState.action("decide", id, 3);
			default -> ClientState.action(what, id, days); // promise, snooze
		}
		if (!what.equals("later") && v != null) v.drifting.removeIf(x -> x.id().equals(id));
		Sfx.play(what.equals("promise") || what.equals("deadline") ? "claim" : "click", 0.6f, 1f);
	}

	String titleOf(String id, Ledger L) {
		View.Row r = rowOf(id);
		if (r != null) return r.title;
		Ledger.TaskRec rec = L.tasks.get(id);
		return rec != null && rec.title != null ? rec.title : "a task";
	}

	View.Row rowOf(String id) {
		View v = ClientState.view;
		if (v == null) return null;
		for (View.Row r : v.rows) if (r.id.equals(id)) return r;
		return null;
	}

	// ------------------------------------------------------------------ moments and cards

	void collect() {
		Ledger L = ClientState.ledger();
		Moment m = player.m;
		player.stop();
		fx.clear();
		if (m == null) return;
		if (L != null) L.moments.removeIf(x -> x == m || (m.id != null && m.id.equals(x.id)));
		if (m.id != null) { ClientState.revealed.add(m.id); ClientState.action("reveal", m.id, 0); }
		Sfx.play(m.bad() ? "click" : "coin", 0.6f, 1.3f);
	}

	void collectAll() {
		Ledger L = ClientState.ledger();
		player.stop();
		fx.clear();
		if (L != null) {
			for (Moment x : L.moments) if (x.id != null) ClientState.revealed.add(x.id);
			L.moments.clear();
		}
		ClientState.action("reveal_all");
		Sfx.play("coin", 0.6f, 1.3f);
	}

	void refreshCards(Ledger L) {
		if (cards.claimed || L == null) return;
		for (Ledger.Pick p : L.picks) if (p.id.equals(cards.pick.id)) { cards.pick = p; return; }
		cards.close();
	}

	// ------------------------------------------------------------------ input

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		boolean right = event.button() == InputConstants.MOUSE_BUTTON_RIGHT;
		if (ui.click(event.x(), event.y(), right)) return true;
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		int s = SCROLL.getOrDefault(tab, 0) - (int) Math.round(scrollY * 18);
		SCROLL.put(tab, Math.max(0, Math.min(maxScroll, s)));
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (VowkeeperClient.OPEN_KEY.matches(event)) { onClose(); return true; }
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		player.stop();
		forcedParent = null;
		Sfx.play("page", 0.5f, 0.8f);
		super.onClose();
	}

	// ------------------------------------------------------------------ small shared helpers for Pages

	static ZoneId zone() {
		View v = ClientState.view;
		try { return v != null && v.zone != null ? ZoneId.of(v.zone) : ZoneId.systemDefault(); } catch (Exception e) { return ZoneId.systemDefault(); }
	}

	static String today() { View v = ClientState.view; return v == null ? "" : v.today; }

	static int restLeft() { View v = ClientState.view; return v == null ? 0 : v.restLeft; }

	static List<Shop.Ware> wares() { return Shop.WARES; }

	static List<Loot.Patron> patrons() { return Loot.PATRONS; }

	static List<Engine.Deed> deeds() { return Engine.DEEDS; }
}
