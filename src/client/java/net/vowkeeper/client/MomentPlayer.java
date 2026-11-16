package net.vowkeeper.client;

import net.vowkeeper.core.Grading;
import net.vowkeeper.core.Ledger;
import net.vowkeeper.core.Loot;
import net.vowkeeper.core.Moment;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The reveal. Timeline of a "vow kept" moment (seconds): 0-0.3 banner drops in with an overshoot ease;
 * 0.45-1.45 Favor counts up with 8 coin ticks rising in pitch; one bonus chip per multiplier every 0.28 s with a
 * rising pop; "LUCKY FIND x2!" with sparkles and fireworks; the Loot Cache with a light column in its rarity colour;
 * then it holds until Collect. Clicking during the animation skips to the end. Misses get a dark version.
 */
public final class MomentPlayer {
	Moment m;
	double t;
	final Set<String> fired = new HashSet<>();
	final Fx fx;
	/** the Collect / Collect all buttons were drawn (the moment is holding) */
	boolean holding;

	MomentPlayer(Fx fx) { this.fx = fx; }

	void start(Moment moment) {
		m = moment;
		fired.clear();
		t = ClientConfig.get().quickReveals ? moment.duration() : 0;
		holding = false;
		ClientState.playing = m;
		ClientState.playingT = t;
	}

	void stop() {
		m = null;
		ClientState.playing = null;
	}

	boolean done() { return m != null && t >= m.duration(); }

	void skip() {
		if (m == null) return;
		t = m.duration();
		ClientState.playingT = t;
	}

	private boolean once(String key, double at) {
		if (t < at || fired.contains(key)) return false;
		fired.add(key);
		return true;
	}

	static double easeBack(double x) {
		double c1 = 1.70158, c3 = c1 + 1;
		return 1 + c3 * Math.pow(x - 1, 3) + c1 * Math.pow(x - 1, 2);
	}

	int accent() {
		if (m.bad()) return 0xFFEF7A68;
		return switch (m.kind) {
			case "habit" -> 0xFF8FD27A;
			case "redeem", "trial" -> 0xFF6FB0FF;
			case "levelup" -> 0xFFC58CFF;
			case "milestone" -> 0xFFF0B860;
			case "welcome" -> 0xFFF0B860;
			default -> 0xFFFFD86A;
		};
	}

	/** draw into the content box; returns nothing, buttons call back into the screen */
	void draw(Gfx g, Ui ui, int x, int y, int w, int h, float dt, int remaining, Runnable collect, Runnable collectAll) {
		if (m == null) return;
		t += dt;
		ClientState.playingT = t;
		int cx = x + w / 2;
		int acc = accent();
		boolean bad = m.bad();

		// backdrop
		if (bad) {
			double drain = Math.min(1, t / 1.2);
			g.rect(x, y, w, h, Gfx.withAlpha(0x0A0606, (int) (200 * drain)));
			g.rect(x, y, w, h, Gfx.withAlpha(0x5A5A5A, (int) (70 * drain)));
			Hud.vignette(g, x, y, w, h, 0x8A1010, (int) (170 * drain));
		} else {
			g.grad(x, y, x + w, y + h, 0xF0201A12, 0xF0140F0A);
			// slow rays behind the banner
			double spin = t * 0.4;
			for (int i = 0; i < 12; i++) {
				double a = spin + i * Math.PI / 6;
				int rx = (int) (cx + Math.cos(a) * w * 0.45), ry = (int) (y + 64 + Math.sin(a) * h * 0.4);
				g.fill(Math.min(cx, rx), Math.min(y + 64, ry), Math.max(cx, rx) + 1, Math.max(y + 64, ry) + 1, Gfx.withAlpha(acc & 0xFFFFFF, 6));
			}
		}

		// sounds at the start
		if (once("start", 0)) {
			if (bad) {
				Sfx.play("drone", 0.9f, 1f);
				Sfx.play("miss", 1f, 1f);
				if (!m.items.isEmpty()) Sfx.play("collector", 0.8f, 1f);
			} else if (m.kind.equals("levelup")) Sfx.play("levelup", 1f, 1f);
			else if (m.kind.equals("deed")) Sfx.play("deed", 0.9f, 1f);
			else if (m.kind.equals("habit")) Sfx.play("habit", 1f, 1f);
			else Sfx.play("chime", 1f, 1f);
		}

		// banner drop with overshoot
		double drop = Math.min(1, t / 0.3);
		int off = (int) ((1 - easeBack(drop)) * -50);
		int by = y + 14 + off;
		int bw = Math.min(w - 30, 300);
		g.rect(cx - bw / 2, by, bw, 30, Gfx.withAlpha(bad ? 0x2A0C0A : 0x2E2416, 235));
		g.rect(cx - bw / 2, by, bw, 1, acc);
		g.rect(cx - bw / 2, by + 29, bw, 1, acc);
		g.rect(cx - bw / 2 - 6, by + 10, 6, 10, acc);
		g.rect(cx + bw / 2, by + 10, 6, 10, acc);
		String head = m.headline == null ? "" : m.headline;
		float hs = Math.min(2f, (bw - 20) / (float) Math.max(1, g.width(head)));
		g.textScaledCentered(head, cx, by + 15 - 4 * hs, hs, acc, true);
		if (once("banner", 0.25) && !bad) fx.sparkle(cx, by + 15, 20, acc, 90);

		int yy = by + 36;
		if (m.title != null) {
			g.textCentered(g.fit(m.title, w - 30), cx, yy, 0xFFF0E6CC, true);
			yy += 12;
		}
		if (m.kind.equals("done") && m.grade > 0) {
			g.textCentered(starString(m.grade) + "  " + Grading.TITLES[m.grade], cx, yy, 0xFFC8B88A, false);
			yy += 11;
		}

		if (m.kind.equals("welcome")) { drawWelcome(g, cx, yy, w); }
		else if (bad) { yy = drawBad(g, cx, yy, w); }
		else { yy = drawGood(g, cx, yy, w); }

		if (m.sub != null && t > 0.6) {
			yy = Math.max(yy, y + h - 60);
			g.textCentered(g.fit(m.sub, w - 30), cx, yy, bad ? 0xFFFFB0A0 : 0xFFC8B88A, false);
		}

		fx.step(dt);
		fx.draw(g);

		// hold: Collect / Collect all
		int btnY = y + h - 22;
		if (done()) {
			holding = true;
			String label = bad ? "Understood" : (m.cache != null && !m.preview ? "Collect" : "Collect");
			int bw1 = 90;
			if (remaining > 1) {
				ui.button(g, cx - bw1 - 4, btnY, bw1, label, true, collect, "Next reward");
				ui.button(g, cx + 4, btnY, bw1, "Collect all (" + remaining + ")", true, collectAll, "Skip the remaining reveals");
			} else {
				ui.button(g, cx - bw1 / 2, btnY, bw1, label, true, collect);
			}
		} else {
			holding = false;
			g.textCentered("click to skip", cx, btnY + 3, 0x807A7064, false);
			ui.region(x, y, w, h, this::skip, null);
		}
	}

	static String starString(int grade) {
		StringBuilder b = new StringBuilder();
		for (int i = 1; i <= 5; i++) b.append(i <= grade ? '★' : '☆');
		return b.toString();
	}

	int drawGood(Gfx g, int cx, int yy, int w) {
		int y0 = yy + 4;
		// Favor counts up with 8 coin ticks rising in pitch
		if (m.favor > 0) {
			for (int k = 0; k < 8; k++) {
				double at = Moment.COUNT_START + k * Moment.COUNT_DUR / 8;
				if (once("coin" + k, at)) {
					Sfx.play("coin", 0.5f, (float) (0.99 + k * (0.63 / 7)));
					fx.coins(cx, y0 + 14, 2);
				}
			}
			int shown = (int) Math.round(m.favor * Moment.countProgress(t));
			String s = "+" + shown;
			float sc = 3f;
			int tw = (int) (g.width(s) * sc);
			g.plateIcon("minecraft:gold_nugget", cx - tw / 2 - 16, y0 + 12, 11);
			float pop = t > Moment.COUNT_START + Moment.COUNT_DUR && t < Moment.COUNT_START + Moment.COUNT_DUR + 0.15 ? 1.12f : 1f;
			g.textScaledCentered(s, cx + 4, y0 + 12 - 4 * sc * pop, sc * pop, 0xFFFFD86A, true);
			g.textCentered("Favor", cx + tw / 2 + 22, y0 + 10, 0xFFC8B88A, false);
			y0 += 34;
		}
		double cs = Moment.COUNT_START + Moment.COUNT_DUR + 0.15;
		// bonus chips, one every 0.28 s with a rising pop
		List<String> chips = m.bonuses;
		if (!chips.isEmpty()) {
			int rowW = 0;
			int ly = y0;
			// lay chips out in centred rows
			java.util.List<int[]> pos = new java.util.ArrayList<>();
			java.util.List<Integer> rowOf = new java.util.ArrayList<>();
			int row = 0;
			for (int i = 0; i < chips.size(); i++) {
				int cw = g.width(chips.get(i)) + 10;
				if (rowW + cw > w - 40 && rowW > 0) { row++; rowW = 0; }
				pos.add(new int[]{rowW, cw});
				rowOf.add(row);
				rowW += cw + 4;
			}
			int[] rowWidth = new int[row + 1];
			for (int i = 0; i < chips.size(); i++) rowWidth[rowOf.get(i)] = pos.get(i)[0] + pos.get(i)[1];
			for (int i = 0; i < chips.size(); i++) {
				double at = cs + i * Moment.CHIP_GAP;
				if (t < at) continue;
				if (once("chip" + i, at)) { Sfx.play("pop", 0.6f, 1f + 0.08f * i); }
				float k = (float) Math.min(1, (t - at) / 0.15);
				int r = rowOf.get(i);
				int px = cx - rowWidth[r] / 2 + pos.get(i)[0];
				int py = ly + r * 16 + (int) ((1 - k) * 6);
				int cw = pos.get(i)[1];
				int col = chips.get(i).startsWith("Roll") ? 0xFF9A8F74 : 0xFF6FB0FF;
				g.rect(px, py, cw, 13, Gfx.alpha(0xFF1A2230, k));
				g.outline(px, py, cw, 13, Gfx.alpha(col, k));
				g.text(chips.get(i), px + 5, py + 3, Gfx.alpha(0xFFE6EEFF, Math.max(0.1f, k)), false);
				if (once("chipfx" + i, at)) fx.sparkle(px + cw / 2f, py + 6, 6, col, 50);
			}
			y0 += (row + 1) * 16 + 4;
		}
		double tl = cs + chips.size() * Moment.CHIP_GAP + 0.1;
		if (m.lucky) {
			if (t >= tl) {
				if (once("lucky", tl)) {
					Sfx.play("lucky", 1f, 1f);
					Sfx.play("boom", 0.6f, 1.2f);
					fx.confetti(cx, y0 + 6, 50);
					fx.sparkle(cx, y0 + 6, 30, 0xFFFFE6A8, 120);
				}
				float pulse = (float) (1 + 0.08 * Math.sin(t * 10));
				g.textScaledCentered("LUCKY FIND x2!", cx, y0, 1.6f * pulse, 0xFFFFE070, true);
			}
			y0 += 20;
			tl += 0.7;
		}
		if (m.cache != null) {
			if (t >= tl) {
				if (once("cache", tl)) {
					Sfx.play("cache", 0.9f, 1f);
					Sfx.play("sparkle", 0.6f, 1f);
					fx.sparkle(cx, y0 + 16, 30, Loot.rarityColor(m.cache), 100);
				}
				int col = Loot.rarityColor(m.cache);
				float k = (float) Math.min(1, (t - tl) / 0.4);
				// light column in the rarity colour
				int beamW = 26;
				g.grad(cx - beamW / 2, y0 - 30, cx + beamW / 2, y0 + 34, Gfx.withAlpha(col & 0xFFFFFF, 0), Gfx.withAlpha(col & 0xFFFFFF, (int) (150 * k)));
				g.grad(cx - 4, y0 - 40, cx + 4, y0 + 34, Gfx.withAlpha(0xFFFFFF, 0), Gfx.withAlpha(0xFFFFFF, (int) (120 * k)));
				String chest = Loot.rarityIndex(m.cache) >= 3 ? "minecraft:ender_chest" : "minecraft:chest";
				g.item(chest, cx - 12f, y0 + 2f + (1 - k) * 8, 24);
				g.textCentered(Loot.cap(m.cache) + " Loot Cache" + (m.jackpot ? "  -  JACKPOT!" : ""), cx, y0 + 30, col, true);
			}
			y0 += 44;
		}
		if (m.kind.equals("levelup") && once("confetti", 0.3)) fx.confetti(cx, y0, 60);
		if ((m.kind.equals("milestone") || m.kind.equals("deed")) && m.streak > 0) {
			g.textCentered(m.streak + "-day streak", cx, y0, 0xFFF0B860, false);
			y0 += 12;
		}
		return y0;
	}

	int drawBad(Gfx g, int cx, int yy, int w) {
		int y0 = yy + 4;
		if (m.debt > 0) {
			int shown = (int) Math.round(m.debt * Moment.countProgress(t));
			g.plateIcon("minecraft:wither_rose", cx - 40, y0 + 12, 11);
			g.textScaledCentered("+" + shown, cx + 4, y0 + 2, 2.5f, 0xFFEF7A68, true);
			g.text("Debt", cx + 34, y0 + 9, 0xFFC89A8A, false);
			y0 += 32;
		}
		List<String> items = Gfx.itemLabels(m.items, m.itemNames);
		if (!items.isEmpty()) {
			if (once("crumble", 0.8)) {
				Sfx.play("crumble", 0.8f, 1f);
				int n = Math.min(items.size(), 6);
				for (int i = 0; i < n; i++) {
					String id = i < m.itemNames.size() ? m.itemNames.get(i) : "minecraft:iron_ingot";
					fx.crumble(id, cx - n * 12 + i * 24 + 4, y0 + 2);
				}
			}
			String label = (m.kind.equals("forfeit") ? "Destroyed: " : "The Collector took ") + String.join(", ", items);
			for (String l : g.wrap(label, w - 40)) { g.textCentered(l, cx, y0 + 22, 0xFFFFB0A0, false); y0 += 10; }
			y0 += 24;
		}
		if (m.newTier != null && t > 1.0) {
			float pulse = (float) (0.7 + 0.3 * Math.sin(t * 6));
			g.textCentered("You are now " + m.newTier, cx, y0, Gfx.alpha(Hud.tierColor(m.newTier.equals("Haunted") ? 150 : m.newTier.equals("Unsettled") ? 50 : 1), pulse), true);
			y0 += 10;
			g.textCentered(g.fit(Grading.tierEffects(m.newTier), w - 30), cx, y0 + 2, 0xFF9A8F74, false);
			y0 += 14;
		}
		if (once("smoke", 0.2)) fx.smoke(cx - w / 3f, yy + 80, w * 2 / 3f, 20);
		return y0;
	}

	void drawWelcome(Gfx g, int cx, int yy, int w) {
		int y0 = yy + 10;
		int col = cx - 90;
		g.textScaled(String.valueOf(m.sumDone), col, y0, 2f, 0xFF8FD27A, true);
		g.text("kept", col, y0 + 20, 0xFF9A8F74, false);
		g.textScaled("+" + m.sumFavor, col + 50, y0, 2f, 0xFFFFD86A, true);
		g.text("Favor", col + 50, y0 + 20, 0xFF9A8F74, false);
		g.textScaled(String.valueOf(m.sumMissed), col + 110, y0, 2f, 0xFFEF7A68, true);
		g.text("missed", col + 110, y0 + 20, 0xFF9A8F74, false);
		g.textScaled("+" + m.sumDebt, col + 150, y0, 2f, 0xFFEF7A68, true);
		g.text("Debt", col + 150, y0 + 20, 0xFF9A8F74, false);
		if (!m.items.isEmpty()) {
			int ly = y0 + 40;
			for (String l : g.wrap("The Collector took " + String.join(", ", Gfx.itemLabels(m.items, m.itemNames)), w - 40)) { g.textCentered(l, cx, ly, 0xFFFFB0A0, false); ly += 10; }
		}
		g.textCentered("Your rewards are next.", cx, y0 + 70, 0xFFC8B88A, false);
	}

	/** first unrevealed moment (welcome first) */
	static Moment nextOf(Ledger L) {
		if (L == null || L.moments.isEmpty()) return null;
		return L.moments.get(0);
	}
}
