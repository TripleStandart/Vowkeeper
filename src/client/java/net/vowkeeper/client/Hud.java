package net.vowkeeper.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Util;

import net.vowkeeper.core.Days;
import net.vowkeeper.core.Grading;
import net.vowkeeper.core.Ledger;
import net.vowkeeper.core.View;
import net.vowkeeper.core.Wellness;

import java.util.ArrayList;
import java.util.List;

/**
 * The status panel (Favor, Debt, streak, level, rewards waiting, next deadline), toasts, and full-screen flashes.
 * Defaults to the top left, which vanilla leaves free (status-effect icons sit top right, boss bars top centre).
 */
public final class Hud {
	private Hud() {}

	record Toast(String text, int color, String icon, long born) {}

	static final List<Toast> TOASTS = new ArrayList<>();
	static long flashAt = 0;
	static boolean flashBad = false;
	static double shownFavor = -1;

	public static void toast(String text, int color, String icon) {
		TOASTS.add(new Toast(net.vowkeeper.core.Text.safe(text), color | 0xFF000000, icon, Util.getMillis()));
		while (TOASTS.size() > 6) TOASTS.remove(0);
	}

	public static void flash(boolean bad) {
		if (!ClientConfig.get().screenFx) return;
		flashAt = Util.getMillis();
		flashBad = bad;
	}

	public static final int GOLD = 0xFFFFD86A, PARCH = 0xFFF0E6CC, DIM = 0xFF9A8F74, RED = 0xFFEF7A68, GREEN = 0xFF8FD27A, BLUE = 0xFF6FB0FF;

	public static int tierColor(int debt) {
		return switch (Grading.tierIndex(debt)) { case 1 -> 0xFFF0B860; case 2 -> 0xFFEF7A68; case 3 -> 0xFFC04848; default -> DIM; };
	}

	public static void extract(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return; // the game skips HUD elements by itself when the HUD is hidden (F1)
		Gfx g = new Gfx(graphics);
		int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
		ClientConfig cfg = ClientConfig.get();
		Ledger L = ClientState.ledger();

		if (cfg.screenFx && L != null) tierOverlay(g, w, h, Grading.tierIndex(L.debt));
		drawFlash(g, w, h);
		if (!"hidden".equals(cfg.hudPosition)) panel(g, mc, w, h, cfg, L);
		toasts(g, mc, w);
		breakCard(g, w, L);
		// with the panel hidden, the timers still show as small cards above the hotbar
		if ("hidden".equals(cfg.hudPosition)) smallCards(g, w, h, L);
		boolean breakShown = L != null && ClientState.view != null && Breaks.offered() != null;
		Reminders.hudCard(g, w, breakShown ? 74 : 30);
	}

	/**
	 * A break reminder: a small card at the top of the screen. It never takes the mouse or keyboard away from the game;
	 * the player presses one key to take the break when it's safe, another for "not now", or just lets it fade.
	 */
	static void breakCard(Gfx g, int sw, Ledger L) {
		View v = ClientState.view;
		String kind = Breaks.offered();
		int i = Breaks.index();
		if (L == null || v == null || kind == null || i < 0) return;
		long now = System.currentTimeMillis();
		long total = Math.max(1, v.breakOfferMin * 60000L);
		long left = total - Breaks.clocks.shown;
		if (left <= 0) return;
		String title = Wellness.title(kind), advice = Wellness.advice(kind, v.wellSeconds[i]);
		String take = "[" + keyName(VowkeeperClient.BREAK_KEY) + "] take it: +" + v.wellReward[i] + " Favor";
		String skip = "[" + keyName(VowkeeperClient.SKIP_KEY) + "] not now";
		int bw = Math.min(sw - 20, Math.max(230, g.width(take) + g.width(skip) + 52));
		int bh = 38, x = (sw - bw) / 2, y = 30;
		float in = Math.min(1f, (now - Breaks.offeredAt) / 400f);
		y -= (int) ((1 - in) * 20);
		g.rect(x, y, bw, bh, 0xD0141C14);
		g.rect(x, y, bw, 1, GREEN);
		String icon = switch (kind) { case "rest" -> "minecraft:white_bed"; case "move" -> "minecraft:leather_boots"; default -> "minecraft:spyglass"; };
		g.item(icon, x + 5f, y + 5f, 16);
		g.text(title, x + 26, y + 4, GREEN);
		g.text(g.fit(advice, bw - 32), x + 26, y + 14, PARCH, false);
		g.text(take, x + 26, y + 25, GOLD, false);
		g.textRight(skip, x + bw - 6, y + 25, DIM, false);
		// the offer fades by itself; ignoring it costs nothing
		g.rect(x, y + bh - 1, (int) (bw * (left / (double) total)), 1, 0x808FD27A);
	}

	/** the habit timer (when the game isn't paused for it) and the play-time countdown, bottom middle above the hotbar */
	/** timer rows shared by the panel and the small cards: {icon, text, clock on the right or "", ARGB hex} */
	static java.util.List<String[]> timerRows(Ledger L) {
		java.util.List<String[]> rows = new java.util.ArrayList<>();
		long[] r = HabitTimerScreen.running();
		if (r != null && L != null && L.habitTimer != null)
			rows.add(new String[]{"vowkeeper:potato_timer", "Timing " + L.habitTimer.title + "  " + HabitTimerScreen.pctNow(r[0], r[1]) + " %",
				net.vowkeeper.core.Pomodoro.clock(r[0]), "FF8FD27A"});
		if (Session.endAt > 0 && ClientConfig.get().sessionAsk) {
			long left = Session.endAt - System.currentTimeMillis();
			rows.add(left > 0 ? new String[]{"minecraft:clock", "Play time left", net.vowkeeper.core.Pomodoro.clock(left), left < 5 * 60000L ? "FFF0B860" : "FFF0E6CC"}
				: new String[]{"minecraft:clock", "Play time is up: time to leave", "", "FFEF7A68"});
		}
		String kw = KweztStatus.line();
		if (kw != null) rows.add(new String[]{KweztStatus.locked() ? "minecraft:barrier" : "minecraft:emerald", kw, "", KweztStatus.locked() ? "FFEF7A68" : "FF8FD27A"});
		return rows;
	}

	static void smallCards(Gfx g, int sw, int sh, Ledger L) {
		java.util.List<String[]> lines = new java.util.ArrayList<>();
		for (String[] t : timerRows(L)) lines.add(new String[]{t[0], g.fit(t[2].isEmpty() ? t[1] : t[1] + ": " + t[2], sw - 60)});
		int y = sh - 64 - lines.size() * 13;
		for (String[] l : lines) {
			int tw = g.width(l[1]) + 22, x = (sw - tw) / 2;
			g.rect(x, y, tw, 12, 0xB0141C14);
			g.item(l[0], x + 2f, y + 1f, 10);
			g.text(l[1], x + 16, y + 2, PARCH, false);
			y += 13;
		}
	}

	static String keyName(net.minecraft.client.KeyMapping k) {
		try { return k.getTranslatedKeyMessage().getString().toUpperCase(java.util.Locale.ROOT); } catch (Throwable t) { return "?"; }
	}

	// ------------------------------------------------------------------ the panel

	public static final int PANEL_W = 190;

	/** top-left corner of a panel of this size, from the player's setting */
	static int[] place(ClientConfig cfg, Minecraft mc, int sw, int sh, int bw, int bh) {
		if ("custom".equals(cfg.hudPosition)) {
			int x = Math.round(Math.max(0f, Math.min(1f, cfg.hudX)) * Math.max(0, sw - bw));
			int y = Math.round(Math.max(0f, Math.min(1f, cfg.hudY)) * Math.max(0, sh - bh));
			return new int[]{x, y};
		}
		boolean right = "top_right".equals(cfg.hudPosition);
		int y = 4;
		if (right && mc.player != null && !mc.player.getActiveEffects().isEmpty()) y += 52; // don't cover the status-effect icons
		return new int[]{right ? sw - bw - 4 : 4, y};
	}

	static void panel(Gfx g, Minecraft mc, int sw, int sh, ClientConfig cfg, Ledger L) {

		if (L == null || L.created == 0) {
			String err = SpClient.error;
			if (err == null && ClientState.view == null) return; // nothing to say yet
			String msg = err != null ? "Vowkeeper: " + err : "Vowkeeper: reading Super Productivity...";
			List<String> lines = g.wrap(msg, 200);
			int bw = 206, bh = lines.size() * 10 + 6;
			int[] at = place(cfg, mc, sw, sh, bw, bh);
			int x = at[0], y = at[1];
			g.rect(x, y, bw, bh, 0xA0000000);
			int yy = y + 4;
			for (String l : lines) { g.text(l, x + 3, yy, err != null ? RED : DIM); yy += 10; }
			return;
		}

		// favor climbs smoothly toward the visible value
		int target = ClientState.visibleFavor();
		if (shownFavor < 0 || Math.abs(shownFavor - target) > 2000) shownFavor = target;
		shownFavor += (target - shownFavor) * 0.25;
		if (Math.abs(target - shownFavor) < 0.5) shownFavor = target;

		View v = ClientState.view;
		long now = ClientState.now();
		int bw = PANEL_W;

		// background first (height computed below), so measure rows
		int lines = 1;
		String[] cta = callToAction(L, ClientState.view);
		if (cta != null) lines++;
		View.Row next = v == null ? null : v.next;
		if (next != null) lines++;
		boolean stake = next != null && !next.stake.isEmpty() && next.deadline + next.grace - now < Days.DAY;
		if (stake) lines++;
		if (SpClient.error != null) lines++;
		Ledger.Pomo pomo = L.pomo;
		boolean pomoOn = net.vowkeeper.core.Pomodoro.active(pomo);
		if (pomoOn) lines++;
		Ledger.Call call = L.call != null && !L.call.claimed && L.call.until > now ? L.call : null;
		if (call != null) lines++;
		boolean flowOn = net.vowkeeper.core.Pomodoro.flow(pomo);
		Ledger.FlowTask flowCur = flowOn ? ClientState.flowCurrent() : null;
		if (flowCur != null) lines++;
		java.util.List<String[]> timers = timerRows(L);
		lines += timers.size();
		int bh = 22 + (lines - 1) * 11 + 3;
		int[] at = place(cfg, mc, sw, sh, bw, bh);
		int x = at[0], top = at[1];
		g.rect(x, top, bw, bh, 0x90000000);
		g.rect(x, top, bw, 1, 0xC0B8925A);

		// row 1: fixed columns, one value each (lesson 2)
		int cy = top + 11;
		int col = x + 4;
		g.plateIcon("minecraft:gold_nugget", col + 8, cy, 8);
		g.text(String.valueOf((int) Math.round(shownFavor)), col + 19, cy - 4, GOLD);
		col += 50;
		if (L.debt > 0) {
			g.plateIcon("minecraft:wither_rose", col + 8, cy, 8);
			g.text(String.valueOf(L.debt), col + 19, cy - 4, tierColor(L.debt));
		} else {
			g.plateIcon("minecraft:totem_of_undying", col + 8, cy, 8);
			g.text("0", col + 19, cy - 4, DIM);
		}
		col += 44;
		g.plateIcon(L.streak > 0 ? "minecraft:blaze_powder" : "minecraft:gunpowder", col + 8, cy, 8);
		g.text(L.streak + "d", col + 19, cy - 4, L.streak > 0 ? 0xFFF0B860 : DIM);
		col += 44;
		g.plateIcon("minecraft:experience_bottle", col + 8, cy, 8);
		g.text("Lv" + L.level, col + 19, cy - 4, 0xFFC58CFF);

		int ry = top + 23;
		if (cta != null) {
			float pulse = (float) (0.65 + 0.35 * Math.sin(Util.getMillis() / 180.0));
			int ctaCol = (int) Long.parseLong(cta[1], 16);
			g.item(cta[2], x + 3f, ry - 1f, 9);
			g.text(g.fit(cta[0], bw - 18), x + 15, ry, Gfx.alpha(ctaCol, cta[3] != null ? pulse : 1f));
			ry += 11;
		}
		if (pomoOn) {
			boolean work = "work".equals(pomo.phase);
			String label = work ? (flowOn ? "Flow " : "Session ") + (pomo.done + 1) + "/" + pomo.planned : "long".equals(pomo.phase) ? "Long break" : "Break";
			g.item("vowkeeper:potato_timer", x + 3f, ry - 1f, 9);
			g.text(label, x + 15, ry, work ? GREEN : BLUE);
			g.textRight(net.vowkeeper.core.Pomodoro.clock(pomo.phaseEnd - now), x + bw - 4, ry, work ? GOLD : BLUE, true);
			ry += 11;
			if (flowCur != null) {
				g.text(g.fit("> " + flowCur.title, bw - 8), x + 4, ry, PARCH);
				ry += 11;
			}
		}
		for (String[] t : timers) {
			// habit timer, play time, Kwezt: moved with the panel
			int c = (int) Long.parseLong(t[3], 16);
			int cw = t[2].isEmpty() ? 0 : g.width(t[2]) + 6;
			g.item(t[0], x + 3f, ry - 1f, 9);
			g.text(g.fit(t[1], bw - 18 - cw), x + 15, ry, c);
			if (!t[2].isEmpty()) g.textRight(t[2], x + bw - 4, ry, c, true);
			ry += 11;
		}
		if (call != null) {
			// a habit call: do it within the window for the bonus
			g.item("minecraft:bell", x + 3f, ry - 1f, 9);
			String cl = Days.countdown(call.until - now).replace("in ", "");
			int clw = g.width(cl);
			g.text(g.fit(call.title + "  +" + call.pct + " %", bw - clw - 24), x + 15, ry, GREEN);
			g.textRight(cl, x + bw - 4, ry, GREEN, false);
			ry += 11;
		}
		if (next != null) {
			long left = next.deadline + next.grace - now;
			int c = left < 2 * Days.HOUR ? RED : left < Days.DAY ? 0xFFF0B860 : PARCH;
			String cd = Days.countdown(left);
			int cdw = g.width(cd);
			g.item("minecraft:clock", x + 3f, ry - 1f, 9);
			g.text(g.fit(next.title, bw - 24 - cdw), x + 15, ry, PARCH);
			g.textRight(cd, x + bw - 4, ry, c, true);
			ry += 11;
		}
		if (stake) {
			g.text(g.fit("At stake: " + String.join(", ", Gfx.itemLabels(next.stake, next.stakeIds)), bw - 8), x + 4, ry, 0xFFFFB0A0);
			ry += 11;
		}
		if (SpClient.error != null) {
			g.text(g.fit("SP: " + SpClient.error, bw - 8), x + 4, ry, RED);
		}
	}

	/** the one thing waiting in the Vowbook, most important first: {text, ARGB hex, icon, pulse or null} */
	static String[] callToAction(Ledger L, View v) {
		int good = 0, bad = 0;
		for (var m : L.moments) { if (m.bad()) bad++; else good++; }
		if (good > 0) return new String[]{(good == 1 ? "Reward waiting!" : good + " rewards waiting!") + "  [K]", "FFFFD86A", "minecraft:chest", "pulse"};
		if (bad > 0) return new String[]{"Something happened...  [K]", "FFEF7A68", "minecraft:wither_rose", "pulse"};
		if (!L.askParent.isEmpty()) return new String[]{"A task with subtasks: how does it count?  [K]", "FFFFD86A", "minecraft:bundle", "pulse"};
		if (!L.awaiting.isEmpty()) {
			boolean pending = false;
			for (String id : L.awaiting) { Ledger.TaskRec r = L.tasks.get(id); if (r != null && r.missPending) pending = true; }
			return pending ? new String[]{"A deadline passed: rate the task  [K]", "FFEF7A68", "minecraft:clock", "pulse"}
				: new String[]{"Rate your finished task  [K]", "FFFFD86A", "minecraft:writable_book", "pulse"};
		}
		if (v != null && !v.unratedSoon().isEmpty()) return new String[]{"A task due soon needs a difficulty  [K]", "FFF0B860", "minecraft:clock", null};
		if (!L.picks.isEmpty()) {
			int n = L.picks.size();
			return new String[]{(n == 1 ? "Loot Cache to open" : n + " Loot Caches to open") + "  [K]", "FFC58CFF", "minecraft:chest", null};
		}
		if (v != null && !v.drifting.isEmpty()) {
			int n = v.drifting.size();
			return new String[]{(n == 1 ? "Does a task need a deadline?" : n + " tasks: do they need a deadline?") + "  [K]", "FFC58CFF", "minecraft:clock", null};
		}
		return null;
	}

	// ------------------------------------------------------------------ toasts

	static void toasts(Gfx g, Minecraft mc, int sw) {
		long t = Util.getMillis();
		TOASTS.removeIf(x -> t - x.born > 5200);
		int y = mc.player.getActiveEffects().isEmpty() ? 6 : 56;
		if ("top_right".equals(ClientConfig.get().hudPosition)) y += 70;
		int shown = 0;
		for (int i = TOASTS.size() - 1; i >= 0 && shown < 4; i--, shown++) {
			Toast x = TOASTS.get(i);
			long age = t - x.born;
			float in = Math.min(1f, age / 250f);
			float ease = 1 - (1 - in) * (1 - in) * (1 - in);
			float out = age > 4800 ? 1 - (age - 4800) / 400f : 1f;
			List<String> lines = g.wrap(x.text, 170);
			if (lines.size() > 2) lines = lines.subList(0, 2);
			int bw = 0;
			for (String l : lines) bw = Math.max(bw, g.width(l));
			bw += 30;
			int bh = 8 + lines.size() * 10 + 2;
			int bx = (int) (sw - 4 - bw + (1 - ease) * (bw + 10));
			g.rect(bx, y, bw, bh, Gfx.alpha(0xE0181410, out));
			g.rect(bx, y, 2, bh, Gfx.alpha(x.color, out));
			if (out > 0.3f && x.icon != null) g.item(x.icon, bx + 6f, y + (bh - 16) / 2f, 16);
			int ty = y + 5;
			for (String l : lines) { g.text(l, bx + 26, ty, Gfx.alpha(x.color, Math.max(0.1f, out))); ty += 10; }
			y += bh + 3;
		}
	}

	// ------------------------------------------------------------------ flashes and the colour of Debt

	static void drawFlash(Gfx g, int w, int h) {
		long age = Util.getMillis() - flashAt;
		if (flashAt == 0 || age > 1400) return;
		if (!flashBad) {
			float a = age < 80 ? age / 80f : Math.max(0, 1 - (age - 80) / 600f);
			g.rect(0, 0, w, h, Gfx.withAlpha(0xFFE7A0, (int) (70 * a)));
			vignette(g, w, h, 0xFFD86A, (int) (150 * a));
		} else {
			float a = age < 150 ? age / 150f : Math.max(0, 1 - (age - 150) / 1250f);
			g.rect(0, 0, w, h, Gfx.withAlpha(0x200000, (int) (90 * a)));
			vignette(g, w, h, 0xC02020, (int) (200 * a));
		}
	}

	static void tierOverlay(Gfx g, int w, int h, int tier) {
		if (tier >= 2) g.rect(0, 0, w, h, Gfx.withAlpha(0x6E6E6E, tier >= 3 ? 0x40 : 0x26)); // the world loses its colour
		if (tier >= 3) vignette(g, w, h, 0x400000, 0x70);
	}

	/** soft edges in a colour (a = edge alpha 0..255) */
	public static void vignette(Gfx g, int w, int h, int rgb, int a) { vignette(g, 0, 0, w, h, rgb, a); }

	public static void vignette(Gfx g, int x, int y, int w, int h, int rgb, int a) {
		if (a <= 0) return;
		int band = Math.max(20, h / 4);
		g.grad(x, y, x + w, y + band, Gfx.withAlpha(rgb, a), Gfx.withAlpha(rgb, 0));
		g.grad(x, y + h - band, x + w, y + h, Gfx.withAlpha(rgb, 0), Gfx.withAlpha(rgb, a));
		int side = Math.max(20, w / 6);
		int steps = 12;
		for (int i = 0; i < steps; i++) {
			int al = (int) (a * (1 - i / (float) steps) * 0.8f);
			int x0 = side * i / steps, x1 = side * (i + 1) / steps;
			g.fill(x + x0, y, x + x1, y + h, Gfx.withAlpha(rgb, al / 3));
			g.fill(x + w - x1, y, x + w - x0, y + h, Gfx.withAlpha(rgb, al / 3));
		}
	}
}
