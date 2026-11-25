package net.vowkeeper.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import net.vowkeeper.core.Ledger;
import net.vowkeeper.core.Pomodoro;

/**
 * "It's time": a task is scheduled for right now in Super Productivity. This is a pause screen and it only opens in a
 * world that really pauses (see Reminders), so nothing can happen to the player while it is up. Esc or "Got it" closes it.
 */
public class ReminderScreen extends Screen {
	final Ui ui = new Ui();
	final String key, title;
	final long at;

	public ReminderScreen(String key, String title, long at) {
		super(Component.literal("Scheduled task"));
		this.key = key;
		this.title = title == null ? "" : title;
		this.at = at;
	}

	@Override
	public boolean isPauseScreen() { return true; }

	/** when this screen was last drawn (so other code can tell it is open) */
	static long lastDrawn;

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		lastDrawn = System.currentTimeMillis();
		Gfx g = new Gfx(graphics);
		ui.begin(mouseX, mouseY);
		g.rect(0, 0, width, height, 0xE60E0C08);
		Hud.vignette(g, 0, 0, width, height, 0x3A2A10, 110);
		int cx = width / 2, cy = height / 2;
		g.item("minecraft:clock", cx - 16f, cy - 78f, 32);
		g.textScaledCentered("IT'S TIME", cx, cy - 40, 2f, 0xFFFFD86A, true);
		int ly = cy - 16;
		for (String l : g.wrap(title, Math.min(320, width - 40))) { g.textCentered(l, cx, ly, 0xFFF0E6CC, true); ly += 10; }
		ly += 4;
		g.textCentered("Scheduled for " + Reminders.clock(at) + " in Super Productivity.", cx, ly, 0xFFC8B88A, false);
		ly += 11;
		g.textCentered("The game is paused. Nothing can happen to you.", cx, ly, 0xFF9A8F74, false);
		ly += 11;
		Ledger L = ClientState.ledger();
		if (L != null && Pomodoro.active(L.pomo)) {
			g.textCentered(Pomodoro.flow(L.pomo) ? "Your Task Flow keeps running in the meantime." : "Your Potato Timer keeps running in the meantime.", cx, ly, 0xFF9A8F74, false);
			ly += 11;
		}
		ly += 8;
		ui.button(g, cx - 124, ly, 120, "Got it", true, () -> { Reminders.dismiss(); onClose(); }, "Back to the game.");
		ui.button(g, cx + 4, ly, 120, "Again in 5 minutes", true, () -> { Reminders.snooze(key, 5); onClose(); },
			"Back to the game. The reminder comes once more in 5 minutes.");
		ui.drawTooltip(g, width, height);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (ui.click(event.x(), event.y(), false)) return true;
		return super.mouseClicked(event, doubleClick);
	}
}
