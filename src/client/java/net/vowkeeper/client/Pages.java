package net.vowkeeper.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;

import net.vowkeeper.core.Days;
import net.vowkeeper.core.Engine;
import net.vowkeeper.core.Grading;
import net.vowkeeper.core.Ledger;
import net.vowkeeper.core.Loot;
import net.vowkeeper.core.Pomodoro;
import net.vowkeeper.core.Shop;
import net.vowkeeper.core.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static net.vowkeeper.client.VowbookScreen.BLUE;
import static net.vowkeeper.client.VowbookScreen.BRASS;
import static net.vowkeeper.client.VowbookScreen.DIM;
import static net.vowkeeper.client.VowbookScreen.FAINT;
import static net.vowkeeper.client.VowbookScreen.GOLD;
import static net.vowkeeper.client.VowbookScreen.GREEN;
import static net.vowkeeper.client.VowbookScreen.ORANGE;
import static net.vowkeeper.client.VowbookScreen.PARCH;
import static net.vowkeeper.client.VowbookScreen.PURPLE;
import static net.vowkeeper.client.VowbookScreen.RED;

/** The Vowbook's tabs. Each draws from y and returns where it ended (for scrolling). */
final class Pages {
	private Pages() {}

	// ------------------------------------------------------------------ Vows

	static int vows(VowbookScreen s, Gfx g, Ledger L, int x, int y, int w) {
		View v = ClientState.view;
		Ui ui = s.ui;
		String today = VowbookScreen.today();
		if (L.bountyId != null && today.equals(L.bountyDay) && L.bountyTitle != null) {
			g.rect(x, y, w, 22, 0xFF2E2410);
			g.outline(x, y, w, 22, GOLD);
			g.item("minecraft:crossbow", x + 4f, y + 3f, 16);
			g.text("TODAY'S BOUNTY", x + 24, y + 3, GOLD, false);
			g.text(g.fit(L.bountyTitle + "  -  x2 Favor and a Boon", w - 30), x + 24, y + 12, PARCH, false);
			ui.tip(x, y, w, 22, "Today's Bounty", "Finish it today for double Favor and a Boon card.", "While Unsettled, a Bounty's whole reward pays off Debt (penance).");
			y += 26;
		}
		if (L.fortuneProject != null && today.equals(L.fortuneDay)) {
			g.item("minecraft:amethyst_shard", x, y - 1f, 10);
			g.text(g.fit("Fortune's day: tasks in " + L.fortuneName + " pay x1.5 today", w - 14), x + 13, y, PURPLE, false);
			y += 12;
		}
		if (L.protectedNow) {
			g.text("Rest day or vacation: nothing is judged today.", x, y, GREEN, false);
			y += 12;
		}
		// promises to give a task a date
		if (v != null && !v.promises.isEmpty()) {
			y = s.heading(g, "PROMISED: GIVE THESE A DEADLINE IN SP (" + v.promises.size() + ")", x, y, w);
			long now = ClientState.now();
			for (var p : v.promises) {
				long left = p.until() - now;
				g.rect(x, y, w, 18, 0x206FB0FF);
				g.rect(x, y, 2, 18, BLUE);
				g.item("minecraft:map", x + 4f, y + 1f, 14);
				String cd = "set it " + Days.countdown(left);
				int cdw = g.width(cd);
				g.textRight("+" + v.planReward + " / -" + v.planPenalty, x + w - 4, y + 5, GOLD, false);
				int amtW = g.width("+" + v.planReward + " / -" + v.planPenalty) + 10;
				g.textRight(cd, x + w - 4 - amtW, y + 5, left < Days.DAY ? ORANGE : DIM, false);
				g.text(g.fit(p.title(), w - 30 - cdw - amtW), x + 22, y + 5, PARCH, false);
				ui.tip(x, y, w, 18, p.title(), "Add a deadline (or a due date) to it in Super Productivity by " + Days.shortDate(p.until(), VowbookScreen.zone()) + " "
					+ Days.clock(p.until(), VowbookScreen.zone()) + ". Vowkeeper notices within a minute; finishing it counts too.",
					"+" + v.planReward + " Favor if you do, " + v.planPenalty + " Debt if not.");
				y += 20;
			}
			y += 4;
		}
		if (ClientState.own()) {
			int bx = x + ui.buttonAuto(g, x, y, "Make a vow", true, () -> Minecraft.getInstance().gui.setScreen(new VowMakerScreen(VowMakerScreen.Mode.VOW, null, null)),
				"Name it, weigh it, give it a deadline (or not), and swear it.", "Tick it off here when it's done. Click a vow's name to change it or add subtasks.") + 6;
			g.text(g.fit("Your own list: tick vows off here when they're done.", x + w - bx), bx, y + 3, FAINT, false);
			y += 18;
		}
		if (v == null || v.rows.isEmpty()) {
			y = s.heading(g, "NO VOWS YET", x, y, w);
			y += g.wrapText(ClientState.own()
				? "Click \"Make a vow\" to swear your first one. Only vows with a deadline can be missed."
				: "Add tasks in Super Productivity. Give them a difficulty (tags trivial, easy, medium, hard, epic, or the stars here). "
				+ "Only tasks with a deadline can be missed.", x, y, w, DIM, false);
			return y + 10;
		}
		// real deadlines first; then everything that can't be missed; then lists and notes
		String[] groups = {"overdue", "today", "week", "later", "open", "note", "done"};
		String[] names = {"DEADLINE PASSED", "DEADLINE TODAY", "DEADLINE THIS WEEK", "DEADLINE LATER", "NO DEADLINE", "LISTS & NOTES", "DONE RECENTLY"};
		for (int gi = 0; gi < groups.length; gi++) {
			List<View.Row> rows = new ArrayList<>();
			for (View.Row r : v.rows) if (groups[gi].equals(r.group)) rows.add(r);
			if (rows.isEmpty()) continue;
			y = s.heading(g, names[gi] + " (" + rows.size() + ")", x, y, w);
			if (groups[gi].equals("open")) {
				ui.tip(x, y - 14, w, 12, "No deadline", "These can't be missed: the Collector never touches them. They still pay when you finish them.",
					"A date they're planned for in Super Productivity is only a plan. Click \"Decide\" to say whether a task needs a real deadline.");
				for (View.Row r : rows) y = openRow(s, g, r, x, y, w);
			} else if (groups[gi].equals("note")) {
				ui.tip(x, y - 14, w, 12, "Lists & notes", "Things you keep in Super Productivity that aren't tasks. No rewards, no penalties, no questions.");
				for (View.Row r : rows) y = noteRow(s, g, r, x, y, w);
			} else {
				for (View.Row r : rows) y = vowRow(s, g, r, x, y, w);
			}
			y += 4;
		}
		return y;
	}

	/** a vow from the own list (made in the game) */
	static boolean own(View.Row r) { return ClientState.own() && r.id != null && r.id.startsWith("vk"); }

	static void editVow(View.Row r) {
		Sfx.play("click", 0.6f, 1f);
		Minecraft.getInstance().gui.setScreen(new VowMakerScreen(VowMakerScreen.Mode.VOW, r.id, null));
	}

	/** the tick box of an own vow: click when it's done (a new vow settles a few minutes first) */
	static void tickBox(VowbookScreen s, Gfx g, View.Row r, int bx, int y) {
		Ledger L = ClientState.ledger();
		View v = ClientState.view;
		net.vowkeeper.core.OwnVows.Vow ov = L == null ? null : L.own.vow(r.id);
		int left = ov == null || v == null ? 0 : net.vowkeeper.core.OwnVows.settleLeft(ov, ClientState.now(), v.vowSettleMinutes);
		boolean hov = s.ui.region(bx, y + 4, 10, 10, () -> {
			ClientState.action("vow_done", r.id, r.done ? 0 : 1);
			if (!r.done && left == 0) Sfx.play("pling", 0.6f, 1.2f);
		}, null, r.done ? "Done" : "Tick it off",
			r.done ? "Click to open it again (its reward is taken back)." : left > 0 ? "A new vow settles first: it can be ticked off in " + left + " min." : "Click when it's done.");
		g.rect(bx, y + 4, 10, 10, hov ? 0xFF3A3024 : 0xFF1E1812);
		g.outline(bx, y + 4, 10, 10, r.done ? GREEN : left > 0 ? FAINT : GOLD);
		if (r.done) g.text("\u2714", bx + 2, y + 5, GREEN, false);
	}

	/** grade stars: click to grade in-game (beats SP tags, never written to SP); right-click forgets it */
	static void stars(VowbookScreen s, Gfx g, View.Row r, int x, int y) {
		int sx = x + 4;
		for (int i = 1; i <= 5; i++) {
			final int gr = i;
			boolean on = i <= r.grade;
			s.ui.region(sx, y + 4, 7, 10, () -> { ClientState.action("grade", r.id, gr); Sfx.play("pop", 0.5f, 1f + gr * 0.08f); },
				() -> { ClientState.action("grade", r.id, 0); Sfx.play("click", 0.5f, 1f); },
				"Difficulty: " + Grading.TITLES[gr], "Click to set how hard this task is (beats SP tags; never written to SP).", "Right-click: forget it and use SP's tag");
			g.text(on ? "\u2605" : "\u2606", sx, y + 5, on ? GOLD : FAINT, false);
			sx += 7;
		}
	}

	/** what a row's title tooltip says; nothing about an estimate when SP has none */
	static String detail(View.Row r) {
		String d = r.grade > 0 ? Grading.TITLES[r.grade] : "No difficulty yet";
		if (r.est > 0) d += "  -  estimate " + Days.span(r.est);
		if (r.spent > 0) d += "  -  tracked " + Days.span(r.spent);
		if (r.sub) d += "  -  subtask of " + (r.parentTitle == null ? "another task" : r.parentTitle);
		if (r.kids > 0) d += "  -  " + r.kids + (r.kids == 1 ? " subtask" : " subtasks") + " (each pays on its own)";
		return d;
	}

	/** subtasks are marked with an arrow in front of their name */
	/** a break kind's Setup value: "On (next in 12 min)" or "Off" */
	static String wellValue(int i, boolean on) {
		if (!on) return "Off";
		int left = Breaks.minutesLeft(i);
		return left < 0 ? "On" : left == 0 ? "On (due)" : "On (next in " + left + " min)";
	}

	static String shown(View.Row r) {
		String t = r.step ? "   \u203A " + r.title : r.sub ? "\u203A " + r.title : r.title;
		if (r.kids > 0) {
			if ("steps".equals(r.count)) t += "  (" + r.stepsDone + "/" + r.stepsTotal + " steps)";
			else if ("parts".equals(r.count)) t += "  (heading)";
			else if (r.count == null && !r.done) t += "  (how does it count?)";
		}
		return t;
	}

	/** a task with subtasks: click its name to choose how it counts */
	static void countClick(View.Row r) {
		VowbookScreen.forcedParent = r.id;
		Sfx.play("click", 0.6f, 1f);
	}

	static String countTip(View.Row r) {
		if (r.step) return "A step of its main task: only the main task counts. Never paid or punished.";
		if (r.waitParent) return "Its main task's way of counting isn't decided yet: it waits.";
		if (r.kids == 0) return "";
		return "steps".equals(r.count) ? "Only the main task counts: its subtasks are steps. Click to change."
			: "parts".equals(r.count) ? "Each subtask counts on its own; this is just the heading. Click to change."
			: "both".equals(r.count) ? "The subtasks and the main task count. Click to change." : "Click to choose how it counts.";
	}

	/** a task without a deadline: can't be missed */
	static int openRow(VowbookScreen s, Gfx g, View.Row r, int x, int y, int w) {
		Ui ui = s.ui;
		int h = 20;
		boolean hov = ui.hover(x, y, w, h);
		g.rect(x, y, w, h - 2, hov ? 0x30FFFFFF : 0x18FFFFFF);
		if (r.bounty) g.rect(x, y, 2, h - 2, GOLD); else if (r.drifting) g.rect(x, y, 2, h - 2, PURPLE);
		stars(s, g, r, x, y);
		int right = x + w - 4;
		int stateW = 62, rewW = 32, planW = 86;
		int stateX = right - stateW, rewX = stateX - rewW, planX = rewX - planW;
		// far right: the deadline decision
		if (r.promised) {
			g.textRight("promised", right, y + 5, BLUE, false);
			ui.tip(stateX, y, stateW, h, "Promised", "You promised to give it a deadline in Super Productivity (see the top of this page).");
		} else if (r.kind == null) {
			ui.button(g, stateX + 8, y + 2, stateW - 8, "Decide", true, () -> s.forcedDrift = r.id,
				"Does it need a deadline?", "Say yes, no, or that it's just a list or a note.",
				r.drifting ? "It has been waiting for your answer for a while." : "Until you say yes it can't be missed.");
		} else if (own(r)) {
			g.textRight("no deadline", right, y + 5, FAINT, false);
			ui.region(stateX, y, stateW, h, () -> editVow(r), null, "No deadline", "It can't be missed. It still pays when you finish it.", "Click to change the vow.");
		} else {
			String st = "deadline".equals(r.kind) ? "needs a date" : "no deadline";
			g.textRight(st, right, y + 5, "deadline".equals(r.kind) ? ORANGE : FAINT, false);
			ui.region(stateX, y, stateW, h, () -> { s.forcedDrift = r.id; Sfx.play("click", 0.6f, 1f); }, null,
				"deadline".equals(r.kind) ? "You said it needs a deadline" : "No deadline needed",
				"deadline".equals(r.kind) ? "It has no upcoming date in Super Productivity. Give it one there and it counts as its deadline." : "It can't be missed. It still pays when you finish it.",
				"Click to change your answer.");
		}
		// reward (once it has a difficulty)
		if (r.grade > 0) {
			g.textRight("+" + r.reward, stateX - 4, y + 5, GOLD, false);
			ui.tip(rewX, y, rewW, h, "Reward: about " + r.reward + " Favor", "Before streak, combo, Fortune and the 90-120 % roll." + (r.bounty ? " Doubled: today's Bounty." : ""));
		}
		// when it's planned for in SP (a plan, not a deadline)
		if (r.planned != null) {
			long now = ClientState.now();
			String day = Days.shortDate(r.planned - 1, VowbookScreen.zone());
			boolean past = r.planned < now;
			String pl = (past ? "was planned " : "planned ") + day;
			g.textRight(g.fit(pl, planW - 2), rewX - 4, y + 5, FAINT, false);
			if (own(r)) ui.tip(planX, y, planW, h, "Scheduled for " + day, "A reminder, not a deadline: nothing happens when it passes.");
			else ui.tip(planX, y, planW, h, "Planned for " + day + " in Super Productivity", "That's a plan, not a deadline: nothing happens when it passes.",
				r.kind == null ? "Click \"Decide\" if it should be a real deadline." : "");
		}
		int ix = (r.planned != null ? planX : rewX) - 16;
		if (r.bounty) { g.item("minecraft:crossbow", ix, y + 1f, 14); ui.tip(ix, y, 14, h, "Today's Bounty", "x2 Favor and a Boon"); ix -= 14; }
		if (r.fortune) { g.item("minecraft:amethyst_shard", ix, y + 1f, 14); ui.tip(ix, y, 14, h, "Fortune's day", "x1.5 today"); ix -= 14; }
		int tx = x + 44;
		if (own(r)) { tickBox(s, g, r, tx, y); tx += 14; }
		int tw = ix + 12 - tx;
		g.text(g.fit(shown(r), tw), tx, y + 5, PARCH, false);
		if (own(r)) ui.region(tx, y, tw, h, () -> editVow(r), null, r.title, detail(r), countTip(r), "Click to change it, add a subtask or delete it.");
		else if (r.kids > 0) ui.region(tx, y, tw, h, () -> countClick(r), null, r.title, detail(r), countTip(r));
		else ui.tip(tx, y, tw, h, r.title, detail(r), countTip(r), r.grade == 0 && !r.step && !r.waitParent ? "Click the stars to set its difficulty. It pays when you finish it." : "");
		return y + h;
	}

	/** a list or a note: just kept */
	static int noteRow(VowbookScreen s, Gfx g, View.Row r, int x, int y, int w) {
		Ui ui = s.ui;
		int h = 16;
		boolean hov = ui.hover(x, y, w, h);
		g.rect(x, y, w, h - 2, hov ? 0x28FFFFFF : 0x10FFFFFF);
		g.item("minecraft:paper", x + 3f, y + 1f, 12);
		int cw = g.width("change");
		g.text(g.fit(r.title, w - 30 - cw), x + 20, y + 3, DIM, false);
		if (r.tagNote) {
			g.textRight("by tag", x + w - 4, y + 3, FAINT, false);
			ui.tip(x, y, w, h, r.title, "A list or a note: no rewards, no penalties, no questions.",
				"Marked by its tag in Super Productivity (or its main task's). Remove the tag there to make it a task again.");
			return y + h;
		}
		g.textRight("change", x + w - 4, y + 3, hov ? PARCH : FAINT, false);
		if (own(r)) { ui.region(x, y, w, h, () -> editVow(r), null, r.title, "A list or a note: no rewards, no penalties, no questions.", "Click to change it."); return y + h; }
		ui.region(x, y, w, h, () -> { s.forcedDrift = r.id; Sfx.play("click", 0.6f, 1f); }, null,
			r.title, "A list or a note: no rewards, no penalties, no questions.", "Click to change that.");
		return y + h;
	}

	static int vowRow(VowbookScreen s, Gfx g, View.Row r, int x, int y, int w) {
		Ui ui = s.ui;
		int h = 20;
		long now = ClientState.now();
		boolean hov = ui.hover(x, y, w, h);
		g.rect(x, y, w, h - 2, r.overdue ? 0x40501810 : hov ? 0x30FFFFFF : 0x18FFFFFF);
		if (r.bounty) g.rect(x, y, 2, h - 2, GOLD);
		stars(s, g, r, x, y);
		// right-hand columns at fixed positions, measured from the right edge
		int right = x + w - 4;
		int penW = 28, rewW = 32, cdW = 70, icoW = 30;
		int penX = right - penW, rewX = penX - rewW, cdX = rewX - cdW, icoX = cdX - icoW;
		if (r.grade == 0 && !r.done) {
			// no difficulty yet: never paid or punished until it's rated
			String rt = r.deadline != null ? "rate to see risk" : "rate it";
			g.textRight(rt, right, y + 5, r.deadline != null ? GOLD : FAINT, false);
			ui.region(rewX, y, rewW + penW, h, () -> { s.forcedGrade = r.id; Sfx.play("click", 0.6f, 1f); }, null,
				"No difficulty yet", "Click (or the stars) to rate it. Until then it's neither paid nor punished.",
				r.deadline != null ? "If its deadline passes first, the miss waits until you rate it." : "");
		} else {
			if (r.penalty > 0 && !r.done) {
				g.textRight("-" + r.penalty, right, y + 5, RED, false);
				ui.tip(penX, y, penW, h, "If missed: +" + r.penalty + " Debt", r.stake.isEmpty() ? "" : "The Collector would take: " + String.join(", ", Gfx.itemLabels(r.stake, r.stakeIds)));
			}
			if (r.reward > 0) g.textRight("+" + r.reward, penX - 4, y + 5, r.done ? DIM : GOLD, false);
			ui.tip(rewX, y, rewW, h, "Reward: about " + r.reward + " Favor", "Before streak, combo, early-bird, Fortune and the 90-120 % roll."
				+ (r.bounty ? " Doubled: today's Bounty." : ""));
		}
		String cd;
		int cc;
		if (r.missPending) { cd = "rate it!"; cc = RED; }
		else if (r.done && r.askParent) { cd = "answer!"; cc = GOLD; }
		else if (r.done && r.heading) { cd = "heading"; cc = DIM; }
		else if (r.done) { cd = r.needsGrade ? "rate it!" : "done"; cc = r.needsGrade ? GOLD : GREEN; }
		else if (r.deadline == null) { cd = ""; cc = FAINT; }
		else {
			long left = r.deadline + r.grace - now;
			cd = Days.countdown(left);
			cc = left < 0 ? RED : left < 2 * Days.HOUR ? RED : left < Days.DAY ? ORANGE : DIM;
		}
		g.textRight(g.fit(cd, cdW - 4), rewX - 4, y + 5, cc, false);
		if (r.deadline != null && !r.done) {
			String src = own(r) ? "Set when you made the vow. Click to change it (in its last day only to an earlier time)."
				: r.explicit ? "Set as a deadline in Super Productivity."
				: r.inherited ? "Its main task's deadline, which you said counts for this subtask too. Click to change that."
				: "Its planned date in SP, confirmed by you as a deadline. Click to change that.";
			Runnable change = own(r) && !r.missPending ? () -> editVow(r) : r.explicit || r.missPending ? null : () -> { s.forcedDrift = r.id; Sfx.play("click", 0.6f, 1f); };
			ui.region(cdX, y, cdW, h, change, null, "Deadline: " + Days.shortDate(r.deadline - 1, VowbookScreen.zone()) + " " + Days.clock(r.deadline, VowbookScreen.zone()),
				r.grace > 0 ? "Grace: " + (r.grace / 60000) + " minutes after the time" : "Ends when the day rolls over", src);
		}
		int ix = icoX + 2;
		if (r.bounty) { g.item("minecraft:crossbow", ix, y + 1f, 14); ui.tip(ix, y, 14, h, "Today's Bounty", "x2 Favor and a Boon"); ix += 14; }
		if (r.fortune) { g.item("minecraft:amethyst_shard", ix, y + 1f, 14); ui.tip(ix, y, 14, h, "Fortune's day", "x1.5 today"); ix += 14; }
		if (!r.stake.isEmpty()) {
			g.item(r.stakeIds.isEmpty() ? "minecraft:chest" : r.stakeIds.get(0), ix, y + 1f, 14);
			ui.tip(ix, y, 14, h, "At stake", String.join(", ", Gfx.itemLabels(r.stake, r.stakeIds)), "Finish in time, or hold a Ward. Hiding them now adds Debt.");
		}
		// title fills what's left
		int tx = x + 44;
		if (own(r)) { tickBox(s, g, r, tx, y); tx += 14; }
		int tw = icoX - tx - 4;
		String title = r.title;
		g.text(g.fit(shown(r), tw), tx, y + 5, r.done ? DIM : PARCH, false);
		if (own(r)) ui.region(tx, y, tw, h, () -> editVow(r), null, title, detail(r), countTip(r), "Click to change it, add a subtask or delete it.");
		else if (r.kids > 0) ui.region(tx, y, tw, h, () -> countClick(r), null, title, detail(r), countTip(r));
		else ui.tip(tx, y, tw, h, title, detail(r),
			r.done && r.needsGrade ? "Click \"rate it!\" to say how hard it was. Your answer pays out at once."
				: !r.done && !r.explicit && r.deadline != null ? "You confirmed its planned date as a deadline. Click the countdown to change that." : "");
		if ((r.done && r.needsGrade) || r.missPending) ui.region(cdX, y, cdW, h, () -> { s.forcedGrade = r.id; Sfx.play("click", 0.6f, 1f); }, null,
			r.missPending ? "The deadline passed" : "How hard was it?",
			r.missPending ? "Rate it to settle the miss. The Collector judges what you carried when the deadline passed." : "Click to answer now. Your answer pays out at once.");
		return y + h;
	}

	// ------------------------------------------------------------------ Habits

	static int habits(VowbookScreen s, Gfx g, Ledger L, int x, int y, int w) {
		View v = ClientState.view;
		Ui ui = s.ui;
		if (ClientState.own()) {
			int bx = x + ui.buttonAuto(g, x, y, "Make a routine", true, () -> Minecraft.getInstance().gui.setScreen(new VowMakerScreen(VowMakerScreen.Mode.ROUTINE, null, null)),
				"Something you do regularly: daily, a number of times per week or month, or every few days.", "Tick it off here on the days you do it.") + 6;
			g.text(g.fit("Tick a routine off on the days you do it.", x + w - bx), bx, y + 3, FAINT, false);
			y += 18;
		}
		if (v == null || v.habits.isEmpty()) {
			if (ClientState.own()) {
				y = s.heading(g, "NO ROUTINES YET", x, y, w);
				y += g.wrapText("Click \"Make a routine\": name it, weigh it and choose how often, from daily to once every few weeks.", x, y, w, DIM, false);
				return pausedRoutines(s, g, x, y + 10, w);
			}
			y = s.heading(g, "NO HABITS YET", x, y, w);
			y += g.wrapText("Add habits in Super Productivity. Brackets at the end of the name set the grade and how often: \"Read (medium)\", "
				+ "\"Gym (hard, 3/week)\", \"Call mom (2/month)\", \"Water plants (every 2 days)\".", x, y, w, DIM, false);
			return y + 10;
		}
		List<View.HabitRow> daily = new ArrayList<>(), periodic = new ArrayList<>();
		for (View.HabitRow h : v.habits) (h.period == null ? daily : periodic).add(h);

		if (!daily.isEmpty()) {
			int open = 0;
			for (View.HabitRow h : daily) if (h.dueToday && !h.keptToday) open++;
			y = s.heading(g, "DAILY HABITS (" + daily.size() + (open > 0 ? ", " + open + " open today" : "") + ")", x, y, w);
			g.text(g.fit("Keep all of today's daily habits for a perfect day: +1 combo step for today's tasks.", w), x, y, DIM, false);
			y += 13;
			for (View.HabitRow h : daily) y = dailyRow(s, g, h, x, y, w);
			y += 4;
		}

		// weekly, monthly and every-N-days habits
		if (!periodic.isEmpty()) {
			y = s.heading(g, "WEEKLY & MONTHLY GOALS (" + periodic.size() + ")", x, y, w);
			ui.tip(x, y - 14, w, 12, "Weekly & monthly goals", "Habits due a number of times per week or month, or every few days.",
				"Each day you do one pays right away; reaching the goal pays a bonus when the period ends. Below half the goal costs Debt for each missing time; half or more is safe.");
			for (View.HabitRow h : periodic) y = periodRow(s, g, h, x, y, w);
			y += 4;
		}
		if (ClientState.own()) {
			y += g.wrapText("Each routine pays as soon as you tick it off, and a weekly or monthly goal pays its bonus the moment you reach it. Misses are judged after the day or the period ends. Click a routine's name to change, pause or delete it.", x, y, w, FAINT, false);
			return pausedRoutines(s, g, x, y + 6, w);
		}
		y += g.wrapText("Log habits in Super Productivity: each one pays as soon as it's done, and a weekly or monthly goal pays its bonus the moment you reach it. Misses are judged after the day or the period ends. Brackets at the end of the name set the grade and how often: "
			+ "\"Read (medium)\", \"Gym (hard, 3/week)\", \"Call mom (2/month)\", \"Water plants (every 2 days)\".", x, y, w, FAINT, false);
		return y + 6;
	}

	/** the own list: routines that are paused (not shown above, since they're neither paid nor judged) */
	static int pausedRoutines(VowbookScreen s, Gfx g, int x, int y, int w) {
		Ledger L = ClientState.ledger();
		if (L == null) return y;
		List<net.vowkeeper.core.OwnVows.Routine> paused = new ArrayList<>();
		for (var r : L.own.routines) if (r.paused) paused.add(r);
		if (paused.isEmpty()) return y;
		y = s.heading(g, "PAUSED (" + paused.size() + ")", x, y, w);
		for (var r : paused) {
			boolean hov = s.ui.region(x, y, w, 14, () -> Minecraft.getInstance().gui.setScreen(new VowMakerScreen(VowMakerScreen.Mode.ROUTINE, r.id, null)), null,
				r.title, "Paused: neither paid nor judged.", "Click to resume, change or delete it.");
			g.rect(x, y, w, 12, hov ? 0x28FFFFFF : 0x10FFFFFF);
			g.text(g.fit(r.title, w - 8), x + 4, y + 2, DIM, false);
			y += 14;
		}
		return y + 4;
	}

	/** the own list: the "done today" box of a routine */
	static void routineBox(VowbookScreen s, Gfx g, View.HabitRow h, int bx, int by, boolean doneToday) {
		boolean hov = s.ui.region(bx, by, 10, 10, () -> {
			ClientState.action("routine_log", h.id, doneToday ? 0 : 1);
			Sfx.play(doneToday ? "click" : "pling", 0.6f, doneToday ? 1f : 1.3f);
		}, null, doneToday ? "Done today" : "Did it today?", doneToday ? "Click if you didn't (its reward is taken back)." : "Click to tick it off for today. It pays at once.");
		g.rect(bx, by, 10, 10, hov ? 0xFF3A3024 : 0xFF1E1812);
		g.outline(bx, by, 10, 10, doneToday ? GREEN : GOLD);
		if (doneToday) g.text("\u2714", bx + 2, by + 1, GREEN, false);
	}

	static void editRoutine(View.HabitRow h) {
		Sfx.play("click", 0.6f, 1f);
		Minecraft.getInstance().gui.setScreen(new VowMakerScreen(VowMakerScreen.Mode.ROUTINE, h.id, null));
	}

	/** the open habit call for this habit, or null */
	static Ledger.Call callFor(View.HabitRow h) {
		Ledger L = ClientState.ledger();
		if (L == null || L.call == null || L.call.claimed || !h.id.equals(L.call.id) || L.call.until <= ClientState.now()) return null;
		return L.call;
	}

	/** a timed habit: a small Potato Timer at the row's corner starts timing it (in "fully immersive" only the item can) */
	static void timeMark(VowbookScreen s, Gfx g, View.HabitRow h, int x, int y, int w, int rh) {
		if (h.propMin <= 0) return;
		int ix = x + w - 11, iy = y + rh - 11;
		g.item("vowkeeper:potato_timer", ix, iy, 10);
		boolean full = "full".equals(VowbookScreen.access());
		String head = "Timed habit: usually " + Grading.durationText(h.propMin) + (h.timedToday > 0 ? ", timed today " + Grading.durationText(h.timedToday) : "");
		if (full) s.ui.tip(ix - 1, iy - 1, 12, 12, head, "Use the Potato Timer to time it.");
		else s.ui.region(ix - 1, iy - 1, 12, 12, () -> HabitTimerScreen.start(h.id), null, head, "Click to start timing it.",
			"The reward follows the time: half the time, half the reward; longer, more (up to double).");
	}

	/** marks a called habit: a green edge and a tag with the time left */
	static void callMark(VowbookScreen s, Gfx g, View.HabitRow h, int x, int y, int w, int rh) {
		Ledger.Call c = callFor(h);
		if (c == null) return;
		g.rect(x, y, 2, rh - 2, GREEN);
		String tag = "called: +" + c.pct + " %, " + Days.countdown(c.until - ClientState.now()).replace("in ", "") + " left";
		int tw = g.width(tag) + 8;
		int tx = x + w / 2 - tw / 2;
		g.rect(tx, y - 3, tw, 9, 0xE0203018);
		g.text(tag, tx + 4, y - 2, GREEN, false);
		s.ui.tip(tx, y - 3, tw, 9, "Habit call", "Do this habit before the time runs out: its reward is raised by " + c.pct + " %.",
			"If the time runs out, the call just ends. Nothing is lost beyond the bonus.");
	}

	static int dailyRow(VowbookScreen s, Gfx g, View.HabitRow h, int x, int y, int w) {
		Ui ui = s.ui;
		int rh = 22;
		g.rect(x, y, w, rh - 2, 0x18FFFFFF);
		int dotsW = 8 * 9;
		int right = x + w - 4;
		int rewX = right - 30;
		int streakX = rewX - 44;
		int valX = streakX - 52;
		int dotsX = valX - dotsW - 6;
		int tx0 = x + 4;
		if (ClientState.own()) {
			double tv0 = h.values.get(h.values.size() - 1);
			if (h.dueToday || tv0 >= h.target) routineBox(s, g, h, x + 4, y + 5, tv0 >= h.target);
			tx0 = x + 18;
			s.ui.region(tx0, y, dotsX - tx0 - 6, rh - 2, () -> editRoutine(h), null, h.title, "Click to change, pause or delete it.");
		}
		g.text(g.fit(h.title, dotsX - tx0 - 6), tx0, y + 2, PARCH, false);
		g.text(MomentPlayer.starString(Math.max(0, h.grade)), tx0, y + 11, h.grade > 0 ? GOLD : FAINT, false);
		for (int i = 0; i < h.days.size(); i++) {
			int dx = dotsX + i * 9;
			boolean sched = h.scheduled.get(i);
			double val = h.values.get(i);
			boolean todayDot = i == h.days.size() - 1;
			int c = !sched ? 0xFF2A2420 : val >= h.target ? GREEN : val >= h.target / 2 ? ORANGE : todayDot ? 0xFF4A4038 : RED;
			g.rect(dx, y + 5, 7, 7, c);
			if (todayDot) g.outline(dx - 1, y + 4, 9, 9, GOLD);
			ui.tip(dx, y + 3, 8, 11, h.days.get(i) + (todayDot ? " (today)" : ""), !sched ? "Not scheduled" : fmt(val, h.stopwatch) + " / " + fmt(h.target, h.stopwatch));
		}
		double tv = h.values.get(h.values.size() - 1);
		g.text(g.fit(fmt(tv, h.stopwatch) + "/" + fmt(h.target, h.stopwatch), 50), valX, y + 6, h.keptToday ? GREEN : h.dueToday ? PARCH : FAINT, false);
		g.text(h.streak + "d", streakX, y + 6, h.streak > 0 ? ORANGE : FAINT, false);
		g.item("minecraft:blaze_powder", streakX + 18f, y + 3f, 10);
		g.textRight("+" + h.reward, right, y + 6, GOLD, false);
		ui.tip(rewX, y, 30, rh, "Pays about " + h.reward + " Favor a day", "+10 % per full week of habit streak (up to +50 %).",
			"Missing a scheduled day: +" + Grading.penalty(Math.max(1, h.grade), Grading.habitWeight(h.grade)) + " Debt (half-kept: no penalty)");
		callMark(s, g, h, x, y, w, rh);
		timeMark(s, g, h, x, y, w, rh);
		return y + rh;
	}

	static int periodRow(VowbookScreen s, Gfx g, View.HabitRow h, int x, int y, int w) {
		Ui ui = s.ui;
		int rh = 30;
		boolean reached = h.done >= h.goal && h.goal > 0;
		boolean doneToday = h.values.get(h.values.size() - 1) >= h.target;
		g.rect(x, y, w, rh - 2, reached ? 0x248FD27A : 0x18FFFFFF);
		if (reached) g.rect(x, y, 2, rh - 2, GREEN);
		if (ClientState.own()) routineBox(s, g, h, x + 7, y + 9, doneToday);
		else g.item(reached ? "minecraft:lime_dye" : "minecraft:oak_sapling", x + 4f, y + 6f, 16);
		int rightW = 64;
		int pipsX = x + w / 2;
		g.text(g.fit(h.title, pipsX - x - 30), x + 24, y + 4, PARCH, false);
		String sub = MomentPlayer.starString(h.grade == 0 ? 2 : h.grade) + "  " + h.periodText + (h.streak >= 2 ? "  -  " + h.streak + " in a row" : "");
		g.text(g.fit(sub, pipsX - x - 30), x + 24, y + 15, DIM, false);
		// one pip per time needed this period
		int px = pipsX;
		int shown = Math.min(h.goal, 12);
		for (int k = 1; k <= shown; k++) {
			g.rect(px, y + 4, 8, 8, k <= h.done ? GREEN : 0xFF3A3028);
			g.outline(px, y + 4, 8, 8, k <= h.done ? 0xFFB8F0A0 : 0xFF5A4630);
			px += 10;
		}
		if (h.goal > 12) g.text("+" + (h.goal - 12), px + 2, y + 4, DIM, false);
		String left = h.daysLeft == 0 ? "last day" : h.daysLeft + (h.daysLeft == 1 ? " day left" : " days left");
		String prog = h.done + " of " + h.goal + "  -  " + left + (doneToday ? "  -  done today" : "");
		g.text(g.fit(prog, x + w - rightW - pipsX - 4), pipsX, y + 16, reached ? GREEN : h.done * 2 >= h.goal ? PARCH : ORANGE, false);
		if (reached) {
			g.textRight("goal met!", x + w - 4, y + 10, GREEN, true);
		} else {
			g.item("minecraft:gold_nugget", x + w - rightW + 4f, y + 3f, 10);
			g.text("+" + h.bonus, x + w - rightW + 16, y + 4, GOLD, false);
			g.text("-" + h.debtIfMissed + " Debt", x + w - rightW + 4, y + 16, RED, false);
		}
		ZoneIdHolder z = new ZoneIdHolder();
		if (ClientState.own()) ui.region(x + 24, y, pipsX - x - 30, rh, () -> editRoutine(h), null, h.title, "Click to change, pause or delete it.");
		ui.tip(x, y, w, rh, h.title + ": " + h.periodText + " (" + fmt(h.target, h.stopwatch) + " counts as done on a day)",
			"This period: " + z.d(h.periodStart) + " to " + z.d(h.periodFinish) + ". Done " + h.done + " of " + h.goal + ".",
			"Each day you do it pays +" + h.reward + " Favor. Reaching the goal pays a +" + h.bonus + " bonus at the end of the period.",
			"Below half the goal at the end costs " + h.penaltyEach + " Debt for each missing time. Half or more is safe."
				+ (h.goal < h.n ? " The goal is smaller this time because the habit (or a rest day) started partway through." : ""));
		callMark(s, g, h, x, y, w, rh);
		timeMark(s, g, h, x, y, w, rh);
		return y + rh;
	}

	/** "Mon 9 Nov" from a day key */
	static final class ZoneIdHolder {
		String d(String key) {
			try { return java.time.LocalDate.parse(key).format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)); }
			catch (Exception e) { return key; }
		}
	}

	static String fmt(double v, boolean stopwatch) {
		if (stopwatch) return Math.round(v / 60000) + "m";
		return v == Math.floor(v) ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.1f", v);
	}

	// ------------------------------------------------------------------ the Potato Timer (pomodoro)

	static int timer(VowbookScreen s, Gfx g, Ledger L, int x, int y, int w) {
		Ui ui = s.ui;
		View v = ClientState.view;
		Ledger.Pomo p = L.pomo;
		net.vowkeeper.core.Config rc = cfgOf(v);
		if (Pomodoro.active(p)) return timerRunning(s, g, L, x, y, w, rc);
		if (L.habitTimer != null) return habitRunning(s, g, L, x, y, w);

		if (s.pWork < 0) { s.pWork = p.workMin; s.pShort = p.shortMin; s.pLong = p.longMin; s.pPlanned = Math.min(12, Math.max(1, p.plannedFirst > 0 ? p.plannedFirst : p.planned)); s.pLock = p.lock; }
		// three timers share this tab (the Potato Timer item: right click opens the first, left click the second)
		String mode = VowbookScreen.timerMode;
		int third = (w - 12) / 3;
		ui.button(g, x, y, third, "Potato Timer", true, () -> VowbookScreen.timerMode = "potato",
			"Potato Timer (right-click the item)", "Plain focus sessions with breaks: you decide how many.");
		ui.button(g, x + third + 6, y, third, "Task Flow", true, () -> VowbookScreen.timerMode = "flow",
			"Task Flow (left-click the item)", "Line up several tasks and do them in a row. Their estimates decide how many sessions you need.",
			"Pays more per session, a bonus for good estimates, and again when all are finished.");
		ui.button(g, x + 2 * third + 12, y, third, "Time a habit", true, () -> VowbookScreen.timerMode = "habit",
			"Time a habit", "Habits with \"proportional\" and a usual length in their name (e.g. \"Read (hard, proportional 1h10m)\") can be timed.",
			"The reward follows the time you spend: half the time, half the reward; longer, more (up to double).");
		g.rect("flow".equals(mode) ? x + third + 6 : "habit".equals(mode) ? x + 2 * third + 12 : x, y + 15, third, 1, GOLD);
		y += 22;
		return "flow".equals(mode) ? flowSetup(s, g, L, x, y, w, rc) : "habit".equals(mode) ? habitSetup(s, g, L, x, y, w) : potatoSetup(s, g, L, x, y, w, rc);
	}

	/** timed habits: pick one to time */
	static int habitSetup(VowbookScreen s, Gfx g, Ledger L, int x, int y, int w) {
		Ui ui = s.ui;
		View v = ClientState.view;
		y = s.heading(g, "TIME A HABIT", x, y, w);
		int n = 0;
		if (v != null) for (View.HabitRow h : v.habits) {
			if (h.propMin <= 0) continue;
			n++;
			g.text(g.fit(h.title, w - 190), x, y + 3, PARCH, false);
			String info = "usually " + net.vowkeeper.core.Grading.durationText(h.propMin)
				+ (h.timedToday > 0 ? ", today " + net.vowkeeper.core.Grading.durationText(h.timedToday) : "");
			g.text(info, x + w - 185, y + 3, DIM, false);
			ui.button(g, x + w - 60, y, 60, "Start", true, () -> HabitTimerScreen.start(h.id),
				"Start timing \"" + h.title + "\".", ClientConfig.get().habitPause ? "In singleplayer the game pauses until you come back." : "The game keeps running; stop with the Potato Timer.");
			y += 16;
		}
		if (n == 0) {
			for (String l : g.wrap("No habit can be timed yet. Add \"proportional\" and its usual length to a habit's bracket in Super Productivity, e.g. \"Read (hard, 2/week, proportional 1h10m)\". "
				+ "On your own list: edit a routine and set \"Timed\".", w)) { g.text(l, x, y, DIM, false); y += 10; }
		} else {
			y += 4;
			for (String l : g.wrap("Timed at least a quarter of its usual length, it counts as done for today, even if Super Productivity doesn't say so. Timing again the same day adds to it.", w)) {
				g.text(l, x, y, FAINT, false); y += 10;
			}
		}
		return y;
	}

	/** a habit is being timed: the clock, Done and Cancel */
	static int habitRunning(VowbookScreen s, Gfx g, Ledger L, int x, int y, int w) {
		Ui ui = s.ui;
		long[] r = HabitTimerScreen.running();
		if (r == null) return y;
		y = s.heading(g, "TIMING: " + L.habitTimer.title, x, y, w);
		int cx = x + w / 2;
		g.item("vowkeeper:potato_timer", cx - 86f, y + 6f, 28);
		g.textScaledCentered(Pomodoro.clock(r[0]), cx + 6, y + 4, 4f, GOLD, true);
		y += 44;
		g.bar(x + 30, y, w - 60, 8, Math.min(1, r[0] / (r[1] * 60000.0)), GREEN, 0xFF20242A);
		y += 14;
		g.textCentered("Usually " + net.vowkeeper.core.Grading.durationText((int) r[1]) + ". Reward so far: " + HabitTimerScreen.pctNow(r[0], r[1]) + " %", cx, y, PARCH, false);
		y += 16;
		ui.button(g, cx - 104, y, 100, "Done", true, HabitTimerScreen::stop, "Stops the timer; the time counts.");
		ui.button(g, cx + 4, y, 100, "Cancel", true, HabitTimerScreen::cancel, "Stops the timer without counting anything.");
		return y + 24;
	}

	/** a run or a flow is going: the clock, what's next, and the stop button */
	static int timerRunning(VowbookScreen s, Gfx g, Ledger L, int x, int y, int w, net.vowkeeper.core.Config rc) {
		Ui ui = s.ui;
		Ledger.Pomo p = L.pomo;
		boolean fl = Pomodoro.flow(p);
		boolean work = Pomodoro.working(p);
		long now = ClientState.now();
		long left = Math.max(0, p.phaseEnd - now), total = Math.max(1, p.phaseEnd - p.phaseStart);
		String head = work ? "SESSION " + (p.done + 1) + (fl ? "" : " OF " + p.planned) : "long".equals(p.phase) ? "LONG BREAK" : "SHORT BREAK";
		y = s.heading(g, (fl ? "TASK FLOW: " : "POTATO TIMER: ") + head, x, y, w);
		int cx = x + w / 2;
		g.item(fl ? "vowkeeper:flow_glass" : "vowkeeper:potato_timer", cx - 86f, y + 6f, 28);
		g.textScaledCentered(Pomodoro.clock(left), cx + 6, y + 4, 4f, work ? GOLD : BLUE, true);
		y += 44;
		g.bar(x + 30, y, w - 60, 8, 1 - left / (double) total, work ? GREEN : BLUE, 0xFF20242A);
		y += 14;
		int px = cx - (p.planned * 12 - 4) / 2;
		for (int i = 0; i < p.planned; i++) g.rect(px + i * 12, y, 8, 8, i < p.done ? GREEN : i == p.done && work ? GOLD : 0xFF3A3028);
		ui.tip(px, y - 2, p.planned * 12, 12, p.done + " of " + p.planned + " sessions done",
			fl ? "A flow adds a session whenever tasks are left when the planned ones are used up." : "");
		y += 14;
		int each = fl ? Pomodoro.flowReward(rc, p.workMin) : Pomodoro.reward(rc, p.workMin);
		String nextLine;
		if (work) {
			boolean lng = (p.done + 1) % Pomodoro.LONG_EVERY == 0;
			nextLine = !fl && p.done + 1 >= p.planned ? "Last session: then the run is complete."
				: "Then: +" + each + " Favor and a " + (lng ? p.longMin + "-minute long break." : p.shortMin + "-minute break.");
		} else nextLine = "Then: session " + (p.done + 1) + (fl ? "" : " of " + p.planned) + " starts by itself" + (p.lock ? " and the game locks." : ".");
		g.textCentered(g.fit(nextLine, w), cx, y, PARCH, false);
		y += 12;
		String endAt = Reminders.clock(System.currentTimeMillis() + Pomodoro.remaining(p, now));
		g.textCentered(g.fit(fl ? "Planned end: about " + endAt + " (later if tasks take longer, sooner if you finish them early)" : "The run is finished at about " + endAt + ".", w), cx, y, PARCH, false);
		s.ui.tip(x, y - 1, w, 11, "When you'll be done", "The rest of this " + (work ? "session" : "break") + ", plus the sessions and breaks still planned.",
			fl ? "A flow ends as soon as its last task is finished, and adds sessions while tasks are left." : "");
		y += 12;
		g.textCentered(p.lock ? "Lock is on: during sessions you can't play." : "Lock is off: you can play during sessions.", cx, y, DIM, false);
		y += 16;
		if (fl) {
			Ledger.FlowTask cur = ClientState.flowCurrent();
			y = s.heading(g, "YOUR FLOW", x, y, w);
			if (cur != null) {
				g.text(g.fit("Now: " + cur.title, w), x, y, GOLD, false);
				y += 11;
				y += g.wrapText("Tick it off in Super Productivity when it's done. The flow moves on by itself and rates your estimate.", x, y, w, DIM, false) + 4;
			}
			y = flowList(s, g, p, x, y, w, cur) + 6;
		}
		boolean confirm = System.currentTimeMillis() < s.confirmStopUntil;
		ui.button(g, cx - 70, y, 140, confirm ? "Click again to stop" : fl ? "Stop the flow" : "Stop the run", true, () -> {
			if (System.currentTimeMillis() < s.confirmStopUntil) {
				PotatoLockScreen.stoppedAt = System.currentTimeMillis();
				p.phase = null;
				ClientState.action("pomo_stop");
				s.confirmStopUntil = 0;
			} else s.confirmStopUntil = System.currentTimeMillis() + 5000;
		}, fl ? "Ends the Task Flow." : "Ends the whole run.", work ? "The session you're in pays nothing." : "Sessions you finished keep their rewards.", "Asks twice.");
		return y + 24;
	}

	/** the tasks of a flow with their state: finished (and how good the estimate was), current, or still to come */
	static int flowList(VowbookScreen s, Gfx g, Ledger.Pomo p, int x, int y, int w, Ledger.FlowTask cur) {
		int n = 0;
		for (Ledger.FlowTask q : p.queue) {
			n++;
			boolean isCur = q == cur;
			boolean spDone = !q.done && ClientState.spDone(q.id);
			String right;
			int col;
			String tip;
			if ("spot".equals(q.rating)) { right = "spot on  +" + q.bonus; col = GREEN; tip = "Took " + q.actual + " min of focus, planned " + q.est + " min. Spot on: +" + q.bonus + " Favor."; }
			else if ("close".equals(q.rating)) { right = "close  +" + q.bonus; col = GOLD; tip = "Took " + q.actual + " min of focus, planned " + q.est + " min. Close: +" + q.bonus + " Favor."; }
			else if ("off".equals(q.rating)) { right = q.actual + " of " + q.est + " min"; col = DIM; tip = "Took " + q.actual + " min of focus, planned " + q.est + " min. No bonus, and it costs nothing."; }
			else if ("early".equals(q.rating)) { right = "done early"; col = DIM; tip = "Finished before its turn, so its time can't be told apart. No estimate rating."; }
			else if ("gone".equals(q.rating)) { right = "gone"; col = FAINT; tip = "It isn't in Super Productivity any more."; }
			else if (spDone) { right = "done"; col = GREEN; tip = "Finished in Super Productivity. The rating comes in a moment."; }
			else if (isCur) { right = "now  -  " + q.est + " min"; col = GOLD; tip = "You're on this one. Planned: " + q.est + " min."; }
			else { right = q.est + " min"; col = DIM; tip = "Still to come. Planned: " + q.est + " min."; }
			boolean fin = q.done || spDone;
			int rw = g.width(right);
			if (isCur) g.rect(x, y - 1, w, 11, 0x40FFD86A);
			g.text(n + ".", x + 2, y, fin ? FAINT : PARCH, false);
			g.text(g.fit(q.title, w - rw - 28), x + 18, y, fin ? DIM : PARCH, false);
			g.textRight(right, x + w - 2, y, col, false);
			s.ui.tip(x, y - 1, w, 11, q.title, tip);
			y += 12;
		}
		return y;
	}

	/** the plain Potato Timer: sessions with breaks */
	static int potatoSetup(VowbookScreen s, Gfx g, Ledger L, int x, int y, int w, net.vowkeeper.core.Config rc) {
		Ui ui = s.ui;
		View v = ClientState.view;
		y = s.heading(g, "POTATO TIMER", x, y, w);
		g.item("vowkeeper:potato_timer", x, y, 16);
		y += g.wrapText("Work in focused sessions with breaks in between (a pomodoro timer; Minecraft has no tomatoes). "
			+ "Every finished session pays Favor the moment its break starts.", x + 20, y, w - 20, DIM, false) + 6;
		y = timerSteppers(s, g, x, y, w);
		y = stepper(s, g, x, y, w, "Sessions planned", "How many sessions this run has.", String.valueOf(s.pPlanned), s.pPlanned > 1, s.pPlanned < 12, () -> s.pPlanned--, () -> s.pPlanned++);
		y = lockOption(s, g, x, y, w);
		int each = Pomodoro.reward(rc, s.pWork);
		int totalMin = s.pPlanned * s.pWork;
		String sum = s.pPlanned + " x " + s.pWork + " min of focus, " + Days.span((totalMin + breakMinutes(s, s.pPlanned)) * 60000L) + " in all. Pays +" + each + " Favor per session"
			+ (s.pPlanned >= Pomodoro.LONG_EVERY ? ", and a Loot Cache for finishing all " + s.pPlanned + "." : ".")
			+ (v != null && v.pomoLeftToday < s.pPlanned ? " (Only " + v.pomoLeftToday + " more can pay today.)" : "");
		y += g.wrapText(sum, x, y, w, PARCH, false) + 2;
		y += g.wrapText("Start now and you're finished at about " + Reminders.clock(System.currentTimeMillis() + (totalMin + breakMinutes(s, s.pPlanned)) * 60000L) + ".", x, y, w, GOLD, false) + 6;
		ui.button(g, x + w / 2 - 70, y, 140, "Start the run", true, () -> {
			// the server starts the run and answers within a moment; the lock only engages once it has (so a paused
			// singleplayer world can never miss the start)
			ClientState.action("pomo_start", s.pWork + ":" + s.pShort + ":" + s.pLong + ":" + s.pPlanned + ":" + (s.pLock ? 1 : 0), 0);
		}, "Starts session 1 now." + (s.pLock ? " The game locks until it ends." : ""));
		return y + 24;
	}

	static int timerSteppers(VowbookScreen s, Gfx g, int x, int y, int w) {
		y = stepper(s, g, x, y, w, "Session", "Minutes of focus per session.", s.pWork + " min", s.pWork > 10, s.pWork < 90, () -> s.pWork -= 5, () -> s.pWork += 5);
		y = stepper(s, g, x, y, w, "Short break", "Minutes of break after a session.", s.pShort + " min", s.pShort > 1, s.pShort < 30, () -> s.pShort--, () -> s.pShort++);
		y = stepper(s, g, x, y, w, "Long break", "Minutes of break after every 4th session.", s.pLong + " min", s.pLong > 5, s.pLong < 60, () -> s.pLong -= 5, () -> s.pLong += 5);
		return y;
	}

	static int lockOption(VowbookScreen s, Gfx g, int x, int y, int w) {
		return option(s, g, x, y, w, "Lock me out during sessions",
			"While a session runs, a lock screen covers the game and a singleplayer world is paused (on a server the world keeps running, so stand somewhere safe). "
				+ "Breaks are free. This can only be chosen now, not once it runs.", s.pLock ? "On" : "Off", () -> s.pLock = !s.pLock);
	}

	/** minutes of breaks between this many sessions */
	static int breakMinutes(VowbookScreen s, int sessions) {
		int breaks = 0;
		for (int i = 1; i < sessions; i++) breaks += i % Pomodoro.LONG_EVERY == 0 ? s.pLong : s.pShort;
		return breaks;
	}

	/** a task's estimate for a flow in minutes (rounded up to 5): SP's, else the player's own; 0 = none yet */
	static int flowEstimate(View.Row r, Ledger L) {
		if (r.est > 0) return Pomodoro.roundUp((r.est + 59999) / 60000);
		Integer mine = VowbookScreen.flowEst.get(r.id);
		if (mine == null) mine = L.est.get(r.id);
		return mine == null || mine <= 0 ? 0 : Pomodoro.roundUp(mine);
	}

	/** Task Flow: line up tasks, estimate the ones without an estimate, see how they fit into sessions, start */
	static int flowSetup(VowbookScreen s, Gfx g, Ledger L, int x, int y, int w, net.vowkeeper.core.Config rc) {
		Ui ui = s.ui;
		View v = ClientState.view;
		List<String> ids = VowbookScreen.flowIds;
		y = s.heading(g, "TASK FLOW", x, y, w);
		g.item("vowkeeper:flow_glass", x, y, 16);
		y += g.wrapText("Line up tasks and do them one after another. Their estimates are fitted into timer sessions. "
			+ "Tick each task off in Super Productivity when it's done: the flow moves on by itself and tells you how good your estimate was.",
			x + 20, y, w - 20, DIM, false) + 6;

		java.util.Map<String, View.Row> open = new java.util.LinkedHashMap<>();
		if (v != null) for (View.Row r : v.rows) if (!r.done && !"note".equals(r.group) && !"done".equals(r.group)) open.put(r.id, r);
		if (v != null && v.spFetched > 0) ids.removeIf(id -> !open.containsKey(id)); // finished or gone in the meantime

		y = s.heading(g, "YOUR FLOW (" + ids.size() + ")", x, y, w);
		int total = 0;
		boolean missing = false;
		if (ids.isEmpty()) {
			y += g.wrapText("Nothing lined up yet. Click tasks under \"Add tasks\" in the order you want to do them.", x, y, w, FAINT, false) + 4;
		}
		for (int i = 0; i < ids.size(); i++) {
			View.Row r = open.get(ids.get(i));
			if (r == null) continue;
			int est = flowEstimate(r, L);
			if (est == 0) missing = true;
			y = flowPick(s, g, L, r, i, est, total, x, y, w);
			total += est;
		}
		y += 4;
		y = timerSteppers(s, g, x, y, w);
		y = lockOption(s, g, x, y, w);

		int sessions = Pomodoro.sessionsFor(total, s.pWork);
		boolean tooLong = sessions > Pomodoro.MAX_FLOW_SESSIONS;
		if (!ids.isEmpty()) {
			if (missing) {
				y += g.wrapText("Estimate every task first: how long will it take?", x, y, w, ORANGE, false) + 4;
			} else if (tooLong) {
				y += g.wrapText(total + " min would need " + sessions + " sessions. A flow has at most " + Pomodoro.MAX_FLOW_SESSIONS + ": take some tasks out.", x, y, w, RED, false) + 4;
			} else {
				int each = Pomodoro.flowReward(rc, s.pWork);
				String sum = ids.size() + (ids.size() == 1 ? " task, " : " tasks, ") + total + " min planned: fits into " + sessions + (sessions == 1 ? " session" : " sessions")
					+ " of " + s.pWork + " min, " + Days.span((sessions * s.pWork + breakMinutes(s, sessions)) * 60000L) + " in all with breaks. "
					+ "Pays +" + each + " Favor per session (a plain Potato Timer session pays +" + Pomodoro.reward(rc, s.pWork) + "), up to +" + rc.estBonus
					+ " for each good estimate, and +" + rc.flowFinish * ids.size() + " when all are finished"
					+ (total >= Pomodoro.FLOW_CACHE_MIN ? ", plus a Loot Cache." : ".")
					+ (v != null && v.pomoLeftToday < sessions ? " (Only " + v.pomoLeftToday + " more sessions can pay today.)" : "");
				y += g.wrapText(sum, x, y, w, PARCH, false) + 2;
				y += g.wrapText("Start now and you're finished at about " + Reminders.clock(System.currentTimeMillis() + (sessions * s.pWork + breakMinutes(s, sessions)) * 60000L)
					+ " (if your estimates hold).", x, y, w, GOLD, false) + 6;
			}
		}
		boolean can = !ids.isEmpty() && !missing && !tooLong;
		ui.button(g, x + w / 2 - 70, y, 140, "Start the flow", can, () -> {
			StringBuilder sb = new StringBuilder();
			sb.append(s.pWork).append(':').append(s.pShort).append(':').append(s.pLong).append(':').append(s.pLock ? 1 : 0).append('|');
			for (String id : ids) {
				View.Row r = open.get(id);
				if (r == null) continue;
				sb.append(id).append('=').append(flowEstimate(r, L)).append(',');
			}
			ClientState.action("flow_start", sb.toString(), 0);
			ids.clear();
		}, can ? "Starts session 1 with your first task." + (s.pLock ? " The game locks until the session ends." : "")
			: ids.isEmpty() ? "Line up at least one task first." : missing ? "Every task needs an estimate first." : "Too many sessions.");
		y += 24;

		y = s.heading(g, "ADD TASKS", x, y, w);
		int shown = 0;
		for (View.Row r : open.values()) {
			if (ids.contains(r.id)) continue;
			shown++;
			boolean full = ids.size() >= Pomodoro.MAX_FLOW_TASKS;
			boolean hov = ui.hover(x, y, w, 12);
			if (hov) g.rect(x, y, w, 12, 0x30FFFFFF);
			String right = r.est > 0 ? Pomodoro.roundUp((r.est + 59999) / 60000) + " min" : L.est.get(r.id) != null ? L.est.get(r.id) + " min (yours)" : "no estimate";
			int rw = g.width(right);
			g.text("+", x + 3, y + 2, full ? FAINT : GREEN, false);
			g.text(g.fit(shown(r), w - rw - 22), x + 14, y + 2, PARCH, false);
			g.textRight(right, x + w - 2, y + 2, r.est > 0 ? DIM : FAINT, false);
			ui.region(x, y, w, 12, () -> {
				if (ids.size() < Pomodoro.MAX_FLOW_TASKS) { ids.add(r.id); Sfx.play("click", 0.6f, 1.1f); } else Sfx.play("deny", 0.4f, 1f);
			}, null, r.title, full ? "A flow has at most " + Pomodoro.MAX_FLOW_TASKS + " tasks." : "Click to add it to the end of your flow.",
				r.est > 0 ? "Estimate from Super Productivity (rounded up to 5 minutes)." : "No estimate in Super Productivity: you'll estimate it here.");
			y += 12;
		}
		if (shown == 0) { g.text(open.isEmpty() ? "No open tasks." : "Every open task is in your flow.", x, y, FAINT, false); y += 12; }

		Ledger.Pomo p = L.pomo;
		if (p.queue != null && !p.queue.isEmpty()) {
			y += 6;
			y = s.heading(g, "YOUR LAST FLOW", x, y, w);
			y = flowList(s, g, p, x, y, w, null);
		}
		return y + 6;
	}

	/** one lined-up task: its place, its estimate (to set here when SP has none), and move / remove buttons */
	static int flowPick(VowbookScreen s, Gfx g, Ledger L, View.Row r, int i, int est, int before, int x, int y, int w) {
		Ui ui = s.ui;
		List<String> ids = VowbookScreen.flowIds;
		boolean own = r.est <= 0;
		int ctl = 3 * 16;
		g.rect(x, y, w, 15, 0x30000000);
		g.text((i + 1) + ".", x + 3, y + 4, GOLD, false);
		int right = x + w - ctl - 4;
		int estW = own ? 84 : g.width(est + " min") + 6;
		g.text(g.fit(shown(r), right - estW - (x + 20) - 4), x + 20, y + 4, PARCH, false);
		String where;
		if (est > 0) {
			int s1 = before / s.pWork + 1, s2 = (before + est - 1) / s.pWork + 1;
			where = s1 == s2 ? "Planned for session " + s1 + "." : "Planned for sessions " + s1 + " to " + s2 + ".";
		} else where = "Needs an estimate.";
		ui.tip(x, y, right - estW - x, 15, r.title, where, "Estimates are rounded up to 5 minutes.");
		if (own) {
			int ex = right - estW;
			ui.button(g, ex, y, 16, "-", est > 5, () -> VowbookScreen.flowEst.put(r.id, est - 5), "Your estimate", "5 minutes less.");
			g.textCentered(est > 0 ? est + " min" : "? min", ex + estW / 2, y + 4, est > 0 ? GOLD : ORANGE, false);
			ui.button(g, ex + estW - 16, y, 16, "+", est < 480, () -> VowbookScreen.flowEst.put(r.id, est + 5), "Your estimate", "5 minutes more.",
				"Kept in the Vowbook only; never written to Super Productivity.");
		} else {
			g.textRight(est + " min", right - 4, y + 4, DIM, false);
			ui.tip(right - estW, y, estW, 15, "Estimate from Super Productivity", "Rounded up to 5 minutes. Change it in Super Productivity.");
		}
		int bx = x + w - ctl;
		ui.button(g, bx, y, 15, "^", i > 0, () -> java.util.Collections.swap(ids, i, i - 1), "Do it earlier");
		ui.button(g, bx + 16, y, 15, "v", i < ids.size() - 1, () -> java.util.Collections.swap(ids, i, i + 1), "Do it later");
		ui.button(g, bx + 32, y, 15, "x", true, () -> ids.remove(r.id), "Take it out of the flow");
		y += 17;
		if (own && est == 0) {
			// no estimate anywhere: quick choices
			g.text("How long will it take?", x + 20, y + 3, ORANGE, false);
			int cx = x + 20 + g.width("How long will it take?") + 6;
			for (int m : new int[]{10, 15, 25, 45, 60, 90}) {
				if (cx + 26 > x + w) break;
				ui.button(g, cx, y, 24, String.valueOf(m), true, () -> VowbookScreen.flowEst.put(r.id, m), m + " minutes", "You can fine-tune with - and +.");
				cx += 26;
			}
			y += 17;
		}
		return y;
	}

	private static net.vowkeeper.core.Config cfgOf(View v) {
		net.vowkeeper.core.Config c = new net.vowkeeper.core.Config();
		if (v != null) { c.pomoReward = v.pomoReward; c.flowBonusPct = v.flowBonusPct; c.estBonus = v.estBonus; c.flowFinish = v.flowFinish; }
		return c;
	}

	/** a row with a value and - / + buttons; the description wraps in the space left of them */
	static int stepper(VowbookScreen s, Gfx g, int x, int y, int w, String label, String desc, String value, boolean canDec, boolean canInc, Runnable dec, Runnable inc) {
		int ctlW = 96;
		g.text(label, x, y, PARCH, false);
		int dy = y + 10;
		for (String l : g.wrap(desc, w - ctlW - 10)) { g.text(l, x, dy, DIM, false); dy += 10; }
		int bx = x + w - ctlW;
		s.ui.button(g, bx, y + 2, 18, "-", canDec, dec, label, desc);
		g.textCentered(value, bx + ctlW / 2, y + 5, GOLD, false);
		s.ui.button(g, bx + ctlW - 18, y + 2, 18, "+", canInc, inc, label, desc);
		return Math.max(dy, y + 20) + 4;
	}

	// ------------------------------------------------------------------ Loot

	static int loot(VowbookScreen s, Gfx g, Ledger L, int x, int y, int w) {
		Ui ui = s.ui;
		y = s.heading(g, "LOOT CACHES (" + L.picks.size() + ")", x, y, w);
		if (L.picks.isEmpty()) {
			g.text(g.fit("Keep vows to find Loot Caches. Hard and epic tasks always drop one.", w), x, y, DIM, false);
			y += 14;
		} else {
			int cell = 46, perRow = Math.max(1, w / (cell + 4));
			for (int i = 0; i < L.picks.size(); i++) {
				Ledger.Pick p = L.picks.get(i);
				int cx = x + (i % perRow) * (cell + 4), cy = y + (i / perRow) * (cell + 4);
				int col = Loot.rarityColor(p.rarity);
				boolean hov = ui.region(cx, cy, cell, cell, () -> s.cards.open(p), null, Loot.cap(p.rarity) + " Loot Cache", "From " + p.source, "Click to open and pick one of " + p.options.size());
				float bob = hov ? (float) Math.sin(System.currentTimeMillis() / 120.0) * 1.5f : 0;
				g.rect(cx, cy, cell, cell, hov ? 0xFF3A2C1C : 0xFF241C12);
				g.outline(cx, cy, cell, cell, col);
				g.grad(cx + 1, cy + 1, cx + cell - 1, cy + cell - 1, Gfx.withAlpha(col & 0xFFFFFF, 0), Gfx.withAlpha(col & 0xFFFFFF, 60));
				g.item(Loot.rarityIndex(p.rarity) >= 3 ? "minecraft:ender_chest" : "minecraft:chest", cx + cell / 2f - 10, cy + 6 + bob, 20);
				g.textCentered(g.fit(Loot.cap(p.rarity), cell - 4), cx + cell / 2, cy + cell - 12, col, false);
			}
			y += ((L.picks.size() + perRow - 1) / perRow) * (cell + 4) + 4;
		}

		y = s.heading(g, "ACTIVE BOONS (" + L.boons.size() + ")", x, y, w);
		if (L.boons.isEmpty()) { g.text("None right now. Boons come from Loot Caches, Bounties and Boon Draughts.", x, y, DIM, false); y += 14; }
		for (Ledger.Boon b : L.boons) {
			Loot.BoonDef d = Loot.boon(b.id);
			String label = d == null ? b.id : d.label();
			g.item(d == null ? "minecraft:potion" : d.icon(), x, y, 14);
			g.text(g.fit(label, 120), x + 18, y + 3, PARCH, false);
			g.bar(x + 140, y + 4, Math.max(40, w - 220), 6, b.left / Math.max(1, b.total), GREEN, 0xFF203020);
			g.textRight(Days.span((long) (b.left * 1000)) + " left", x + w, y + 3, DIM, false);
			ui.tip(x, y, w, 16, label, d == null ? "" : d.desc(), "Ticks down only while you play.");
			y += 17;
		}
		y += 2;

		y = s.heading(g, "TOKENS", x, y, w);
		y = token(s, g, x, y, w, "minecraft:shield", "Ward", L.wards, "Turns the Collector away once. While you hold one, nothing shows as at stake.");
		y = token(s, g, x, y, w, "minecraft:blaze_powder", "Streak Shield", L.shields, "Saves your daily streak or a missed habit day once.");
		y = token(s, g, x, y, w, "minecraft:recovery_compass", "Reroll", L.rerolls, "Re-deal the cards of one Loot Cache.");
		y += 4;

		y = s.heading(g, "PATRON" + (L.patron == null ? " (choose one)" : ": THE " + L.patron.toUpperCase(Locale.ROOT)), x, y, w);
		g.text(g.fit("Your Patron's loot and boons are three times as likely. You can change once a week.", w), x, y, DIM, false);
		y += 12;
		List<Loot.Patron> ps = VowbookScreen.patrons();
		int pw = (w - 3 * 4) / 4, ph = 58;
		long now = System.currentTimeMillis();
		boolean canChange = L.patron == null || now >= L.patronSet + 7 * Days.DAY;
		for (int i = 0; i < ps.size(); i++) {
			Loot.Patron p = ps.get(i);
			int cx = x + i * (pw + 4);
			boolean sel = p.id().equals(L.patron);
			boolean hov = ui.region(cx, y, pw, ph, canChange && !sel ? () -> ClientState.action("patron", p.id(), 0) : null, null,
				"The " + p.id(), p.blurb(), sel ? "Your Patron" : canChange ? "Click to choose" : "You can change in " + Days.span(L.patronSet + 7 * Days.DAY - now));
			g.rect(cx, y, pw, ph, sel ? 0xFF3A2E18 : hov ? 0xFF2E2418 : 0xFF1E1810);
			g.outline(cx, y, pw, ph, sel ? p.color() : 0xFF4A3A28);
			g.item(p.icon(), cx + pw / 2f - 9, y + 4f, 18);
			g.textCentered(g.fit("The " + p.id(), pw - 4), cx + pw / 2, y + 25, sel ? p.color() : PARCH, false);
			int ly = y + 36;
			for (String l : g.wrap(p.blurb(), pw - 6)) { if (ly > y + ph - 9) break; g.textScaled(l, cx + 3, ly, 0.75f, DIM, false); ly += 7; }
		}
		return y + ph + 6;
	}

	static int token(VowbookScreen s, Gfx g, int x, int y, int w, String icon, String label, int n, String desc) {
		g.item(icon, x, y, 14);
		g.text(label + "  x" + n, x + 18, y + 3, n > 0 ? PARCH : FAINT, false);
		g.text(g.fit(desc, w - 130), x + 120, y + 3, DIM, false);
		s.ui.tip(x, y, w, 16, label + " (" + n + ")", desc);
		return y + 16;
	}

	// ------------------------------------------------------------------ Progress

	static int progress(VowbookScreen s, Gfx g, Ledger L, int x, int y, int w) {
		Ui ui = s.ui;
		long lo = Grading.levelThreshold(L.level), hi = Grading.levelThreshold(L.level + 1);
		y = s.heading(g, "DILIGENCE", x, y, w);
		g.plateIcon("minecraft:experience_bottle", x + 12, y + 12, 12);
		g.textScaled("Level " + L.level, x + 30, y, 1.5f, PURPLE, true);
		g.text(Grading.levelTitle(L.level), x + 30, y + 15, PARCH, false);
		g.bar(x + 130, y + 4, w - 130, 8, (L.lifetime - lo) / (double) Math.max(1, hi - lo), PURPLE, 0xFF2A2030);
		g.text((L.lifetime - lo) + " / " + (hi - lo) + " to " + Grading.levelTitle(L.level + 1), x + 130, y + 15, DIM, false);
		ui.tip(x, y, w, 26, "Diligence level", "From lifetime Favor (" + L.lifetime + "). Level n needs 50 x n x (n+1).",
			"Each level: a Loot Cache (every 5th: rare). Unlocks Altar wares. Level 10: four cards per cache.");
		y += 30;

		y = s.heading(g, "STREAK", x, y, w);
		g.item(L.streak > 0 ? "minecraft:blaze_powder" : "minecraft:gunpowder", x, y, 14);
		g.text(L.streak + "-day streak   best " + L.bestStreak + "   Momentum " + (ClientState.view == null ? 0 : ClientState.view.momentum) + "/5", x + 18, y + 3, ORANGE, false);
		ui.tip(x, y, w, 16, "Streak and Momentum", "Streak: +5 % rewards per day (max +50 %). 7, 30 and 100 days give a Loot Cache.",
			"Momentum: each kept vow gives +2 % walk speed for 24 h (5 stacks; 3 while in Debt).");
		y += 20;

		Ledger.Trials T = L.trials;
		int done = 0;
		if (T != null) for (Ledger.Trial t : T.list) if (t.done) done++;
		y = s.heading(g, "WEEKLY TRIALS (" + done + "/3)", x, y, w);
		if (T == null) { g.text("Trials are posted after your first sync.", x, y, DIM, false); y += 14; }
		else {
			for (Ledger.Trial t : T.list) {
				g.item(t.done ? "minecraft:lime_dye" : "minecraft:paper", x, y, 14);
				g.text(g.fit(t.text, w / 2), x + 18, y + 3, t.done ? GREEN : PARCH, false);
				g.bar(x + w / 2 + 24, y + 4, w / 2 - 70, 6, t.progress / (double) Math.max(1, t.goal), t.done ? GREEN : BLUE, 0xFF1C2430);
				g.textRight(t.progress + "/" + t.goal, x + w, y + 3, DIM, false);
				ui.tip(x, y, w, 16, t.text, t.done ? "Complete: Uncommon Loot Cache earned" : "Reward: an Uncommon Loot Cache", "All three: a Rare Loot Cache. New trials every Monday.");
				y += 17;
			}
		}
		y += 2;

		List<Engine.Deed> deeds = VowbookScreen.deeds();
		y = s.heading(g, "DEEDS (" + L.deeds.size() + "/" + deeds.size() + ")", x, y, w);
		int cell = 26, perRow = Math.max(1, w / (cell + 4));
		for (int i = 0; i < deeds.size(); i++) {
			Engine.Deed d = deeds.get(i);
			int cx = x + (i % perRow) * (cell + 4) + cell / 2, cy = y + (i / perRow) * (cell + 4) + cell / 2;
			boolean got = L.deeds.containsKey(d.id());
			if (got) g.plateIcon(d.icon(), cx, cy, 12);
			else {
				g.plate(cx, cy, 12, 0xFF3A3028, 0xFF15110D);
				g.item(d.icon(), cx - 8f, cy - 8f, 16);
				g.plate(cx, cy, 11, 0xC0101010, 0xC0101010);
				g.textCentered("?", cx + 1, cy - 4, FAINT, false);
			}
			ui.tip(cx - cell / 2, cy - cell / 2, cell, cell, d.label() + (got ? "" : " (locked)"), d.desc(), "+" + d.favor() + " Favor",
				got ? "Unlocked " + Days.shortDate(L.deeds.get(d.id()), VowbookScreen.zone()) : "");
		}
		y += ((deeds.size() + perRow - 1) / perRow) * (cell + 4) + 4;

		y = s.heading(g, "STATS", x, y, w);
		Ledger.Stats st = L.stats;
		String[][] rows = {
			{"Vows kept", String.valueOf(st.done)}, {"Hard or epic", String.valueOf(st.hard)}, {"Epic", String.valueOf(st.epic)},
			{"A day early", String.valueOf(st.early)}, {"Bounties", String.valueOf(st.bounty)}, {"Habit days", String.valueOf(st.habits)},
			{"Caches opened", String.valueOf(st.caches)}, {"Legendary", String.valueOf(st.legendary)}, {"Redeemed late", String.valueOf(st.redeemed)},
			{"Missed", String.valueOf(st.missed)}, {"Best day", st.bestCombo + " vows"}, {"Items lost", String.valueOf(L.lostTotal)}};
		int colW = w / 3;
		for (int i = 0; i < rows.length; i++) {
			int cx = x + (i % 3) * colW, cy = y + (i / 3) * 11;
			g.text(rows[i][0], cx, cy, DIM, false);
			g.textRight(rows[i][1], cx + colW - 10, cy, PARCH, false);
		}
		return y + ((rows.length + 2) / 3) * 11 + 4;
	}

	// ------------------------------------------------------------------ the Vow Altar (shop)

	static int altar(VowbookScreen s, Gfx g, Ledger L, int x, int y, int w) {
		Ui ui = s.ui;
		g.text(g.fit("Spend Favor here. Wares unlock as your Diligence level rises.", w), x, y, DIM, false);
		y += 13;
		for (String cat : Shop.CATEGORIES) {
			y = s.heading(g, cat.toUpperCase(Locale.ROOT), x, y, w);
			for (Shop.Ware ware : VowbookScreen.wares()) {
				if (!ware.cat().equals(cat)) continue;
				boolean locked = ware.level() > L.level;
				boolean afford = L.favor >= ware.price();
				int rh = 20;
				g.rect(x, y, w, rh - 2, 0x18FFFFFF);
				g.item(ware.icon(), x + 2f, y + 1f, 16);
				if (ware.count() > 1) g.textScaled(String.valueOf(ware.count()), x + 12, y + 10, 0.7f, 0xFFFFFFFF, true);
				int btnW = 52;
				int priceX = x + w - btnW - 50;
				g.text(g.fit(ware.label(), 110), x + 22, y + 5, locked ? FAINT : PARCH, false);
				g.text(g.fit(ware.desc(), priceX - x - 140), x + 136, y + 5, DIM, false);
				g.item("minecraft:gold_nugget", priceX + 2f, y + 3f, 10);
				g.text(String.valueOf(ware.price()), priceX + 14, y + 5, afford ? GOLD : RED, false);
				if (locked) {
					g.textRight("Level " + ware.level(), x + w - 4, y + 5, PURPLE, false);
					ui.tip(x, y, w, rh, ware.label(), "Unlocks at Diligence level " + ware.level() + ".");
				} else {
					ui.button(g, x + w - btnW - 2, y + 2, btnW, "Buy", afford, () -> ClientState.action("buy", ware.id(), 0),
						ware.label(), ware.desc(), afford ? ware.price() + " Favor" : "You need " + (ware.price() - L.favor) + " more Favor");
				}
				y += rh;
			}
			y += 4;
		}
		return customWares(s, g, L, x, y, w);
	}

	/** wares the player added: any item, also from other mods */
	static int customWares(VowbookScreen s, Gfx g, Ledger L, int x, int y, int w) {
		Ui ui = s.ui;
		View v = ClientState.view;
		List<Shop.Custom> custom = v == null || v.customWares == null ? List.of() : v.customWares;
		boolean canEdit = v != null && v.canEditWares;
		if (custom.isEmpty() && !canEdit) return y;
		y = s.heading(g, "MODDED & CUSTOM (" + custom.size() + ")", x, y, w);
		ui.tip(x, y - 14, w, 12, "Modded & custom wares", "Items you added yourself: anything in the game, also from other mods.",
			canEdit ? "Add one below: hold it in your main hand, set an amount and a price." : "The world's owner chooses these.");
		for (Shop.Custom c : custom) {
			boolean afford = L.favor >= c.price;
			int rh = 20;
			g.rect(x, y, w, rh - 2, 0x18FFFFFF);
			g.item(c.item, x + 2f, y + 1f, 16);
			if (c.count > 1) g.textScaled(String.valueOf(c.count), x + 12, y + 10, 0.7f, 0xFFFFFFFF, true);
			int btnW = 52, rmW = canEdit ? 18 : 0;
			int priceX = x + w - btnW - 50 - rmW;
			String label = c.label == null ? c.item : c.label;
			g.text(g.fit(label, priceX - x - 28), x + 22, y + 5, PARCH, false);
			g.item("minecraft:gold_nugget", priceX + 2f, y + 3f, 10);
			g.text(String.valueOf(c.price), priceX + 14, y + 5, afford ? GOLD : RED, false);
			ui.button(g, x + w - btnW - 2 - rmW, y + 2, btnW, "Buy", afford, () -> ClientState.action("buy", Shop.CUSTOM_PREFIX + c.item, 0),
				c.count + " x " + label, c.item, afford ? c.price + " Favor" : "You need " + (c.price - L.favor) + " more Favor");
			if (canEdit) ui.button(g, x + w - 16, y + 2, 14, "x", true, () -> ClientState.action("ware_remove", c.item, 0), "Remove " + label + " from the Altar");
			y += rh;
		}
		if (!canEdit) return y + 4;

		// add the item in the player's main hand
		var player = Minecraft.getInstance().player;
		ItemStack held = player == null ? null : player.getMainHandItem();
		boolean has = held != null && !held.isEmpty();
		int bh = 50;
		g.rect(x, y + 2, w, bh, 0x206FB0FF);
		g.outline(x, y + 2, w, bh, 0xFF3A4A60);
		if (!has) {
			g.text("Add your own ware", x + 6, y + 7, BLUE, false);
			g.wrapText("Select any item in your hotbar (also from other mods), then open the Vowbook on this tab. You can then set an amount and a price for it here.",
				x + 6, y + 18, w - 12, DIM, false);
			return y + bh + 8;
		}
		int max = Math.max(1, held.getMaxStackSize());
		s.wareCount = Math.max(1, Math.min(max, s.wareCount));
		s.warePrice = Math.max(1, Math.min(100000, s.warePrice));
		String name = held.getHoverName().getString();
		g.item(held, x + 6, y + 6);
		g.text(g.fit("Sell at the Altar: " + name, w - 34), x + 28, y + 10, PARCH, false);
		int cy = y + 28;
		int cx = x + 6;
		g.text("Amount", cx, cy + 3, DIM, false);
		cx += g.width("Amount") + 4;
		cx += ui.button(g, cx, cy, 14, "-", s.wareCount > 1, () -> s.wareCount--) + 2;
		g.textCentered(String.valueOf(s.wareCount), cx + 9, cy + 3, PARCH, false);
		cx += 20;
		cx += ui.button(g, cx, cy, 14, "+", s.wareCount < max, () -> s.wareCount++) + 10;
		g.text("Price", cx, cy + 3, DIM, false);
		cx += g.width("Price") + 4;
		cx += ui.button(g, cx, cy, 22, "-10", s.warePrice > 10, () -> s.warePrice -= 10) + 2;
		cx += ui.button(g, cx, cy, 16, "-1", s.warePrice > 1, () -> s.warePrice--) + 2;
		g.textCentered(String.valueOf(s.warePrice), cx + 15, cy + 3, GOLD, false);
		cx += 32;
		cx += ui.button(g, cx, cy, 16, "+1", true, () -> s.warePrice++) + 2;
		cx += ui.button(g, cx, cy, 22, "+10", true, () -> s.warePrice += 10) + 2;
		ui.button(g, cx, cy, 26, "+100", true, () -> s.warePrice += 100);
		int addW = 54;
		ui.button(g, x + w - addW - 4, cy, addW, "Add", true, () -> ClientState.action("ware_add", s.warePrice + ":" + s.wareCount, 0),
			"Sell " + s.wareCount + " x " + name + " for " + s.warePrice + " Favor", "Adding the same item again changes its amount and price.");
		g.text(g.fit("For scale: an iron ingot is about 11 Favor, a diamond 120, a Totem of Undying 600.", w - 8), x + 6, y + bh + 6, FAINT, false);
		return y + bh + 20;
	}

	// ------------------------------------------------------------------ Ledger

	static int ledger(VowbookScreen s, Gfx g, Ledger L, int x, int y, int w) {
		Ui ui = s.ui;
		String tier = Grading.tier(L.debt);
		y = s.heading(g, "DEBT: " + L.debt + " (" + tier.toUpperCase(Locale.ROOT) + ")", x, y, w);
		g.bar(x, y, w, 6, Math.min(1, L.debt / 150.0), Hud.tierColor(L.debt), 0xFF201814);
		g.rect(x + w / 3, y, 1, 6, 0xFF8A6A3A);
		ui.tip(x, y - 2, w, 10, "Debt tiers", "Restless from 1, Unsettled from 50, Haunted from 150.");
		y += 9;
		y += g.wrapText(Grading.tierEffects(tier), x, y, w, PARCH, false) + 2;
		y += g.wrapText("Half of every reward pays off Debt. Debt untouched for 14 days fades 5 % a day.", x, y, w, DIM, false) + 6;

		y = s.heading(g, "THE COLLECTOR'S VAULT (" + L.vault.size() + ")", x, y, w);
		if (L.vault.isEmpty()) { g.text("Empty. Keep it that way.", x, y, DIM, false); y += 14; }
		long now = ClientState.now();
		for (Ledger.VaultEntry v : L.vault) {
			int rh = 26;
			g.rect(x, y, w, rh - 2, 0x30401010);
			int ix = x + 3;
			for (int i = 0; i < Math.min(4, v.names.size()); i++) { g.item(v.names.get(i), ix, y + 4f, 16); ix += 17; }
			int btnW = 80;
			int textX = x + 74;
			g.text(g.fit(String.join(", ", Gfx.itemLabels(v.labels, v.names)), x + w - btnW - 10 - textX), textX, y + 3, PARCH, false);
			long left = v.forfeit - now;
			g.text(g.fit("from " + (v.taskTitle == null ? "?" : v.taskTitle) + "  -  destroyed in " + Days.span(left), x + w - btnW - 10 - textX), textX, y + 13, left < 12 * Days.HOUR ? RED : DIM, false);
			ui.button(g, x + w - btnW - 2, y + 5, btnW, "Ransom " + v.ransom, L.favor >= v.ransom, () -> ClientState.action("ransom", v.id, 0),
				"Pay " + v.ransom + " Favor to get them back now", "Or finish the vow late: that returns them too (and refunds half the Debt).");
			y += rh;
		}
		y += 4;

		y = s.heading(g, "REST", x, y, w);
		int left = VowbookScreen.restLeft();
		boolean tomorrowRest = ClientState.view != null && L.restDays.contains(ClientState.view.tomorrow);
		ui.buttonAuto(g, x, y, tomorrowRest ? "Tomorrow is a rest day" : "Make tomorrow a rest day (" + left + " left)", !tomorrowRest && left > 0,
			() -> ClientState.action("rest"), "Nothing is judged on a rest day, and your streak pauses.", "Two per month.");
		int vx = x + w / 2 + 10;
		String vac = L.vacation ? (System.currentTimeMillis() < L.vacationFrom ? "Vacation starts soon - cancel" : "End vacation") : "Start vacation (in 24 h)";
		ui.buttonAuto(g, vx, y, vac, true, () -> ClientState.action("vacation"), "Vacation: nothing is judged until you end it.", "It starts 24 hours after you ask, so it can't dodge a deadline.");
		y += 20;

		y = s.heading(g, "HISTORY", x, y, w);
		if (L.history.isEmpty()) { g.text("Nothing yet.", x, y, DIM, false); y += 12; }
		for (int i = L.history.size() - 1; i >= 0; i--) {
			Ledger.History hst = L.history.get(i);
			g.text(Days.shortDate(hst.ms, VowbookScreen.zone()), x, y, FAINT, false);
			String amt = (hst.favor != 0 ? (hst.favor > 0 ? "+" : "") + hst.favor + " F " : "") + (hst.debt != 0 ? (hst.debt > 0 ? "+" : "") + hst.debt + " D" : "");
			int aw = g.width(amt);
			g.textRight(amt, x + w, y, hst.debt > 0 ? RED : hst.favor > 0 ? GOLD : hst.favor < 0 ? ORANGE : DIM, false);
			g.text(g.fit(Gfx.t(hst.text) + ": " + Gfx.t(hst.title), w - 70 - aw), x + 62, y, PARCH, false);
			y += 11;
		}
		return y + 4;
	}

	// ------------------------------------------------------------------ Settings & Guide

	static int settings(VowbookScreen s, Gfx g, Ledger L, int x, int y, int w) {
		Ui ui = s.ui;
		ClientConfig cfg = ClientConfig.get();
		y = s.heading(g, "WHERE YOUR VOWS COME FROM", x, y, w);
		boolean ownList = ClientState.own();
		int half = (w - 6) / 2;
		ui.button(g, x, y, half, (ownList ? "" : "> ") + "Super Productivity", true, () -> { if (ClientState.own()) ClientState.action("source", "", 0); },
			"Super Productivity", "Your tasks and habits come from the Super Productivity desktop app (read-only).", "Manage them there; Vowkeeper rewards and punishes.");
		ui.button(g, x + half + 6, y, half, (ownList ? "> " : "") + "Vowkeeper's own list", true, () -> { if (!ClientState.own()) ClientState.action("source", "", 1); },
			"Vowkeeper's own list", "No other app needed: make vows (tasks, with subtasks) and routines (habits) here in the Vowbook, and tick them off here.",
			"Each list keeps its own vows; switching doesn't move or delete anything.");
		g.rect(ownList ? x + half + 6 : x, y + 15, half, 1, GOLD);
		y += 22;
		if (ownList) {
			y += g.wrapText("Vows come from your own list (Vows and Habits tabs: \"Make a vow\", \"Make a routine\"). A new vow settles a few minutes before it can be ticked off, and in the last day before its deadline it can't be deleted or moved later.", x, y, w, DIM, false) + 6;
		}
		if (!ownList) {
		y = s.heading(g, "CONNECTION", x, y, w);
		boolean ok = SpClient.error == null && SpClient.lastOk > 0;
		g.rect(x, y + 2, 6, 6, ok ? GREEN : SpClient.error != null ? RED : ORANGE);
		String line = ok ? "Connected to Super Productivity, read " + Days.span(System.currentTimeMillis() - SpClient.lastOk) + " ago"
			: SpClient.error != null ? SpClient.error : "Connecting...";
		y += g.wrapText(line, x + 10, y, w - 10, ok ? GREEN : SpClient.error != null ? RED : PARCH, false) + 2;
		g.text(g.fit("Address: " + SpClient.url() + "   Token: " + SpClient.tokenSource, w), x, y, DIM, false);
		y += 13;
		int bx = x;
		bx += ui.buttonAuto(g, bx, y, "Paste token from clipboard", true, () -> {
			String clip = Minecraft.getInstance().keyboardHandler.getClipboard();
			String t = clip == null ? "" : clip.replaceAll("\\s+", "");
			if (t.length() < 8 || t.length() > 200) { Hud.toast("The clipboard doesn't hold a token. Copy it in SP first.", RED, "minecraft:barrier"); return; }
			TokenStore.set(t);
			ClientState.syncSoon();
			Hud.toast("Token saved. Reading Super Productivity...", GREEN, "minecraft:tripwire_hook");
		}, "In Super Productivity: Settings > Misc > Local REST API, copy the token, then click here.",
			"Usually not needed: Vowkeeper finds the token by itself on this PC.",
			"A pasted token is kept encrypted, for this computer only (" + TokenStore.device() + "), so a game folder synced between computers keeps each computer's own token and no other computer can read it.") + 4;
		if (!TokenStore.get().isEmpty()) bx += ui.buttonAuto(g, bx, y, "Forget pasted token", true, () -> { TokenStore.clear(); ClientState.syncSoon(); },
			"Go back to finding the token automatically", "Only on this computer; tokens pasted on other computers stay.") + 4;
		bx += ui.buttonAuto(g, bx, y, "Read now", true, ClientState::syncSoon, "Read Super Productivity right away") + 4;
		ui.buttonAuto(g, bx, y, "Run check", true, () -> VowkeeperClient.runCheck(r -> s.checkResult = r),
			"Answers the open questions about SP and saves vowkeeper-check.txt in your game folder (never prints task titles).");
		y += 18;
		}
		if (s.checkResult != null) { y += g.wrapText(s.checkResult, x, y, w, DIM, false) + 4; }

		y = s.heading(g, "LANGUAGE", x, y, w);
		String langValue = switch (cfg.language) { case "en" -> "English"; case "de" -> "Deutsch"; default -> "Auto (" + ("de".equals(net.vowkeeper.core.L10n.lang) ? "Deutsch" : "English") + ")"; };
		y = option(s, g, x, y, w, "Language", "Follows the game's language (Options > Language). Deutsch or English can be chosen here directly.", langValue,
			() -> { cfg.language = switch (cfg.language) { case "auto" -> "de"; case "de" -> "en"; default -> "auto"; }; cfg.save(); });
		y = s.heading(g, "LOOKS AND SOUNDS", x, y, w);
		y = option(s, g, x, y, w, "Quick reveals", "Rewards appear at their final frame instead of animating.", cfg.quickReveals ? "On" : "Off",
			() -> { cfg.quickReveals = !cfg.quickReveals; cfg.save(); });
		y = option(s, g, x, y, w, "Sound volume", "How loud Vowkeeper's sounds are (they use the game's sounds).", Math.round(cfg.volume * 100) + "%",
			() -> { cfg.volume = cfg.volume >= 1f ? 0f : Math.min(1f, Math.round(cfg.volume * 4 + 1) / 4f); cfg.save(); Sfx.play("coin", 0.8f, 1.2f); });
		y = option(s, g, x, y, w, "Particles", "Sparkles, coins and confetti in the Vowbook.", cfg.particles ? "On" : "Off",
			() -> { cfg.particles = !cfg.particles; cfg.save(); });
		y = option(s, g, x, y, w, "Screen effects", "Golden flashes on rewards, red edges on misses, and the colour draining while you're deep in Debt.", cfg.screenFx ? "On" : "Off",
			() -> { cfg.screenFx = !cfg.screenFx; cfg.save(); });
		String pos = switch (cfg.hudPosition) { case "top_right" -> "Top right"; case "hidden" -> "Hidden"; case "custom" -> "Custom"; default -> "Top left"; };
		y = option(s, g, x, y, w, "Status panel", "Where the Favor / Debt / deadline panel sits. Top right moves down when status effects are shown.", pos,
			() -> { cfg.hudPosition = switch (cfg.hudPosition) { case "top_left" -> "top_right"; case "top_right" -> "hidden"; default -> "top_left"; }; cfg.save(); });
		y = option(s, g, x, y, w, "Place it anywhere", "Put the status panel exactly where you want it on the screen.", "Move...",
			VowkeeperClient::openMover);
		y = s.heading(g, "SCHEDULED TASKS", x, y, w);
		y += g.wrapText("For tasks that have a time of day in Super Productivity (\"scheduled for 14:30\"). Only this PC knows about them; nothing is sent anywhere.", x, y, w, DIM, false) + 4;
		y = option(s, g, x, y, w, "Remind me", "A card at the top of the screen and a chime: a heads-up beforehand, and again when it's time.", cfg.remind ? "On" : "Off",
			() -> { cfg.remind = !cfg.remind; cfg.save(); });
		y = option(s, g, x, y, w, "Heads-up", "How long before the scheduled time the first reminder comes.", cfg.remindMinutes <= 0 ? "None" : cfg.remindMinutes + " min before",
			() -> { cfg.remindMinutes = switch (cfg.remindMinutes) { case 0 -> 5; case 5 -> 10; case 10 -> 15; case 15 -> 30; default -> 0; }; cfg.save(); });
		y = option(s, g, x, y, w, "Pause the game when it's time",
			"When a task is scheduled for right now, the game pauses with a short \"It's time\" notice (this is the one thing Vowkeeper opens by itself). "
				+ "Only in singleplayer, where pausing is safe; on a server you only get the card. While a timer lock or a break screen is up, the notice appears on that screen instead.",
			cfg.remindPause ? "On" : "Off", () -> { cfg.remindPause = !cfg.remindPause; cfg.save(); });
		y = option(s, g, x, y, w, "Pause while timing a habit",
			"Timing a habit (\"proportional\" in its name) pauses the game, so nothing happens while you're away. Resuming the game stops the timer and counts the time. "
				+ "Off, or on a server: the game keeps running and you stop the timer with the Potato Timer.",
			cfg.habitPause ? "On" : "Off", () -> { cfg.habitPause = !cfg.habitPause; cfg.save(); });
		y = option(s, g, x, y, w, "Ask how long I'll play",
			"When you join a world, a small question asks how long you want to play. The status panel counts down, you're told 5 minutes before the end and when time is up. "
				+ "Leave on time (at least half of it played) and you get a little Favor, once a day.",
			cfg.sessionAsk ? "On" : "Off", () -> { cfg.sessionAsk = !cfg.sessionAsk; cfg.save(); });
		if (cfg.sessionAsk) y = option(s, g, x, y, w, "Warn 5 minutes before the end", "A card and a chime when 5 minutes of your play time are left.",
			cfg.sessionWarn ? "On" : "Off", () -> { cfg.sessionWarn = !cfg.sessionWarn; cfg.save(); });
		y = option(s, g, x, y, w, "Show Kwezt status",
			"If you use the Kwezt app: a line above the hotbar with your Kwezt Favor, Debt, level, buffs and next quest, while Kwezt runs on this computer. "
				+ "Kwezt shop boons (diamonds, food, full health...) arrive in single-player worlds either way. Kwezt's numbers are separate from Vowkeeper's.",
			cfg.kweztHud ? "On" : "Off", () -> { cfg.kweztHud = !cfg.kweztHud; cfg.save(); });
		if (L != null) {
			View av = ClientState.view;
			String acc = VowbookScreen.access();
			y = option(s, g, x, y, w, "How Vowkeeper opens",
				"Relaxed: any way (K, /vow, the items, the altar). Slightly immersive: only the Vowbook, the Vow Altar and the Potato Timer open it (K and /vow don't). "
					+ "Fully immersive: each item opens only its own part: the Vowbook for vows, habits, rating, progress, ledger and settings; the Vow Altar for the shop and Loot Caches; the Potato Timer for all timers. "
					+ "\"/vow access relaxed\" always switches back.",
				acc.equals("full") ? "Fully immersive" : acc.equals("slight") ? "Slightly immersive" : "Relaxed", () -> {
					if (av == null || av.accessForced) return;
					String next = acc.equals("relaxed") ? "slight" : acc.equals("slight") ? "full" : "relaxed";
					av.access = next;
					L.prefs.access = next;
					ClientState.action("pref", "access", next.equals("slight") ? 1 : next.equals("full") ? 2 : 0);
				});
			y = s.heading(g, "GAMEPLAY", x, y, w);
			y = option(s, g, x, y, w, "Chat messages", "Extra lines in chat (misses and warnings always show).", L.prefs.chat ? "On" : "Off",
				() -> { L.prefs.chat = !L.prefs.chat; ClientState.action("pref", "chat", L.prefs.chat ? 1 : 0); });
			String pm = L.prefs.parentMode == null ? "ask" : L.prefs.parentMode;
			y = option(s, g, x, y, w, "Tasks with subtasks",
				"How a task with subtasks counts: only the main task (the subtasks are steps), each subtask on its own (the main task is the heading), or both. \"Ask\" asks once per task; you can change it by clicking the task's name.",
				pm.equals("steps") ? "Only the main task" : pm.equals("parts") ? "Each subtask" : pm.equals("both") ? "Both" : "Ask", () -> {
					String next = switch (pm) { case "ask" -> "steps"; case "steps" -> "parts"; case "parts" -> "both"; default -> "ask"; };
					L.prefs.parentMode = next;
					ClientState.action("pref", "parentMode", switch (next) { case "steps" -> 1; case "parts" -> 2; case "both" -> 3; default -> 0; });
				});
			y = s.heading(g, "TAKING BREAKS", x, y, w);
			y += g.wrapText("Small reminders while you play. Each is only a card at the top of the screen: press ["
				+ Hud.keyName(VowkeeperClient.BREAK_KEY) + "] when it suits you to take the break and earn Favor, ["
				+ Hud.keyName(VowkeeperClient.SKIP_KEY) + "] for not now, or let it fade. Ignoring one never costs anything.", x, y, w, DIM, false) + 4;
			y += g.wrapText("Each kind has its own clock and counts only time you're at the screen. Being away long enough counts as that break (2 minutes for the eyes, 4 for moving, 20 for a long break).", x, y, w, FAINT, false) + 4;
			View wv = ClientState.view;
			int[] wr = wv == null ? new int[]{15, 8, 3} : wv.wellReward;
			y = option(s, g, x, y, w, "Eye breaks", "Every 20 minutes at the screen: look at something far away for 20 seconds. Pays " + wr[2] + " Favor.", wellValue(2, L.well.eye),
				() -> { L.well.eye = !L.well.eye; ClientState.action("pref", "wellEye", L.well.eye ? 1 : 0); });
			y = option(s, g, x, y, w, "Get-up breaks", "Every 45 minutes at the screen: stand up, stretch and walk around for 2 minutes. Pays " + wr[1] + " Favor.", wellValue(1, L.well.move),
				() -> { L.well.move = !L.well.move; ClientState.action("pref", "wellMove", L.well.move ? 1 : 0); });
			y = option(s, g, x, y, w, "Long breaks", "Every 2 hours at the screen: step away for 10 minutes. Pays " + wr[0] + " Favor.", wellValue(0, L.well.rest),
				() -> { L.well.rest = !L.well.rest; ClientState.action("pref", "wellRest", L.well.rest ? 1 : 0); });
			y = s.heading(g, "HABIT CALLS", x, y, w);
			View hv = ClientState.view;
			int pct = hv == null ? 50 : hv.habitCallBonusPct, win = hv == null ? 60 : hv.habitCallWindowMin;
			y = option(s, g, x, y, w, "Habit calls", "Now and then a habit that's still open today is called (a toast and a line in the status panel). Do it within "
				+ win + " minutes for +" + pct + " % reward. If the time runs out the call just ends: nothing is lost beyond the bonus. Harder, neglected and frequent habits are called more often.",
				L.prefs.habitCalls ? "On" : "Off", () -> { L.prefs.habitCalls = !L.prefs.habitCalls; ClientState.action("pref", "habitCalls", L.prefs.habitCalls ? 1 : 0); });
			y += 2;
			ui.buttonAuto(g, x, y, "Preview a celebration", true, () -> ClientState.action("celebrate"), "Plays a sample 'vow kept' reveal (pays nothing).");
			boolean confirm = System.currentTimeMillis() < s.confirmResetUntil;
			ui.buttonAuto(g, x + w - 150, y, confirm ? "Click again to reset" : "Start fresh...", true, () -> {
				if (System.currentTimeMillis() < s.confirmResetUntil) { ClientState.action("reset"); s.confirmResetUntil = 0; }
				else s.confirmResetUntil = System.currentTimeMillis() + 5000;
			}, "Clears Favor, Debt, streaks, loot, boons, Patron, deeds and history.", "The Collector gives back everything it holds. Asks twice.");
			y += 22;
		}

		y = s.heading(g, "GUIDE", x, y, w);
		for (String[] sec : GUIDE) {
			g.text(sec[0], x, y, GOLD, false);
			y += 11;
			y += g.wrapText(sec[1], x, y, w, PARCH, false) + 5;
		}
		return y;
	}

	/** an option row: the description wraps in the space left of the button (lesson 8) */
	static int option(VowbookScreen s, Gfx g, int x, int y, int w, String label, String desc, String value, Runnable toggle) {
		int btnW = 70;
		g.text(label, x, y, PARCH, false);
		int dy = y + 10;
		for (String l : g.wrap(desc, w - btnW - 10)) { g.text(l, x, dy, DIM, false); dy += 10; }
		s.ui.button(g, x + w - btnW, y + 2, btnW, value, true, toggle, label, desc);
		return Math.max(dy, y + 20) + 4;
	}

	static final String[][] GUIDE = {
		{"What Vowkeeper does", "It reads your Super Productivity tasks and habits (it never changes them). Finish a task in SP and you earn Favor, Loot Caches and Boons here. Miss a graded deadline and you get Debt, and the Collector takes a share of the ores and ingots you carry."},
		{"Grades", "You always set the difficulty: tag tasks in SP with trivial, easy, medium, hard or epic, or click the stars on the Vows tab. A task without a difficulty is never paid or punished until you rate it: the Vowbook asks when you open it, for finished tasks, for tasks due within a day, and for tasks whose deadline passed (that miss waits for your answer). Reward = 10 x difficulty x time x priority; a miss costs 6 x the same. Only tasks with a real deadline can be missed (see Deadlines)."},
		{"Habits", "Brackets at the end of a habit's name in SP set its grade and how often: \"Meditate (medium)\" is daily, \"Gym (hard, 3/week)\" three times a week (Monday to Sunday), \"Call mom (2/month)\" twice a calendar month, \"Water plants (every 2 days)\" once in every 2-day stretch. Every time you do a habit it pays right away. Reaching a weekly or monthly goal pays an extra bonus the moment you reach it (bigger for several goals in a row). Daily habits cost Debt on a missed scheduled day; for the others, half the goal is safe and less costs Debt for each missing time, judged when the period ends. Un-logging a habit in SP the same day takes that day's Favor back."},
		{"Subtasks", "Subtasks are tasks too, also subtasks of subtasks. For each task with subtasks the Vowbook asks once how it counts: only the main task (the subtasks are just steps: never paid, punished or asked about; the main task pays when it's finished), each subtask on its own (each is rated and pays; the main task is just the heading), or both. Until you answer, its subtasks wait. Click a task's name to change the answer, as long as nothing of it has been paid. The Setup tab can give one answer for all (\"Tasks with subtasks\"). A subtask can have a deadline of its own, or the same deadline as its main task."},
		{"Lists and notes by tag", "Give a task the tag note or list in Super Productivity (also notes, lists) and Vowkeeper keeps it under \"Lists & notes\" without asking: no rewards, no penalties, no questions, for it and its subtasks. The tag names are in vowkeeper-server.json (noteTags). You can still mark single tasks with \"Decide\"."},
		{"Deadlines", "Planning and deadlines are separate. A task can only be missed when it has a real deadline: one set in Super Productivity's deadline field, or a planned date (due day, scheduled time) that you confirmed here. Everything else sits under \"No deadline\" and can't be missed. For a task you haven't decided about for 7 days, the Vowbook asks (up to 3 at a time): Does it need a deadline? Yes: its planned date becomes the deadline, or you promise to set one in SP within a day, 3 days or a week (+5 Favor if you do, 3 Debt if not). No: it needs no deadline, or it's a list or a note (kept, never paid, never asked about). You can change any answer with \"Decide\" on the Vows tab. Vowkeeper never writes to SP."},
		{"Potato Timer", "A pomodoro timer on the Timer tab (or use the Potato Timer item: a potato, redstone and a stick). Set the session, short break, long break and how many sessions you plan, then start the run. Every finished session pays Favor when its break starts; finishing a run of 4 or more adds a Loot Cache. With the lock on, sessions cover the game with a lock screen (singleplayer pauses). You can always stop the run."},
		{"Task Flow", "On the Timer tab, \"Task Flow\" (or use the Flow Glass item: 2 glass, 1 sand and 4 sticks). Line up open tasks in the order you want to do them. Each needs an estimate: the one from Super Productivity, or your own for tasks that have none (kept in the Vowbook, never written to SP). Estimates are rounded up to 5 minutes and fitted into sessions. While the flow runs, tick each task off in SP: the flow moves on and compares the focus time it took with your estimate. Spot on (within a fifth) pays a bonus, close (within 40 %) about half, anything else nothing; a wrong estimate never costs anything. A flow session pays a quarter more than a Potato Timer session, finishing every task pays again, and a flow of 90 minutes or more ends with a Loot Cache. If tasks are left when the planned sessions are used up, the flow adds sessions (16 at most). The task rewards themselves are paid as always."},
		{"Reminders", "A task with a time of day in Super Productivity gets a heads-up card 10 minutes before and another when it's time. When it's time, a singleplayer game also pauses with a short notice (Setup tab: Scheduled tasks; each part can be switched off). A reminder is never a deadline and costs nothing. During a locked timer session or a break the notice appears on that screen; the task your Task Flow is working on isn't announced. Timers keep running while the notice is up."},
		{"Taking breaks", "While you play, Vowkeeper reminds you to rest your eyes (after 20 minutes at the screen), to get up and move (after 45 minutes) and to take a real break (after 2 hours). Each kind has its own clock: taking, skipping or missing one never moves another. The clocks count only time you're really at the screen (the game window is in front and you used the mouse or keys in the last 90 seconds), and being away long enough counts as that break: 2 minutes for the eyes, 4 for moving, 20 for a long break. A reminder is a small card at the top of the screen that never interrupts the game. Take it when you're somewhere safe: the break screen pauses a singleplayer world, counts down, and then pays Favor (eyes 3, moving 8, long break 15). If two are due at once, the bigger comes first and the other right after. Each kind has its own switch on the Setup tab, which also shows how long until the next one. During a Potato Timer run no reminders come; the clocks keep counting and a due reminder comes after the run."},
		{"Timed habits", "A habit with \"proportional\" and its usual length in its bracket can be timed, e.g. \"Read (hard, 2/week, proportional 1h10m)\" in Super Productivity (also \"45m\", \"1:30\", \"2h\"); on your own list, edit a routine and set \"Timed\". Start the timer on the Potato Timer's \"Time a habit\" page, or with the small timer on the habit's row. In singleplayer the game pauses (Setup: \"Pause while timing a habit\"); resuming stops the timer. Otherwise the game keeps running and a right click on the Potato Timer stops it. The reward follows the time: half the usual length pays half, longer pays more, up to double. Under a quarter of the usual length doesn't count. Timed long enough, the habit counts as done for the day even if Super Productivity doesn't say so. While it's being timed, its payout waits; timing again the same day adds to it."},
		{"The Potato Timer", "One item for all timers. Right click: the Potato Timer (focus sessions with breaks), or stop a habit being timed. Left click: the Task Flow (several tasks in a row). Its Timer page also times habits. An old Flow Glass turns into a Potato Timer when you use it."},
		{"How Vowkeeper opens", "Setup tab, \"How Vowkeeper opens\". Relaxed: any way (K, /vow, the items, the altar). Slightly immersive: only the Vowbook, the Vow Altar and the Potato Timer open it. Fully immersive: each item opens only its own part: the Vowbook for vows, habits, rating questions, progress, the ledger and settings; the Vow Altar for the shop and Loot Caches; the Potato Timer for all timers. Rewards show wherever you open it. Lost an item? All three can be crafted. \"/vow access relaxed\" always switches back. A server can set it for everyone (accessMode in vowkeeper-server.json)."},
		{"Play time", "Setup tab, \"Ask how long I'll play\" (off by default). When you join a world it asks how long you want to play; the status line counts down, a chime comes 5 minutes before the end and when time is up. Leave on time (at least half of it played, at most 5 minutes over) for +6 Favor, once a day."},
		{"Kwezt", "Kwezt is a stand-alone app for your tasks and habits with its own Favor, Debt and shop. With its helper running (kwezt-games start) and the Minecraft bridge added (kwezt-games bridge add minecraft), boons you buy in Kwezt's shop under \"In your games\" arrive in your single-player world within a few seconds: a toast, a chime and the items in your inventory (or at your feet when it's full). Each boon is given once. A line above the hotbar shows Kwezt's numbers (Setup: \"Show Kwezt status\"). Nothing you do in Minecraft earns Kwezt Favor, and Vowkeeper's own Favor and shop stay separate. The files live in the kwezt folder next to your mods folder."},
		{"Your own wares", "In a singleplayer or LAN world you can sell any item at the Vow Altar, also items from other mods: select it in your hotbar, open the Altar tab, set an amount and a price, and click Add. The list is saved in config/vowkeeper-wares.json."},
		{"Bonuses", "Streak: +5 % per day. Combo: the 2nd to 5th task of a day pays x1.1 to x1.4 (+1 step on a perfect habit day). Early bird: x1.2 when done a day before the deadline. Bounty: x2 and a Boon. Fortune's day: x1.5 for one project. Every reward rolls 90-120 %, and 10 % are Lucky (x2)."},
		{"Debt and the Collector", "Restless (1+), Unsettled (50+) and Haunted (150+) bring hunger, fewer Loot Caches, a greyer world and, when Haunted, night raids and the Collector's Hound. Taken items wait in the vault for 72 hours: finish the task late or pay the ransom to get them back. Hiding valuables after the warning adds Debt. A Ward turns the Collector away once."},
		{"Fair play", "Deadlines that passed before you installed Vowkeeper never count. Raising a grade in the last 24 hours doesn't raise the penalty (a first grade always counts). When you rate a missed task late, the Collector judges what you carried when the deadline passed. The first sync after time away adds at most 150 Debt. Rest days (two a month) and vacations pause everything."},
		{"Rewards", "Rewards are revealed when you open the Vowbook, so you never miss one. Loot Caches let you pick one of three cards (four from level 10). Weekly trials, deeds and Diligence levels give more caches. Spend Favor at the Vow Altar."},
		{"Habit calls", "Now and then while you play (about every 45 minutes, at most 4 times a day), one habit that's still open today is called: a toast, a chime and a line in the status panel. Do it within 60 minutes and its reward is raised by 50 %. If the time runs out, the call simply ends: nothing is lost beyond the bonus, and nothing is punished. The pick is random, but harder habits, habits you've neglected and habits due often are called more often. No calls while a timer session runs. Setup tab: Habit calls. The numbers are in vowkeeper-server.json (habitCall...). Deed: On Call, 15 calls answered."},
		{"Your own list", "Setup tab, \"Where your vows come from\": Super Productivity, or Vowkeeper's own list. With the own list you make vows on the Vows tab (\"Make a vow\": name, difficulty, time it takes, a deadline or none, a reminder) and routines on the Habits tab (daily on chosen weekdays, a number of times per week or month, or every few days). Making one is a small ritual: hold the button to swear it. Tick vows and routines off in the Vowbook; every rule works as with Super Productivity. Fair play: a new vow settles 10 minutes before it can be ticked off, and in the last day before its deadline it can't be deleted or its deadline moved later. Click a vow's name to change it, add subtasks or delete it. Each list keeps its own vows; switching doesn't move or delete anything."},
		{"Language", "Setup tab, Language: Auto follows the game's language (Options > Language); English or Deutsch can also be chosen directly. Chat lines from Vowkeeper follow the same choice. Task and habit titles stay as you wrote them in Super Productivity, and so do the tags and the words in habit brackets (easy, hard, 3/week), so SP and all Vowkeeper mods keep understanding them."},
		{"Commands", "/vow opens the Vowbook. /vow sync reads SP now. /vow token <token> pastes a token. /vow check writes vowkeeper-check.txt. /vow celebrate previews a reveal. /vow status prints your numbers."},
	};
}
