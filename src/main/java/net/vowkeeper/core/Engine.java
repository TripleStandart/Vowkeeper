package net.vowkeeper.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The rule engine (the judge). Pure Java: no game calls. Everything that touches the world
 * (taking items, returning them, rolling loot with real items) goes through {@link Api}.
 * <pre>  Engine.process(ledger, snapshot, nowMs, api) -> events</pre>
 * A line-for-line port of Oathbound's engine.lua.
 */
public final class Engine {
	private Engine() {}

	public static final long HOUR = Days.HOUR, DAY = Days.DAY;

	public interface Api {
		double rng();
		/** The Collector takes {@code share} of every valuable stack. Returns a vault entry or null. */
		Ledger.VaultEntry take(double share, Snapshot.STask task);
		void giveBack(Ledger.VaultEntry v);
		Ledger.Pick roll(String rarity, String source, boolean boonsOnly);
		boolean online();
		Config cfg();
		/** valuables carried right now (item id -> count), recorded when an unrated task's deadline passes */
		default Map<String, Integer> carried() { return null; }
	}

	/** working context for one call of process() */
	static final class Ctx {
		Ledger L;
		Snapshot snap;
		long now;
		Api api;
		Config cfg;
		List<Event> events = new ArrayList<>();
		long debtBudget;
		String forTitle;
	}

	static void log(Ledger L, long now, String title, String text, int favor, int debt) {
		L.history.add(new Ledger.History(now, title, text, favor, debt));
		while (L.history.size() > 60) L.history.remove(0);
	}

	public static void log(Ledger L, long now, String title, String text, int favor) { log(L, now, title, text, favor, 0); }

	/** rest day or vacation: nothing is judged */
	public static boolean isProtected(Ledger L, String dayKey, long now) {
		if (dayKey != null && L.restDays.contains(dayKey)) return true;
		return L.vacation && now >= L.vacationFrom;
	}

	// ------------------------------------------------------------------ money

	static int addDebt(Ctx c, int amount) {
		int add = (int) Math.max(0, Math.min(amount, c.debtBudget));
		c.debtBudget -= add;
		c.L.debt += add;
		if (add > 0) c.L.lastDebtUp = c.now;
		if (Grading.tierIndex(c.L.debt) >= 2) c.L.seenUnsettled = true;
		return add;
	}

	/** Pays Favor; half of it (all of it in penance) goes toward Debt first. Returns {gain, paid}. */
	static int[] pay(Ctx c, int amount, boolean penance) {
		Ledger L = c.L;
		int cap = c.cfg.dailyFavorCap;
		if (cap > 0) {
			if (!c.snap.today.equals(L.favorDay)) { L.favorDay = c.snap.today; L.favorToday = 0; }
			amount = Math.max(0, Math.min(amount, cap - L.favorToday));
			L.favorToday += amount;
		}
		int paid = 0;
		if (L.debt > 0) paid = Math.min(L.debt, penance ? amount : amount / 2);
		boolean hadDebt = L.debt > 0;
		L.debt -= paid;
		int gain = amount - paid;
		L.favor += gain;
		L.lifetime += amount;
		if (hadDebt && L.debt == 0 && L.seenUnsettled) deed(c, "clean_slate");
		return new int[]{gain, paid};
	}

	// ------------------------------------------------------------------ loot

	static Ledger.Pick addPick(Ctx c, String rarity, String source, boolean boonsOnly) {
		Ledger.Pick pick = c.api.roll(rarity, source, boonsOnly);
		if (pick == null) return null;
		c.L.pickSeq++;
		pick.id = "p" + c.L.pickSeq + "_" + (int) Math.floor(c.api.rng() * 1e6);
		pick.forTitle = c.forTitle;
		c.L.picks.add(pick);
		if (rarity.equals("legendary")) { c.L.stats.legendary++; deed(c, "legendary"); }
		return pick;
	}

	/** add a pick outside of process() (Shrine purchases, Boon Draughts) */
	public static Ledger.Pick addPick(Ledger L, Api api, String rarity, String source, boolean boonsOnly) {
		Ctx c = new Ctx();
		c.L = L; c.api = api; c.cfg = api.cfg(); c.now = System.currentTimeMillis();
		c.snap = new Snapshot(); c.snap.today = "";
		return addPick(c, rarity, source, boonsOnly);
	}

	/** returns {rarity or null, "jackpot" or null} */
	static String[] rollCache(Ctx c, int grade) {
		Ledger L = c.L;
		String tier = Grading.tier(L.debt);
		String result = null;
		boolean jackpot = false;
		if (!tier.equals("Unsettled") && !tier.equals("Haunted")) {
			double chance = grade >= 4 ? 1.0 : grade == 3 ? 0.25 : grade == 2 ? 0.10 : 0.05;
			if (tier.equals("Restless") && grade < 4) chance *= 0.5;
			if (c.api.rng() < chance) {
				double r = c.api.rng();
				String rarity = r < 0.01 ? "legendary" : r < 0.08 ? "rare" : r < 0.30 ? "uncommon" : "common";
				int idx = Loot.rarityIndex(rarity);
				if (grade == 4 && idx < 2) { rarity = "uncommon"; idx = 2; }
				if (grade == 5 && idx < 3) { rarity = "rare"; idx = 3; }
				if (idx >= 3) L.cachesSinceRare = 0;
				else {
					L.cachesSinceRare++;
					if (L.cachesSinceRare >= 15) { rarity = "rare"; L.cachesSinceRare = 0; }
				}
				addPick(c, rarity, "Loot Cache", false);
				result = rarity;
			}
		}
		if (c.api.rng() < (grade == 5 ? 0.03 : 0.01)) {
			addPick(c, "legendary", "Jackpot", false);
			result = "legendary";
			jackpot = true;
		}
		return new String[]{result, jackpot ? "jackpot" : null};
	}

	// ------------------------------------------------------------------ deeds (achievements)

	public record Deed(String id, String label, String desc, int favor, String icon) {}

	public static final List<Deed> DEEDS = List.of(
		new Deed("first_oath", "First Vow Kept", "Finish your first task", 25, "minecraft:writable_book"),
		new Deed("ten", "Ten Down", "Finish 10 tasks", 40, "minecraft:iron_ingot"),
		new Deed("hundred", "Centurion", "Finish 100 tasks", 150, "minecraft:netherite_ingot"),
		new Deed("epic", "Epic Deed", "Finish an epic task", 60, "minecraft:dragon_breath"),
		new Deed("streak7", "Week of Fire", "Reach a 7-day streak", 70, "minecraft:blaze_powder"),
		new Deed("streak30", "Month of Iron", "Reach a 30-day streak", 250, "minecraft:anvil"),
		new Deed("combo5", "Rampage", "Finish 5 tasks in one day", 50, "minecraft:tnt"),
		new Deed("early10", "Early Riser", "Finish 10 tasks a day or more early", 60, "minecraft:clock"),
		new Deed("bounty10", "Bounty Hunter", "Claim 10 daily Bounties", 80, "minecraft:crossbow"),
		new Deed("legendary", "Struck Gold", "Find a legendary Loot Cache", 50, "minecraft:gold_block"),
		new Deed("redeemed", "Better Late", "Finish a missed task and win its items back", 30, "minecraft:recovery_compass"),
		new Deed("clean_slate", "Clean Slate", "Pay off all Debt after being Unsettled", 100, "minecraft:milk_bucket"),
		new Deed("habit_week", "Creature of Habit", "Keep one habit 7 days in a row", 60, "minecraft:oak_sapling"),
		new Deed("trials", "Trial by Fire", "Complete all three weekly trials", 120, "minecraft:fire_charge"),
		new Deed("level5", "Diligent", "Reach Diligence level 5", 100, "minecraft:experience_bottle"),
		new Deed("level10", "Legend", "Reach Diligence level 10", 300, "minecraft:nether_star"),
		new Deed("planner", "Nothing Forgotten", "Keep 10 promises to give a task a date", 80, "minecraft:filled_map"),
		new Deed("rhythm", "In Rhythm", "Reach 4 weekly or monthly habit goals", 60, "minecraft:note_block"),
		new Deed("potato", "Couch Potato No More", "Finish 25 Potato Timer sessions", 60, "minecraft:baked_potato"),
		new Deed("flow", "In the Flow", "Finish 10 Task Flows", 60, "vowkeeper:flow_glass"),
		new Deed("oracle", "Oracle", "Estimate 15 tasks spot on in a Task Flow", 60, "minecraft:clock"),
		new Deed("on_call", "On Call", "Answer 15 habit calls in time", 60, "minecraft:bell"),
		new Deed("fresh_air", "Fresh Air", "Take 20 breaks when reminded", 60, "minecraft:spyglass")
	);

	public static Deed deedById(String id) {
		for (Deed d : DEEDS) if (d.id.equals(id)) return d;
		return null;
	}

	/** grant a deed outside process() (the Potato Timer); its event is added to {@code out} */
	public static void grantDeed(Ledger L, String id, long now, List<Event> out) {
		Ctx c = new Ctx();
		c.L = L; c.now = now;
		deed(c, id);
		out.addAll(c.events);
	}

	static void deed(Ctx c, String id) {
		Ledger L = c.L;
		if (L.deeds.containsKey(id)) return;
		Deed d = deedById(id);
		if (d == null) return;
		L.deeds.put(id, c.now);
		L.favor += d.favor;
		L.lifetime += d.favor;
		Event e = new Event("deed", "Deed unlocked: " + d.label + " (" + d.desc + "). +" + d.favor + " Favor.");
		e.deed = id; e.title = d.label; e.favor = d.favor;
		c.events.add(e);
		log(L, c.now, d.label, "Deed: " + d.label, d.favor, 0);
	}

	// ------------------------------------------------------------------ weekly trials

	public record TrialDef(String id, String text, int[] goals, String stat, boolean max) {}

	public static final List<TrialDef> TRIAL_POOL = List.of(
		new TrialDef("clear", "Finish %d tasks", new int[]{8, 10, 12}, "done", false),
		new TrialDef("hard", "Finish %d hard or epic tasks", new int[]{2, 3}, "hard", false),
		new TrialDef("habits", "Keep your habits on %d days", new int[]{4, 5}, "habitdays", false),
		new TrialDef("early", "Finish %d tasks a day early", new int[]{2, 3}, "early", false),
		new TrialDef("bounty", "Claim %d daily Bounties", new int[]{2, 3}, "bounty", false),
		new TrialDef("combo", "Finish %d tasks in one day", new int[]{3, 4}, "combo", true),
		new TrialDef("streak", "Reach a %d-day streak", new int[]{4, 6}, "streak", true)
	);

	static Ledger.Trials newTrials(Ctx c) {
		List<TrialDef> pool = new ArrayList<>(TRIAL_POOL);
		Ledger.Trials T = new Ledger.Trials();
		T.week = c.snap.week;
		for (int k = 0; k < 3; k++) {
			int i = (int) Math.floor(c.api.rng() * pool.size());
			if (i >= pool.size()) i = pool.size() - 1;
			TrialDef t = pool.remove(i);
			int gi = (int) Math.floor(c.api.rng() * t.goals.length);
			int goal = t.goals[Math.min(gi, t.goals.length - 1)];
			Ledger.Trial tr = new Ledger.Trial();
			tr.id = t.id; tr.stat = t.stat; tr.max = t.max; tr.goal = goal; tr.text = String.format(t.text, goal);
			T.list.add(tr);
		}
		return T;
	}

	static void trialBump(Ctx c, String stat, int value) {
		Ledger.Trials T = c.L.trials;
		if (T == null || !T.week.equals(c.snap.week)) return;
		for (Ledger.Trial t : T.list) {
			if (!t.stat.equals(stat) || t.done) continue;
			if (t.max) t.progress = Math.max(t.progress, value); else t.progress += value;
			if (t.progress >= t.goal) {
				t.progress = t.goal;
				t.done = true;
				addPick(c, "uncommon", "Weekly trial", false);
				Event e = new Event("trial", "Weekly trial complete: " + t.text + ". Uncommon Loot Cache earned.");
				e.title = t.text; e.rarity = "uncommon";
				c.events.add(e);
			}
		}
		if (!T.allDone && T.list.size() >= 3 && T.list.get(0).done && T.list.get(1).done && T.list.get(2).done) {
			T.allDone = true;
			addPick(c, "rare", "All weekly trials", false);
			Event e = new Event("trial", "All three weekly trials complete! Rare Loot Cache earned.");
			e.title = "All three trials!"; e.rarity = "rare";
			c.events.add(e);
			deed(c, "trials");
		}
	}

	// ------------------------------------------------------------------ streak helpers

	static boolean creditDay(Ctx c, String day, String prevDay) {
		Ledger L = c.L;
		if (day.equals(L.streakDay)) return false;
		if (prevDay != null && prevDay.equals(L.streakDay)) L.streak++; else L.streak = 1;
		L.streakDay = day;
		if (L.streak > L.bestStreak) L.bestStreak = L.streak;
		if (L.streak == 7 || L.streak == 30 || L.streak == 100) {
			String rar = L.streak == 7 ? "uncommon" : L.streak == 30 ? "rare" : "legendary";
			addPick(c, rar, L.streak + "-day streak", false);
			Event e = new Event("milestone", L.streak + "-day streak! " + Loot.cap(rar) + " Loot Cache earned.");
			e.streak = L.streak; e.rarity = rar;
			c.events.add(e);
		}
		if (L.streak >= 7) deed(c, "streak7");
		if (L.streak >= 30) deed(c, "streak30");
		trialBump(c, "streak", L.streak);
		return true;
	}

	// ------------------------------------------------------------------ completing, redeeming, missing

	static void complete(Ctx c, Snapshot.STask t, Ledger.TaskRec r, int grade, int base, long doneAt) {
		Ledger L = c.L;
		Snapshot s = c.snap;
		int at = c.events.size(); // the reward goes before any deeds or trials it unlocks
		List<String> parts = new ArrayList<>();
		double mult = 1;
		c.forTitle = t.title;

		creditDay(c, s.today, s.yesterday);
		if (L.streak > 1) {
			double m = Grading.streakMult(L.streak);
			mult *= m;
			parts.add(String.format(java.util.Locale.ROOT, "Streak x%.2f", m));
		}

		if (!s.today.equals(L.comboDay)) { L.comboDay = s.today; L.combo = 0; }
		L.combo++;
		int step = L.combo + (s.perfectToday ? 1 : 0);
		double cm = Grading.comboMult(step);
		if (cm > 1) { mult *= cm; parts.add(String.format(java.util.Locale.ROOT, "Combo x%.1f", cm)); }
		if (L.combo > L.stats.bestCombo) L.stats.bestCombo = L.combo;
		if (L.combo >= 5) deed(c, "combo5");
		trialBump(c, "combo", L.combo);

		boolean early = t.deadline != null && doneAt <= t.deadline - DAY;
		if (early) {
			mult *= 1.2;
			parts.add("Early bird x1.2");
			L.stats.early++;
			if (L.stats.early >= 10) deed(c, "early10");
			trialBump(c, "early", 1);
		}

		boolean bounty = t.id.equals(L.bountyId) && s.today.equals(L.bountyDay);
		if (bounty) {
			mult *= 2;
			parts.add("Bounty x2");
			L.bountyId = null;
			L.stats.bounty++;
			if (L.stats.bounty >= 10) deed(c, "bounty10");
			trialBump(c, "bounty", 1);
		}

		if (L.fortuneProject != null && s.today.equals(L.fortuneDay) && L.fortuneProject.equals(t.project)) {
			mult *= 1.5;
			parts.add("Fortune x1.5");
		}

		mult = Math.min(mult, 3.0);
		double roll = 0.9 + c.api.rng() * 0.3;
		parts.add("Roll " + Grading.round(roll * 100) + "%");
		boolean lucky = c.api.rng() < (grade == 5 ? 0.15 : 0.10);
		int amount = (int) Math.max(1, Grading.round(base * mult * roll * (lucky ? 2 : 1)));

		boolean penance = bounty && Grading.tierIndex(L.debt) >= 2;
		int[] gp = pay(c, amount, penance);
		r.rewardAmt = gp[0];

		// momentum: up to 5 stacks, each lasting 24 h
		L.momentum.removeIf(m -> m <= c.now);
		if (L.momentum.size() >= 5) L.momentum.remove(0);
		L.momentum.add(c.now + DAY);

		String[] cache = rollCache(c, grade);
		if (bounty) addPick(c, "uncommon", "Bounty", true);

		L.stats.done++;
		if (grade >= 4) { L.stats.hard++; trialBump(c, "hard", 1); }
		if (grade == 5) { L.stats.epic++; deed(c, "epic"); }
		trialBump(c, "done", 1);
		deed(c, "first_oath");
		if (L.stats.done >= 10) deed(c, "ten");
		if (L.stats.done >= 100) deed(c, "hundred");

		Event e = new Event("done", "+" + amount + " Favor for " + t.title + (lucky ? " - Lucky find!" : "")
			+ (cache[0] != null ? " - " + cache[0] + " Loot Cache" : ""));
		e.task = t.id; e.title = t.title; e.favor = amount; e.grade = grade; e.base = base; e.bonuses = parts;
		e.roll = (int) Grading.round(roll * 100); e.lucky = lucky; e.cache = cache[0]; e.jackpot = cache[1] != null;
		e.debtPaid = gp[1]; e.streak = L.streak; e.bounty = bounty;
		c.events.add(at, e);
		log(L, c.now, t.title, "Kept", gp[0], -gp[1]);
	}

	static void redeem(Ctx c, Snapshot.STask t, Ledger.TaskRec r, int base) {
		Ledger L = c.L;
		int at = c.events.size();
		int amount = Math.max(1, base / 2);
		int[] gp = pay(c, amount, false);
		int refund = Math.min(L.debt, r.penalty / 2);
		L.debt -= refund;
		r.rewardAmt = gp[0];
		List<String> items = new ArrayList<>();
		if (r.vaultId != null) {
			for (int i = 0; i < L.vault.size(); i++) {
				Ledger.VaultEntry v = L.vault.get(i);
				if (v.id.equals(r.vaultId)) {
					c.api.giveBack(v);
					items = v.labels == null ? new ArrayList<>() : v.labels;
					L.vault.remove(i);
					break;
				}
			}
		}
		L.stats.redeemed++;
		Event e = new Event("redeem", "Late, but done: " + t.title + ". +" + amount + " Favor, " + refund + " Debt refunded."
			+ (items.isEmpty() ? "" : " The Collector returned " + String.join(", ", items) + "."));
		e.task = t.id; e.title = t.title; e.favor = amount; e.refund = refund; e.items = items;
		c.events.add(at, e);
		if (!items.isEmpty()) deed(c, "redeemed");
		log(L, c.now, t.title, "Redeemed late", gp[0], -(refund + gp[1]));
	}

	/** what the Collector would take from a recorded inventory (item id -> count) at this share */
	public static int expectedTake(Map<String, Integer> carried, double share) {
		if (share <= 0 || carried == null) return 0;
		int n = 0;
		for (int count : carried.values()) n += Math.min(count, Math.max(1, (int) Math.ceil(count * share)));
		return n;
	}

	static void miss(Ctx c, Snapshot.STask t, Ledger.TaskRec r, int grade, int penalty) { miss(c, t, r, grade, penalty, false, null); }

	/** @param noCollector settle without taking items (finished late before it was rated); @param at when it was missed */
	static void miss(Ctx c, Snapshot.STask t, Ledger.TaskRec r, int grade, int penalty, boolean noCollector, Long at) {
		Ledger L = c.L;
		r.missed = true;
		r.missMs = at != null ? at : c.now;
		r.penalty = penalty;
		String tierBefore = Grading.tier(L.debt);
		int added = addDebt(c, penalty);
		int hadStreak = L.streak;
		L.streak = 0;
		L.streakDay = null;
		L.stats.missed++;

		Event ev = new Event("miss", null);
		ev.task = t.id; ev.title = t.title; ev.debt = added; ev.grade = grade; ev.lostStreak = hadStreak;
		StringBuilder note = new StringBuilder();
		if (c.cfg.collector && c.api.online() && !noCollector) {
			if (L.wards > 0) {
				L.wards--;
				ev.warded = true;
				note.append(" Your Ward turned the Collector away.");
			} else {
				double share = c.cfg.share(grade);
				Ledger.VaultEntry v = c.api.take(share, t);
				if (v != null) {
					int hours = c.cfg.harsh ? 24 : c.cfg.vaultHours;
					v.forfeit = c.now + hours * HOUR;
					v.ransom = Math.max(5, 2 * penalty);
					L.vault.add(v);
					r.vaultId = v.id;
					ev.items = v.labels;
					ev.itemNames = v.names;
					ev.vault = v.id;
					note.append(" The Collector took ").append(String.join(", ", v.labels)).append(". ").append(hours).append(" h to win them back.");
				}
				// no dodging: what you hid since the warning turns into Debt
				int peak = r.stakePeak;
				int got = v == null ? 0 : v.count;
				if (peak > got) {
					int extra = addDebt(c, Math.min(penalty, (int) Math.ceil(1.5 * (peak - got))));
					if (extra > 0) {
						ev.debt += extra;
						ev.dodged = peak - got;
						note.append(" You hid ").append(peak - got).append(" items: +").append(extra).append(" Debt.");
					}
				}
			}
		}
		String tierAfter = Grading.tier(L.debt);
		if (!tierAfter.equals(tierBefore)) ev.newTier = tierAfter;
		ev.text = "Missed: " + t.title + ". +" + ev.debt + " Debt." + note + (ev.newTier != null ? " You are now " + ev.newTier + "." : "");
		c.events.add(ev);
		log(L, c.now, t.title, "Missed", 0, ev.debt);
	}

	// ------------------------------------------------------------------ tasks

	static void judgeTask(Ctx c, Snapshot.STask t) {
		Ledger L = c.L;
		Snapshot s = c.snap;
		Ledger.TaskRec r = L.tasks.get(t.id);
		if (r == null) {
			r = new Ledger.TaskRec();
			r.grade = t.grade; r.first = c.now;
			L.tasks.put(t.id, r);
			// finished before Vowkeeper ever saw this world: history, not a reward
			if (t.done && t.doneOn != null && t.doneOn < L.created) r.rewarded = true;
			// a subtask finished before subtasks counted (worlds from before 1.4.0): history too
			if (t.sub && t.done && (t.doneOn == null || t.doneOn < L.subsSince)) r.rewarded = true;
		}
		r.title = t.title;

		// a list or a note isn't a task: never paid, never punished, never asked about
		if (t.note) {
			r.plan = null; r.undatedSince = 0; r.snoozeUntil = 0; r.missPending = false; r.carried = null;
			L.awaiting.remove(t.id);
			return;
		}

		// a step of a task where only the main task counts: never paid, punished or asked about
		if (t.step) {
			r.plan = null; r.undatedSince = 0; r.snoozeUntil = 0; r.missPending = false; r.carried = null;
			L.awaiting.remove(t.id);
			return;
		}
		// its main task's way of counting isn't decided yet: wait (the Vowbook asks about the main task)
		if (t.waitParent) {
			L.awaiting.remove(t.id);
			L.askParent.remove(t.id); // asked about once the task above it is decided
			return;
		}
		// a task with subtasks: the Vowbook asks early how it counts (only the main task, each subtask, or both)
		if (!t.done) {
			if (t.kids > 0 && t.count == null) { if (!L.askParent.contains(t.id)) L.askParent.add(t.id); }
			else L.askParent.remove(t.id);
		}

		// has the player said whether this needs a deadline? (SP's own deadline field is an answer too)
		if (t.done || t.explicit || r.kind != null) {
			r.undatedSince = 0; r.snoozeUntil = 0;
		} else if (r.undatedSince == 0) {
			r.undatedSince = Math.max(r.first == 0 ? c.now : r.first, L.created);
		}
		// a promise to give it a deadline is kept the moment it gets a (new) date in SP, or is finished
		boolean dated = t.explicit || (t.planned != null && r.plan != null && t.planned > r.plan.set)
			|| (t.deadline != null && r.plan != null && t.deadline > r.plan.set);
		if (r.plan != null && (dated || t.done)) {
			if (!t.done && !t.explicit) {
				// the player said it needs a deadline, so the date they gave it counts as one
				r.kind = "deadline";
				r.boundAt = r.plan.set;
			}
			int amount = c.cfg.planReward;
			int at = c.events.size();
			int[] gp = pay(c, amount, false);
			L.stats.planned++;
			if (L.stats.planned >= 10) deed(c, "planner");
			Event e = new Event("plan-kept", "Promise kept: " + t.title + (t.done ? " is done" : " has a date now") + ". +" + amount + " Favor.");
			e.task = t.id; e.title = t.title; e.favor = amount; e.debtPaid = gp[1];
			c.events.add(at, e);
			log(L, c.now, t.title, "Given a date", gp[0], -gp[1]);
			r.plan = null;
		} else if (r.plan != null && !t.done && c.now > r.plan.until && c.cfg.punishments && !isProtected(L, s.today, c.now)) {
			int add = addDebt(c, c.cfg.planPenalty);
			Event e = new Event("plan-missed", "Promise broken: " + t.title + " still has no date in Super Productivity. +" + add
				+ " Debt. You'll be asked again in 3 days.");
			e.task = t.id; e.title = t.title; e.debt = add;
			c.events.add(e);
			log(L, c.now, t.title, "Still no date", 0, add);
			r.plan = null;
			r.snoozeUntil = c.now + 3 * DAY;
		}

		// grade lock: raising a grade in the last 24 h before the deadline doesn't raise the stakes (not for a first grade)
		int grade = t.grade;
		int pgrade = grade;
		if (t.deadline != null && r.grade > 0 && grade > r.grade && c.now > t.deadline - DAY) pgrade = r.grade;
		else r.grade = grade;
		double w = Grading.weight(grade, t.est, t.spent, t.prio);
		int base = Grading.baseReward(w);
		int penalty = t.deadline != null ? Grading.penalty(pgrade, Grading.weight(pgrade, t.est, t.spent, t.prio)) : 0;
		Long due = t.deadline != null ? t.deadline + t.grace : null;

		if (t.done) {
			if (r.rewarded) { L.awaiting.remove(t.id); L.askParent.remove(t.id); return; }
			// a finished task with subtasks: it pays unless it's just the heading for its subtasks
			if (t.kids > 0 && !r.missed && !r.missPending) {
				if (t.count == null) {
					if (!L.askParent.contains(t.id)) L.askParent.add(t.id);
					L.awaiting.remove(t.id);
					return;
				}
				L.askParent.remove(t.id);
				if (t.count.equals("parts")) {
					// just the heading for its subtasks: finished, nothing to pay, nothing to rate
					L.awaiting.remove(t.id);
					r.rewarded = true;
					r.rewardAmt = 0;
					return;
				}
			}
			// the difficulty is always the player's: no grade, no payout yet (the Vowbook asks)
			if (grade == 0) {
				if (!L.awaiting.contains(t.id)) L.awaiting.add(t.id);
				return;
			}
			L.awaiting.remove(t.id);
			r.rewarded = true;
			long doneOn = t.doneOn != null ? t.doneOn : c.now;
			if (r.missPending) {
				// the deadline passed before it was rated, and it's finished now: settle the miss, then the late finish
				r.missPending = false; r.carried = null;
				if (c.cfg.punishments) miss(c, t, r, grade, penalty, true, due);
			}
			if (r.missed) redeem(c, t, r, base); else complete(c, t, r, grade, base, doneOn);
			return;
		}

		if (!r.missPending) L.awaiting.remove(t.id);
		if (r.rewarded) {
			L.favor = Math.max(0, L.favor - r.rewardAmt);
			r.rewarded = false;
			Event e = new Event("reverse", t.title + " was un-ticked in Super Productivity: " + r.rewardAmt + " Favor taken back.");
			e.task = t.id; e.title = t.title; e.favor = -r.rewardAmt;
			c.events.add(e);
			log(L, c.now, t.title, "Un-ticked", -r.rewardAmt, 0);
			r.rewardAmt = 0;
		}

		if (!c.cfg.punishments) return;

		if (!r.missed && due != null && c.now > due && t.deadline > L.created && !isProtected(L, t.deadlineDay, c.now)) {
			if (pgrade == 0) {
				// missed, but nobody has said how hard it is: hold the penalty until the player rates it
				if (!r.missPending) {
					r.missPending = true;
					r.carried = c.api.carried();
					if (!L.awaiting.contains(t.id)) L.awaiting.add(t.id);
					Event e = new Event("miss-pending", "The deadline for " + t.title + " passed. It has no difficulty yet: open your Vowbook to rate it,"
						+ " and the miss is settled by your answer.");
					e.task = t.id; e.title = t.title;
					c.events.add(e);
				}
			} else if (r.missPending) {
				// rated now: the Collector judges what was carried when the deadline passed (hiding it since doesn't help)
				r.stakePeak = Math.max(r.stakePeak, expectedTake(r.carried, c.cfg.share(pgrade)));
				r.missPending = false; r.carried = null;
				L.awaiting.remove(t.id);
				miss(c, t, r, pgrade, penalty, false, due);
			} else {
				miss(c, t, r, pgrade, penalty);
			}
		} else if (r.missed && !isProtected(L, s.today, c.now)) {
			long days = (c.now - r.missMs) / DAY;
			while (r.linger < Math.min(days, 3)) {
				r.linger++;
				int add = addDebt(c, (int) Math.ceil(0.25 * r.penalty));
				if (add > 0) {
					Event e = new Event("linger", t.title + " is still open: +" + add + " Debt.");
					e.task = t.id; e.title = t.title; e.debt = add;
					c.events.add(e);
					log(L, c.now, t.title, "Still open", 0, add);
				}
			}
		}
	}

	// ------------------------------------------------------------------ habits

	static boolean scheduled(Snapshot.SHabit h, int dow) { return h.weekdays == null || h.weekdays[dow]; }

	// ------------------------------------------------------------------ weekly, monthly and every-N-days habits

	/** the period a day belongs to: {id, first day, last day} */
	public static String[] periodOf(Snapshot.SHabit h, String first, String day) {
		switch (h.period) {
			case "week" -> {
				String st = Days.weekKey(day);
				return new String[]{"w" + h.n + ":" + st, st, Days.addDays(st, 6)};
			}
			case "month" -> {
				String st = Days.monthStart(day);
				return new String[]{"m" + h.n + ":" + st, st, Days.monthEnd(day)};
			}
			default -> {
				int k = Math.max(2, h.every);
				int idx = Math.floorDiv(Days.daysBetween(first, day), k);
				String st = Days.addDays(first, idx * k);
				return new String[]{"d" + k + ":" + st, st, Days.addDays(st, k - 1)};
			}
		}
	}

	/** how a period is going */
	public record PeriodProgress(String id, String start, String finish, int done, int goal, int active) {}

	/** done days, the goal (smaller in a first or partly rested period), days in it */
	public static PeriodProgress periodProgress(Ledger L, Snapshot.SHabit h, String first, String day, long now) {
		String[] p = periodOf(h, first, day);
		String st = p[1], fin = p[2];
		String from = st.compareTo(first) < 0 ? first : st;
		int total = Days.daysBetween(st, fin) + 1, active = 0, done = 0;
		for (String d = from; d.compareTo(fin) <= 0; d = Days.addDays(d, 1)) {
			if (!isProtected(L, d, now)) active++;
			if (h.values.getOrDefault(d, 0.0) >= h.target) done++;
		}
		int goal = active > 0 ? Math.max(1, (int) Math.ceil(h.n * active / (double) total - 1e-9)) : 0;
		return new PeriodProgress(p[0], st, fin, done, goal, active);
	}

	/** bonus for reaching a period's goal (streak = goals in a row, counting this one) */
	public static int goalBonus(Snapshot.SHabit h, int goal, int streak) {
		double bonus = Math.min(0.5, 0.1 * Math.max(0, streak - 1));
		return (int) Math.max(1, Grading.round(Grading.baseReward(Grading.habitWeight(h.grade)) * goal * 0.5 * (1 + bonus)));
	}

	public static int goalPenaltyEach(Snapshot.SHabit h) {
		return Grading.penalty(Math.max(1, h.grade), Grading.habitWeight(h.grade));
	}

	static void judgePeriod(Ctx c, Snapshot.SHabit h, Ledger.HabitRec hr, PeriodProgress pr) {
		Ledger L = c.L;
		String label = Grading.periodText(h.period, h.n, h.every);
		if (pr.goal() == 0) return;
		if (pr.done() >= pr.goal()) {
			hr.streak++;
			int amount = goalBonus(h, pr.goal(), hr.streak);
			int at = c.events.size();
			int[] gp = pay(c, amount, false);
			L.stats.habitGoals++;
			if (L.stats.habitGoals >= 4) deed(c, "rhythm");
			Event e = new Event("habit-goal", "Habit goal reached: " + h.title + " (" + pr.done() + " of " + pr.goal() + ", " + label + "). +" + amount + " Favor bonus.");
			e.task = h.id; e.title = h.title; e.favor = amount; e.streak = hr.streak; e.done = pr.done(); e.goal = pr.goal(); e.period = label; e.debtPaid = gp[1];
			c.events.add(at, e);
			log(L, c.now, h.title, "Habit goal", gp[0], -gp[1]);
		} else if (pr.done() >= (pr.goal() + 1) / 2) {
			Event e = new Event("habit-partial", "Habit goal half-reached: " + h.title + " (" + pr.done() + " of " + pr.goal() + "). Streak paused, no penalty.");
			e.task = h.id; e.title = h.title;
			c.events.add(e);
		} else if (c.cfg.punishments) {
			if (L.shields > 0) {
				L.shields--;
				Event e = new Event("shield", "A Streak Shield absorbed a missed goal of " + h.title + ".");
				e.task = h.id; e.title = h.title;
				c.events.add(e);
			} else {
				hr.streak = 0;
				int add = addDebt(c, goalPenaltyEach(h) * (pr.goal() - pr.done()));
				Event e = new Event("habit-miss", "Habit goal missed: " + h.title + " (" + pr.done() + " of " + pr.goal() + ", " + label + "). +" + add + " Debt.");
				e.task = h.id; e.title = h.title; e.debt = add; e.period = label; e.day = pr.done() + " of " + pr.goal() + "  -  " + label;
				c.events.add(e);
				log(L, c.now, h.title, "Habit goal missed", 0, add);
			}
		}
	}

	static void judgePeriodic(Ctx c, Snapshot.SHabit h, Ledger.HabitRec hr, Set<String> keptDays) {
		Ledger L = c.L;
		Snapshot s = c.snap;
		double w = Grading.habitWeight(h.grade);
		// every day it's done pays like a daily habit, at once (today included)
		for (String day : withToday(s)) {
			if (day.compareTo(hr.first) < 0 || hr.judged.contains(day)) continue;
			boolean isToday = day.equals(s.today);
			if (timing(L, h) && (isToday || day.equals(L.habitTimer.day))) continue; // being timed right now: paid when the timer stops
			boolean kept = !isProtected(L, day, c.now) && h.values.getOrDefault(day, 0.0) >= h.target;
			if (isToday && !kept) continue; // today isn't over yet
			hr.judged.add(day);
			if (kept) {
				int base = Grading.baseReward(w);
				int[] tm = timedMult(c, h, hr, day);
				int amount = tm[0] > 0 ? (int) Math.max(1, Grading.round(base * tm[1] / 100.0)) : base;
				int core = amount;
				int call = isToday ? HabitCall.bonus(L, h.id, amount, day, c.now) : 0;
				amount += call;
				int[] gp = pay(c, amount, false);
				if (isToday) { hr.paidDay = day; hr.paidAmt = gp[0]; hr.paidStreak = false; hr.paidBase = base; hr.paidCore = core; }
				L.stats.habits++;
				keptDays.add(day);
				if (call > 0 && L.stats.callsAnswered >= 15) deed(c, "on_call");
				Event e = new Event("habit", "Habit done (" + day + "): " + h.title + ". +" + amount + " Favor." + (call > 0 ? " Answered its call: +" + call + "." : "")
					+ (tm[0] > 0 ? " Timed " + Grading.durationText(tm[0]) + ": " + tm[1] + " %." : ""));
				e.task = h.id; e.title = h.title; e.favor = amount; e.day = day; e.debtPaid = gp[1]; e.callBonus = call; e.timedMin = tm[0]; e.timedPct = tm[1];
				c.events.add(e);
				log(L, c.now, h.title, "Habit done", gp[0], -gp[1]);
			}
		}
		// then each finished period is judged once against its goal
		Set<String> seen = new HashSet<>();
		List<String> days = s.historyDays.isEmpty() ? s.pastDays : s.historyDays;
		for (String day : days) {
			if (day.compareTo(hr.first) < 0) continue;
			String[] p = periodOf(h, hr.first, day);
			if (seen.contains(p[0]) || p[2].compareTo(s.today) >= 0 || hr.periods.contains(p[0])) continue;
			seen.add(p[0]);
			hr.periods.add(p[0]);
			judgePeriod(c, h, hr, periodProgress(L, h, hr.first, day, c.now));
		}
		// the running period's goal pays its bonus the moment it's reached (no waiting for the period to end)
		if (s.today.compareTo(hr.first) >= 0) {
			PeriodProgress cur = periodProgress(L, h, hr.first, s.today, c.now);
			if (cur.goal() > 0 && cur.done() >= cur.goal() && !hr.periods.contains(cur.id())) {
				hr.periods.add(cur.id());
				judgePeriod(c, h, hr, cur);
			}
		}
		while (hr.periods.size() > 30) hr.periods.remove(0);
		if (hr.judged.size() > 40) hr.judged.retainAll(new HashSet<>(withToday(s)));
	}

	static List<String> withToday(Snapshot s) {
		List<String> days = new ArrayList<>(s.pastDays);
		days.add(s.today);
		return days;
	}

	/** a habit paid today and then un-logged in SP the same day: take today's payout back */
	static void unlogged(Ctx c, Snapshot.SHabit h, Ledger.HabitRec hr) {
		Snapshot s = c.snap;
		if (hr.paidDay == null) return;
		if (!hr.paidDay.equals(s.today)) { hr.paidDay = null; return; }
		if (h.values.getOrDefault(s.today, 0.0) >= h.target) return;
		Ledger L = c.L;
		L.favor = Math.max(0, L.favor - hr.paidAmt);
		HabitCall.reopen(L, h.id, c.now);
		if (hr.paidStreak && hr.streak > 0) hr.streak--;
		hr.judged.remove(s.today);
		L.stats.habits = Math.max(0, L.stats.habits - 1);
		Event e = new Event("reverse", h.title + " was un-logged in Super Productivity: " + hr.paidAmt + " Favor taken back.");
		e.task = h.id; e.title = h.title; e.favor = -hr.paidAmt;
		c.events.add(e);
		log(L, c.now, h.title, "Un-logged", -hr.paidAmt, 0);
		hr.paidDay = null;
	}

	// ------------------------------------------------------------------ timed habits ("proportional 1h10m")
	// A timed habit can be timed in the game (Potato Timer or Habits tab). Timed at least propMinPct (25 %) of its usual
	// length, the day counts as done, and the reward follows the time: half the time = half the reward, longer = more, up
	// to propMaxPct (200 %). Timed less than that, the timing is ignored (SP's own count still counts, at the normal reward).
	// While it's being timed, today's payout waits, so it can be paid at the right size when the timer stops.

	/** this habit is being timed right now */
	static boolean timing(Ledger L, Snapshot.SHabit h) {
		return L.habitTimer != null && h.id.equals(L.habitTimer.id);
	}

	/** {minutes timed that day, reward in percent}; {0, 100} when the timing doesn't count */
	static int[] timedMult(Ctx c, Snapshot.SHabit h, Ledger.HabitRec hr, String day) {
		if (h.propMin <= 0 || hr.timed == null) return new int[]{0, 100};
		Integer m = hr.timed.get(day);
		int minPct = c.cfg.propMinPct, maxPct = Math.max(100, c.cfg.propMaxPct);
		if (m == null || m * 100L < (long) h.propMin * Math.max(1, minPct)) return new int[]{0, 100};
		int pct = (int) Math.min(maxPct, Math.round(m * 100.0 / h.propMin));
		return new int[]{m, pct};
	}

	/** today was already paid, and has been timed (longer) since: pay the difference. Never takes anything back. */
	static void topUp(Ctx c, Snapshot.SHabit h, Ledger.HabitRec hr) {
		if (hr.paidDay == null || !hr.paidDay.equals(c.snap.today) || hr.paidBase <= 0 || timing(c.L, h)) return;
		int[] tm = timedMult(c, h, hr, c.snap.today);
		if (tm[0] <= 0) return;
		int want = (int) Math.max(1, Grading.round(hr.paidBase * tm[1] / 100.0));
		if (want <= hr.paidCore) return;
		int add = want - hr.paidCore;
		hr.paidCore = want;
		int[] gp = pay(c, add, false);
		hr.paidAmt += gp[0];
		Event e = new Event("habit-timed", h.title + " timed for " + Grading.durationText(tm[0]) + " (" + tm[1] + " %): +" + add + " Favor.");
		e.task = h.id; e.title = h.title; e.favor = add; e.day = c.snap.today; e.debtPaid = gp[1]; e.timedMin = tm[0]; e.timedPct = tm[1];
		c.events.add(e);
		log(c.L, c.now, h.title, "Habit timed", gp[0], -gp[1]);
	}

	/**
	 * Starts timing a timed habit. Returns null, or why not.
	 */
	public static String startTimer(Ledger L, Snapshot.SHabit h, String day, long now) {
		if (h == null) return "That habit is gone.";
		if (h.propMin <= 0) return "Only habits with \"proportional\" and a usual length in their name can be timed.";
		if (L.habitTimer != null) return "\"" + L.habitTimer.title + "\" is being timed already. Stop it first.";
		if (Pomodoro.active(L.pomo)) return "A Potato Timer run is going. Stop it first, or time the habit afterwards.";
		Ledger.HabitTimer t = new Ledger.HabitTimer();
		t.id = h.id; t.title = h.title; t.day = day; t.start = now; t.propMin = h.propMin;
		L.habitTimer = t;
		return null;
	}

	/**
	 * Stops the habit timer. Returns the minutes counted (0 when cancelled or shorter than a minute). The minutes are
	 * added to the day the timer was started on; the next judging pays them.
	 */
	public static int stopTimer(Ledger L, long now, boolean cancel) {
		Ledger.HabitTimer t = L.habitTimer;
		if (t == null) return 0;
		L.habitTimer = null;
		if (cancel) return 0;
		int min = (int) Math.min(24 * 60, Math.max(0, (now - t.start) / 60000L));
		if (min < 1) return 0;
		Ledger.HabitRec hr = L.habits.get(t.id);
		if (hr == null) { hr = new Ledger.HabitRec(); hr.first = t.day; L.habits.put(t.id, hr); }
		if (hr.timed == null) hr.timed = new java.util.HashMap<>();
		hr.timed.merge(t.day, min, Integer::sum);
		return min;
	}

	/**
	 * The player leaves the game. With a chosen play time, leaving on time (at least half of it played, at most 5 minutes
	 * over) pays a little Favor, once a day. Returns the event, or null.
	 */
	public static Event sessionLeave(Ledger L, long now, Config cfg, String today) {
		if (L.sessionMin <= 0 || L.sessionStart <= 0) return null;
		long played = now - L.sessionStart, meant = L.sessionMin * 60000L;
		L.sessionMin = 0;
		if (cfg.sessionReward <= 0 || today.equals(L.sessionPaidDay) || played < meant / 2 || played > meant + 5 * 60000L) return null;
		L.sessionPaidDay = today;
		int amount = cfg.sessionReward;
		int paid = L.debt > 0 ? Math.min(L.debt, amount / 2) : 0;
		L.debt -= paid;
		L.favor += amount - paid;
		L.lifetime += amount;
		log(L, now, "Play time kept", "Left on time", amount - paid, -paid);
		Event e = new Event("session", "Left on time: +" + amount + " Favor.");
		e.favor = amount;
		return e;
	}

	static void judgeHabits(Ctx c) {
		Ledger L = c.L;
		Snapshot s = c.snap;
		Set<String> keptDays = new HashSet<>();
		for (Snapshot.SHabit h : s.habits) {
			Ledger.HabitRec hr = L.habits.get(h.id);
			if (hr == null) {
				hr = new Ledger.HabitRec();
				hr.first = s.today;
				L.habits.put(h.id, hr);
			}
			hr.title = h.title;
			unlogged(c, h, hr);
			topUp(c, h, hr);
			if (hr.timed != null && hr.timed.size() > 16) hr.timed.keySet().removeIf(d -> d.compareTo(Days.addDays(s.today, -15)) < 0);
			if (h.period != null) { judgePeriodic(c, h, hr, keptDays); continue; }
			for (String day : withToday(s)) {
				if (day.compareTo(hr.first) < 0 || hr.judged.contains(day)) continue;
				boolean isToday = day.equals(s.today);
				if (timing(L, h) && (isToday || day.equals(L.habitTimer.day))) continue; // being timed right now: paid when the timer stops
				int dow = s.dow.get(day);
				double val = h.values.getOrDefault(day, 0.0);
				// today is paid the moment it's done; anything else about today waits until the day is over
				if (isToday && (val < h.target || !scheduled(h, dow) || isProtected(L, day, c.now))) continue;
				hr.judged.add(day);
				if (!scheduled(h, dow) || isProtected(L, day, c.now)) continue;
				double w = Grading.habitWeight(h.grade);
				if (val >= h.target) {
					hr.streak++;
					if (isToday) { hr.paidDay = day; hr.paidStreak = true; }
					double bonus = Math.min(0.5, 0.1 * Math.floor(hr.streak / 7.0));
					int base = (int) Math.max(1, Grading.round(Grading.baseReward(w) * (1 + bonus)));
					int[] tm = timedMult(c, h, hr, day);
					int amount = tm[0] > 0 ? (int) Math.max(1, Grading.round(base * tm[1] / 100.0)) : base;
					int core = amount;
					int call = isToday ? HabitCall.bonus(L, h.id, amount, day, c.now) : 0;
					amount += call;
					int[] gp = pay(c, amount, false);
					if (isToday) { hr.paidAmt = gp[0]; hr.paidBase = base; hr.paidCore = core; }
					L.stats.habits++;
					keptDays.add(day);
					if (hr.streak >= 7) deed(c, "habit_week");
					if (call > 0 && L.stats.callsAnswered >= 15) deed(c, "on_call");
					Event e = new Event("habit", "Habit kept (" + day + "): " + h.title + ". +" + amount + " Favor"
						+ (hr.streak >= 3 ? ", " + hr.streak + "-day habit streak" : "") + "." + (call > 0 ? " Answered its call: +" + call + "." : "")
						+ (tm[0] > 0 ? " Timed " + Grading.durationText(tm[0]) + ": " + tm[1] + " %." : ""));
					e.task = h.id; e.title = h.title; e.favor = amount; e.day = day; e.streak = hr.streak; e.debtPaid = gp[1]; e.callBonus = call;
					e.timedMin = tm[0]; e.timedPct = tm[1];
					c.events.add(e);
					log(L, c.now, h.title, "Habit kept", gp[0], -gp[1]);
				} else if (val >= h.target / 2) {
					Event e = new Event("habit-partial", "Habit half-kept (" + day + "): " + h.title + ". Streak paused, no penalty.");
					e.task = h.id; e.title = h.title; e.day = day;
					c.events.add(e);
				} else if (c.cfg.punishments) {
					if (L.shields > 0) {
						L.shields--;
						Event e = new Event("shield", "A Streak Shield absorbed a missed day of " + h.title + " (" + day + ").");
						e.task = h.id; e.title = h.title;
						c.events.add(e);
					} else {
						hr.streak = 0;
						int add = addDebt(c, Grading.penalty(Math.max(1, h.grade), w));
						Event e = new Event("habit-miss", "Habit missed (" + day + "): " + h.title + ". +" + add + " Debt.");
						e.task = h.id; e.title = h.title; e.debt = add; e.day = day;
						c.events.add(e);
						log(L, c.now, h.title, "Habit missed", 0, add);
					}
				}
			}
			// forget judgements older than the window
			if (hr.judged.size() > 40) hr.judged.retainAll(new HashSet<>(withToday(s)));
		}
		// habit days count toward the daily streak and trials (oldest first)
		for (int i = 0; i < s.pastDays.size(); i++) {
			String day = s.pastDays.get(i);
			if (keptDays.contains(day)) {
				creditDay(c, day, i > 0 ? s.pastDays.get(i - 1) : s.prevOf.get(day));
				trialBump(c, "habitdays", 1);
			}
		}
		// a habit done today lights today's streak right away
		if (keptDays.contains(s.today)) {
			creditDay(c, s.today, s.yesterday);
			trialBump(c, "habitdays", 1);
		}
	}

	// ------------------------------------------------------------------ the day turns

	static void onNewDay(Ctx c) {
		Ledger L = c.L;
		Snapshot s = c.snap;
		// streak check for yesterday
		if (L.streak > 0 && !s.today.equals(L.streakDay) && !s.yesterday.equals(L.streakDay)) {
			if (isProtected(L, s.yesterday, c.now)) {
				L.streakDay = s.yesterday; // rest days pause the streak
			} else if (L.shields > 0) {
				L.shields--;
				L.streakDay = s.yesterday;
				c.events.add(new Event("shield", "A Streak Shield saved your " + L.streak + "-day streak.").title("Streak saved"));
			} else {
				Event e = new Event("streak-lost", "Your " + L.streak + "-day streak went out. Finish a task today to light it again.");
				e.streak = L.streak;
				c.events.add(e);
				L.streak = 0;
				L.streakDay = null;
			}
		}

		// Debt older than 14 days fades 5 % a day
		if (L.debt > 0 && c.now - L.lastDebtUp > 14 * DAY && !s.today.equals(L.decayDay)) {
			L.decayDay = s.today;
			int before = L.debt;
			L.debt = (int) Math.floor(L.debt * 0.95);
			if (before != L.debt) log(L, c.now, "Debt fades", "Old Debt faded", 0, L.debt - before);
		}

		// weekly trials
		if (L.trials == null || !s.week.equals(L.trials.week)) {
			L.trials = newTrials(c);
			c.events.add(new Event("info", "New weekly trials are posted in your Vowbook (Progress)."));
		}

		// Fortune's day: once a week, one project is blessed for a day
		if (!s.week.equals(L.fortuneWeek)) {
			boolean last = s.dow.get(s.today) == 0; // Sunday: last chance this week
			if (last || c.api.rng() < 1.0 / 6) {
				List<Snapshot.STask> projects = new ArrayList<>();
				Set<String> seen = new HashSet<>();
				for (Snapshot.STask t : s.tasks) {
					if (!t.done && !t.note && t.project != null && seen.add(t.project)) projects.add(t);
				}
				if (!projects.isEmpty()) {
					int i = Math.min(projects.size() - 1, (int) Math.floor(c.api.rng() * projects.size()));
					Snapshot.STask pt = projects.get(i);
					L.fortuneProject = pt.project; L.fortuneDay = s.today; L.fortuneWeek = s.week;
					String nm = s.projectNames == null ? null : s.projectNames.get(pt.project);
					L.fortuneName = nm == null ? "a project" : nm;
					c.events.add(new Event("fortune", "Fortune's day! Tasks in " + L.fortuneName + " pay x1.5 today."));
				}
			}
		}
	}

	static void pickBounty(Ctx c) {
		Ledger L = c.L;
		Snapshot s = c.snap;
		if (s.today.equals(L.bountyDay)) return;
		Snapshot.STask best = null;
		double bestScore = Double.NEGATIVE_INFINITY;
		for (Snapshot.STask t : s.tasks) {
			if (t.done || t.note) continue;
			Ledger.TaskRec r = L.tasks.get(t.id);
			long age = r != null ? c.now - r.first : 0;
			double score;
			if (age >= 7 * DAY) score = 1e15 - r.first; // oldest untouched first
			else if (t.deadline != null) score = 1e12 - t.deadline;
			else score = 0;
			score += c.api.rng();
			if (best == null || score > bestScore) { best = t; bestScore = score; }
		}
		L.bountyDay = s.today;
		if (best != null) {
			L.bountyId = best.id; L.bountyTitle = best.title;
			Event e = new Event("bounty", "Today's Bounty: " + best.title + ". Finish it today for double Favor and a Boon.");
			e.task = best.id; e.title = best.title;
			c.events.add(e);
		} else {
			L.bountyId = null; L.bountyTitle = null;
		}
	}

	// ------------------------------------------------------------------ main entry

	public static List<Event> process(Ledger L, Snapshot snap, long now, Api api) {
		L.upgrade();
		Ctx c = new Ctx();
		c.L = L; c.snap = snap; c.now = now; c.api = api; c.cfg = api.cfg();
		c.debtBudget = snap.first ? c.cfg.reckoningDebtCap : Long.MAX_VALUE;

		if (L.subsSince == 0) L.subsSince = now; // subtasks finished before they counted are history
		if (L.created == 0) {
			// first contact: everything already finished or overdue is history
			L.created = now;
			for (Snapshot.STask t : snap.tasks) {
				Ledger.TaskRec r = new Ledger.TaskRec();
				r.grade = t.grade; r.first = now; r.rewarded = t.done; r.title = t.title;
				L.tasks.put(t.id, r);
			}
			for (Snapshot.SHabit h : snap.habits) {
				Ledger.HabitRec hr = new Ledger.HabitRec();
				hr.first = snap.today; hr.title = h.title;
				L.habits.put(h.id, hr);
			}
			L.lastToday = snap.today;
			L.trials = newTrials(c);
			pickBounty(c);
			int open = 0;
			for (Snapshot.STask t : snap.tasks) if (!t.done) open++;
			Event e = new Event("hello", "Vowkeeper is watching: " + open + " open tasks and " + snap.habits.size()
				+ " habits. Finish one in Super Productivity!");
			e.open = open; e.habits = snap.habits.size();
			c.events.add(e);
			return c.events;
		}

		if (!snap.today.equals(L.lastToday)) {
			onNewDay(c);
			L.lastToday = snap.today;
		}
		pickBounty(c);

		for (Snapshot.STask t : snap.tasks) judgeTask(c, t);
		judgeHabits(c);

		// forget awaiting ids for tasks that vanished
		Set<String> present = new HashSet<>();
		for (Snapshot.STask t : snap.tasks) present.add(t.id);
		L.awaiting.removeIf(id -> !present.contains(id));
		L.askParent.removeIf(id -> !present.contains(id));

		tick(L, now, c.events);
		levelUps(c);
		return c.events;
	}

	static void levelUps(Ctx c) {
		Ledger L = c.L;
		int lvl = Grading.level(L.lifetime);
		while (L.level < lvl) {
			L.level++;
			String rar = L.level % 5 == 0 ? "rare" : "uncommon";
			addPick(c, rar, "Level " + L.level, false);
			Event e = new Event("levelup", "Diligence level " + L.level + "! You are now " + Grading.levelTitle(L.level) + ". "
				+ Loot.cap(rar) + " Loot Cache earned.");
			e.level = L.level; e.rarity = rar; e.title = Grading.levelTitle(L.level);
			c.events.add(e);
			if (L.level >= 5) deed(c, "level5");
			if (L.level >= 10) deed(c, "level10");
		}
	}

	/** Level-ups that came from Favor earned outside process() (loot, deeds). */
	public static List<Event> checkLevels(Ledger L, Api api, long now) {
		Ctx c = new Ctx();
		c.L = L; c.api = api; c.cfg = api.cfg(); c.now = now;
		c.snap = new Snapshot(); c.snap.today = ""; c.snap.week = L.trials == null ? "" : L.trials.week;
		levelUps(c);
		return c.events;
	}

	/** time-based upkeep that doesn't need SP: vault forfeits, momentum expiry */
	public static void tick(Ledger L, long now, List<Event> events) {
		for (int i = L.vault.size() - 1; i >= 0; i--) {
			Ledger.VaultEntry v = L.vault.get(i);
			if (now >= v.forfeit) {
				L.vault.remove(i);
				L.lostTotal += v.count;
				String labels = String.join(", ", v.labels);
				if (events != null) {
					Event e = new Event("forfeit", "Forfeit: the Collector destroyed " + labels + ".");
					e.items = v.labels; e.itemNames = v.names; e.title = v.taskTitle;
					events.add(e);
				}
				log(L, now, v.taskTitle == null ? "The Collector" : v.taskTitle, "Destroyed: " + labels, 0, 0);
			}
		}
		L.momentum.removeIf(m -> m <= now);
	}

	// ------------------------------------------------------------------ drifting tasks and date promises (pure views)

	/** a task waiting for the player's answer to "does it need a deadline?"; planned = its plan date in SP, or null */
	public record Drifting(String id, String title, int days, Long planned, Long parentDeadline) {}

	public record Promise(String id, String title, long until) {}

	/** open tasks the player hasn't decided about for driftDays or more, not snoozed, no promise running */
	public static List<Drifting> drifting(Ledger L, List<Snapshot.STask> tasks, long now, Config cfg) {
		List<Drifting> out = new ArrayList<>();
		if (!cfg.drift) return out;
		for (Snapshot.STask t : tasks) {
			Ledger.TaskRec r = L.tasks.get(t.id);
			if (r == null || t.done || t.note || t.step || t.waitParent || t.explicit || r.kind != null || r.undatedSince == 0 || r.plan != null) continue;
			if (r.snoozeUntil > 0 && now < r.snoozeUntil) continue;
			if (now - r.undatedSince < cfg.driftDays * DAY) continue;
			out.add(new Drifting(t.id, t.title, (int) ((now - r.undatedSince) / DAY), t.planned, t.parentDeadline));
		}
		out.sort((a, b) -> Integer.compare(b.days(), a.days()));
		return out;
	}

	public static List<Promise> promises(Ledger L, List<Snapshot.STask> tasks) {
		List<Promise> out = new ArrayList<>();
		for (Snapshot.STask t : tasks) {
			Ledger.TaskRec r = L.tasks.get(t.id);
			if (r != null && r.plan != null && !t.done) out.add(new Promise(t.id, t.title, r.plan.until));
		}
		out.sort((a, b) -> Long.compare(a.until(), b.until()));
		return out;
	}

	/** "Yes, within N days": the player promises to give it a date in SP */
	public static boolean promise(Ledger L, String id, int days, long now) {
		Ledger.TaskRec r = L.tasks.get(id);
		if (r == null) return false;
		r.plan = new Ledger.Plan();
		r.plan.until = now + days * DAY; r.plan.days = days; r.plan.set = now;
		r.snoozeUntil = 0; r.kind = null;
		return true;
	}

	public static void snooze(Ledger L, String id, int days, long now) {
		Ledger.TaskRec r = L.tasks.get(id);
		if (r != null) r.snoozeUntil = now + days * DAY;
	}

	/**
	 * The player's answer to "does it need a deadline?":
	 * "deadline" = its date in SP is a real deadline from now on; "free" = no deadline needed;
	 * "note" = a list or a note, not a task; null = undecided again.
	 */
	public static boolean decide(Ledger L, String id, String kind, long now) {
		Ledger.TaskRec r = L.tasks.get(id);
		if (r == null) return false;
		r.kind = kind;
		r.boundAt = "deadline".equals(kind) ? now : 0;
		r.plan = null;
		r.snoozeUntil = 0;
		if (kind == null) r.undatedSince = 0; // the clock starts again
		if (!"deadline".equals(kind)) { r.missPending = false; r.carried = null; L.awaiting.remove(id); }
		return true;
	}

	public static void someday(Ledger L, String id) { decide(L, id, "free", 0); }

	/**
	 * How a task with subtasks counts: "steps" (only the main task), "parts" (each subtask, the main task is the heading)
	 * or "both". Can be changed only while nothing of the task or its subtasks has been paid ({@code family} = the ids of
	 * all its subtasks, at any depth). Returns null, or why not.
	 */
	public static String answerParent(Ledger L, String id, String count, List<String> family) {
		if (!"steps".equals(count) && !"parts".equals(count) && !"both".equals(count)) return "?";
		Ledger.TaskRec r = L.tasks.get(id);
		if (r == null) { r = new Ledger.TaskRec(); r.first = System.currentTimeMillis(); L.tasks.put(id, r); }
		if (r.count != null && !r.count.equals(count)) {
			List<String> all = new ArrayList<>(family == null ? List.of() : family);
			all.add(id);
			for (String f : all) {
				Ledger.TaskRec x = L.tasks.get(f);
				if (x != null && x.rewarded && x.rewardAmt > 0) return "Part of it has already been paid, so the way it counts can't change any more.";
			}
		}
		r.count = count;
		r.parentPay = null;
		L.askParent.remove(id);
		return null;
	}

	// ------------------------------------------------------------------ player actions (pure ledger part)

	public static boolean spend(Ledger L, int amount) {
		if (L.favor < amount) return false;
		L.favor -= amount;
		return true;
	}

	public static int restDaysLeft(Ledger L, String monthKey) {
		int used = 0;
		for (String d : L.restDays) if (d.startsWith(monthKey)) used++;
		return Math.max(0, 2 - used);
	}

	/** returns null when set, or the reason it wasn't */
	public static String setRestDay(Ledger L, String day) {
		if (L.restDays.contains(day)) return "already";
		if (restDaysLeft(L, Days.monthKey(day)) <= 0) return "none left";
		L.restDays.add(day);
		return null;
	}

	/** momentum stacks right now (capped at 3 while in Debt) */
	public static int momentumStacks(Ledger L, long now) {
		int n = 0;
		for (long m : L.momentum) if (m > now) n++;
		if (Grading.tierIndex(L.debt) >= 1) n = Math.min(n, 3);
		return n;
	}

	public static Map<String, Integer> empty() { return new HashMap<>(); }
}
