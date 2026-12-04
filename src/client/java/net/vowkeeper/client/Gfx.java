package net.vowkeeper.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Every drawing call goes through here, so when Minecraft renames its GUI methods again (26.1 renamed
 * GuiGraphics to GuiGraphicsExtractor, drawString to text, renderItem to item ...) only this file changes.
 * Colours are ARGB; text must have an alpha of 0xFF or it won't show.
 */
public final class Gfx {
	public final GuiGraphicsExtractor g;
	public final Font font;

	public Gfx(GuiGraphicsExtractor g) {
		this.g = g;
		this.font = Minecraft.getInstance().font;
	}

	public void fill(int x1, int y1, int x2, int y2, int argb) { g.fill(x1, y1, x2, y2, argb); }

	public void rect(int x, int y, int w, int h, int argb) { g.fill(x, y, x + w, y + h, argb); }

	public void grad(int x1, int y1, int x2, int y2, int top, int bottom) { g.fillGradient(x1, y1, x2, y2, top, bottom); }

	public void outline(int x, int y, int w, int h, int argb) { g.outline(x, y, w, h, argb); }

	/** the player's language (see L10n); English text passes through unchanged when the language is English */
	static String t(String s) {
		if (s == null) return "";
		String r = net.vowkeeper.core.L10n.tr(s);
		// immersive modes: K doesn't open the Vowbook, so hints point at the book instead
		if (r.contains("[K]") && !"relaxed".equals(VowbookScreen.access())) r = r.replace("[K]", net.vowkeeper.core.L10n.tr("[Vowbook]"));
		return r;
	}

	public int text(String s, int x, int y, int argb, boolean shadow) {
		s = t(s);
		g.text(font, s, x, y, argb, shadow);
		return font.width(s);
	}

	private void raw(String s, int x, int y, int argb, boolean shadow) { g.text(font, s, x, y, argb, shadow); }

	public int text(String s, int x, int y, int argb) { return text(s, x, y, argb, true); }

	public void textCentered(String s, int cx, int y, int argb, boolean shadow) { s = t(s); raw(s, cx - font.width(s) / 2, y, argb, shadow); }

	public void textRight(String s, int rx, int y, int argb, boolean shadow) { s = t(s); raw(s, rx - font.width(s), y, argb, shadow); }

	public int width(String s) { return font.width(t(s)); }

	public int lineHeight() { return font.lineHeight; }

	/** scaled text, top-left at (x, y) */
	public void textScaled(String s, float x, float y, float scale, int argb, boolean shadow) {
		s = t(s);
		push();
		translate(x, y);
		scale(scale, scale);
		g.text(font, s, 0, 0, argb, shadow);
		pop();
	}

	public void textScaledCentered(String s, float cx, float y, float scale, int argb, boolean shadow) {
		s = t(s);
		textScaled(s, cx - font.width(s) * scale / 2f, y, scale, argb, shadow);
	}

	public void item(ItemStack st, int x, int y) { if (!st.isEmpty()) g.item(st, x, y); }

	public void item(String id, int x, int y) { item(stack(id), x, y); }

	/** an item icon at any size (16 = normal) with its top-left at (x, y) */
	public void item(String id, float x, float y, float size) {
		push();
		translate(x, y);
		scale(size / 16f, size / 16f);
		item(stack(id), 0, 0);
		pop();
	}

	public void push() { g.pose().pushMatrix(); }

	public void pop() { g.pose().popMatrix(); }

	public void translate(float x, float y) { g.pose().translate(x, y); }

	public void scale(float sx, float sy) { g.pose().scale(sx, sy); }

	public void scissor(int x1, int y1, int x2, int y2) { g.enableScissor(x1, y1, x2, y2); }

	public void noScissor() { g.disableScissor(); }

	// ------------------------------------------------------------------ helpers built on the calls above

	private static final Map<String, ItemStack> STACKS = new HashMap<>();

	/** cached icon stacks (ItemStacks may only be made once a world is loaded, which is true while drawing) */
	/**
	 * Item labels like "3 Iron Ingot" come from the server in English; with their item ids the client shows the
	 * names in the game's own language.
	 */
	public static List<String> itemLabels(List<String> labels, List<String> ids) {
		if (labels == null) return List.of();
		if ("en".equals(net.vowkeeper.core.L10n.lang) || ids == null || ids.size() != labels.size()) return labels;
		List<String> out = new ArrayList<>();
		for (int i = 0; i < labels.size(); i++) {
			String l = labels.get(i);
			int sp = l.indexOf(' ');
			String count = sp > 0 && Character.isDigit(l.charAt(0)) ? l.substring(0, sp) + " " : "";
			try { out.add(count + stack(ids.get(i)).getHoverName().getString()); } catch (Throwable e) { out.add(l); }
		}
		return out;
	}

	public static ItemStack stack(String id) {
		if (id == null) return ItemStack.EMPTY;
		return STACKS.computeIfAbsent(id, k -> {
			Identifier key = Identifier.tryParse(k);
			Item it = key == null ? Items.BARRIER : BuiltInRegistries.ITEM.getValue(key);
			return new ItemStack(it == Items.AIR ? Items.BARRIER : it);
		});
	}

	/** a round plate: dark disc with a gold ring, so icons of different shapes read as one row */
	public void plate(int cx, int cy, int r, int ring, int inner) {
		for (int dy = -r; dy <= r; dy++) {
			int half = (int) Math.round(Math.sqrt(r * r - dy * dy + 0.5));
			fill(cx - half, cy + dy, cx + half, cy + dy + 1, ring);
		}
		int r2 = r - 1;
		for (int dy = -r2; dy <= r2; dy++) {
			int half = (int) Math.round(Math.sqrt(r2 * r2 - dy * dy + 0.5));
			fill(cx - half, cy + dy, cx + half, cy + dy + 1, inner);
		}
	}

	/** an icon on a plate, centred at (cx, cy) */
	public void plateIcon(String id, int cx, int cy, int r) {
		plate(cx, cy, r, 0xFFB8925A, 0xFF1C1712);
		float size = Math.min(16, (r - 2) * 2f);
		item(id, cx - size / 2f, cy - size / 2f, size);
	}

	public void bar(int x, int y, int w, int h, double frac, int fg, int bg) {
		rect(x, y, w, h, bg);
		int fw = (int) Math.round(Math.max(0, Math.min(1, frac)) * (w - 2));
		if (fw > 0) {
			rect(x + 1, y + 1, fw, h - 2, fg);
			rect(x + 1, y + 1, fw, 1, lighten(fg, 0.35f));
		}
	}

	/** trims with an ellipsis so the text fits; never assume a width (lesson 2) */
	public String fit(String s, int maxW) {
		if (s == null) return "";
		s = t(s);
		if (font.width(s) <= maxW) return s;
		String ell = "...";
		int ew = font.width(ell);
		int lo = 0, hi = s.length();
		while (lo < hi) {
			int mid = (lo + hi + 1) / 2;
			if (font.width(s.substring(0, mid)) + ew <= maxW) lo = mid; else hi = mid - 1;
		}
		return s.substring(0, lo).trim() + ell;
	}

	/** word wrap to a width */
	public List<String> wrap(String s, int maxW) {
		List<String> out = new ArrayList<>();
		if (s == null || s.isEmpty()) return out;
		s = t(s);
		for (String para : s.split("\n", -1)) {
			StringBuilder line = new StringBuilder();
			for (String word : para.split(" ")) {
				String trial = line.isEmpty() ? word : line + " " + word;
				if (font.width(trial) <= maxW) { line.setLength(0); line.append(trial); continue; }
				if (!line.isEmpty()) out.add(line.toString());
				line.setLength(0);
				// very long word: hard-cut it
				while (font.width(word) > maxW && word.length() > 1) {
					int n = word.length();
					while (n > 1 && font.width(word.substring(0, n)) > maxW) n--;
					out.add(word.substring(0, n));
					word = word.substring(n);
				}
				line.append(word);
			}
			out.add(line.toString());
		}
		return out;
	}

	public int wrapText(String s, int x, int y, int maxW, int argb, boolean shadow) {
		int yy = y;
		for (String l : wrap(s, maxW)) { raw(l, x, yy, argb, shadow); yy += lineHeight() + 1; }
		return yy - y;
	}

	// ------------------------------------------------------------------ colour maths

	public static int alpha(int argb, float a) {
		int na = Math.max(0, Math.min(255, Math.round(((argb >>> 24) & 0xFF) * a)));
		return (na << 24) | (argb & 0xFFFFFF);
	}

	public static int withAlpha(int rgb, int a) { return (Math.max(0, Math.min(255, a)) << 24) | (rgb & 0xFFFFFF); }

	public static int lighten(int argb, float f) {
		int a = argb >>> 24, r = (argb >> 16) & 0xFF, gg = (argb >> 8) & 0xFF, b = argb & 0xFF;
		r += (int) ((255 - r) * f); gg += (int) ((255 - gg) * f); b += (int) ((255 - b) * f);
		return (a << 24) | (r << 16) | (gg << 8) | b;
	}

	public static int darken(int argb, float f) {
		int a = argb >>> 24, r = (argb >> 16) & 0xFF, gg = (argb >> 8) & 0xFF, b = argb & 0xFF;
		r = (int) (r * (1 - f)); gg = (int) (gg * (1 - f)); b = (int) (b * (1 - f));
		return (a << 24) | (r << 16) | (gg << 8) | b;
	}

	public static int lerp(int c1, int c2, float t) {
		t = Math.max(0, Math.min(1, t));
		int a = (int) (((c1 >>> 24) & 0xFF) + (((c2 >>> 24) & 0xFF) - ((c1 >>> 24) & 0xFF)) * t);
		int r = (int) (((c1 >> 16) & 0xFF) + (((c2 >> 16) & 0xFF) - ((c1 >> 16) & 0xFF)) * t);
		int gg = (int) (((c1 >> 8) & 0xFF) + (((c2 >> 8) & 0xFF) - ((c1 >> 8) & 0xFF)) * t);
		int b = (int) ((c1 & 0xFF) + ((c2 & 0xFF) - (c1 & 0xFF)) * t);
		return (a << 24) | (r << 16) | (gg << 8) | b;
	}
}
