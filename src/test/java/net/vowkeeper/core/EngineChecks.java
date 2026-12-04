package net.vowkeeper.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * Rule-engine checks, ported from Oathbound's tests/engine_test.lua (same cases and numbers) plus extra ones
 * for behaviour that is easy to lose in a rewrite. Runs without Minecraft:
 * {@code ./gradlew test}, or plain {@code java} on this class.
 */
public final class EngineChecks {
	private EngineChecks() {}

	static int fails = 0;
	static final List<String> failures = new ArrayList<>();

	static void check(boolean cond, String msg) {
		if (cond) System.out.println("ok   " + msg);
		else { fails++; failures.add(msg); System.out.println("FAIL: " + msg); }
	}

	static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

	/** the same fixed-outcome RNG as the Lua test */
	static final class Seq {
		int seq = 0;
		double next() { seq++; return ((seq * 7919) % 1000) / 1000.0; }
	}

	static JsonObject j(String s) { return JsonParser.parseString(s).getAsJsonObject(); }

	static Event find(List<Event> ev, String kind) {
		Event out = null;
		for (Event e : ev) if (e.kind.equals(kind)) out = e;
		return out;
	}

	static class TestApi implements Engine.Api {
		final Seq rng = new Seq();
		final List<String> taken = new ArrayList<>();
		String back;
		Config cfg = new Config();
		int takeCount = 3;
		public double rng() { return rng.next(); }
		public Ledger.VaultEntry take(double share, Snapshot.STask t) {
			if (share <= 0 || takeCount <= 0) return null;
			taken.add(t.id);
			Ledger.VaultEntry v = new Ledger.VaultEntry();
			v.id = "v1"; v.task = t.id; v.taskTitle = t.title; v.labels.add(takeCount + " Iron Ingot");
			v.names.add("minecraft:iron_ingot"); v.count = takeCount; v.stacks.add("minecraft:iron_ingot " + takeCount);
			return v;
		}
		public void giveBack(Ledger.VaultEntry v) { back = v.id; }
		public Ledger.Pick roll(String rarity, String source, boolean boonsOnly) {
			Loot.Env env = new Loot.Env();
			env.rng = rng::next;
			return Loot.roll(rarity, null, source, env, boonsOnly);
		}
		public boolean online() { return true; }
		public Config cfg() { return cfg; }
	}

	public static int run() {
		fails = 0;
		failures.clear();

		// grading table from the design doc
		check(Grading.baseReward(Grading.weight(1, 600000, 0, null)) == 3, "trivial 10m -> +3");
		check(Grading.penalty(1, Grading.weight(1, 600000, 0, null)) == 2, "trivial 10m miss -> 2");
		check(Grading.baseReward(Grading.weight(3, 3600000, 0, null)) == 15, "medium 1h -> 15");
		check(Grading.baseReward(Grading.weight(4, 7200000, 0, 3)) == 40, "hard 2h high -> 40");
		check(Grading.penalty(4, Grading.weight(4, 7200000, 0, 3)) == 24, "hard 2h high miss -> 24");
		check(Grading.baseReward(Grading.weight(5, 6 * 3600000L, 0, null)) == 80, "epic 6h -> 80");
		check(Grading.baseReward(Grading.weight(0, 0, 0, null)) == 7, "untagged -> 7");
		check(Grading.penalty(0, Grading.weight(0, 0, 0, null)) == 4, "untagged counts as easy when missed (4 Debt)");
		check(Grading.gradeFromHabitTitle("Meditate (medium)") == 3, "habit grade");
		check(Grading.stripHabitGrade("Meditate (Medium)").equals("Meditate"), "strip habit grade");
		check(Grading.tier(49).equals("Restless") && Grading.tier(50).equals("Unsettled") && Grading.tier(150).equals("Haunted"), "tiers");

		TestApi api = new TestApi();
		long now0 = LocalDateTime.of(2026, 11, 11, 15, 0).atZone(ZONE).toInstant().toEpochMilli();
		long now = now0;
		Snapshot.Opts opts = new Snapshot.Opts();
		opts.zone = ZONE;
		SpData data = new SpData();
		data.tags.put("t1", "hard");
		data.tags.put("t2", "#Epic");
		data.projects.put("p1", "Work");
		data.tasks.add(SpData.parseTask(j("{\"id\":\"a\",\"title\":\"Old done\",\"isDone\":true,\"doneOn\":" + (now - 3600000) + "}")));
		data.tasks.add(SpData.parseTask(j("{\"id\":\"b\",\"title\":\"Report\",\"isDone\":false,\"tagIds\":[\"t1\"],\"timeEstimate\":7200000,\"priority\":3,\"deadlineWithTime\":" + (now + 5 * 3600000) + ",\"projectId\":\"p1\"}")));
		data.tasks.add(SpData.parseTask(j("{\"id\":\"c\",\"title\":\"Taxes\",\"isDone\":false,\"tagIds\":[\"t2\"],\"timeEstimate\":21600000,\"dueWithTime\":" + (now + 600000) + ",\"projectId\":\"p1\"}")));
		data.counters.add(SpData.parseCounter(j("{\"id\":\"h1\",\"title\":\"Read (medium)\",\"isEnabled\":true,\"countOnDay\":{},\"streakMinValue\":2,"
			+ "\"streakWeekDays\":{\"0\":true,\"1\":true,\"2\":true,\"3\":true,\"4\":true,\"5\":true,\"6\":true}}")));
		check(data.counters.get(0).target == 2.0, "habit target parsed");
		check(data.counters.get(0).weekdays != null && data.counters.get(0).weekdays[3], "habit weekdays parsed");

		Ledger L = new Ledger();
		Snapshot snap = Snapshot.build(data, opts, now);
		check(snap.tasks.get(1).grade == 4 && snap.tasks.get(2).grade == 5, "tag grades (with # and case)");
		List<Event> ev = Engine.process(L, snap, now, api);
		check(ev.get(ev.size() - 1).kind.equals("hello") && L.created == now, "first contact");
		check(L.tasks.get("a").rewarded, "old done task is history");
		// "Taxes" only has a planned time in SP: the player confirms it's a real deadline
		opts.recs = L.tasks;
		Engine.decide(L, "c", "deadline", now);

		// finish the report
		now += 60000;
		data.tasks.set(1, SpData.parseTask(j("{\"id\":\"b\",\"title\":\"Report\",\"isDone\":true,\"doneOn\":" + now + ",\"tagIds\":[\"t1\"],\"timeEstimate\":7200000,\"priority\":3,\"deadlineWithTime\":" + (now + 5 * 3600000) + ",\"projectId\":\"p1\"}")));
		ev = Engine.process(L, Snapshot.build(data, opts, now), now, api);
		Event done = find(ev, "done");
		check(done != null && done.favor >= 36, "hard task paid (" + (done == null ? -1 : done.favor) + ")");
		check(done != null && done.cache != null, "hard task always drops a cache");
		check(L.picks.size() >= 1, "pick stored");
		check(L.deeds.containsKey("first_oath"), "first deed");
		check(L.streak == 1, "streak 1");
		check(ev.get(0).kind.equals("done") || ev.indexOf(done) < ev.indexOf(find(ev, "deed")), "reward event comes before the deed it unlocked");

		// the epic task's due time passes
		now += 3 * 3600000L;
		ev = Engine.process(L, Snapshot.build(data, opts, now), now, api);
		Event missed = find(ev, "miss");
		check(missed != null && missed.debt == 48, "epic missed -> 48 Debt (" + (missed == null ? -1 : missed.debt) + ")");
		check(L.vault.size() == 1 && "c".equals(api.taken.get(0)), "Collector took items");
		check(L.streak == 0, "miss resets streak");
		check(!Grading.tier(L.debt).equals("None"), "debt tier " + Grading.tier(L.debt));

		// finished late: redemption
		now += 3600000;
		data.tasks.set(2, SpData.parseTask(j("{\"id\":\"c\",\"title\":\"Taxes\",\"isDone\":true,\"doneOn\":" + now + ",\"tagIds\":[\"t2\"],\"timeEstimate\":21600000,\"dueWithTime\":" + (now - 3 * 3600000) + ",\"projectId\":\"p1\"}")));
		int debtBefore = L.debt;
		ev = Engine.process(L, Snapshot.build(data, opts, now), now, api);
		Event red = find(ev, "redeem");
		check(red != null && "v1".equals(api.back) && L.vault.isEmpty(), "redeemed returns vault");
		check(L.debt < debtBefore, "redeem refunds debt");

		// ungraded task finished: waits for a grade
		now += 60000;
		data.tasks.add(SpData.parseTask(j("{\"id\":\"d\",\"title\":\"Call landlord\",\"isDone\":true,\"doneOn\":" + now + "}")));
		Engine.process(L, Snapshot.build(data, opts, now), now, api);
		check(!L.awaiting.isEmpty() && L.awaiting.get(0).equals("d"), "ungraded task awaits a grade");
		opts.grades.put("d", 3);
		ev = Engine.process(L, Snapshot.build(data, opts, now), now, api);
		Event d2 = null;
		for (Event e : ev) if (e.kind.equals("done") && "d".equals(e.task)) d2 = e;
		check(d2 != null && d2.grade == 3 && L.awaiting.isEmpty(), "rated task pays out");

		// un-tick reverses
		data.tasks.set(data.tasks.size() - 1, SpData.parseTask(j("{\"id\":\"d\",\"title\":\"Call landlord\",\"isDone\":false}")));
		int fav = L.favor;
		Engine.process(L, Snapshot.build(data, opts, now), now, api);
		check(L.favor < fav, "un-tick takes Favor back");

		// next day: habits judged
		long day2 = now + 86400000L;
		data.counters.get(0).values.put(Days.dayKey(now, 0, ZONE), 2.0);
		ev = Engine.process(L, Snapshot.build(data, opts, day2), day2, api);
		Event hab = find(ev, "habit");
		check(hab != null && hab.favor > 0, "habit kept pays");
		// a day later with no habit logged: miss
		long day3 = day2 + 86400000L;
		ev = Engine.process(L, Snapshot.build(data, opts, day3), day3, api);
		Event hm = find(ev, "habit-miss");
		check(hm != null && hm.debt > 0, "habit missed costs debt");

		// vault forfeits after 72 h
		Ledger.VaultEntry v9 = new Ledger.VaultEntry();
		v9.id = "v9"; v9.labels.add("2 Diamond"); v9.count = 2; v9.forfeit = day3 + 1000;
		L.vault.clear(); L.vault.add(v9);
		Engine.process(L, Snapshot.build(data, opts, day3 + 2000), day3 + 2000, api);
		check(L.vault.isEmpty() && L.lostTotal == 2, "forfeit destroys");

		check(Grading.level(100) == 1 && Grading.level(299) == 1 && Grading.level(300) == 2, "levels");
		check(L.trials != null && L.trials.list.size() == 3, "weekly trials");
		check(Days.weekKey("2026-11-11").equals("2026-11-09"), "week starts monday");
		check(Days.dow("2026-11-11") == 3, "wednesday");

		extraChecks();
		habitPeriodChecks();
		driftChecks();
		alwaysRateChecks();
		deadlineDecisionChecks();
		potatoChecks();
		flowChecks();
		l10nChecks();
		ownVowChecks();
		habitCallChecks();
		timedHabitChecks();
		wellnessChecks();
		subtaskChecks();
		habitSameDayChecks();

		System.out.println(fails == 0 ? "ALL PASSED" : fails + " FAILED: " + failures);
		return fails;
	}

	/** behaviour the handoff lists as easy to lose */
	static void extraChecks() {
		long now = LocalDateTime.of(2026, 11, 11, 10, 0).atZone(ZONE).toInstant().toEpochMilli();
		Snapshot.Opts opts = new Snapshot.Opts();
		opts.zone = ZONE;

		// first contact: an already-passed deadline is history, never punished
		{
			TestApi api = new TestApi();
			SpData d = new SpData();
			d.tags.put("t", "hard");
			d.tasks.add(SpData.parseTask(j("{\"id\":\"x\",\"title\":\"Late\",\"isDone\":false,\"tagIds\":[\"t\"],\"deadlineWithTime\":" + (now - 10 * 3600000L) + "}")));
			Ledger L = new Ledger();
			Engine.process(L, Snapshot.build(d, opts, now), now, api);
			List<Event> ev = Engine.process(L, Snapshot.build(d, opts, now + 60000), now + 60000, api);
			check(find(ev, "miss") == null && L.debt == 0, "deadline before first contact is never punished");
		}

		// anti-dodge: items hidden since the warning become Debt
		{
			TestApi api = new TestApi();
			api.takeCount = 2;
			SpData d = new SpData();
			d.tags.put("t", "medium");
			d.tasks.add(SpData.parseTask(j("{\"id\":\"m\",\"title\":\"Dodge\",\"isDone\":false,\"tagIds\":[\"t\"],\"timeEstimate\":3600000,\"deadlineWithTime\":" + (now + 3600000) + "}")));
			Ledger L = new Ledger();
			Engine.process(L, Snapshot.build(d, opts, now), now, api);
			L.tasks.get("m").stakePeak = 12; // the warning saw 12 items at stake
			long later = now + 4 * 3600000L;
			List<Event> ev = Engine.process(L, Snapshot.build(d, opts, later), later, api);
			Event m = find(ev, "miss");
			// penalty medium 1h = 9; hidden 10 -> ceil(15) capped at 9 -> 9 + 9 = 18
			check(m != null && m.dodged == 10 && m.debt == 18, "anti-dodge adds capped Debt (" + (m == null ? -1 : m.debt) + ")");
		}

		// Ward turns the Collector away and is used up
		{
			TestApi api = new TestApi();
			SpData d = new SpData();
			d.tags.put("t", "hard");
			d.tasks.add(SpData.parseTask(j("{\"id\":\"w\",\"title\":\"Warded\",\"isDone\":false,\"tagIds\":[\"t\"],\"deadlineWithTime\":" + (now + 3600000) + "}")));
			Ledger L = new Ledger();
			Engine.process(L, Snapshot.build(d, opts, now), now, api);
			L.wards = 1;
			long later = now + 4 * 3600000L;
			List<Event> ev = Engine.process(L, Snapshot.build(d, opts, later), later, api);
			Event m = find(ev, "miss");
			check(m != null && m.warded && L.wards == 0 && L.vault.isEmpty() && api.taken.isEmpty(), "Ward blocks the Collector once");
		}

		// Reckoning cap: the first snapshot of a session adds at most 150 Debt
		{
			TestApi api = new TestApi();
			SpData d = new SpData();
			d.tags.put("t", "epic");
			for (int i = 0; i < 6; i++)
				d.tasks.add(SpData.parseTask(j("{\"id\":\"e" + i + "\",\"title\":\"Epic " + i + "\",\"isDone\":false,\"tagIds\":[\"t\"],\"timeEstimate\":21600000,\"deadlineWithTime\":" + (now + 3600000) + "}")));
			Ledger L = new Ledger();
			Engine.process(L, Snapshot.build(d, opts, now), now, api);
			long later = now + 5 * 3600000L;
			Snapshot s = Snapshot.build(d, opts, later);
			s.first = true;
			Engine.process(L, s, later, api);
			check(L.debt == 150, "Reckoning caps Debt at 150 (" + L.debt + ")");
		}

		// grade lock: raising the grade in the last 24 h doesn't raise the penalty
		{
			TestApi api = new TestApi();
			SpData d = new SpData();
			d.tags.put("lo", "easy");
			d.tags.put("hi", "epic");
			d.tasks.add(SpData.parseTask(j("{\"id\":\"g\",\"title\":\"Lock\",\"isDone\":false,\"tagIds\":[\"lo\"],\"timeEstimate\":3600000,\"deadlineWithTime\":" + (now + 3600000) + "}")));
			Ledger L = new Ledger();
			Engine.process(L, Snapshot.build(d, opts, now), now, api);
			d.tasks.set(0, SpData.parseTask(j("{\"id\":\"g\",\"title\":\"Lock\",\"isDone\":false,\"tagIds\":[\"hi\"],\"timeEstimate\":3600000,\"deadlineWithTime\":" + (now + 3600000) + "}")));
			long later = now + 4 * 3600000L;
			List<Event> ev = Engine.process(L, Snapshot.build(d, opts, later), later, api);
			Event m = find(ev, "miss");
			check(m != null && m.debt == 6, "grade raised late keeps the easy penalty (" + (m == null ? -1 : m.debt) + ")");
		}

		// rest day: nothing judged
		{
			TestApi api = new TestApi();
			SpData d = new SpData();
			d.tags.put("t", "hard");
			String today = Days.dayKey(now, 0, ZONE);
			d.tasks.add(SpData.parseTask(j("{\"id\":\"r\",\"title\":\"Rest\",\"isDone\":false,\"tagIds\":[\"t\"],\"deadlineDay\":\"" + today + "\"}")));
			Ledger L = new Ledger();
			Engine.process(L, Snapshot.build(d, opts, now), now, api);
			check(Engine.setRestDay(L, today) == null, "rest day set");
			long tomorrow = now + 86400000L;
			List<Event> ev = Engine.process(L, Snapshot.build(d, opts, tomorrow), tomorrow, api);
			check(find(ev, "miss") == null, "deadline on a rest day is not punished");
			Engine.setRestDay(L, Days.addDays(today, 1));
			check(Engine.setRestDay(L, Days.addDays(today, 2)) != null, "only two rest days a month");
		}

		// streak shield saves the daily streak once
		{
			TestApi api = new TestApi();
			Ledger L = new Ledger();
			SpData d = new SpData();
			Engine.process(L, Snapshot.build(d, opts, now), now, api);
			L.streak = 4; L.streakDay = Days.addDays(Days.dayKey(now, 0, ZONE), -1); L.shields = 1;
			L.lastToday = L.streakDay;
			long nextDay = now + 86400000L;
			List<Event> ev = Engine.process(L, Snapshot.build(d, opts, nextDay), nextDay, api);
			check(find(ev, "shield") != null && L.streak == 4 && L.shields == 0, "Streak Shield saves the streak");
		}

		// level-up from lifetime Favor gives a cache; every 5th is rare
		{
			TestApi api = new TestApi();
			Ledger L = new Ledger();
			L.lifetime = Grading.levelThreshold(5);
			List<Event> ev = Engine.checkLevels(L, api, now);
			long rares = ev.stream().filter(e -> e.kind.equals("levelup") && "rare".equals(e.rarity)).count();
			check(L.level == 5 && rares == 1 && L.picks.size() == 5, "levels 1-5 give five caches, one rare");
		}

		// loot roll: patron weighting and option count
		{
			Seq s = new Seq();
			Loot.Env env = new Loot.Env();
			env.rng = s::next;
			env.options = 4;
			Ledger.Pick p = Loot.roll("rare", "Miner", "test", env, false);
			check(p.options.size() == 4, "level-10 caches deal four cards");
			Ledger.Pick b = Loot.roll("uncommon", "Farmer", "test", env, true);
			check(b.options.stream().allMatch(o -> o.kind.equals("boon")), "Boon Draught deals only boons");
		}

		// ledger survives a JSON round trip
		{
			Ledger L = new Ledger();
			L.favor = 12; L.restDays.add("2026-11-12"); L.deeds.put("ten", 5L);
			Ledger.Pick p = new Ledger.Pick(); p.id = "p1"; p.rarity = "rare"; L.picks.add(p);
			Ledger back = Json.GSON.fromJson(Json.GSON.toJson(L), Ledger.class).upgrade();
			check(back.favor == 12 && back.restDays.contains("2026-11-12") && back.picks.get(0).rarity.equals("rare"), "ledger JSON round trip");
			check(Json.gunzip(Json.gzip("héllo")).equals("héllo"), "gzip round trip");
		}

		// text validator: user data can never carry formatting codes into the UI
		{
			String evil = "Pay §krent§r now\nplease";
			check(Text.isSafe(Text.safe(evil)) && Text.safe(evil).equals("Pay rent now please"), "titles are stripped of formatting codes");
		}

		// a weekday map like "-xxxxx-" (Mon-Fri) from SP
		{
			SpData.Counter c = SpData.parseCounter(j("{\"id\":\"h\",\"title\":\"Run (hard)\",\"streakWeekDays\":{\"1\":true,\"2\":true,\"3\":true,\"4\":true,\"5\":true,\"0\":false,\"6\":false},\"streakMinValue\":1800000,\"type\":\"StopWatch\"}"));
			check(c.weekdays != null && !c.weekdays[0] && c.weekdays[1] && !c.weekdays[6] && c.stopwatch && c.target == 1800000, "Mon-Fri stopwatch habit parsed");
		}

		// day keys follow the rollover hour
		{
			long early = LocalDateTime.of(2026, 11, 12, 3, 0).atZone(ZONE).toInstant().toEpochMilli();
			check(Days.dayKey(early, 4, ZONE).equals("2026-11-11"), "3 am counts as yesterday with rollover 4");
			check(Days.countdown(-(2 * 3600000L + 13 * 60000L)).equals("2h 13m overdue"), "countdown text");
		}
	}

	static long at(int y, int mo, int d, int h) { return LocalDateTime.of(y, mo, d, h, 0).atZone(ZONE).toInstant().toEpochMilli(); }

	static Snapshot.Opts opts0() {
		Snapshot.Opts o = new Snapshot.Opts();
		o.zone = ZONE;
		return o;
	}

	/** weekly, monthly and every-N-days habits (Oathbound 1.1.0) */
	static void habitPeriodChecks() {
		Grading.HabitSpec a = Grading.parseHabitTitle("Gym (hard, 3/week)");
		check(a.grade == 4 && "week".equals(a.period) && a.n == 3 && a.clean.equals("Gym"), "Gym (hard, 3/week) parsed");
		Grading.HabitSpec b = Grading.parseHabitTitle("Call mom (easy) (2/month)");
		check(b.grade == 2 && "month".equals(b.period) && b.n == 2 && b.clean.equals("Call mom"), "two bracket groups parsed");
		Grading.HabitSpec c = Grading.parseHabitTitle("Water plants (every other day)");
		check("days".equals(c.period) && c.every == 2, "every other day parsed");
		check("week".equals(Grading.parseHabitTitle("Run (3 times a week)").period) && Grading.parseHabitTitle("Run (3x week)").n == 3, "3 times a week / 3x week");
		check(Grading.parseHabitTitle("Read (the good stuff)").clean.equals("Read (the good stuff)"), "other brackets stay part of the name");

		TestApi api = new TestApi();
		Snapshot.Opts opts = opts0();
		long monday = at(2026, 11, 2, 15);
		SpData d = new SpData();
		d.counters.add(SpData.parseCounter(j("{\"id\":\"gym\",\"title\":\"Gym (hard, 3/week)\",\"isEnabled\":true,\"countOnDay\":{},\"streakMinValue\":1}")));
		d.counters.add(SpData.parseCounter(j("{\"id\":\"mom\",\"title\":\"Call mom (easy, 2/week)\",\"isEnabled\":true,\"countOnDay\":{},\"streakMinValue\":1}")));
		d.counters.add(SpData.parseCounter(j("{\"id\":\"plants\",\"title\":\"Water plants (every 2 days)\",\"isEnabled\":true,\"countOnDay\":{},\"streakMinValue\":1}")));
		Snapshot snap0 = Snapshot.build(d, opts, monday);
		check("week".equals(snap0.habits.get(0).period) && snap0.habits.get(0).n == 3, "3/week parsed into the snapshot");
		Ledger L = new Ledger();
		Engine.process(L, snap0, monday, api);
		java.util.function.IntFunction<String> day = n -> Days.dayKey(monday + n * 86400000L, 0, ZONE);
		d.counters.get(0).values.put(day.apply(0), 1.0); d.counters.get(0).values.put(day.apply(2), 1.0); d.counters.get(0).values.put(day.apply(4), 1.0);
		d.counters.get(1).values.put(day.apply(1), 1.0);
		d.counters.get(2).values.put(day.apply(0), 1.0); d.counters.get(2).values.put(day.apply(2), 1.0);
		List<Event> evs = new ArrayList<>();
		for (int n = 1; n <= 8; n++) {
			long t = monday + n * 86400000L;
			evs.addAll(Engine.process(L, Snapshot.build(d, opts, t), t, api));
		}
		Event goal = null, momMiss = null, plantsMiss = null;
		boolean gymMiss = false;
		int dailyPay = 0;
		for (Event e : evs) {
			if (e.kind.equals("habit-goal") && "gym".equals(e.task)) goal = e;
			if (e.kind.equals("habit-miss") && "mom".equals(e.task)) momMiss = e;
			if (e.kind.equals("habit-miss") && "gym".equals(e.task)) gymMiss = true;
			if (e.kind.equals("habit") && "gym".equals(e.task)) dailyPay++;
			if (e.kind.equals("habit-miss") && "plants".equals(e.task)) plantsMiss = e;
		}
		check(dailyPay == 3, "each gym day paid (" + dailyPay + ")");
		check(goal != null && goal.done == 3 && goal.goal == 3 && goal.favor > 0, "weekly goal reached and paid a bonus");
		check(!gymMiss, "no daily misses for a weekly habit");
		check(momMiss == null, "1 of 2 is half: no penalty");
		check(plantsMiss != null && plantsMiss.debt > 0, "every-2-days habit missed a window");
		Snapshot.SHabit h = new Snapshot.SHabit();
		h.period = "week"; h.n = 3; h.target = 1;
		Engine.PeriodProgress p = Engine.periodProgress(L, h, day.apply(4), day.apply(4), monday + 4 * 86400000L);
		check(p.goal() == 2, "first week prorated (goal " + p.goal() + " for 3 of 7 days)");
		Snapshot.SHabit m = new Snapshot.SHabit();
		m.period = "month"; m.n = 2; m.target = 1;
		Engine.PeriodProgress pm = Engine.periodProgress(new Ledger(), m, "2026-11-01", "2026-11-12", 0);
		check(pm.start().equals("2026-11-01") && pm.finish().equals("2026-11-30") && pm.goal() == 2, "monthly period spans the calendar month");
	}

	/** drifting tasks and date promises */
	static void driftChecks() {
		TestApi api = new TestApi();
		Snapshot.Opts opts = opts0();
		Config cfg = new Config();
		Ledger L = new Ledger();
		long t0 = at(2026, 11, 2, 15);
		SpData d = new SpData();
		d.tasks.add(SpData.parseTask(j("{\"id\":\"x\",\"title\":\"Clean garage\",\"isDone\":false}")));
		d.tasks.add(SpData.parseTask(j("{\"id\":\"y\",\"title\":\"Renew passport\",\"isDone\":false}")));
		d.tasks.add(SpData.parseTask(j("{\"id\":\"z\",\"title\":\"Has a deadline\",\"isDone\":false,\"deadlineDay\":\"2026-11-30\"}")));
		opts.recs = L.tasks;
		Engine.process(L, Snapshot.build(d, opts, t0), t0, api);
		long t6 = t0 + 6 * 86400000L;
		Engine.process(L, Snapshot.build(d, opts, t6), t6, api);
		check(Engine.drifting(L, Snapshot.build(d, opts, t6).tasks, t6, cfg).isEmpty(), "not drifting before 7 days");
		long t8 = t0 + 8 * 86400000L;
		Snapshot sn = Snapshot.build(d, opts, t8);
		Engine.process(L, sn, t8, api);
		List<Engine.Drifting> dr = Engine.drifting(L, sn.tasks, t8, cfg);
		check(dr.size() == 2 && dr.get(0).days() >= 7, "two undecided tasks are asked about after a week (the one with an SP deadline isn't)");
		Engine.promise(L, "x", 3, t8);
		Engine.snooze(L, "y", 14, t8);
		check(Engine.drifting(L, sn.tasks, t8, cfg).isEmpty(), "answered tasks stop drifting");
		check(Engine.promises(L, sn.tasks).size() == 1, "promise listed");
		long t9 = t8 + 86400000L;
		d.tasks.set(0, SpData.parseTask(j("{\"id\":\"x\",\"title\":\"Clean garage\",\"isDone\":false,\"dueDay\":\"2026-11-20\"}")));
		int fav0 = L.favor;
		List<Event> ev9 = Engine.process(L, Snapshot.build(d, opts, t9), t9, api);
		check(find(ev9, "plan-kept") != null && L.favor > fav0 && L.tasks.get("x").plan == null, "promise kept pays Favor");
		check("deadline".equals(L.tasks.get("x").kind) && Snapshot.build(d, opts, t9).tasks.get(0).deadline != null,
			"the date given after a promise counts as a real deadline");
		Engine.promise(L, "y", 1, t9);
		long t11 = t9 + 2 * 86400000L;
		List<Event> ev11 = Engine.process(L, Snapshot.build(d, opts, t11), t11, api);
		Event broke = find(ev11, "plan-missed");
		check(broke != null && broke.debt == 3, "broken promise: 3 Debt");
		check(Engine.drifting(L, Snapshot.build(d, opts, t11).tasks, t11, cfg).isEmpty(), "snoozed for 3 days after a broken promise");
		long t15 = t11 + 4 * 86400000L;
		check(Engine.drifting(L, Snapshot.build(d, opts, t15).tasks, t15, cfg).size() == 1, "asked again afterwards");
		Engine.someday(L, "y");
		check(Engine.drifting(L, Snapshot.build(d, opts, t15).tasks, t15, cfg).isEmpty(), "tasks that need no deadline are never asked about again");
	}

	/** the player always sets the difficulty (Oathbound 1.2.0) */
	static void alwaysRateChecks() {
		Ledger L = new Ledger();
		long t0 = at(2026, 11, 2, 15);
		java.util.Map<String, Integer> carried = new java.util.HashMap<>();
		carried.put("minecraft:iron_ingot", 10);
		double[] tookShare = {-1};
		TestApi api = new TestApi() {
			@Override public java.util.Map<String, Integer> carried() { return new java.util.HashMap<>(carried); }
			@Override public Ledger.VaultEntry take(double share, Snapshot.STask t) {
				tookShare[0] = share;
				int n = Engine.expectedTake(carried, share);
				if (n <= 0) return null;
				Ledger.VaultEntry v = new Ledger.VaultEntry();
				v.id = "v4"; v.labels.add(n + " Iron Ingot"); v.count = n;
				return v;
			}
		};
		Snapshot.Opts o = opts0();
		o.graceMin = 0;
		o.gradeTags = new java.util.HashMap<>();
		SpData d = new SpData();
		d.tasks.add(SpData.parseTask(j("{\"id\":\"m\",\"title\":\"Unrated with deadline\",\"deadlineWithTime\":" + (t0 + 3600000) + ",\"timeEstimate\":3600000}")));
		d.tasks.add(SpData.parseTask(j("{\"id\":\"f\",\"title\":\"Unrated, finished late\",\"deadlineWithTime\":" + (t0 + 3600000) + "}")));
		Engine.process(L, Snapshot.build(d, o, t0), t0, api);
		long t1 = t0 + 2 * 3600000L;
		List<Event> ev = Engine.process(L, Snapshot.build(d, o, t1), t1, api);
		int pend = 0;
		boolean anyMiss = false;
		for (Event e : ev) { if (e.kind.equals("miss-pending")) pend++; if (e.kind.equals("miss")) anyMiss = true; }
		check(!anyMiss, "no miss without a grade");
		check(pend == 2 && L.debt == 0, "unrated misses are held, no Debt yet");
		check(L.awaiting.size() == 2, "both wait for a rating");
		carried.put("minecraft:iron_ingot", 4); // 6 ingots hidden in a chest before rating
		o.grades.put("m", 4);
		long t2 = t1 + 3600000L;
		ev = Engine.process(L, Snapshot.build(d, o, t2), t2, api);
		Event m = null;
		for (Event e : ev) if (e.kind.equals("miss") && "m".equals(e.task)) m = e;
		double w = Grading.weight(4, 3600000, 0, null);
		check(m != null && tookShare[0] == 0.15, "settled as hard: Collector share 15 %");
		// expected from what was carried at the deadline: ceil(10 * 0.15) = 2; taken now ceil(4 * 0.15) = 1 -> 1 hidden
		check(m != null && m.debt == Grading.penalty(4, w) + 2 && m.dodged == 1, "hiding items after the deadline adds Debt (" + (m == null ? -1 : m.debt) + ")");
		d.tasks.set(1, SpData.parseTask(j("{\"id\":\"f\",\"title\":\"Unrated, finished late\",\"isDone\":true,\"doneOn\":" + t2 + ",\"deadlineWithTime\":" + (t0 + 3600000) + "}")));
		tookShare[0] = -1;
		Engine.process(L, Snapshot.build(d, o, t2 + 1000), t2 + 1000, api);
		check(L.awaiting.contains("f"), "finished unrated task still waits");
		o.grades.put("f", 2);
		ev = Engine.process(L, Snapshot.build(d, o, t2 + 2000), t2 + 2000, api);
		boolean fm = false, fr = false;
		for (Event e : ev) { if (e.kind.equals("miss") && "f".equals(e.task)) fm = true; if (e.kind.equals("redeem") && "f".equals(e.task)) fr = true; }
		check(fm && fr && tookShare[0] == -1, "finished late: miss then redemption, Collector not involved");
		check(L.awaiting.isEmpty(), "nothing left to rate");
	}

	/** scheduling and deadlines are separate: only a real deadline can be missed (Vowkeeper 1.2.0) */
	static void deadlineDecisionChecks() {
		TestApi api = new TestApi();
		Snapshot.Opts o = opts0();
		o.graceMin = 0;
		Config cfg = new Config();
		Ledger L = new Ledger();
		o.recs = L.tasks;
		long t0 = at(2026, 11, 2, 10);
		SpData d = new SpData();
		d.tags.put("t", "hard");
		// planned for today in SP (what SP's Today list does), never confirmed as a deadline
		d.tasks.add(SpData.parseTask(j("{\"id\":\"p\",\"title\":\"Planned only\",\"isDone\":false,\"tagIds\":[\"t\"],\"dueDay\":\"2026-11-02\"}")));
		d.tasks.add(SpData.parseTask(j("{\"id\":\"q\",\"title\":\"Planned, confirmed\",\"isDone\":false,\"tagIds\":[\"t\"],\"dueDay\":\"2026-11-03\"}")));
		d.tasks.add(SpData.parseTask(j("{\"id\":\"n\",\"title\":\"Shopping list\",\"isDone\":false,\"dueDay\":\"2026-11-02\"}")));
		d.tasks.add(SpData.parseTask(j("{\"id\":\"f\",\"title\":\"Learn the ukulele\",\"isDone\":false}")));
		d.tasks.add(SpData.parseTask(j("{\"id\":\"late\",\"title\":\"Plan already past\",\"isDone\":false,\"tagIds\":[\"t\"],\"dueDay\":\"2026-11-01\"}")));
		Engine.process(L, Snapshot.build(d, o, t0), t0, api);
		Snapshot s0 = Snapshot.build(d, o, t0);
		check(s0.tasks.get(0).deadline == null && s0.tasks.get(0).planned != null, "a planned day is a plan, not a deadline");
		Engine.decide(L, "q", "deadline", t0);
		Engine.decide(L, "n", "note", t0);
		Engine.decide(L, "f", "free", t0);
		Engine.decide(L, "late", "deadline", t0 + 86400000L);
		View v = View.build(L, d, o, cfg, t0, g -> View.Stake.NONE);
		check("open".equals(v.row("p").group) && "note".equals(v.row("n").group) && "open".equals(v.row("f").group),
			"tasks without a deadline and notes get their own sections, not 'today'");
		check("week".equals(v.row("q").group) || "today".equals(v.row("q").group), "a confirmed date is listed as a deadline");
		check(v.row("p").penalty == 0 && v.row("q").penalty > 0, "only the confirmed deadline shows a risk");
		// three days later: nothing was finished
		long t3 = t0 + 3 * 86400000L;
		List<Event> ev = Engine.process(L, Snapshot.build(d, o, t3), t3, api);
		int misses = 0;
		String missed = null;
		for (Event e : ev) if (e.kind.equals("miss") || e.kind.equals("miss-pending")) { misses++; missed = e.task; }
		check(misses == 1 && "q".equals(missed), "only the confirmed deadline is punished (" + misses + ")");
		check(Snapshot.build(d, o, t3).tasks.get(4).deadline == null, "a date that had already passed when confirmed is never binding");
		// asked about only undecided tasks, after a week
		long t8 = t0 + 8 * 86400000L;
		Snapshot s8 = Snapshot.build(d, o, t8);
		Engine.process(L, s8, t8, api);
		List<Engine.Drifting> dr = Engine.drifting(L, s8.tasks, t8, cfg);
		check(dr.size() == 1 && dr.get(0).id().equals("p") && dr.get(0).planned() != null, "only the undecided task is asked about (with its planned date)");
		// a note that gets ticked off pays nothing and asks nothing
		d.tasks.set(2, SpData.parseTask(j("{\"id\":\"n\",\"title\":\"Shopping list\",\"isDone\":true,\"doneOn\":" + t8 + "}")));
		// a free task finished and rated pays like any other
		d.tasks.set(3, SpData.parseTask(j("{\"id\":\"f\",\"title\":\"Learn the ukulele\",\"isDone\":true,\"doneOn\":" + t8 + "}")));
		o.grades.put("f", 3);
		int fav = L.favor;
		ev = Engine.process(L, Snapshot.build(d, o, t8 + 60000), t8 + 60000, api);
		boolean notePaid = false, freePaid = false;
		for (Event e : ev) if (e.kind.equals("done")) { if ("n".equals(e.task)) notePaid = true; if ("f".equals(e.task)) freePaid = true; }
		check(!notePaid && !L.awaiting.contains("n"), "a list or note is never paid or asked about");
		check(freePaid && L.favor > fav, "a task without a deadline still pays when it's done");
		// an old 1.1.0 save: "someday" becomes "no deadline needed"
		Ledger old = new Ledger();
		Ledger.TaskRec sr = new Ledger.TaskRec();
		sr.someday = true;
		old.tasks.put("s", sr);
		old.upgrade();
		check("free".equals(old.tasks.get("s").kind), "1.1.0 someday tasks carry over as 'no deadline needed'");
	}

	/** the Potato Timer (pomodoro) */
	static Ledger.FlowTask ft(String id, String title, int est) {
		Ledger.FlowTask q = new Ledger.FlowTask();
		q.id = id; q.title = title; q.est = est;
		return q;
	}

	/** Task Flow: several tasks in a row, fitted into timer sessions, with a rating for each estimate */
	static void flowChecks() {
		TestApi api = new TestApi();
		Config cfg = new Config();
		long M = 60000L;
		long t = at(2026, 11, 2, 10);
		check(Pomodoro.roundUp(1) == 5 && Pomodoro.roundUp(25) == 25 && Pomodoro.roundUp(26) == 30 && Pomodoro.roundUp(0) == 5, "estimates are rounded up to 5 minutes");
		check(Pomodoro.sessionsFor(25, 25) == 1 && Pomodoro.sessionsFor(30, 25) == 2 && Pomodoro.sessionsFor(70, 25) == 3, "minutes are fitted into whole sessions, rounded up");
		check("spot".equals(Pomodoro.rate(25, 22)) && "spot".equals(Pomodoro.rate(25, 30)) && "close".equals(Pomodoro.rate(25, 34))
			&& "off".equals(Pomodoro.rate(25, 50)) && "off".equals(Pomodoro.rate(60, 20)), "estimate ratings: spot on, close, off");
		check(Pomodoro.flowReward(cfg, 25) == 10 && Pomodoro.reward(cfg, 25) == 8, "a flow session pays more than a plain session (10 vs 8)");

		Ledger L = new Ledger();
		Snapshot.Opts o = opts0();
		o.recs = L.tasks;
		SpData d = new SpData();
		d.tasks.add(task("A", "Write report", null, false, 0, null));
		d.tasks.add(task("B", "Answer mail", null, false, 0, null));
		d.tasks.add(task("C", "File taxes", null, false, 0, null));
		List<Ledger.FlowTask> q = new ArrayList<>(List.of(ft("A", "Write report", 22), ft("B", "Answer mail", 10), ft("C", "File taxes", 15)));
		check(Pomodoro.startFlow(L, 25, 5, 15, false, q, t) && Pomodoro.flow(L.pomo), "a flow starts");
		check(L.pomo.queue.get(0).est == 25 && L.pomo.planned == 2, "25 + 10 + 15 minutes: 2 sessions planned");
		check(!Pomodoro.startFlow(L, 25, 5, 15, false, q, t), "a second flow can't start while one runs");
		check(Pomodoro.flowCheck(L, Snapshot.build(d, o, t + 10 * M), t + 10 * M, cfg, api).isEmpty() && Pomodoro.current(L.pomo).id.equals("A"), "nothing finished: the first task is the current one");
		// A is finished after 24 minutes of focus (noticed a moment later)
		d.tasks.set(0, task("A", "Write report", null, true, t + 24 * M, null));
		int fav = L.favor;
		List<Event> ev = Pomodoro.flowCheck(L, Snapshot.build(d, o, t + 24 * M + 20000), t + 24 * M + 20000, cfg, api);
		Event est = find(ev, "flow-est");
		check(est != null && "spot".equals(est.rarity) && est.done == 24 && L.favor == fav + 5, "24 of 25 minutes: spot on, +5 Favor");
		check(Pomodoro.current(L.pomo).id.equals("B"), "the flow moves on to the next task");
		// session 1 ends, break, session 2 starts; B is finished 12 minutes into session 2 -> 1 + 12 = 13 focus minutes
		ev = Pomodoro.tick(L, t + 25 * M, cfg, api);
		check(find(ev, "pomo") != null && find(ev, "pomo").favor == 10 && find(ev, "pomo").flow, "a flow session pays +10");
		Pomodoro.tick(L, t + 30 * M, cfg, api);
		d.tasks.set(1, task("B", "Answer mail", null, true, t + 42 * M, null));
		ev = Pomodoro.flowCheck(L, Snapshot.build(d, o, t + 42 * M), t + 42 * M, cfg, api);
		est = find(ev, "flow-est");
		check(est != null && est.done == 13 && "close".equals(est.rarity) && est.favor == 3, "breaks don't count: 13 focus minutes for a 10-minute estimate is close (+3)");
		// C takes much longer than planned: the flow adds sessions instead of ending
		ev = Pomodoro.tick(L, t + 55 * M, cfg, api);
		check(Pomodoro.flow(L.pomo) && L.pomo.planned == 3 && find(ev, "pomo-flow") == null, "tasks left after the planned sessions: one more session is added");
		Pomodoro.tick(L, t + 60 * M, cfg, api);
		Pomodoro.tick(L, t + 85 * M, cfg, api);
		Pomodoro.tick(L, t + 90 * M, cfg, api);
		check(Pomodoro.working(L.pomo) && L.pomo.planned == 4, "and another, while the task is still open");
		// C is finished 10 minutes into session 4: 13 + 25 + 10 = 48 focus minutes for a 15-minute estimate
		long s4 = L.pomo.phaseStart;
		d.tasks.set(2, task("C", "File taxes", null, true, s4 + 10 * M, null));
		fav = L.favor;
		int flows = L.stats.flows;
		ev = Pomodoro.flowCheck(L, Snapshot.build(d, o, s4 + 10 * M), s4 + 10 * M, cfg, api);
		est = find(ev, "flow-est");
		Event done = find(ev, "flow-done");
		check(est != null && "off".equals(est.rarity) && est.favor == 0, "a wrong estimate pays nothing (and costs nothing)");
		check(done != null && !Pomodoro.active(L.pomo) && L.stats.flows == flows + 1, "every task finished: the flow is complete");
		check(done != null && done.favor == 4 + 12 && L.favor == fav + 16, "finish bonus: 4 per task, plus the used part of the running session (10 of 25 min -> +4)");
		check(L.pomo.queue.size() == 3 && "off".equals(L.pomo.queue.get(2).rating), "the results stay readable after the flow");

		// out of turn, gone, stopping, and too long
		Ledger L2 = new Ledger();
		SpData d2 = new SpData();
		d2.tasks.add(task("A", "One", null, false, 0, null));
		d2.tasks.add(task("B", "Two", null, true, t + 5 * M, null));
		d2.tasks.add(task("C", "Three", null, false, 0, null));
		Snapshot.Opts o2 = opts0();
		o2.recs = L2.tasks;
		Pomodoro.startFlow(L2, 25, 5, 15, true, new ArrayList<>(List.of(ft("A", "One", 10), ft("B", "Two", 10), ft("C", "Three", 10), ft("D", "Four", 10))), t);
		ev = Pomodoro.flowCheck(L2, Snapshot.build(d2, o2, t + 6 * M), t + 6 * M, cfg, api);
		check("early".equals(L2.pomo.queue.get(1).rating) && "gone".equals(L2.pomo.queue.get(3).rating) && find(ev, "flow-est") == null && L2.favor == 0,
			"a task finished out of turn or deleted in SP gets no estimate rating");
		check(Pomodoro.current(L2.pomo).id.equals("A") && L2.pomo.lock, "the current task stays the first unfinished one");
		Pomodoro.stop(L2);
		check(!Pomodoro.flow(L2.pomo) && Pomodoro.flowCheck(L2, Snapshot.build(d2, o2, t + 7 * M), t + 7 * M, cfg, api).isEmpty(), "a stopped flow rates nothing more");
		List<Ledger.FlowTask> big = new ArrayList<>();
		for (int i = 0; i < 5; i++) big.add(ft("X" + i, "Big " + i, 120));
		check(!Pomodoro.startFlow(new Ledger(), 25, 5, 15, false, big, t), "a flow that needs more than 16 sessions doesn't start");
		Ledger L3 = new Ledger();
		Pomodoro.start(L3, 25, 5, 15, 2, false, t);
		check(!Pomodoro.flow(L3.pomo) && L3.pomo.queue == null, "a plain Potato Timer run has no task list");
	}

	/** German: whole sentences, templates with numbers and titles, upper case, dates, and nothing swallowed by mistake */
	static void l10nChecks() {
		String de = "de";
		check("Schwüre".equals(L10n.tr(de, "Vows")), "a plain word is translated");
		check("Dann: +10 Gunst und eine Pause von 5 Minuten.".equals(L10n.tr(de, "Then: +10 Favor and a 5-minute break.")), "a template with numbers");
		check("Du bist jetzt: Heimgesucht".equals(L10n.tr(de, "You are now Haunted")), "a known phrase inside a template is translated too");
		check("SCHULD: 60 (UNRUHIG)".equals(L10n.tr(de, "DEBT: 60 (UNSETTLED)")), "upper-case headings");
		check("SELTENE BEUTETRUHE".equals(L10n.tr(de, "RARE LOOT CACHE")), "rarity in a heading");
		check("5T".equals(L10n.tr(de, "5d")) && "Verpasst: Hund".equals(L10n.tr(de, "Verpasst: Hund")), "short templates only take numbers");
		check("Lion".equals(L10n.tr(de, "Lion")) && "Write report".equals(L10n.tr(de, "Write report")), "unknown text stays as it is");
		check("Frist: Mo. 16. Nov. 14:30".equals(L10n.tr(de, "Deadline: Mon 16 Nov 14:30")), "dates in German");
		String miss = L10n.tr(de, "Missed: Write report. +12 Debt. The Collector took 3 Iron Ingot. 72 h to win them back. You are now Restless.");
		check("Verpasst: Write report. +12 Schuld. Der Eintreiber nahm 3 Iron Ingot. 72 h, um sie zurückzuholen. Du bist jetzt: Rastlos.".equals(miss), "a miss with what the Collector took: " + miss);
		check("Then: +10 Favor and a 5-minute break.".equals(L10n.tr("en", "Then: +10 Favor and a 5-minute break.")), "English stays English");
		check("Ereignis: noch 3 Tage".equals(L10n.tr(de, "Ereignis: noch 3 Tage")), "German text isn't translated twice");
		String flow = L10n.tr(de, "Took 24 min of focus, planned 25 min. Spot on: +5 Favor.");
		check(flow.startsWith("24 Min. Fokus gebraucht, 25 Min. geplant"), "Task Flow rating: " + flow);
		check("in 3T 4h".equals(L10n.tr(de, "in 3d 4h")) && "3T 4h überfällig".equals(L10n.tr(de, "3d 4h overdue")), "countdowns");
	}

	/** Vowkeeper's own list: made in the game, judged by the same engine */
	static void ownVowChecks() {
		TestApi api = new TestApi();
		long M = 60000L, H = 60 * M, D = 24 * H;
		long t = at(2026, 11, 2, 10);
		OwnVows own = new OwnVows();
		String[] id = new String[1];
		check(own.make("", null, 3, 0, null, null, false, t, id) != null, "a vow needs a name");
		check(own.make("Report", null, 4, 60, t - M, null, false, t, id) != null, "a deadline must be in the future");
		check(own.make("Report", null, 4, 60, t + 3 * D, null, false, t, id) == null && id[0] != null, "a vow is made");
		String rep = id[0];
		check(own.make("Draft", rep, 2, 20, null, null, false, t, id) == null && "Draft".equals(own.vow(id[0]).title) && rep.equals(own.vow(id[0]).parent), "a subtask is made");
		String draft = id[0];
		check(own.done(rep, true, t + 5 * M, 10) != null, "a fresh vow can't be ticked off (it settles 10 minutes)");
		check(own.done(rep, true, t + 5 * M, 0) == null && own.done(rep, false, t + 5 * M, 0) == null, "with no settle time it can (and be un-ticked)");
		check(own.delete(draft, t + M) == null && own.vow(draft) == null, "a vow without a near deadline can be deleted");
		check(own.edit(rep, "Report", 60, t + 4 * D, null, false, t + M) == null && own.vow(rep).deadline == t + 4 * D, "a deadline can be moved while it's far");
		long late = t + 4 * D - 10 * H;
		check(own.edit(rep, "Report", 60, t + 5 * D, null, false, late) != null, "in its last day a deadline can't be moved later");
		check(own.edit(rep, "Report", 60, null, null, false, late) != null && own.delete(rep, late) != null, "in its last day it can't be removed or deleted");
		check(own.edit(rep, "Report", 60, t + 4 * D - 5 * H, null, false, late) == null, "it can be moved earlier");

		// judged like Super Productivity's tasks
		Ledger L = new Ledger();
		Snapshot.Opts o = opts0();
		o.recs = L.tasks;
		o.grades = L.grades;
		o.graceMin = 0;
		own.make("Gym", null, 0, 0, null, null, false, t, id);
		String gymTask = id[0];
		own.make("Shopping list", null, 0, 0, null, null, true, t, id);
		String list = id[0];
		L.grades.put(rep, 4);
		SpData d = own.toSpData(ZONE.getId(), t, List.of("note"));
		Engine.process(L, Snapshot.build(d, o, t + M), t + M, api);
		Snapshot s = Snapshot.build(d, o, t + M);
		Snapshot.STask sRep = null, sList = null;
		for (Snapshot.STask x : s.tasks) { if (x.id.equals(rep)) sRep = x; if (x.id.equals(list)) sList = x; }
		check(sRep != null && sRep.deadline != null && sRep.explicit, "a deadline set in the game binds by itself");
		check(sList != null && sList.note, "a vow marked as a list is a note");
		check(sRep.est == 60 * M, "its estimate counts");
		long t2 = t + 30 * M;
		own.done(rep, true, t2, 10);
		d = own.toSpData(ZONE.getId(), t2, List.of("note"));
		int fav = L.favor;
		List<Event> ev = Engine.process(L, Snapshot.build(d, o, t2), t2, api);
		check(doneEvents(ev, rep) == 1 && L.favor > fav, "ticking it off in the game pays");
		// a missed deadline
		own.make("Taxes", null, 2, 30, t + 2 * D, null, false, t2, id);
		String tax = id[0];
		L.grades.put(tax, 2);
		Engine.process(L, Snapshot.build(own.toSpData(ZONE.getId(), t2, null), o, t2 + M), t2 + M, api);
		long after = t + 2 * D + H;
		ev = Engine.process(L, Snapshot.build(own.toSpData(ZONE.getId(), after, null), o, after), after, api);
		Event miss = find(ev, "miss");
		check(miss != null && tax.equals(miss.task) && L.debt > 0, "a missed deadline costs Debt");
		check(own.kinds().get(gymTask).equals("free") && own.kinds().get(list).equals("note"), "no deadline = decided as free; a list = note");

		// routines: grade and schedule go through the same habit rules
		own.makeRoutine("Read", 3, "week", 3, 2, null, t, id);
		OwnVows.Routine read = own.routine(id[0]);
		check(own.makeRoutine("Run", 0, "daily", 1, 2, null, t, id) != null, "a routine needs a difficulty");
		check(own.makeRoutine("Run", 3, "daily", 1, 2, new boolean[7], t, id) != null, "a daily routine needs a weekday");
		check(OwnVows.bracket(read).equals(" (medium, 3/week)"), "the routine's bracket");
		Grading.HabitSpec hs = Grading.parseHabitTitle(read.title + OwnVows.bracket(read));
		check(hs.grade == 3 && "week".equals(hs.period) && hs.n == 3 && hs.clean.equals("Read"), "the engine reads it back");
		String day = Days.dayKey(after, 0, ZONE);
		own.logRoutine(read.id, day, true);
		SpData rd = own.toSpData(ZONE.getId(), after, null);
		SpData.Counter c = null;
		for (SpData.Counter x : rd.counters) if (x.id.equals(read.id)) c = x;
		check(c != null && c.values.getOrDefault(day, 0.0) >= c.target, "a logged day reaches the target");
		own.logRoutine(read.id, day, false);
		check(own.toSpData(ZONE.getId(), after, null).counters.get(0).values.isEmpty(), "un-logging removes it");
		own.makeRoutine("Water", 1, "days", 1, 14, null, t, id);
		check(OwnVows.bracket(own.routine(id[0])).equals(" (trivial, every 14 days)") && Grading.parseHabitTitle("Water (trivial, every 14 days)").every == 14, "once every two weeks");
	}

	/** timed habits: "proportional 1h10m" in the name; the reward follows the time spent */
	static void timedHabitChecks() {
		Grading.HabitSpec sp = Grading.parseHabitTitle("Read (hard, 2/week, proportional 1h10m)");
		check(sp.propMin == 70 && sp.grade == 4 && "week".equals(sp.period) && sp.n == 2 && sp.clean.equals("Read"), "\"proportional 1h10m\" is read with grade and frequency");
		check(Grading.parseHabitTitle("Walk (easy, proportional 45m)").propMin == 45 && Grading.parseHabitTitle("Yoga (medium) (proportional 1:30)").propMin == 90
			&& Grading.parseHabitTitle("Run (proportional 2h)").propMin == 120 && Grading.parseHabitTitle("Nap (proportional soon)").propMin == 0,
			"durations: 45m, 1:30, 2h; nonsense isn't a duration");
		check(Grading.parseHabitTitle("Nap (proportional soon)").clean.equals("Nap (proportional soon)"), "a bracket that isn't understood stays part of the name");
		check(Grading.durationText(70).equals("1h10m") && Grading.durationText(45).equals("45m") && Grading.durationText(120).equals("2h"), "duration text");

		TestApi api = new TestApi();
		long M = 60000L;
		Snapshot.Opts o = opts0();
		Ledger L = new Ledger();
		o.recs = L.tasks;
		o.habitRecs = L.habits;
		long mon = at(2026, 11, 2, 9);
		String d0 = Days.dayKey(mon, 0, ZONE);
		SpData d = new SpData();
		d.counters.add(SpData.parseCounter(j("{\"id\":\"read\",\"title\":\"Read (medium, proportional 1h)\",\"isEnabled\":true,\"countOnDay\":{},\"streakMinValue\":1}")));
		d.counters.add(SpData.parseCounter(j("{\"id\":\"plain\",\"title\":\"Floss (medium)\",\"isEnabled\":true,\"countOnDay\":{},\"streakMinValue\":1}")));
		Engine.process(L, Snapshot.build(d, o, mon), mon, api);
		Engine.process(L, Snapshot.build(d, o, mon + M), mon + M, api);
		Snapshot s = Snapshot.build(d, o, mon + M);
		Snapshot.SHabit read = s.habits.get(0), plain = s.habits.get(1);
		int base = Grading.baseReward(Grading.habitWeight(3));
		check(Engine.startTimer(L, plain, d0, mon) != null, "a habit without a usual length can't be timed");
		check(Engine.startTimer(L, read, d0, mon + 2 * M) == null && L.habitTimer != null, "a timed habit starts its timer");
		check(Engine.startTimer(L, read, d0, mon + 3 * M) != null, "only one timer at a time");
		// marked done in SP while it's being timed: the payout waits for the timer
		d.counters.get(0).values.put(d0, 1.0);
		List<Event> ev = Engine.process(L, Snapshot.build(d, o, mon + 20 * M), mon + 20 * M, api);
		check(find(ev, "habit") == null, "while it's being timed, the habit isn't paid yet");
		// stopped after 30 of 60 minutes: half the reward
		check(Engine.stopTimer(L, mon + 32 * M, false) == 30 && L.habitTimer == null, "stopping counts the minutes");
		ev = Engine.process(L, Snapshot.build(d, o, mon + 33 * M), mon + 33 * M, api);
		Event h = find(ev, "habit");
		check(h != null && h.timedMin == 30 && h.timedPct == 50 && h.favor == Math.max(1, Math.round(base * 0.5)), "30 of 60 minutes: half the reward (" + (h == null ? "none" : h.favor + " of " + base) + ")");
		// timed again the same day: the rest is paid on top, up to double
		Engine.startTimer(L, read, d0, mon + 40 * M);
		Engine.stopTimer(L, mon + 140 * M, false);
		ev = Engine.process(L, Snapshot.build(d, o, mon + 141 * M), mon + 141 * M, api);
		Event top = find(ev, "habit-timed");
		check(top != null && top.timedMin == 130 && top.timedPct == 200 && top.favor == 2 * base - Math.max(1, Math.round(base * 0.5)),
			"more time the same day pays the difference, capped at double (" + (top == null ? "none" : top.favor) + ")");
		// cancel: nothing counts
		Engine.startTimer(L, read, d0, mon + 150 * M);
		check(Engine.stopTimer(L, mon + 200 * M, true) == 0 && L.habits.get("read").timed.get(d0) == 130, "a cancelled timer counts nothing");
		// next day: timed long enough counts as done even if SP doesn't say so; too short doesn't
		long tue = mon + 24 * 60 * M;
		String d1 = Days.dayKey(tue, 0, ZONE);
		Engine.startTimer(L, read, d1, tue);
		Engine.stopTimer(L, tue + 10 * M, false);
		ev = Engine.process(L, Snapshot.build(d, o, tue + 11 * M), tue + 11 * M, api);
		check(find(ev, "habit") == null, "10 of 60 minutes (under 25 %) doesn't count as doing it");
		Engine.startTimer(L, read, d1, tue + 20 * M);
		Engine.stopTimer(L, tue + 80 * M, false);
		ev = Engine.process(L, Snapshot.build(d, o, tue + 81 * M), tue + 81 * M, api);
		h = find(ev, "habit");
		check(h != null && h.timedMin == 70 && h.timedPct == 117, "timed 70 of 60 minutes counts as done without SP, at 117 %");
		// done in SP without the timer: the normal reward
		long wed = tue + 24 * 60 * M;
		String d2 = Days.dayKey(wed, 0, ZONE);
		d.counters.get(0).values.put(d2, 1.0);
		ev = Engine.process(L, Snapshot.build(d, o, wed), wed, api);
		h = find(ev, "habit");
		check(h != null && h.timedMin == 0 && h.callBonus == 0, "done in SP without timing: paid as usual");
		// own list: a timed routine carries its length in the bracket
		OwnVows own = new OwnVows();
		String[] id = new String[1];
		own.makeRoutine("Read", 3, "week", 2, 2, null, mon, id);
		own.setTiming(id[0], 70);
		check(OwnVows.bracket(own.routine(id[0])).equals(" (medium, 2/week, proportional 1h10m)")
			&& Grading.parseHabitTitle("Read" + OwnVows.bracket(own.routine(id[0]))).propMin == 70, "an own routine's usual length goes into its bracket");
	}

	/** habit calls: a weighted pick, a window with a bonus, and nothing lost when the window passes */
	static void habitCallChecks() {
		TestApi api = new TestApi();
		Config cfg = new Config();
		long M = 60000L;
		Snapshot.Opts o = opts0();
		Ledger L = new Ledger();
		o.recs = L.tasks;
		long mon = at(2026, 11, 2, 9);
		String d0 = Days.dayKey(mon, 0, ZONE);
		SpData d = new SpData();
		d.counters.add(SpData.parseCounter(j("{\"id\":\"easy\",\"title\":\"Stretch (easy)\",\"isEnabled\":true,\"countOnDay\":{},\"streakMinValue\":1}")));
		d.counters.add(SpData.parseCounter(j("{\"id\":\"epic\",\"title\":\"Write (epic)\",\"isEnabled\":true,\"countOnDay\":{},\"streakMinValue\":1}")));
		d.counters.add(SpData.parseCounter(j("{\"id\":\"rare\",\"title\":\"Call mom (epic, 1/month)\",\"isEnabled\":true,\"countOnDay\":{},\"streakMinValue\":1}")));
		Engine.process(L, Snapshot.build(d, o, mon), mon, api);
		Snapshot s = Snapshot.build(d, o, mon);
		Snapshot.SHabit easy = s.habits.get(0), epic = s.habits.get(1), rare = s.habits.get(2);
		double we = HabitCall.weight(easy, L.habits.get("easy"), s, L, mon), wp = HabitCall.weight(epic, L.habits.get("epic"), s, L, mon),
			wr = HabitCall.weight(rare, L.habits.get("rare"), s, L, mon);
		check(wp > we, "a harder habit is more likely to be called");
		check(wp > wr, "a habit due every day is more likely than one due once a month");
		// neglect: the easy one was done yesterday, the epic one not for days
		d.counters.get(0).values.put(Days.addDays(d0, -1), 1.0);
		Snapshot s2 = Snapshot.build(d, o, mon);
		check(HabitCall.weight(s2.habits.get(0), L.habits.get("easy"), s2, L, mon) < we, "a habit done recently is less likely than a neglected one");
		d.counters.get(0).values.put(d0, 1.0);
		Snapshot s3 = Snapshot.build(d, o, mon);
		check(HabitCall.weight(s3.habits.get(0), L.habits.get("easy"), s3, L, mon) == 0, "a habit already done today is never called");
		d.counters.get(0).values.remove(d0);
		d.counters.get(0).values.remove(Days.addDays(d0, -1));

		// timing
		s = Snapshot.build(d, o, mon);
		check(HabitCall.tick(L, s, mon, cfg, 0.5, false) == null && L.nextCallAt > mon, "the first call waits");
		long t = L.nextCallAt + 1000;
		check(HabitCall.tick(L, s, t, cfg, 0.5, true) == null && L.call == null, "no call while a break or a timer session holds attention");
		Event call = HabitCall.tick(L, s, t, cfg, 0.99, false);
		check(call != null && L.call != null && L.call.until == t + 60 * M && L.call.pct == 50, "a call opens a 60-minute window with +50 %");
		check(HabitCall.tick(L, s, t + M, cfg, 0.5, false) == null, "only one call at a time");
		// answered within the window: the reward is raised
		String id = L.call.id;
		int idx = id.equals("easy") ? 0 : id.equals("epic") ? 1 : 2;
		int fav = L.favor;
		d.counters.get(idx).values.put(d0, 1.0);
		List<Event> ev = Engine.process(L, Snapshot.build(d, o, t + 10 * M), t + 10 * M, api);
		Event h = find(ev, "habit");
		check(h != null && h.callBonus == Math.max(1, Math.round(h.favor * 50 / 150.0)) && L.call.claimed, "a habit done within its call pays the bonus (+50 %)");
		// un-logged the same day: the call is open again
		d.counters.get(idx).values.put(d0, 0.0);
		Engine.process(L, Snapshot.build(d, o, t + 12 * M), t + 12 * M, api);
		check(L.call != null && !L.call.claimed, "un-logging it opens the call again");
		// the window passes: the call ends, nothing else happens
		int debt = L.debt;
		fav = L.favor;
		HabitCall.tick(L, Snapshot.build(d, o, t + 61 * M), t + 61 * M, cfg, 0.5, true);
		check(L.call == null && L.debt == debt && L.favor == fav && L.stats.callsMissed == 1, "a missed call ends without any penalty");
		d.counters.get(idx).values.put(d0, 1.0);
		ev = Engine.process(L, Snapshot.build(d, o, t + 70 * M), t + 70 * M, api);
		h = find(ev, "habit");
		check(h != null && h.callBonus == 0, "done after the window: the normal reward, no bonus");
		// calls per day
		Ledger L2 = new Ledger();
		Engine.process(L2, Snapshot.build(d, o, mon), mon, api);
		L2.nextCallAt = mon;
		long u = mon;
		int calls = 0;
		Snapshot sd = Snapshot.build(d, o, mon);
		for (int k = 0; k < 10; k++) {
			u += 2 * 3600000L;
			if (u > at(2026, 11, 2, 23)) break;
			L2.call = null;
			if (HabitCall.tick(L2, sd, u, cfg, 0.3, false) != null) calls++;
		}
		check(calls <= cfg.habitCallsPerDay, "at most 4 calls a day (" + calls + ")");
		Ledger L3 = new Ledger();
		L3.prefs.habitCalls = false;
		L3.nextCallAt = 1;
		check(HabitCall.tick(L3, sd, mon, cfg, 0.5, false) == null, "switched off: no calls");
	}

	static void potatoChecks() {
		TestApi api = new TestApi();
		Config cfg = new Config();
		Ledger L = new Ledger();
		long t = at(2026, 11, 2, 10);
		long M = 60000L;
		Pomodoro.start(L, 25, 5, 15, 4, true, t);
		check(Pomodoro.working(L.pomo) && L.pomo.lock && L.pomo.phaseEnd == t + 25 * M, "flow starts with a 25-minute session");
		check(Pomodoro.remaining(L.pomo, t) == (4 * 25 + 3 * 5) * M && Pomodoro.remaining(L.pomo, t + 10 * M) == (4 * 25 + 3 * 5 - 10) * M,
			"time left: 4 sessions and 3 short breaks");
		Pomodoro.start(L, 50, 5, 15, 2, false, t + M);
		check(L.pomo.workMin == 25 && L.pomo.lock, "settings and the lock can't change while a flow runs");
		check(Pomodoro.tick(L, t + 24 * M, cfg, api).isEmpty() && L.favor == 0, "nothing happens before the session ends");
		t += 25 * M;
		List<Event> ev = Pomodoro.tick(L, t, cfg, api);
		check(find(ev, "pomo") != null && L.favor == 8 && "short".equals(L.pomo.phase) && L.pomo.phaseEnd == t + 5 * M, "session done: +8 Favor when the short break starts");
		t += 5 * M;
		ev = Pomodoro.tick(L, t, cfg, api);
		check(find(ev, "pomo-start") != null && Pomodoro.working(L.pomo), "the next session starts after the break");
		check(Pomodoro.remaining(L.pomo, t) == (3 * 25 + 2 * 5) * M && Pomodoro.remaining(L.pomo, t - 2 * M) == (3 * 25 + 2 * 5 + 2) * M, "time left after the first session: 3 sessions, 2 breaks");
		for (int i = 2; i <= 3; i++) { t += 25 * M; Pomodoro.tick(L, t, cfg, api); t += 5 * M; Pomodoro.tick(L, t, cfg, api); }
		t += 25 * M;
		int picks = L.picks.size();
		ev = Pomodoro.tick(L, t, cfg, api);
		check(find(ev, "pomo-flow") != null && !Pomodoro.active(L.pomo) && L.favor == 32 && L.picks.size() == picks + 1, "4 sessions: flow complete, 32 Favor and a Loot Cache");
		// long break after the 4th of 5 sessions
		Ledger L2 = new Ledger();
		long u = at(2026, 11, 3, 10);
		Pomodoro.start(L2, 25, 5, 15, 5, false, u);
		for (int i = 1; i <= 3; i++) { u += 25 * M; Pomodoro.tick(L2, u, cfg, api); u += 5 * M; Pomodoro.tick(L2, u, cfg, api); }
		u += 25 * M;
		Pomodoro.tick(L2, u, cfg, api);
		check("long".equals(L2.pomo.phase) && L2.pomo.phaseEnd == u + 15 * M, "long break after the 4th session");
		// stopping pays nothing for the unfinished session; being away ends the flow
		Ledger L3 = new Ledger();
		Pomodoro.start(L3, 25, 5, 15, 4, false, u);
		Pomodoro.stop(L3);
		check(!Pomodoro.active(L3.pomo) && L3.favor == 0 && Pomodoro.tick(L3, u + 30 * M, cfg, api).isEmpty(), "stopping a flow pays nothing");
		Pomodoro.start(L3, 25, 5, 15, 4, false, u);
		ev = Pomodoro.tick(L3, u + 3 * 3600000L, cfg, api);
		check(find(ev, "pomo") != null && find(ev, "pomo-ended") != null && !Pomodoro.active(L3.pomo) && L3.favor == 8, "away for hours: one session counts, then the flow ends");
		L3.debt = 10;
		Pomodoro.start(L3, 50, 5, 15, 1, false, u);
		Pomodoro.tick(L3, u + 50 * M, cfg, api);
		check(L3.debt == 2 && L3.favor == 16, "a 50-minute session pays 16, half of it toward Debt");
		check(Pomodoro.clock(24 * M + 59000).equals("24:59"), "timer text");
	}

	/** break reminders while playing: three clocks in the game window, each on its own */
	static final int[] WELL_EVERY = {120, 45, 20}, WELL_SECS = {600, 120, 20};

	/** runs the clocks for some minutes in 5-second steps; returns "minute:kind" for every offer */
	static java.util.List<String> wellRun(Wellness.Clocks c, double fromMin, double minutes, boolean here, boolean hold, boolean[] on, String answer) {
		java.util.List<String> got = new java.util.ArrayList<>();
		long steps = Math.round(minutes * 12);
		for (long k = 1; k <= steps; k++) {
			String o = Wellness.tick(c, 5000, here, hold, WELL_EVERY, WELL_SECS, on, 5);
			if (o != null) {
				got.add(Math.round(fromMin + k / 12.0) + ":" + o);
				if ("take".equals(answer)) Wellness.take(c, o);
			}
		}
		return got;
	}

	static void wellnessChecks() {
		boolean[] all = {true, true, true};
		// ignoring every offer: eye at 20, the get-up break still at 45 (its clock is its own)
		Wellness.Clocks c = new Wellness.Clocks();
		java.util.List<String> got = wellRun(c, 0, 50, true, false, all, null);
		check(got.size() >= 2 && got.get(0).equals("20:eye"), "eye break offered after 20 minutes at the screen: " + got);
		check(got.contains("45:move"), "the get-up break comes at 45 minutes even though eye offers faded meanwhile: " + got);
		// taking every eye break doesn't move the get-up clock
		c = new Wellness.Clocks();
		got = wellRun(c, 0, 50, true, false, all, "take");
		check(got.contains("20:eye") && got.contains("40:eye") && got.contains("45:move"), "eye breaks taken at 20 and 40, get-up still at 45: " + got);
		// two due at once: the bigger first, the other right after
		c = new Wellness.Clocks();
		c.played[1] = 45 * 60000L;
		c.played[2] = 20 * 60000L;
		String first = Wellness.tick(c, 5000, true, false, WELL_EVERY, WELL_SECS, all, 5);
		Wellness.take(c, first);
		String second = Wellness.tick(c, 5000, true, false, WELL_EVERY, WELL_SECS, all, 5);
		check("move".equals(first) && "eye".equals(second), "both due: get-up offered first, then the eye break (not reset by the walk)");
		// time away: only counts as a break of the kinds it's long enough for
		c = new Wellness.Clocks();
		wellRun(c, 0, 15, true, false, all, null);
		wellRun(c, 15, 3, false, false, all, null);
		check(c.played[2] == 0 && c.played[1] == 15 * 60000L && c.played[0] == 15 * 60000L, "3 minutes away: rests the eyes only, the other clocks keep their 15 minutes");
		wellRun(c, 18, 2, true, false, all, null);
		wellRun(c, 20, 1.4, false, false, all, null);
		check(c.played[2] == 2 * 60000L, "a short time away (under 2 minutes) neither counts nor resets anything");
		wellRun(c, 21.4, 6, false, false, all, null);
		check(c.played[1] == 0 && c.played[0] == 17 * 60000L, "6 minutes away also counts as getting up; the long-break clock keeps its time");
		// a jump (game froze, computer slept) counts as away
		c = new Wellness.Clocks();
		wellRun(c, 0, 10, true, false, all, null);
		Wellness.tick(c, 30 * 60000L, true, false, WELL_EVERY, WELL_SECS, all, 5);
		check(c.played[0] == 0 && c.played[2] == 0, "30 minutes of nothing between two ticks counts as a break, not as play");
		// hold (timer session): nothing offered, the clocks keep going, the offer comes afterwards
		c = new Wellness.Clocks();
		got = wellRun(c, 0, 30, true, true, all, null);
		check(got.isEmpty() && c.played[2] == 30 * 60000L, "no offers while a timer session runs, the clocks keep counting");
		got = wellRun(c, 30, 1, true, false, all, null);
		check(got.contains("30:eye"), "the held eye break is offered when the session ends: " + got);
		// "not now": offered again 15 minutes (at the screen) later; switched off: never
		c = new Wellness.Clocks();
		boolean[] noEye = {true, true, false};
		got = wellRun(c, 0, 45, true, false, noEye, null);
		check(got.equals(java.util.List.of("45:move")), "with eye breaks off, only the get-up break, at 45 minutes: " + got);
		Wellness.notNow(c, 45);
		got = wellRun(c, 45, 16, true, false, noEye, null);
		check(got.equals(java.util.List.of("60:move")), "\"not now\" asks again 15 minutes later: " + got);
		c = new Wellness.Clocks();
		got = wellRun(c, 0, 200, true, false, new boolean[]{false, false, false}, null);
		check(got.isEmpty(), "all three switched off: no reminders");
		// paying, on the server
		Config cfg = new Config();
		Ledger L = new Ledger();
		long t = at(2026, 11, 2, 10), M = 60000L;
		Wellness.sessionStart(L, t);
		check(Wellness.done(L, "eye", t + 5 * M, cfg) == 0, "no eye break paid 5 minutes after joining");
		check(Wellness.done(L, "eye", t + 20 * M, cfg) == 3 && L.favor == 3, "an eye break pays 3 Favor");
		check(Wellness.done(L, "eye", t + 25 * M, cfg) == 0, "the same kind again 5 minutes later: not paid");
		check(Wellness.done(L, "move", t + 25 * M, cfg) == 8, "a get-up break pays 8, whatever the eye breaks did");
		check(Wellness.done(L, "eye", t + 31 * M, cfg) == 3, "eye breaks are paid again after 10 minutes");
		check(Wellness.done(L, "rest", t + 60 * M, cfg) == 15, "a long break pays 15");
		L.well.move = false;
		check(Wellness.done(L, "move", t + 200 * M, cfg) == 0, "a kind that's switched off isn't paid");
		check(Wellness.done(L, "nap", t + 200 * M, cfg) == 0, "an unknown kind isn't paid");
		// old settings files: the old default rewards are raised, changed ones are kept
		Config old = new Config();
		old.version = 2; old.eyeReward = 2; old.moveReward = 4; old.restReward = 12;
		check(old.upgrade() && old.eyeReward == 3 && old.moveReward == 8 && old.restReward == 12 && old.version == 3, "settings upgrade raises old default break rewards only");
	}

	static SpData.Task task(String id, String title, String parent, boolean done, long doneOn, String extra) {
		return SpData.parseTask(j("{\"id\":\"" + id + "\",\"title\":\"" + title + "\"" + (parent == null ? "" : ",\"parentId\":\"" + parent + "\"")
			+ ",\"isDone\":" + done + (done ? ",\"doneOn\":" + doneOn : "") + (extra == null ? "" : "," + extra) + "}"));
	}

	static int doneEvents(List<Event> ev, String id) {
		int n = 0;
		for (Event e : ev) if (e.kind.equals("done") && id.equals(e.task)) n++;
		return n;
	}

	/** subtasks pay on their own; a finished main task is asked about, always paid, or never paid (Vowkeeper 1.4.0) */
	static void subtaskChecks() {
		TestApi api = new TestApi();
		Snapshot.Opts o = opts0();
		Ledger L = new Ledger();
		o.recs = L.tasks;
		long t = at(2026, 11, 2, 10);
		SpData d = new SpData();
		d.tags.put("h", "hard");
		String hard = "\"tagIds\":[\"h\"]";
		d.tasks.add(task("P", "Write thesis chapter", null, false, 0, hard));
		d.tasks.add(task("S1", "Outline", "P", false, 0, null));
		d.tasks.add(task("S2", "Draft", "P", false, 0, null));
		d.tasks.add(task("S2a", "Draft intro", "S2", false, 0, null));
		Engine.process(L, Snapshot.build(d, o, t), t, api);
		Snapshot s0 = Snapshot.build(d, o, t);
		check(s0.tasks.size() == 4 && s0.tasks.get(1).sub && s0.tasks.get(0).kids == 2 && s0.tasks.get(2).kids == 1, "subtasks (and their subtasks) are tasks too");
		check(s0.tasks.get(3).grade == 0 && s0.tasks.get(3).needsGrade, "a subtask is rated on its own (it doesn't take its main task's difficulty)");
		Engine.process(L, Snapshot.build(d, o, t), t, api);
		check(L.askParent.contains("P") && !L.askParent.contains("S2"), "a task with subtasks is asked about early (a nested one after its main task)");
		o.grades.put("S2a", 2);
		t += 60000;
		d.tasks.set(1, task("S1", "Outline", "P", true, t, null));
		List<Event> ev = Engine.process(L, Snapshot.build(d, o, t), t, api);
		check(doneEvents(ev, "S1") == 0 && !L.awaiting.contains("S1"), "while undecided, a finished subtask waits (no rating question yet)");
		check(Engine.answerParent(L, "P", "both", List.of("S1", "S2", "S2a")) == null, "answered for the main task");
		Engine.process(L, Snapshot.build(d, o, t), t, api);
		check(L.askParent.contains("S2") && Engine.answerParent(L, "S2", "parts", List.of("S2a")) == null, "then the nested task with subtasks is asked about");
		ev = Engine.process(L, Snapshot.build(d, o, t), t, api);
		check(doneEvents(ev, "S1") == 0 && L.awaiting.contains("S1"), "a finished subtask without a difficulty waits for its rating");
		o.grades.put("S1", 3);
		ev = Engine.process(L, Snapshot.build(d, o, t), t, api);
		check(doneEvents(ev, "S1") == 1 && L.favor > 0, "a finished, rated subtask pays");
		t += 60000;
		d.tasks.set(3, task("S2a", "Draft intro", "S2", true, t, null));
		ev = Engine.process(L, Snapshot.build(d, o, t), t, api);
		check(doneEvents(ev, "S2a") == 1, "a subtask of a subtask pays");
		// the whole tree is finished: "both" pays the main task too, "parts" makes it the heading
		t += 60000;
		d.tasks.set(2, task("S2", "Draft", "P", true, t, null));
		d.tasks.set(0, task("P", "Write thesis chapter", null, true, t, hard));
		ev = Engine.process(L, Snapshot.build(d, o, t), t, api);
		check(doneEvents(ev, "P") == 1 && doneEvents(ev, "S2") == 0 && L.tasks.get("S2").rewarded && L.askParent.isEmpty(),
			"\"both\": the main task pays too; \"each subtask\": the main task is the heading and pays nothing");
		check(Engine.answerParent(L, "P", "steps", List.of("S1", "S2", "S2a")) != null, "once something was paid, the way it counts can't change");

		// only the main task counts: subtasks are steps
		{
			Ledger Ls = new Ledger();
			Snapshot.Opts os = opts0();
			os.recs = Ls.tasks;
			os.graceMin = 0;
			long a = at(2026, 11, 2, 10);
			SpData ds = new SpData();
			ds.tags.put("h", "hard");
			ds.tasks.add(task("Q", "Clean the flat", null, false, 0, hard + ",\"deadlineWithTime\":" + (a + 86400000L)));
			ds.tasks.add(task("Q1", "Kitchen", "Q", false, 0, null));
			ds.tasks.add(task("Q2", "Bathroom", "Q", false, 0, null));
			ds.tasks.add(task("Q2a", "Mirror", "Q2", false, 0, null));
			Engine.process(Ls, Snapshot.build(ds, os, a), a, api);
			check(Engine.answerParent(Ls, "Q", "steps", List.of("Q1", "Q2", "Q2a")) == null, "answered: only the main task");
			Snapshot ss = Snapshot.build(ds, os, a);
			check(ss.tasks.get(1).step && ss.tasks.get(3).step && !ss.tasks.get(0).step && "steps".equals(ss.tasks.get(0).count), "its subtasks (at any depth) are steps");
			ds.tasks.set(1, task("Q1", "Kitchen", "Q", true, a + 60000, null));
			int favS = Ls.favor;
			List<Event> es = Engine.process(Ls, Snapshot.build(ds, os, a + 60000), a + 60000, api);
			check(doneEvents(es, "Q1") == 0 && Ls.favor == favS && !Ls.awaiting.contains("Q1") && !Ls.askParent.contains("Q2"), "a finished step pays nothing and asks nothing");
			View vs = View.build(Ls, ds, os, new Config(), a + 60000, gr -> View.Stake.NONE);
			View.Row qr = vs.row("Q");
			int qi = vs.rows.indexOf(qr);
			check(qr != null && qr.stepsTotal == 2 && qr.stepsDone == 1 && vs.row("Q2").step && vs.row("Q2").reward == 0, "the main task shows its steps (1 of 2)");
			check(qi >= 0 && vs.rows.indexOf(vs.row("Q2")) > qi && vs.rows.indexOf(vs.row("Q2")) <= qi + 3, "steps are listed right below their main task");
			long late = a + 2 * 86400000L;
			os.grades.put("Q", 4);
			es = Engine.process(Ls, Snapshot.build(ds, os, late), late, api);
			int mq = 0, ms = 0;
			for (Event e : es) if (e.kind.equals("miss")) { if ("Q".equals(e.task)) mq++; else ms++; }
			check(mq == 1 && ms == 0, "only the main task can be missed");
			Ledger Lp = new Ledger();
			os.recs = Lp.tasks;
			Engine.process(Lp, Snapshot.build(ds, os, a), a, api);
			Engine.answerParent(Lp, "Q", "steps", List.of("Q1", "Q2", "Q2a"));
			ds.tasks.set(0, task("Q", "Clean the flat", null, true, a + 120000, hard));
			es = Engine.process(Lp, Snapshot.build(ds, os, a + 120000), a + 120000, api);
			check(doneEvents(es, "Q") == 1, "the main task pays when it's finished");
		}
		// deadlines for subtasks: asked like any task; "yes" can take over the main task's deadline
		{
			Ledger Ld = new Ledger();
			Snapshot.Opts od = opts0();
			od.recs = Ld.tasks;
			od.parentMode = "both";
			od.graceMin = 0;
			long a = at(2026, 11, 2, 10);
			SpData dd = new SpData();
			dd.tags.put("h", "hard");
			dd.tags.put("n", "List");
			dd.tasks.add(task("M", "Move house", null, false, 0, hard + ",\"deadlineWithTime\":" + (a + 3 * 86400000L)));
			dd.tasks.add(task("M1", "Pack boxes", "M", false, 0, hard));
			dd.tasks.add(task("M2", "Hire van", "M", false, 0, hard));
			dd.tasks.add(task("G", "Groceries", null, false, 0, "\"tagIds\":[\"n\"]"));
			dd.tasks.add(task("G1", "Milk", "G", false, 0, hard));
			Engine.process(Ld, Snapshot.build(dd, od, a), a, api);
			Snapshot sd = Snapshot.build(dd, od, a);
			check(sd.tasks.get(1).deadline == null && sd.tasks.get(1).parentDeadline != null, "a subtask doesn't get its main task's deadline by itself");
			check(sd.tasks.get(3).note && sd.tasks.get(4).note, "the tag \"list\" in SP marks a list (and its items) without asking");
			Engine.decide(Ld, "M1", "deadline", a);
			sd = Snapshot.build(dd, od, a);
			check(sd.tasks.get(1).deadline != null && sd.tasks.get(1).deadline.equals(sd.tasks.get(0).deadline), "after \"yes\", the subtask shares its main task's deadline");
			long late = a + 4 * 86400000L;
			List<Event> evd = Engine.process(Ld, Snapshot.build(dd, od, late), late, api);
			int mm = 0, m1 = 0, m2 = 0;
			for (Event e : evd) if (e.kind.equals("miss")) { if ("M".equals(e.task)) mm++; if ("M1".equals(e.task)) m1++; if ("M2".equals(e.task)) m2++; }
			check(mm == 1 && m1 == 1 && m2 == 0, "the main task and the confirmed subtask are missed; the undecided subtask isn't");
			long week = a + 8 * 86400000L;
			Snapshot sw = Snapshot.build(dd, od, week);
			Engine.process(Ld, sw, week, api);
			List<Engine.Drifting> dr = Engine.drifting(Ld, sw.tasks, week, new Config());
			check(dr.size() == 1 && dr.get(0).id().equals("M2"), "an undecided subtask is asked about like any task (lists aren't)");
			dd.tasks.set(4, task("G1", "Milk", "G", true, week, hard));
			check(doneEvents(Engine.process(Ld, Snapshot.build(dd, od, week + 1000), week + 1000, api), "G1") == 0, "items of a tagged list are never paid");
		}

		// the setting: both count / each subtask (main task = heading) / only the main task
		for (String mode : new String[]{"both", "parts", "steps"}) {
			Ledger L2 = new Ledger();
			Snapshot.Opts o2 = opts0();
			o2.recs = L2.tasks;
			o2.parentMode = mode;
			SpData d2 = new SpData();
			d2.tags.put("h", "hard");
			d2.tasks.add(task("A", "Main", null, false, 0, hard));
			d2.tasks.add(task("B", "Part", "A", false, 0, null));
			o2.grades.put("B", 2);
			long u = at(2026, 11, 3, 10);
			Engine.process(L2, Snapshot.build(d2, o2, u), u, api);
			u += 60000;
			d2.tasks.set(0, task("A", "Main", null, true, u, hard));
			d2.tasks.set(1, task("B", "Part", "A", true, u, null));
			List<Event> e2 = Engine.process(L2, Snapshot.build(d2, o2, u), u, api);
			check(doneEvents(e2, "B") == (mode.equals("steps") ? 0 : 1) && doneEvents(e2, "A") == (mode.equals("parts") ? 0 : 1) && L2.askParent.isEmpty(),
				"setting \"" + mode + "\": decided without asking");
		}

		// a world from before 1.4.0: subtasks finished earlier are history; a note's subtasks are never paid
		Ledger L3 = new Ledger();
		Snapshot.Opts o3 = opts0();
		o3.recs = L3.tasks;
		long v = at(2026, 11, 4, 10);
		L3.created = v - 10 * 86400000L;
		L3.lastToday = Days.dayKey(v, 0, ZONE);
		L3.bountyDay = L3.lastToday;
		SpData d3 = new SpData();
		d3.tags.put("h", "hard");
		d3.tasks.add(task("M", "Main", null, false, 0, hard));
		d3.tasks.add(task("O", "Old part", "M", true, v - 86400000L, null));
		d3.tasks.add(task("N", "Shopping", null, false, 0, null));
		d3.tasks.add(task("N1", "Milk", "N", false, 0, hard));
		List<Event> e3 = Engine.process(L3, Snapshot.build(d3, o3, v), v, api);
		check(doneEvents(e3, "O") == 0 && L3.tasks.get("O").rewarded, "subtasks finished before the update are history, not a payout");
		Engine.decide(L3, "N", "note", v);
		d3.tasks.set(3, task("N1", "Milk", "N", true, v + 60000, hard));
		e3 = Engine.process(L3, Snapshot.build(d3, o3, v + 60000), v + 60000, api);
		check(doneEvents(e3, "N1") == 0, "the items of a list or note are never paid");
	}

	/** habits pay the moment they're done; a weekly or monthly goal pays its bonus the moment it's reached */
	static void habitSameDayChecks() {
		TestApi api = new TestApi();
		Snapshot.Opts o = opts0();
		Ledger L = new Ledger();
		o.recs = L.tasks;
		long mon = at(2026, 11, 2, 9);
		SpData d = new SpData();
		d.counters.add(SpData.parseCounter(j("{\"id\":\"read\",\"title\":\"Read (medium)\",\"isEnabled\":true,\"countOnDay\":{},\"streakMinValue\":1}")));
		d.counters.add(SpData.parseCounter(j("{\"id\":\"gym\",\"title\":\"Gym (hard, 2/week)\",\"isEnabled\":true,\"countOnDay\":{},\"streakMinValue\":1}")));
		Engine.process(L, Snapshot.build(d, o, mon), mon, api);
		String d0 = Days.dayKey(mon, 0, ZONE), d1 = Days.addDays(d0, 1);
		d.counters.get(0).values.put(d0, 1.0);
		d.counters.get(1).values.put(d0, 1.0);
		List<Event> ev = Engine.process(L, Snapshot.build(d, o, mon + 3600000), mon + 3600000, api);
		int paid = 0;
		for (Event e : ev) if (e.kind.equals("habit")) paid++;
		check(paid == 2 && L.favor > 0 && L.streak == 1, "habits pay the same day they're done (and light the streak)");
		ev = Engine.process(L, Snapshot.build(d, o, mon + 7200000), mon + 7200000, api);
		check(find(ev, "habit") == null, "a habit day is paid only once");
		// un-logged the same day: taken back
		int fav = L.favor;
		d.counters.get(0).values.put(d0, 0.0);
		ev = Engine.process(L, Snapshot.build(d, o, mon + 3 * 3600000L), mon + 3 * 3600000L, api);
		check(find(ev, "reverse") != null && L.favor < fav, "un-logging a habit the same day takes the Favor back");
		d.counters.get(0).values.put(d0, 1.0);
		ev = Engine.process(L, Snapshot.build(d, o, mon + 4 * 3600000L), mon + 4 * 3600000L, api);
		check(find(ev, "habit") != null && L.favor == fav, "logging it again pays again");
		// second gym day on Tuesday: the weekly goal (2) is reached right then
		long tue = mon + 86400000L;
		d.counters.get(1).values.put(d1, 1.0);
		ev = Engine.process(L, Snapshot.build(d, o, tue), tue, api);
		Event goal = find(ev, "habit-goal");
		check(goal != null && goal.done == 2 && goal.goal == 2 && goal.favor > 0, "the weekly goal pays its bonus the moment it's reached");
		check(find(ev, "habit-miss") == null, "Monday's kept habit isn't judged again on Tuesday");
		// the week ends: no second bonus
		int goals = 0;
		for (int n = 2; n <= 8; n++) {
			long u = mon + n * 86400000L;
			for (Event e : Engine.process(L, Snapshot.build(d, o, u), u, api)) if (e.kind.equals("habit-goal") && "gym".equals(e.task)) goals++;
		}
		check(goals == 0, "the goal bonus is paid once per period");
	}

	public static void main(String[] args) {
		System.exit(run() == 0 ? 0 : 1);
	}
}
