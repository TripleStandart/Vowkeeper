package net.vowkeeper.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** "How long do you want to play?" (see {@link Session}) */
public class SessionScreen extends Screen {
	final Ui ui = new Ui();
	static final int[] CHOICES = {15, 30, 45, 60, 90, 120, 180};

	SessionScreen() { super(Component.literal("Play time")); }

	@Override
	public boolean isPauseScreen() { return true; }

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		Gfx g = new Gfx(graphics);
		ui.begin(mouseX, mouseY);
		g.rect(0, 0, width, height, 0xD00A0C10);
		int cx = width / 2, cy = height / 2;
		g.item("minecraft:clock", cx - 16f, cy - 80f, 32);
		g.textScaledCentered(Gfx.t("HOW LONG DO YOU WANT TO PLAY?"), cx, cy - 40, 1.4f, 0xFFFFD86A, true);
		g.textCentered("Leave on time (at least half of it played) for a little Favor, once a day.", cx, cy - 24, 0xFF9A8F74, false);
		int bw = 44, gap = 4, total = CHOICES.length * (bw + gap) - gap;
		int bx = cx - total / 2;
		int last = ClientConfig.get().sessionMin;
		for (int m : CHOICES) {
			String label = (m == last ? "> " : "") + net.vowkeeper.core.Grading.durationText(m);
			ui.button(g, bx, cy - 4, bw, label, true, () -> { Session.choose(m); onClose(); }, "Play for " + net.vowkeeper.core.Grading.durationText(m) + ".");
			bx += bw + gap;
		}
		ui.button(g, cx - 60, cy + 22, 120, "No limit this time", true, () -> { Session.choose(0); onClose(); }, "No countdown, no reward.");
		g.textCentered("Switch this question off in the Setup tab: \"Ask how long I'll play\".", cx, cy + 46, 0xFF6A6052, false);
		ui.drawTooltip(g, width, height);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (ui.click(event.x(), event.y(), false)) return true;
		return super.mouseClicked(event, doubleClick);
	}
}
