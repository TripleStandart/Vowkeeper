package net.vowkeeper.client;

import net.vowkeeper.core.Ledger;
import net.vowkeeper.core.Loot;

/** A Loot Cache as face-down cards that flip one by one. Pick one; the rest are gone. */
public final class CardTable {
	Ledger.Pick pick;
	double t;
	final Fx fx;
	int flipped;
	boolean claimed;
	double claimedAt;
	int claimedIdx = -1;

	CardTable(Fx fx) { this.fx = fx; }

	void open(Ledger.Pick p) {
		pick = p;
		t = ClientConfig.get().quickReveals ? 5 : 0;
		flipped = 0;
		claimed = false;
		claimedIdx = -1;
		Sfx.play("cache", 0.8f, 1f);
	}

	void close() { pick = null; }

	boolean active() { return pick != null; }

	static String iconOf(Ledger.PickOption o) {
		return switch (o.kind) {
			case "item" -> o.name;
			case "favor" -> "minecraft:gold_nugget";
			case "boon" -> { Loot.BoonDef b = Loot.boon(o.boon); yield b == null ? "minecraft:potion" : b.icon(); }
			case "token" -> { Loot.TokenDef d = Loot.TOKENS.get(o.token); yield d == null ? "minecraft:paper" : d.icon(); }
			default -> "minecraft:chest";
		};
	}

	static String labelOf(Ledger.PickOption o) {
		if (o.label != null) return o.label;
		if ("item".equals(o.kind)) {
			String name = Gfx.stack(o.name).getHoverName().getString();
			return o.diligent ? "Diligent " + name : o.count + " " + name;
		}
		return "?";
	}

	static String descOf(Ledger.PickOption o) {
		if (o.desc != null) return o.desc;
		if ("item".equals(o.kind) && o.diligent) return "Named after the vow that earned it, with Efficiency/Sharpness/Power III and Unbreaking III";
		if ("favor".equals(o.kind)) return "Spend it at the Vow Altar";
		return "";
	}

	void draw(Gfx g, Ui ui, int x, int y, int w, int h, float dt, int rerolls, Runnable onClose) {
		if (pick == null) return;
		t += dt;
		int col = Loot.rarityColor(pick.rarity);
		g.grad(x, y, x + w, y + h, 0xF0161210, 0xF00C0A08);
		Hud.vignette(g, x, y, w, h, col & 0xFFFFFF, 60);
		g.textScaledCentered(Loot.cap(pick.rarity).toUpperCase() + " LOOT CACHE", x + w / 2f, y + 10, 1.5f, col, true);
		g.textCentered(g.fit("from " + (pick.source == null ? "?" : pick.source) + "  -  pick one", w - 20), x + w / 2, y + 26, 0xFFC8B88A, false);

		int n = pick.options.size();
		int cw = Math.min(86, (w - 20 - (n - 1) * 8) / Math.max(1, n));
		int ch = Math.min(120, h - 80);
		int total = n * cw + (n - 1) * 8;
		int x0 = x + (w - total) / 2;
		int cy = y + 40;
		for (int i = 0; i < n; i++) {
			Ledger.PickOption o = pick.options.get(i);
			double flipAt = 0.35 + i * 0.3;
			double k = Math.max(0, Math.min(1, (t - flipAt) / 0.3)); // 0 = face down, 1 = face up
			if (k > 0.5 && i >= flipped) { flipped = i + 1; Sfx.play("flip", 0.7f, 1f + i * 0.1f); fx.sparkle(x0 + i * (cw + 8) + cw / 2f, cy + ch / 2f, 8, col, 50); }
			int cx = x0 + i * (cw + 8);
			float sx = (float) Math.abs(Math.cos(k * Math.PI)); // squash for the flip
			boolean faceUp = k >= 0.5;
			boolean hov = faceUp && !claimed && ui.hover(cx, cy, cw, ch);
			float lift = hov ? -4 : 0;
			if (claimed && i == claimedIdx) lift = (float) (-4 - Math.min(20, (t - claimedAt) * 60));
			g.push();
			g.translate(cx + cw / 2f, cy + ch / 2f + lift);
			g.scale(Math.max(0.02f, sx), 1f);
			g.translate(-cw / 2f, -ch / 2f);
			if (!faceUp) {
				g.rect(0, 0, cw, ch, 0xFF2A1E12);
				g.outline(0, 0, cw, ch, col);
				g.outline(3, 3, cw - 6, ch - 6, Gfx.alpha(col, 0.5f));
				g.item(Loot.rarityIndex(pick.rarity) >= 3 ? "minecraft:ender_chest" : "minecraft:chest", cw / 2f - 12, ch / 2f - 12, 24);
			} else {
				boolean dim = claimed && i != claimedIdx;
				g.rect(0, 0, cw, ch, dim ? 0xFF15110D : hov ? 0xFF3A2C1C : 0xFF2A2016);
				g.outline(0, 0, cw, ch, dim ? 0xFF3A3028 : col);
				if (hov) g.outline(-1, -1, cw + 2, ch + 2, Gfx.alpha(col, 0.6f));
				g.item(iconOf(o), cw / 2f - 14, 10, 28);
				int ly = 44;
				for (String l : g.wrap(labelOf(o), cw - 8)) { g.textCentered(l, cw / 2, ly, dim ? 0xFF6A6058 : 0xFFF0E6CC, true); ly += 10; }
				ly += 2;
				for (String l : g.wrap(descOf(o), cw - 8)) {
					if (ly > ch - 10) break;
					g.textCentered(l, cw / 2, ly, dim ? 0xFF5A5048 : 0xFF9A8F74, false);
					ly += 9;
				}
			}
			g.pop();
			if (faceUp && !claimed) {
				final int idx = i;
				ui.region(cx, cy, cw, ch, () -> claim(idx), null, labelOf(o), descOf(o), "Click to take it");
			}
		}

		int by = y + h - 22;
		if (claimed) {
			if (t - claimedAt > 0.9) { onClose.run(); }
		} else if (t > 0.35 + n * 0.3) {
			if (rerolls > 0) ui.buttonAuto(g, x + w / 2 - 100, by, "Reroll (" + rerolls + ")", true, () -> {
				ClientState.action("reroll", pick.id, 0);
				Sfx.play("shuffle", 0.9f, 1f);
				t = 0;
				flipped = 0;
			}, "Re-deal these cards (uses one Reroll token)");
			ui.buttonAuto(g, x + w / 2 + 30, by, "Later", true, onClose, "Keep this cache closed for now (it waits on the Loot tab)");
		} else {
			ui.region(x, y, w, h, () -> t = 5, null);
		}
		fx.step(dt);
		fx.draw(g);
	}

	void claim(int idx) {
		if (claimed) return;
		claimed = true;
		claimedIdx = idx;
		claimedAt = t;
		ClientState.action("claim", pick.id, idx);
		boolean legendary = "legendary".equals(pick.rarity);
		Sfx.play(legendary ? "legendary" : "claim", 0.9f, 1f);
		fx.confetti(0, 0, 0);
		Hud.flash(false);
	}
}
