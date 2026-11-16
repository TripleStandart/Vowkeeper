package net.vowkeeper.client;

import java.util.ArrayList;
import java.util.List;

/**
 * A tiny immediate-mode UI: each frame the screen draws and registers clickable regions with tooltips. This keeps
 * the Vowbook independent of Minecraft's widget classes (fewer things to break between versions).
 */
public final class Ui {
	public record Region(int x, int y, int w, int h, Runnable left, Runnable right, List<String> tip) {
		boolean hit(double mx, double my) { return mx >= x && my >= y && mx < x + w && my < y + h; }
	}

	public final List<Region> regions = new ArrayList<>();
	public List<String> tooltip;
	public int mouseX, mouseY;
	/** clip rectangle for regions inside the scroll area (null = none) */
	public int[] clip;

	public void begin(int mx, int my) { regions.clear(); tooltip = null; mouseX = mx; mouseY = my; clip = null; }

	public boolean hover(int x, int y, int w, int h) {
		if (clip != null && (mouseX < clip[0] || mouseY < clip[1] || mouseX >= clip[2] || mouseY >= clip[3])) return false;
		return mouseX >= x && mouseY >= y && mouseX < x + w && mouseY < y + h;
	}

	/** register a region; returns true when hovered (and sets the tooltip) */
	public boolean region(int x, int y, int w, int h, Runnable left, Runnable right, String... tip) {
		int rx = x, ry = y, rw = w, rh = h;
		if (clip != null) {
			int x2 = Math.min(x + w, clip[2]), y2 = Math.min(y + h, clip[3]);
			rx = Math.max(x, clip[0]); ry = Math.max(y, clip[1]);
			rw = x2 - rx; rh = y2 - ry;
			if (rw <= 0 || rh <= 0) return false;
		}
		List<String> t = tip == null || tip.length == 0 ? null : List.of(tip);
		regions.add(new Region(rx, ry, rw, rh, left, right, t));
		boolean hov = mouseX >= rx && mouseY >= ry && mouseX < rx + rw && mouseY < ry + rh;
		if (hov && t != null) tooltip = t;
		return hov;
	}

	public boolean tip(int x, int y, int w, int h, String... tip) { return region(x, y, w, h, null, null, tip); }

	public boolean click(double mx, double my, boolean rightButton) {
		for (int i = regions.size() - 1; i >= 0; i--) {
			Region r = regions.get(i);
			if (!r.hit(mx, my)) continue;
			Runnable a = rightButton ? r.right : r.left;
			if (a == null) { if (r.left != null || r.right != null) return true; continue; }
			a.run();
			return true;
		}
		return false;
	}

	/** draws the tooltip last, on top of everything (our own box, so it never depends on vanilla tooltip APIs) */
	public void drawTooltip(Gfx g, int sw, int sh) {
		if (tooltip == null || tooltip.isEmpty()) return;
		List<String> lines = new ArrayList<>();
		for (String s : tooltip) lines.addAll(g.wrap(s, 220));
		int w = 0;
		for (String l : lines) w = Math.max(w, g.width(l));
		int h = lines.size() * 10 + 6;
		int x = mouseX + 10, y = mouseY + 8;
		if (x + w + 8 > sw) x = mouseX - w - 14;
		if (y + h > sh) y = sh - h - 2;
		g.push();
		g.translate(0, 0);
		g.rect(x - 1, y - 1, w + 10, h + 2, 0xFF5A4630);
		g.rect(x, y, w + 8, h, 0xF7120E0A);
		int yy = y + 4;
		for (int i = 0; i < lines.size(); i++) {
			g.text(lines.get(i), x + 4, yy, i == 0 ? 0xFFFFE6A8 : 0xFFE6DCC4);
			yy += 10;
		}
		g.pop();
	}

	// ------------------------------------------------------------------ widgets

	/** a button; returns its width */
	public int button(Gfx g, int x, int y, int w, String label, boolean enabled, Runnable onClick, String... tip) {
		int h = 14;
		boolean hov = region(x, y, w, h, enabled ? () -> { Sfx.play("click", 0.6f, 1f); onClick.run(); } : () -> Sfx.play("deny", 0.4f, 1f), null, tip);
		int bg = !enabled ? 0xFF2A2520 : hov ? 0xFF5C4628 : 0xFF3E3020;
		g.rect(x, y, w, h, 0xFF8A6A3A);
		g.rect(x + 1, y + 1, w - 2, h - 2, bg);
		g.rect(x + 1, y + 1, w - 2, 1, Gfx.lighten(bg, 0.2f));
		g.textCentered(g.fit(label, w - 6), x + w / 2, y + 3, enabled ? (hov ? 0xFFFFF0C0 : 0xFFF0E6CC) : 0xFF7A7064, true);
		return w;
	}

	public int buttonAuto(Gfx g, int x, int y, String label, boolean enabled, Runnable onClick, String... tip) {
		return button(g, x, y, g.width(label) + 12, label, enabled, onClick, tip);
	}
}
