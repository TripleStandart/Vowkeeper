package net.vowkeeper.core;

import java.util.LinkedHashMap;
import java.util.Map;

/** Rule settings (saved as config/vowkeeper-server.json by the adapter). Same defaults as Oathbound. */
public class Config {
	/** settings-file version, for upgrading old files (2 = Vowkeeper 1.1.0, 3 = 1.10.0) */
	public int version;
	public boolean punishments = true;
	public boolean collector = true;
	/** share of each valuable stack the Collector takes per grade: untagged (= easy), trivial, easy, medium, hard, epic */
	public double[] collectorShares = {0.05, 0, 0.05, 0.10, 0.15, 0.25};
	public int vaultHours = 72;
	/** Harsh mode: items are destroyed after 24 h instead */
	public boolean harsh = false;
	public double dailyCapPerStack = 0.4;
	public int reckoningDebtCap = 150;
	/** most Favor vows can pay per day (0 = no limit) */
	public int dailyFavorCap = 0;
	public double nightRaidShare = 0.05;
	/** ask about tasks that stay without any date */
	public boolean drift = true;
	/** ... after this many days */
	public int driftDays = 7;
	/** Favor for giving a task a date within the promised time */
	public int planReward = 5;
	/** Debt when the promised time runs out (0 = none) */
	public int planPenalty = 3;
	/** most "does it need a date?" questions per opening of the Vowbook */
	public int driftAsks = 3;
	// break reminders while playing: how often (minutes of play), how long (seconds), Favor for taking one
	/** timed habits ("proportional 1h10m"): a session counts from this share of the usual length; the reward is capped
	 *  at this share (200 = twice the normal reward) */
	public int propMinPct = 25, propMaxPct = 200;
	/** session time ("how long do you want to play?"): Favor for leaving on time, once a day (0 = none) */
	public int sessionReward = 6;
	/** "" = each player chooses how the Vowbook opens; "relaxed" | "slight" | "full" = the same for everyone on this server */
	public String accessMode = "";
	public int eyeEveryMin = 20, eyeSeconds = 20, eyeReward = 3;
	public int moveEveryMin = 45, moveSeconds = 120, moveReward = 8;
	public int restEveryMin = 120, restSeconds = 600, restReward = 15;
	/** minutes a break offer stays up before it fades by itself */
	public int breakOfferMin = 5;
	/** Favor for one finished 25-minute Potato Timer session (other lengths scale with it) */
	public int pomoReward = 8;
	/** Task Flow: a session in a flow pays this much more (percent) than a plain Potato Timer session */
	public int flowBonusPct = 25;
	/** Vowkeeper's own list: minutes a vow must exist before it can be ticked off (0 = no wait) */
	public int vowSettleMinutes = 10;
	/** habit calls: minutes between calls (0 = never), the window to answer, the bonus in percent, calls per day */
	public int habitCallEveryMin = 45;
	public int habitCallWindowMin = 60;
	public int habitCallBonusPct = 50;
	public int habitCallsPerDay = 4;
	/** Task Flow: Favor for an estimate that was spot on (a close one pays about half; a wrong one costs nothing) */
	public int estBonus = 5;
	/** Task Flow: Favor per task when every task of the flow is finished */
	public int flowFinish = 4;
	/** most Potato Timer sessions that pay per day */
	public int pomoDailyCap = 12;
	/** extra time after a timed deadline before it counts as missed */
	public int graceMinutes = 120;
	/** hour at which your day ends (match SP's day rollover); 0 = midnight */
	public int dayRolloverHour = 0;
	/** the Collector's Hound may hunt Haunted players at night */
	public boolean hauntedMobs = true;
	/**
	 * Players (by name) who may add and remove custom Altar wares on a dedicated server.
	 * In singleplayer and on a LAN world everyone may.
	 */
	public java.util.List<String> wareEditors = new java.util.ArrayList<>();
	/** SP tags that mark a task as a list or a note: never paid, never punished, never asked about */
	public java.util.List<String> noteTags = new java.util.ArrayList<>(java.util.List.of("note", "notes", "list", "lists"));
	/** grade tag names in SP, easiest first */
	public Map<String, Integer> gradeTags = defaultTags();

	public static Map<String, Integer> defaultTags() {
		Map<String, Integer> m = new LinkedHashMap<>();
		m.put("trivial", 1); m.put("easy", 2); m.put("medium", 3); m.put("hard", 4); m.put("epic", 5);
		return m;
	}

	/** bring an older settings file up to date; returns true when something changed */
	public boolean upgrade() {
		boolean changed = false;
		if (version < 2) {
			// 1.1.0: untagged tasks count as easy, so the Collector takes the easy share for them too
			if (collectorShares != null && collectorShares.length >= 3 && collectorShares[0] == 0) collectorShares[0] = collectorShares[2];
			version = 2;
			changed = true;
		}
		if (version < 3) {
			// 1.10.0: breaks pay more (only where the old defaults were never changed)
			if (eyeReward == 2) eyeReward = 3;
			if (moveReward == 4) moveReward = 8;
			if (restReward == 10) restReward = 15;
			version = 3;
			changed = true;
		}
		return changed;
	}

	public double share(int grade) {
		if (collectorShares == null || collectorShares.length < 6) return 0;
		return collectorShares[Grading.clamp(grade, 0, 5)];
	}
}
