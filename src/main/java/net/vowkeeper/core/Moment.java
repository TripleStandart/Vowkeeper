package net.vowkeeper.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * A reward (or loss) waiting to be revealed in the Vowbook. Rewards are credited at once but shown only
 * when the player opens the book, so the HUD shows Favor minus unrevealed Favor and climbs during the reveal.
 * Moments are kept in the ledger, so nothing is missable across restarts.
 */
public class Moment {
	public String kind, id, headline, title, sub;
	public int favor, debt, grade, streak;
	public List<String> bonuses = new ArrayList<>();
	public boolean lucky, jackpot, preview;
	public String cache, newTier;
	public List<String> items = new ArrayList<>();
	public List<String> itemNames = new ArrayList<>();
	/** "while you were away" summary */
	public int sumDone, sumFavor, sumMissed, sumDebt;

	public static final Set<String> BAD = Set.of("miss", "linger", "habit-miss", "forfeit", "raid");
	public static final Set<String> GOOD = Set.of("done", "redeem", "habit", "levelup", "deed", "trial", "milestone", "habit-timed");

	public static final double COUNT_START = 0.45, COUNT_DUR = 1.0, CHIP_GAP = 0.28;

	public boolean bad() { return BAD.contains(kind); }

	public static Moment fromEvent(Event e) {
		Moment m = new Moment();
		m.kind = e.kind;
		m.title = e.title;
		switch (e.kind) {
			case "done" -> {
				m.headline = e.bounty ? "BOUNTY CLAIMED!" : "VOW KEPT";
				m.favor = e.favor; m.grade = e.grade; m.bonuses = e.bonuses; m.lucky = e.lucky;
				m.cache = e.cache; m.jackpot = e.jackpot; m.streak = e.streak;
				if (e.debtPaid > 0) m.sub = e.debtPaid + " of it paid off Debt";
			}
			case "redeem" -> {
				m.headline = "REDEEMED"; m.favor = e.favor; m.items = e.items;
				m.sub = e.refund + " Debt refunded" + (e.items.isEmpty() ? "" : "  -  the Collector gave your items back");
			}
			case "habit" -> {
				m.headline = "HABIT KEPT"; m.favor = e.favor; m.streak = e.streak; m.sub = e.day;
				if (e.callBonus > 0) m.bonuses.add("Habit call +" + e.callBonus);
				if (e.timedMin > 0) m.bonuses.add("Timed " + Grading.durationText(e.timedMin) + ": " + e.timedPct + " %");
			}
			case "habit-timed" -> {
				m.kind = "habit"; m.headline = "TIMED HABIT"; m.favor = e.favor; m.sub = e.day;
				m.bonuses.add("Timed " + Grading.durationText(e.timedMin) + ": " + e.timedPct + " %");
			}
			case "levelup" -> {
				m.headline = "LEVEL UP!"; m.title = "Diligence level " + e.level;
				m.sub = "You are now " + e.title; m.cache = e.rarity;
			}
			case "session" -> {
				m.kind = "deed"; m.headline = "LEFT ON TIME"; m.favor = e.favor;
				m.sub = "You played as long as you meant to, and stopped.";
			}
			case "deed" -> {
				m.headline = "DEED UNLOCKED"; m.favor = e.favor;
				Engine.Deed d = Engine.deedById(e.deed);
				m.sub = d == null ? null : d.desc();
			}
			case "trial" -> { m.headline = "TRIAL COMPLETE"; m.cache = e.rarity; }
			case "milestone" -> {
				m.headline = "STREAK MILESTONE"; m.title = e.streak + "-day streak!"; m.cache = e.rarity; m.streak = e.streak;
			}
			case "miss" -> {
				m.headline = "VOW BROKEN"; m.debt = e.debt; m.items = e.items; m.itemNames = e.itemNames; m.newTier = e.newTier;
				m.sub = e.warded ? "Your Ward turned the Collector away."
					: !e.items.isEmpty() ? "Finish it late or pay the ransom before time runs out to get them back." : null;
			}
			case "linger" -> { m.headline = "STILL OPEN"; m.debt = e.debt; }
			case "pomo" -> {
				m.kind = "habit"; m.headline = e.flow ? "FLOW SESSION DONE" : "POTATO SESSION DONE"; m.favor = e.favor;
				m.sub = e.level + " minutes of focus. Enjoy your break.";
			}
			case "flow-done" -> { m.kind = "trial"; m.headline = "TASK FLOW COMPLETE"; m.favor = e.favor; m.cache = e.rarity; m.sub = "Every task of the flow is finished."; }
			case "pomo-flow" -> { m.kind = "trial"; m.headline = "POTATO RUN COMPLETE"; m.cache = e.rarity; m.sub = "Every planned session done."; }
			case "habit-goal" -> {
				m.kind = "habit"; m.headline = "HABIT GOAL REACHED"; m.favor = e.favor; m.streak = e.streak;
				m.sub = e.done + " of " + e.goal + "  -  " + e.period;
			}
			case "plan-kept" -> { m.kind = "redeem"; m.headline = "PROMISE KEPT"; m.favor = e.favor; m.sub = "It has a date now: nothing forgotten."; }
			case "plan-missed" -> {
				m.kind = "linger"; m.headline = "PROMISE BROKEN"; m.debt = e.debt;
				m.sub = "It still has no date. You'll be asked again in 3 days.";
			}
			case "habit-miss" -> { m.headline = "HABIT MISSED"; m.debt = e.debt; m.sub = e.day; }
			case "forfeit" -> {
				m.headline = "LOST FOREVER"; m.title = e.title == null ? "The Collector" : e.title;
				m.items = e.items; m.itemNames = e.itemNames; m.sub = "The time to win them back ran out.";
			}
			case "raid" -> {
				m.headline = "THE COLLECTOR CAME IN THE NIGHT"; m.title = "Haunted"; m.items = e.items;
				m.itemNames = e.itemNames; m.sub = "Pay off your Debt to make it stop.";
			}
			default -> { return null; }
		}
		return m;
	}

	public static void push(Ledger L, Moment m, double rnd) {
		m.id = L.pickSeq + "_" + (int) (rnd * 1e6);
		L.moments.add(m);
		while (L.moments.size() > 40) L.moments.remove(0);
	}

	/** seconds the reveal takes before it holds */
	public double duration() {
		return switch (kind) {
			case "done" -> 2.6 + CHIP_GAP * bonuses.size() + (lucky ? 0.7 : 0) + (cache != null ? 1.1 : 0);
			case "levelup", "trial", "milestone" -> 2.4;
			case "miss", "raid", "forfeit" -> 2.2;
			case "welcome" -> 2.0;
			default -> 1.8;
		};
	}

	/** how far the Favor counter has climbed at time t (0..1, ease-out cubic) */
	public static double countProgress(double t) {
		double p = Math.max(0, Math.min(1, (t - COUNT_START) / COUNT_DUR));
		return 1 - Math.pow(1 - p, 3);
	}

	/** Favor already credited but not yet shown. {@code playing} may be null; t = its animation time. */
	public static int unrevealed(Ledger L, Moment playing, double t) {
		int sum = 0;
		for (Moment m : L.moments) {
			if (!GOOD.contains(m.kind) || m.favor <= 0 || m.preview) continue;
			if (playing != null && m.id != null && m.id.equals(playing.id)) {
				sum += m.favor - (int) Math.round(m.favor * countProgress(t));
			} else sum += m.favor;
		}
		return sum;
	}
}
