package net.vowkeeper.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Place the status panel anywhere: click it to pick it up, move the mouse, click again to drop it.
 * (Two clicks instead of dragging, so it needs nothing but the click handler the Vowbook already uses.)
 */
public class HudMoveScreen extends Screen {
	final Ui ui = new Ui();
	boolean carrying = false;
	/** panel size used for the preview: the tallest the real panel gets */
	static final int BW = Hud.PANEL_W, BH = 58;
	int x, y;

	public HudMoveScreen() { super(Component.literal("Place the status panel")); }

	@Override
	protected void init() {
		ClientConfig cfg = ClientConfig.get();
		int[] at = "custom".equals(cfg.hudPosition) ? Hud.place(cfg, Minecraft.getInstance(), width, height, BW, BH) : new int[]{4, 4};
		if ("top_right".equals(cfg.hudPosition)) at = new int[]{width - BW - 4, 4};
		x = at[0];
		y = at[1];
	}

	@Override
	public boolean isPauseScreen() { return false; }

	int clampX(int v) { return Math.max(0, Math.min(width - BW, v)); }

	int clampY(int v) { return Math.max(0, Math.min(height - BH, v)); }

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		Gfx g = new Gfx(graphics);
		ui.begin(mouseX, mouseY);
		if (carrying) { x = clampX(mouseX - BW / 2); y = clampY(mouseY - BH / 2); }

		// anywhere on the screen: pick up / drop (registered first, so the buttons below win)
		ui.region(0, 0, width, height, this::toggle, null);

		// the panel's stand-in
		boolean hov = !carrying && ui.hover(x, y, BW, BH);
		g.rect(x, y, BW, BH, carrying ? 0xC0283848 : hov ? 0xC0302820 : 0xB0000000);
		g.outline(x, y, BW, BH, carrying ? 0xFF6FB0FF : 0xFFB8925A);
		g.plateIcon("minecraft:gold_nugget", x + 12, y + 11, 8);
		g.text("1234", x + 23, y + 7, 0xFFFFD86A);
		g.plateIcon("minecraft:blaze_powder", x + 106, y + 11, 8);
		g.text("5d", x + 117, y + 7, 0xFFF0B860);
		g.text("Status panel", x + 6, y + 25, 0xFFF0E6CC);
		g.text(carrying ? "Click to drop it here" : "Click to pick it up", x + 6, y + 37, carrying ? 0xFF6FB0FF : 0xFF9A8F74);

		// instructions and buttons in the middle of the screen
		int cx = width / 2, cy = height / 2;
		String line = carrying ? "Move the mouse, then click to drop the panel." : "Click anywhere to pick the panel up, then click again to drop it.";
		int lw = Math.max(g.width(line), 190) + 16;
		g.rect(cx - lw / 2, cy - 24, lw, 50, 0xE0181410);
		g.outline(cx - lw / 2, cy - 24, lw, 50, 0xFF5A4630);
		g.textCentered(line, cx, cy - 16, 0xFFF0E6CC, false);
		if (!carrying) {
			ui.button(g, cx - 94, cy + 4, 60, "Done", true, this::done, "Keep this position and go back to the Vowbook");
			ui.button(g, cx - 30, cy + 4, 60, "Top left", true, () -> preset("top_left"), "Back to the default corner");
			ui.button(g, cx + 34, cy + 4, 60, "Top right", true, () -> preset("top_right"), "Top right; moves down when status effects are shown");
		} else {
			g.textCentered("Size shown: the panel at its tallest.", cx, cy + 8, 0xFF9A8F74, false);
		}
		ui.drawTooltip(g, width, height);
	}

	void toggle() {
		if (carrying) {
			carrying = false;
			save();
			Sfx.play("click", 0.6f, 0.9f);
		} else {
			carrying = true;
			Sfx.play("click", 0.6f, 1.2f);
		}
	}

	void save() {
		ClientConfig cfg = ClientConfig.get();
		cfg.hudPosition = "custom";
		cfg.hudX = width - BW <= 0 ? 0 : x / (float) (width - BW);
		cfg.hudY = height - BH <= 0 ? 0 : y / (float) (height - BH);
		cfg.save();
	}

	void preset(String pos) {
		ClientConfig cfg = ClientConfig.get();
		cfg.hudPosition = pos;
		cfg.save();
		done();
	}

	void done() {
		VowbookScreen.tab = "settings";
		Minecraft.getInstance().gui.setScreen(new VowbookScreen());
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (ui.click(event.x(), event.y(), false)) return true;
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public void onClose() { done(); }
}
