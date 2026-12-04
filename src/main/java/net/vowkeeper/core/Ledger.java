package net.vowkeeper.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One player's record: Favor, Debt, streaks, loot, the Collector's vault, deeds, history.
 * Saved as JSON (world/vowkeeper/&lt;uuid&gt;.json) and sent to the client for the Vowbook.
 * The field names match Oathbound's Lua ledger so a future hub can read both.
 */
public class Ledger {
	public int v = 1;
	public int favor, debt;
	public long lifetime;
	public int level;
	public int streak, bestStreak;
	public String streakDay;
	public String comboDay;
	public int combo;
	public Map<String, TaskRec> tasks = new HashMap<>();
	public Map<String, HabitRec> habits = new HashMap<>();
	public long created;
	public String lastToday;
	public long lastDebtUp;
	public String decayDay;
	public List<Pick> picks = new ArrayList<>();
	public List<Boon> boons = new ArrayList<>();
	public List<Long> momentum = new ArrayList<>();
	public List<VaultEntry> vault = new ArrayList<>();
	public int wards, shields, rerolls;
	public String bountyId, bountyDay, bountyTitle;
	public String fortuneProject, fortuneDay, fortuneWeek, fortuneName;
	public Set<String> restDays = new LinkedHashSet<>();
	public boolean vacation;
	public long vacationFrom;
	public String patron;
	public long patronSet;
	public int cachesSinceRare;
	public String takenDay;
	public Map<String, Double> takenFrac = new HashMap<>();
	public List<History> history = new ArrayList<>();
	public long lostTotal;
	public int favorToday;
	public String favorDay;
	public List<String> awaiting = new ArrayList<>();
	/** finished tasks with subtasks waiting for the answer "was the main task work of its own?" */
	public List<String> askParent = new ArrayList<>();
	/** when subtasks started to count (Vowkeeper 1.4.0); subtasks finished before that are history */
	public long subsSince;
	public Map<String, Integer> grades = new HashMap<>();
	public Trials trials;
	public Map<String, Long> deeds = new LinkedHashMap<>();
	public Stats stats = new Stats();
	public List<Moment> moments = new ArrayList<>();
	public boolean seenUnsettled;
	public Map<String, Long> warned = new HashMap<>();
	public long pickSeq;
	public String lastTitle;
	public String raidNight, houndNight;
	public boolean gifts, giftPotato, giftFlow;
	public boolean protectedNow;
	public Prefs prefs = new Prefs();
	/** the Potato Timer (pomodoro): settings and the running flow */
	public Pomo pomo = new Pomo();

	/** the habit call that's open right now, or null */
	public Call call;
	/** the habit being timed right now, or null */
	public HabitTimer habitTimer;
	/** play time chosen for this session ("how long do you want to play?"): start, minutes; the day it last paid */
	public long sessionStart;
	public int sessionMin;
	public String sessionPaidDay;
	/** when the next habit call may come; the day key and number of calls today; the habit called last */
	public long nextCallAt;
	public String callsDay, lastCallId;
	public int callsToday;

	/** a habit call: do this habit within the window for a bigger reward */
	public static class Call {
		public String id, title, day;
		public long start, until;
		public int pct;
		public boolean claimed;
	}

	/** break reminders while playing: the three toggles and their clocks */
	public Well well = new Well();

	public static class Well {
		public boolean eye = true, move = true, rest = true;
		/** when each kind was last paid, and when this play session started (the clocks themselves run in the game window) */
		public long eyePaid, movePaid, restPaid, since;
	}

	/** estimates made in the Vowbook for tasks that have none in SP (task id -> minutes); only used by the Task Flow */
	public Map<String, Integer> est = new HashMap<>();

	/** Vowkeeper's own to-do list (used when prefs.source is "own") */
	public OwnVows own = new OwnVows();

	public static class Pomo {
		public int workMin = 25, shortMin = 5, longMin = 15, planned = 4;
		/** lock the player out of playing during sessions (chosen when the flow starts) */
		public boolean lock;
		/** null = no flow running; "work" | "short" | "long" */
		public String phase;
		public long phaseStart, phaseEnd, flowStart;
		/** sessions finished in this flow */
		public int done;
		public String day;
		public int rewardedToday;
		/** Task Flow: the tasks of this run, in order (null = a plain Potato Timer run). Kept after the end, to show the results. */
		public List<FlowTask> queue;
		/** sessions planned when the flow started (a flow adds sessions while tasks are left) */
		public int plannedFirst;
		/** when the last finished session ended, and the focus time (ms) at which the current task started */
		public long workEnd, curW;
	}

	/** one task in a Task Flow */
	public static class FlowTask {
		public String id, title;
		/** planned minutes (the estimate, rounded up to 5) and the focus minutes it really took */
		public int est, actual;
		public boolean done;
		/** "spot" | "close" | "off" (rated), "early" (finished out of turn), "gone" (no longer in SP); null = open */
		public String rating;
		public int bonus;
	}

	public static class TaskRec {
		public int grade;
		public long first;
		public boolean rewarded, missed;
		public String title;
		public long missMs;
		public int penalty, linger, rewardAmt;
		public String vaultId;
		public int stakePeak;
		/**
		 * What the player decided about this task (null = not decided yet):
		 * "deadline" = its date in SP is a real deadline; "free" = needs no deadline; "note" = a list or a note, not a task.
		 */
		public String kind;
		/** when "deadline" was decided: only dates after this moment are binding */
		public long boundAt;
		/** when it was first seen without a decision (the clock for "does it need a deadline?") */
		public long undatedSince;
		/** 1.1.0 saves: same as kind = "free" */
		public boolean someday;
		public long snoozeUntil;
		/** a task with subtasks: "yes" = reward the main task too, "no" = it's just the heading (null = not answered) */
		public String parentPay;
		/** a task with subtasks: how it counts. "steps" = only the main task (the subtasks are just steps),
		 *  "parts" = each subtask on its own (the main task is just the heading), "both" = the subtasks and the main task */
		public String count;
		/** a promise to give it a date in SP */
		public Plan plan;
		/** its deadline passed before it had a grade: the miss waits for the player's rating */
		public boolean missPending;
		/** valuables carried when that deadline passed (item id -> count) */
		public Map<String, Integer> carried;
	}

	public static class Plan {
		public long until, set;
		public int days;
	}

	public static class HabitRec {
		public String first;
		public int streak;
		public String title;
		public Set<String> judged = new LinkedHashSet<>();
		/** today's payout, so it can be taken back if the habit is un-logged in SP the same day */
		public String paidDay;
		public int paidAmt;
		public boolean paidStreak;
		/** weekly / monthly / every-N-days periods already judged */
		public List<String> periods = new ArrayList<>();
		/** timed habits: minutes timed in the game per day (about two weeks are kept) */
		public Map<String, Integer> timed = new HashMap<>();
		/** today's payout before the timing multiplier, and after it (before a habit call's bonus) */
		public int paidBase, paidCore;
	}

	/** a timed habit being timed right now (one at a time) */
	public static class HabitTimer {
		public String id, title, day;
		public long start;
		public int propMin;
	}

	public static class Pick {
		public String id, rarity, source;
		public List<PickOption> options = new ArrayList<>();
		/** title of the vow that earned it (names Diligent tools) */
		public String forTitle;
	}

	public static class PickOption {
		public String kind; // item | favor | boon | token
		public String name; // item id
		public int count;
		public boolean diligent;
		public int amount;
		public String label, desc;
		public String boon;
		public int minutes;
		public String token;
	}

	public static class Boon {
		public String id;
		public double left, total; // seconds of play
		public Boon() {}
		public Boon(String id, double left) { this.id = id; this.left = left; this.total = left; }
	}

	public static class VaultEntry {
		public String id, task, taskTitle;
		/** item stacks, serialized by the game adapter */
		public List<String> stacks = new ArrayList<>();
		/** "3 Iron Ingot" */
		public List<String> labels = new ArrayList<>();
		/** item ids, for icons */
		public List<String> names = new ArrayList<>();
		public int count;
		public long forfeit;
		public int ransom;
	}

	public static class History {
		public long ms;
		public String title, text;
		public int favor, debt;
		public History() {}
		public History(long ms, String title, String text, int favor, int debt) {
			this.ms = ms; this.title = title; this.text = text; this.favor = favor; this.debt = debt;
		}
	}

	public static class Trial {
		public String id, stat, text;
		public boolean max, done;
		public int goal, progress;
	}

	public static class Trials {
		public String week;
		public List<Trial> list = new ArrayList<>();
		public boolean allDone;
	}

	public static class Stats {
		public int done, hard, epic, early, bounty, habits, caches, legendary, redeemed, missed, bestCombo, planned, habitGoals, pomos, breaks, flows, estGood, callsAnswered, callsMissed;
	}

	/** Gameplay preferences that live with the ledger (looks and sounds are in the client config). */
	public static class Prefs {
		public boolean chat = true;
		/**
		 * A finished task that has subtasks: is the main task work of its own, to be rewarded too?
		 * "ask" = ask each time; "always" = always reward it; "never" = it's just the heading, never reward it
		 */
		public String parentMode = "ask";
		/** the language the player's client shows: "en" or "de" (chat lines are sent in it) */
		public String lang = "en";
		/** habit calls: now and then a habit is called, with a bonus for doing it soon */
		public boolean habitCalls = true;
		/** where vows come from: "sp" (Super Productivity) or "own" (Vowkeeper's own list, made in the game) */
		public String source = "sp";
		/** the player's time zone (own list: days roll over at their midnight); null = the server's */
		public String zone;
		/** how the Vowbook can be opened: "relaxed" (any way), "slight" (only by the items and the altar),
		 *  "full" (each item opens only its own part: book = vows, habits, progress, ledger, settings; altar = shop and
		 *  Loot Caches; Potato Timer = timers) */
		public String access = "relaxed";
	}

	/** Fill in anything missing from older saves (Gson leaves absent fields at their defaults or null). */
	public Ledger upgrade() {
		if (tasks == null) tasks = new HashMap<>();
		if (est == null) est = new HashMap<>();
		if (own == null) own = new OwnVows();
		if (own.vows == null) own.vows = new java.util.ArrayList<>();
		if (own.routines == null) own.routines = new java.util.ArrayList<>();
		if (habits == null) habits = new HashMap<>();
		for (HabitRec hr : habits.values()) if (hr.timed == null) hr.timed = new HashMap<>();
		if (picks == null) picks = new ArrayList<>();
		if (boons == null) boons = new ArrayList<>();
		if (momentum == null) momentum = new ArrayList<>();
		if (vault == null) vault = new ArrayList<>();
		if (restDays == null) restDays = new LinkedHashSet<>();
		if (takenFrac == null) takenFrac = new HashMap<>();
		if (history == null) history = new ArrayList<>();
		if (awaiting == null) awaiting = new ArrayList<>();
		if (askParent == null) askParent = new ArrayList<>();
		if (prefs != null && prefs.parentMode == null) prefs.parentMode = "ask";
		// before 1.10.0: "always" / "never" reward the main task, and per-task yes/no answers
		if (prefs != null && "always".equals(prefs.parentMode)) prefs.parentMode = "both";
		if (prefs != null && "never".equals(prefs.parentMode)) prefs.parentMode = "parts";
		if (tasks != null) for (TaskRec r : tasks.values()) {
			if (r != null && r.count == null && r.parentPay != null) r.count = r.parentPay.equals("yes") ? "both" : "parts";
		}
		if (grades == null) grades = new HashMap<>();
		if (deeds == null) deeds = new LinkedHashMap<>();
		if (stats == null) stats = new Stats();
		if (moments == null) moments = new ArrayList<>();
		if (warned == null) warned = new HashMap<>();
		if (prefs == null) prefs = new Prefs();
		if (prefs.source == null) prefs.source = "sp";
		if (pomo == null) pomo = new Pomo();
		if (well == null) well = new Well();
		for (TaskRec t : tasks.values()) {
			if (t.someday && t.kind == null) t.kind = "free";
			t.someday = false;
		}
		for (HabitRec h : habits.values()) {
			if (h.judged == null) h.judged = new LinkedHashSet<>();
			if (h.periods == null) h.periods = new ArrayList<>();
		}
		return this;
	}
}
