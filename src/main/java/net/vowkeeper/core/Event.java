package net.vowkeeper.core;

import java.util.ArrayList;
import java.util.List;

/** Something the rule engine decided. The adapter turns events into moments, toasts and sounds. */
public class Event {
	public String kind;
	public String task, title, text;
	public int favor, debt, grade, base, roll, debtPaid, streak, refund, level, open, habits, lostStreak, dodged;
	public List<String> bonuses = new ArrayList<>();
	public boolean lucky, jackpot, bounty, warded;
	/** a Potato Timer event that belongs to a Task Flow */
	public boolean flow;
	/** a habit done within its call's window: the extra Favor */
	public int callBonus;
	/** a timed habit: minutes timed, and the reward as a share of the normal one */
	public int timedMin, timedPct;
	public String cache, rarity, deed, day, newTier, vault;
	/** periodic habit goals: done of goal, "3 times a week" */
	public int done, goal;
	public String period;
	public List<String> items = new ArrayList<>();
	public List<String> itemNames = new ArrayList<>();

	public Event() {}

	public Event(String kind, String text) { this.kind = kind; this.text = text; }

	public Event title(String t) { this.title = t; return this; }
	public Event task(String t) { this.task = t; return this; }
}
