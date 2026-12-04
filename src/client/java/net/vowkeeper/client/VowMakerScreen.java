package net.vowkeeper.client;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import net.vowkeeper.core.Days;
import net.vowkeeper.core.Grading;
import net.vowkeeper.core.Json;
import net.vowkeeper.core.Ledger;
import net.vowkeeper.core.OwnVows;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;

import static net.vowkeeper.client.VowbookScreen.BLUE;
import static net.vowkeeper.client.VowbookScreen.BRASS;
import static net.vowkeeper.client.VowbookScreen.DIM;
import static net.vowkeeper.client.VowbookScreen.FAINT;
import static net.vowkeeper.client.VowbookScreen.GOLD;
import static net.vowkeeper.client.VowbookScreen.GREEN;
import static net.vowkeeper.client.VowbookScreen.PARCH;
import static net.vowkeeper.client.VowbookScreen.RED;

/**
 * Making (or changing) a vow or a routine in Vowkeeper's own list. Making one is a small ritual: name it, weigh it,
 * choose its deadline, then hold the button to swear it while its words are spoken.
 */
public class VowMakerScreen extends Screen {
	public enum Mode { VOW, ROUTINE }

	final Ui ui = new Ui();
	final Mode mode;
	/** the vow or routine being changed, or null for a new one */
	final String editId;
	/** a new subtask: the vow it belongs to */
	final String parentId;

	String title = "";
	int grade = 0, origGrade = 0;
	int est = 0;
	/** "none" | "deadline" | "note" */
	String when = "none";
	int dlDay = 1, dlMin = 18 * 60;
	boolean sched;
	int scDay = 0, scMin = 0;
	String period = "daily";
	int n = 3, every = 2;
	boolean[] weekdays = {true, true, true, true, true, true, true};
	boolean paused;
	/** a timed routine's usual length in minutes (0 = not timed) */
	int propMin;
	static final int[] PROP_STEPS = {0, 5, 10, 15, 20, 25, 30, 40, 45, 60, 75, 90, 105, 120, 150, 180, 240};

	EditBox nameBox;
	int[] nameRect;
	int px, py, pw, ph;
	String error;
	float swear;
	boolean holding;
	int holdX, holdY, holdW;
	long lastNanos;
	int lastTick;
	long confirmDeleteUntil;

	static final int[] EST = {0, 5, 10, 15, 20, 25, 30, 45, 60, 90, 120, 180, 240, 360, 480};
	static final String[] PHRASE = {"", "a small thing", "a plain task", "a true labour", "a heavy burden", "a great work"};
	static final String[] WD = {"Su", "Mo", "Tu", "We", "Th", "Fr", "Sa"};

	public VowMakerScreen(Mode mode, String editId, String parentId) {
		super(Component.literal(mode == Mode.VOW ? "Make a vow" : "Make a routine"));
		this.mode = mode;
		this.editId = editId;
		this.parentId = parentId;
		int nextHour = LocalDateTime.now(zone()).getHour() + 1;
		scMin = Math.min(23, nextHour) * 60;
		Ledger L = ClientState.ledger();
		if (L == null || editId == null) return;
		if (mode == Mode.VOW) {
			OwnVows.Vow v = L.own.vow(editId);
			if (v == null) return;
			title = v.title;
			grade = origGrade = L.grades.getOrDefault(v.id, v.grade);
			est = v.estMin;
			when = v.note ? "note" : v.deadline != null ? "deadline" : "none";
			if (v.deadline != null) { int[] dm = split(v.deadline); dlDay = dm[0]; dlMin = dm[1]; }
			if (v.scheduled != null) { sched = true; int[] dm = split(v.scheduled); scDay = dm[0]; scMin = dm[1]; }
		} else {
			OwnVows.Routine r = L.own.routine(editId);
			if (r == null) return;
			title = r.title;
			grade = origGrade = r.grade;
			period = r.period;
			n = r.n;
			every = r.every;
			if (r.weekdays != null) weekdays = r.weekdays.clone();
			paused = r.paused;
			propMin = r.propMin;
		}
	}

	static ZoneId zone() { return ZoneId.systemDefault(); }

	/** ms -> {days from today (may be negative), minutes after midnight} */
	static int[] split(long ms) {
		LocalDateTime t = java.time.Instant.ofEpochMilli(ms).atZone(zone()).toLocalDateTime();
		int day = (int) java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(zone()), t.toLocalDate());
		return new int[]{day, t.getHour() * 60 + t.getMinute()};
	}

	static long at(int day, int min) {
		return LocalDate.now(zone()).plusDays(day).atTime(min / 60, min % 60).atZone(zone()).toInstant().toEpochMilli();
	}

	static String dayName(int day) {
		if (day == 0) return "Today";
		if (day == 1) return "Tomorrow";
		return Days.shortDate(at(day, 12 * 60), zone());
	}

	static String hm(int min) { return String.format(java.util.Locale.ROOT, "%02d:%02d", min / 60, min % 60); }

	boolean editing() { return editId != null; }

	@Override
	protected void init() {
		pw = Math.min(width - 16, 380);
		ph = Math.min(height - 16, 262);
		px = (width - pw) / 2;
		py = (height - ph) / 2;
		nameBox = new EditBox(font, 0, 0, 200, 10, Component.literal("Name"));
		nameBox.setMaxLength(OwnVows.MAX_TITLE);
		nameBox.setBordered(false);
		nameBox.setValue(title);
		nameBox.setTextColor(PARCH);
		nameBox.setHint(Component.literal(Gfx.t(mode == Mode.VOW ? "What do you vow to do?" : "What will you do regularly?")).withColor(FAINT & 0xFFFFFF));
		nameBox.setResponder(v -> { title = v; error = null; });
		addWidget(nameBox);
		if (!editing()) { setFocused(nameBox); nameBox.setFocused(true); }
		lastNanos = System.nanoTime();
		Sfx.play("page", 0.6f, 0.8f);
	}

	@Override
	public boolean isPauseScreen() { return false; }

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		Gfx g = new Gfx(graphics);
		ui.begin(mouseX, mouseY);
		long nowN = System.nanoTime();
		float dt = Math.min(0.1f, (nowN - lastNanos) / 1e9f);
		lastNanos = nowN;

		g.rect(0, 0, width, height, 0xC0080608);
		g.rect(px, py, pw, ph, 0xF01A1410);
		g.outline(px, py, pw, ph, BRASS);
		int x = px + 12, w = pw - 24, y = py + 8;
		String head = mode == Mode.VOW
			? (editing() ? "CHANGE THE VOW" : parentId != null ? "MAKE A SUBTASK" : "MAKE A VOW")
			: (editing() ? "CHANGE THE ROUTINE" : "MAKE A ROUTINE");
		g.item(mode == Mode.VOW ? "minecraft:writable_book" : "minecraft:oak_sapling", x, y - 1f, 14);
		g.text(head, x + 18, y + 2, GOLD, true);
		Ledger L = ClientState.ledger();
		if (parentId != null && L != null && L.own.vow(parentId) != null)
			g.textRight(g.fit("of: " + L.own.vow(parentId).title, w / 2), x + w, y + 2, DIM, false);
		y += 16;

		// the name
		label(g, "Name", x, y);
		g.rect(x + 70, y - 2, w - 70, 13, 0xFF0E0A08);
		g.outline(x + 70, y - 2, w - 70, 13, nameBox.isFocused() ? GOLD : 0xFF4A3A28);
		nameRect = new int[]{x + 74, y + 1, w - 78};
		nameBox.setX(nameRect[0]);
		nameBox.setY(nameRect[1]);
		nameBox.setWidth(nameRect[2]);
		ui.tip(x + 70, y - 2, w - 70, 13, "Name", "Click to type. Enter or a click elsewhere finishes typing.");
		y += 17;

		// how hard
		if (mode == Mode.ROUTINE || !"note".equals(when)) {
			label(g, "How hard?", x, y);
			int sx = x + 70;
			for (int i = 1; i <= 5; i++) {
				final int gr = i;
				boolean on = i <= grade;
				boolean hov = ui.region(sx, y - 2, 12, 12, () -> { grade = gr; error = null; Sfx.play("pop", 0.5f, 1f + gr * 0.08f); }, null,
					Grading.TITLES[gr], VowbookScreen.GRADE_DESC[gr]);
				g.text(on ? "★" : "☆", sx + 2, y, on || hov ? GOLD : FAINT, false);
				sx += 12;
			}
			if (grade > 0) g.text(g.fit(Grading.TITLES[grade] + ": " + VowbookScreen.GRADE_DESC[grade], x + w - sx - 6), sx + 6, y, DIM, false);
			else g.text("Choose how hard it is", sx + 6, y, FAINT, false);
			y += 15;
		}

		if (mode == Mode.VOW) y = vowFields(g, x, y, w);
		else y = routineFields(g, x, y, w);

		// the words of the vow
		y += 4;
		g.rect(x, y, w, 1, 0xFF4A3A28);
		y += 5;
		for (String line : mantra()) {
			for (String l : g.wrap(line, w - 20)) { g.textCentered(l, x + w / 2, y, 0xFFE8D8B0, false); y += 10; }
		}
		y += 4;
		if (error != null) { g.textCentered(g.fit(error, w), x + w / 2, y, RED, false); }
		int by = py + ph - 22;

		if (!editing()) {
			// hold to swear
			holdX = x + w / 2 - 90; holdY = by; holdW = 180;
			if (holding) {
				swear = Math.min(1f, swear + dt / 1.4f);
				int step = (int) (swear * 10);
				if (step > lastTick) { lastTick = step; Sfx.play("tick", 0.4f, 0.8f + step * 0.08f); }
				if (swear >= 1f) { holding = false; submit(); }
			} else if (swear > 0) {
				swear = Math.max(0, swear - dt * 2);
				lastTick = (int) (swear * 10);
			}
			boolean hov = ui.hover(holdX, holdY, holdW, 16);
			g.rect(holdX, holdY, holdW, 16, 0xFF2A2018);
			g.rect(holdX, holdY, (int) (holdW * swear), 16, 0xFF8A6A30);
			g.outline(holdX, holdY, holdW, 16, hov ? GOLD : BRASS);
			String lbl = holding ? "Swearing..." : mode == Mode.VOW ? ("note".equals(when) ? "Hold to keep this note" : "Hold to swear the vow") : "Hold to swear the routine";
			g.textCentered(lbl, holdX + holdW / 2, holdY + 4, PARCH, true);
			ui.tip(holdX, holdY, holdW, 16, "Swear it", "Hold the mouse button until the bar is full.", mode == Mode.VOW && !"note".equals(when)
				? "Once sworn, finish it in time: the Collector holds you to its deadline." : "");
			ui.button(g, x, by, 60, "Back", true, this::onClose, "Back to the Vowbook without making it.");
		} else {
			int bx = x;
			bx += ui.buttonAuto(g, bx, by, "Save", true, this::submit, "Keep the changes.") + 4;
			if (mode == Mode.VOW) bx += ui.buttonAuto(g, bx, by, "Add a subtask", true, () -> Minecraft.getInstance().gui.setScreen(new VowMakerScreen(Mode.VOW, null, editId)),
				"A smaller vow that belongs to this one.", "How the subtasks count (only the main task, each on its own, or both) is asked once.") + 4;
			if (hasKids()) bx += ui.buttonAuto(g, bx, by, "How it counts", true, () -> {
				VowbookScreen.forcedParent = editId;
				Minecraft.getInstance().gui.setScreen(new VowbookScreen());
			}, "Only the main task, each subtask on its own, or both.", "Can't change any more once part of it has been paid.") + 4;
			if (mode == Mode.ROUTINE) bx += ui.buttonAuto(g, bx, by, paused ? "Resume" : "Pause", true, () -> paused = !paused,
				"A paused routine is neither paid nor judged.", "Saved with \"Save\".") + 4;
			boolean confirm = System.currentTimeMillis() < confirmDeleteUntil;
			ui.buttonAuto(g, bx, by, confirm ? "Click again to delete" : "Delete", true, () -> {
				if (System.currentTimeMillis() < confirmDeleteUntil) {
					ClientState.action(mode == Mode.VOW ? "vow_delete" : "routine_delete", editId, 0);
					back();
				} else confirmDeleteUntil = System.currentTimeMillis() + 4000;
			}, mode == Mode.VOW ? "Deletes the vow and its subtasks." : "Deletes the routine.",
				mode == Mode.VOW ? "Not possible in the last day before its deadline." : "", "Asks twice.");
			ui.button(g, x + w - 60, by, 60, "Back", true, this::onClose, "Back to the Vowbook without saving.");
		}

		nameBox.extractRenderState(graphics, mouseX, mouseY, delta);
		ui.drawTooltip(g, width, height);
	}

	void label(Gfx g, String text, int x, int y) { g.text(text, x, y, BRASS, false); }

	int vowFields(Gfx g, int x, int y, int w) {
		if (!"note".equals(when)) {
			label(g, "Time it takes", x, y);
			int i = indexOf(EST, est);
			y = stepper(g, x + 70, y, est == 0 ? "no estimate" : Days.span(est * 60000L), i > 0, i < EST.length - 1,
				() -> est = EST[Math.max(0, indexOf(EST, est) - 1)], () -> est = EST[Math.min(EST.length - 1, indexOf(EST, est) + 1)],
				"Your estimate", "Used for the reward (longer pays more) and by the Task Flow. Optional.");
		}
		label(g, "Deadline?", x, y);
		int bx = x + 70;
		bx += choice(g, bx, y - 2, "No deadline", "none".equals(when), () -> when = "none", "It can't be missed. It still pays when you finish it.") + 3;
		bx += choice(g, bx, y - 2, "Deadline", "deadline".equals(when), () -> when = "deadline", "Missing it costs Debt, and the Collector takes a share of your valuables (by its difficulty).") + 3;
		choice(g, bx, y - 2, "List or note", "note".equals(when), () -> when = "note", "Not a task: something to remember. Never paid or punished.");
		y += 15;
		if ("deadline".equals(when)) {
			y = dateRow(g, x, y, "by", dlDay, dlMin, d -> dlDay = d, m -> dlMin = m);
			if (at(dlDay, dlMin) <= System.currentTimeMillis()) { g.text("That's in the past.", x + 70, y - 2, RED, false); y += 10; }
		}
		if (!"note".equals(when)) {
			label(g, "Reminder", x, y);
			choice(g, x + 70, y - 2, sched ? "At a time" : "None", sched, () -> sched = !sched,
				"A heads-up and an \"It's time\" notice at a time of day (Setup: Scheduled tasks).", "A reminder is never a deadline.");
			y += 15;
			if (sched) y = dateRow(g, x, y, "at", scDay, scMin, d -> scDay = d, m -> scMin = m);
		}
		return y;
	}

	int routineFields(Gfx g, int x, int y, int w) {
		label(g, "How often?", x, y);
		int bx = x + 70;
		bx += choice(g, bx, y - 2, "Daily", "daily".equals(period), () -> period = "daily", "On the weekdays you pick. Each day it's due and not done costs Debt.") + 3;
		bx += choice(g, bx, y - 2, "Per week", "week".equals(period), () -> period = "week", "A number of times per week (Monday to Sunday). Half the goal is safe.") + 3;
		bx += choice(g, bx, y - 2, "Per month", "month".equals(period), () -> period = "month", "A number of times per calendar month. Half the goal is safe.") + 3;
		choice(g, bx, y - 2, "Every few days", "days".equals(period), () -> period = "days", "Once in every stretch of days, e.g. every 14 days for once every two weeks.");
		y += 15;
		switch (period) {
			case "daily" -> {
				label(g, "On", x, y);
				int dx = x + 70;
				// Monday first
				for (int k = 0; k < 7; k++) {
					final int idx = (k + 1) % 7;
					dx += choice(g, dx, y - 2, WD[idx], weekdays[idx], () -> weekdays[idx] = !weekdays[idx], "Click to switch this weekday on or off.") + 2;
				}
				y += 15;
			}
			case "week" -> {
				label(g, "Times", x, y);
				y = stepper(g, x + 70, y, n + (n == 1 ? " time a week" : " times a week"), n > 1, n < 7, () -> n--, () -> n++, "How many days a week");
			}
			case "month" -> {
				label(g, "Times", x, y);
				y = stepper(g, x + 70, y, n + (n == 1 ? " time a month" : " times a month"), n > 1, n < 31, () -> n--, () -> n++, "How many days a month");
			}
			default -> {
				label(g, "Every", x, y);
				y = stepper(g, x + 70, y, every + " days", every > 2, every < 60, () -> every--, () -> every++, "Once in every stretch of this many days");
			}
		}
		label(g, "Timed", x, y);
		y = stepper(g, x + 70, y, propMin == 0 ? "Not timed" : Grading.durationText(propMin), propMin > 0, propMin < 240,
			() -> propMin = stepProp(-1), () -> propMin = stepProp(1),
			"How long it usually takes. A timed routine can be timed with the Potato Timer:",
			"the reward follows the time you spend (half the time, half the reward; longer, more, up to double).");
		if (editing() && paused) { g.text("Paused: neither paid nor judged.", x + 70, y, DIM, false); y += 11; }
		return y;
	}

	int stepProp(int dir) {
		int i = 0;
		while (i < PROP_STEPS.length - 1 && PROP_STEPS[i] < propMin) i++;
		if (PROP_STEPS[i] != propMin && dir < 0) return PROP_STEPS[Math.max(0, i - 1)];
		return PROP_STEPS[Math.max(0, Math.min(PROP_STEPS.length - 1, i + dir))];
	}

	interface IntSet { void set(int v); }

	int dateRow(Gfx g, int x, int y, String lbl, int day, int min, IntSet setDay, IntSet setMin) {
		g.text(lbl, x + 56, y, DIM, false);
		int sx = x + 70;
		ui.button(g, sx, y - 2, 12, "<", day > 0, () -> setDay.set(day - 1), "A day earlier");
		g.textCentered(dayName(day), sx + 12 + 40, y, PARCH, false);
		ui.button(g, sx + 92, y - 2, 12, ">", day < 365, () -> setDay.set(day + 1), "A day later");
		int tx = sx + 112;
		ui.button(g, tx, y - 2, 12, "<", min > 0, () -> setMin.set(Math.max(0, min - 30)), "30 minutes earlier");
		g.textCentered(hm(min), tx + 12 + 20, y, PARCH, false);
		ui.button(g, tx + 52, y - 2, 12, ">", min < 23 * 60 + 30, () -> setMin.set(Math.min(23 * 60 + 59, min + 30)), "30 minutes later");
		if (min != 23 * 60 + 59) ui.buttonAuto(g, tx + 70, y - 2, "end of day", true, () -> setMin.set(23 * 60 + 59), "23:59 that day");
		return y + 15;
	}

	int stepper(Gfx g, int x, int y, String value, boolean canDown, boolean canUp, Runnable down, Runnable up, String... tip) {
		ui.button(g, x, y - 2, 12, "-", canDown, down, tip);
		g.textCentered(value, x + 12 + 45, y, PARCH, false);
		ui.button(g, x + 102, y - 2, 12, "+", canUp, up, tip);
		return y + 15;
	}

	int choice(Gfx g, int x, int y, String label, boolean on, Runnable click, String... tip) {
		int w = g.width(label) + 10;
		boolean hov = ui.region(x, y, w, 12, () -> { click.run(); error = null; Sfx.play("click", 0.5f, 1f); }, null, tip);
		g.rect(x, y, w, 12, on ? 0xFF4A3A20 : hov ? 0xFF2E261C : 0xFF201A14);
		g.outline(x, y, w, 12, on ? GOLD : 0xFF4A3A28);
		g.text(label, x + 5, y + 2, on ? GOLD : DIM, false);
		return w;
	}

	static int indexOf(int[] a, int v) {
		for (int i = 0; i < a.length; i++) if (a[i] >= v) return i;
		return a.length - 1;
	}

	/** the words spoken when it's sworn */
	String[] mantra() {
		String name = title.isBlank() ? "..." : title.trim();
		if (mode == Mode.ROUTINE) {
			String how = switch (period) {
				case "week" -> Grading.periodText("week", n, every);
				case "month" -> Grading.periodText("month", n, every);
				case "days" -> Grading.periodText("days", n, every);
				default -> allDays() ? "every day" : "on the days I chose";
			};
			// each part is translated on its own, so the sentence works in every language
			return new String[]{Gfx.t("I vow to keep a routine: " + name), Gfx.t(grade > 0 ? PHRASE[grade] : "of a weight not yet weighed") + ", " + Gfx.t(how) + "."};
		}
		if ("note".equals(when)) return new String[]{Gfx.t("I keep this in mind: " + name)};
		String by = "deadline".equals(when) ? Gfx.t("before " + Days.shortDate(at(dlDay, dlMin), zone()) + ", " + hm(dlMin)) : Gfx.t("when the time is right");
		return new String[]{Gfx.t("I vow: " + name), Gfx.t(grade > 0 ? PHRASE[grade] : "of a weight not yet weighed") + ", " + by + "."};
	}

	/** a vow under a main task that counts only itself: a step, so its difficulty doesn't matter */
	boolean isStep() {
		Ledger L = ClientState.ledger();
		if (L == null || mode != Mode.VOW) return false;
		String pid = parentId;
		if (pid == null && editId != null && L.own.vow(editId) != null) pid = L.own.vow(editId).parent;
		for (int d = 0; pid != null && d < 6; d++) {
			Ledger.TaskRec r = L.tasks.get(pid);
			String c = r != null && r.count != null ? r.count : L.prefs.parentMode;
			if ("steps".equals(c)) return true;
			OwnVows.Vow p = L.own.vow(pid);
			pid = p == null ? null : p.parent;
		}
		return false;
	}

	boolean hasKids() {
		Ledger L = ClientState.ledger();
		if (L == null || editId == null || mode != Mode.VOW) return false;
		for (OwnVows.Vow v : L.own.vows) if (editId.equals(v.parent)) return true;
		return false;
	}

	boolean allDays() { for (boolean b : weekdays) if (!b) return false; return true; }

	void submit() {
		if (title.isBlank()) { error = "Give it a name first."; Sfx.play("deny", 0.5f, 1f); swear = 0; return; }
		boolean note = mode == Mode.VOW && "note".equals(when);
		if (grade == 0 && !note && !isStep()) { error = "Choose how hard it is first."; Sfx.play("deny", 0.5f, 1f); swear = 0; return; }
		Map<String, Object> f = new LinkedHashMap<>();
		if (editId != null) f.put("id", editId);
		f.put("title", title.trim());
		f.put("grade", grade);
		if (mode == Mode.VOW) {
			Long dl = "deadline".equals(when) ? at(dlDay, dlMin) : null;
			if (dl != null && dl <= System.currentTimeMillis()) { error = "A deadline has to be in the future."; Sfx.play("deny", 0.5f, 1f); swear = 0; return; }
			if (parentId != null) f.put("parent", parentId);
			f.put("est", est);
			if (dl != null) f.put("deadline", dl);
			if (sched && !note) f.put("scheduled", at(scDay, scMin));
			f.put("note", note);
			ClientState.action(editing() ? "vow_edit" : "vow_make", Json.GSON.toJson(f), 0);
			if (editing() && grade != origGrade && !note) ClientState.action("grade", editId, grade);
		} else {
			if ("daily".equals(period)) {
				boolean any = false;
				for (boolean b : weekdays) any |= b;
				if (!any) { error = "Pick at least one weekday."; Sfx.play("deny", 0.5f, 1f); swear = 0; return; }
			}
			f.put("period", period);
			f.put("n", n);
			f.put("every", every);
			if ("daily".equals(period) && !allDays()) f.put("weekdays", weekdays);
			f.put("paused", paused);
			f.put("propMin", propMin);
			ClientState.action(editing() ? "routine_edit" : "routine_make", Json.GSON.toJson(f), 0);
		}
		if (!editing()) Sfx.play("deed", 0.7f, 0.9f);
		back();
	}

	void back() { Minecraft.getInstance().gui.setScreen(new VowbookScreen()); }

	@Override
	public void onClose() {
		Sfx.play("page", 0.5f, 0.8f);
		back();
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x(), my = event.y();
		if (nameRect != null && mx >= nameRect[0] - 4 && mx < nameRect[0] + nameRect[2] && my >= nameRect[1] - 3 && my < nameRect[1] + 10) {
			setFocused(nameBox);
			nameBox.setFocused(true);
			return super.mouseClicked(event, doubleClick);
		}
		if (nameBox.isFocused()) { nameBox.setFocused(false); setFocused(null); }
		if (!editing() && mx >= holdX && mx < holdX + holdW && my >= holdY && my < holdY + 16) { holding = true; return true; }
		if (ui.click(mx, my, event.button() == InputConstants.MOUSE_BUTTON_RIGHT)) return true;
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		holding = false;
		return super.mouseReleased(event);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int key = event.key();
		if (key == InputConstants.KEY_ESCAPE) return super.keyPressed(event);
		if (nameBox.isFocused()) {
			if (key == InputConstants.KEY_RETURN) { nameBox.setFocused(false); setFocused(null); return true; }
			super.keyPressed(event);
			return true;
		}
		if (key == InputConstants.KEY_RETURN && editing()) { submit(); return true; }
		return super.keyPressed(event);
	}
}
