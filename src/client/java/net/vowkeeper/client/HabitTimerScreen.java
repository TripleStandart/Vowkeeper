package net.vowkeeper.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import net.vowkeeper.core.Grading;
import net.vowkeeper.core.Ledger;
import net.vowkeeper.core.Pomodoro;

/**
 * Timing a habit ("proportional 1h10m" in its name). In singleplayer, with "Pause while timing a habit" on, this screen
 * pauses the game; leaving it (the button or Esc) stops the timer and the time is counted. Elsewhere the game keeps
 * running and the Potato Timer (or the Timer tab) stops it.
 */
public class HabitTimerScreen extends Screen {
	final Ui ui = new Ui();
	final long opened = System.currentTimeMillis();
	boolean handled;

	public HabitTimerScreen() { super(Component.literal("Habit timer")); }

	/** start timing a habit: tells the server, and pauses the game when that's set and safe */
	static void start(String habitId) {
		ClientState.action("habit_time", habitId, 1);
		Sfx.play("chime", 0.7f, 1.1f);
		Minecraft mc = Minecraft.getInstance();
		if (ClientConfig.get().habitPause && ClientCompat.canPause(mc)) mc.gui.setScreen(new HabitTimerScreen());
		else mc.gui.setScreen(null);
	}

	/** stop the running habit timer: the time counts */
	static void stop() {
		ClientState.action("habit_time", "", 0);
		Ledger L = ClientState.ledger();
		if (L != null) L.habitTimer = null;
		Sfx.play("claim", 0.7f, 1f);
	}

	static void cancel() {
		ClientState.action("habit_time", "", 2);
		Ledger L = ClientState.ledger();
		if (L != null) L.habitTimer = null;
	}

	/** {elapsed ms, usual length in minutes}, or null when nothing is being timed */
	static long[] running() {
		Ledger L = ClientState.ledger();
		if (L == null || L.habitTimer == null) return null;
		return new long[]{Math.max(0, ClientState.now() - L.habitTimer.start), L.habitTimer.propMin};
	}

	/** the reward share so far, in percent (0 under the minimum share) */
	static int pctNow(long elapsedMs, long propMin) {
		if (propMin <= 0) return 0;
		double pct = elapsedMs / 600.0 / propMin;
		return pct < 25 ? 0 : (int) Math.min(200, Math.round(pct));
	}

	@Override
	public boolean isPauseScreen() { return ClientConfig.get().habitPause && ClientCompat.canPause(Minecraft.getInstance()); }

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		Gfx g = new Gfx(graphics);
		ui.begin(mouseX, mouseY);
		g.rect(0, 0, width, height, 0xE60A100C);
		Hud.vignette(g, 0, 0, width, height, 0x1C3A24, 110);
		int cx = width / 2, cy = height / 2;
		Ledger L = ClientState.ledger();
		long[] r = running();
		if (r == null) {
			// the server hasn't confirmed yet (or refused): wait a moment, then give up
			g.textCentered("Starting the timer...", cx, cy, 0xFF9A8F74, false);
			if (System.currentTimeMillis() - opened > 4000) { handled = true; onClose(); }
			return;
		}
		g.item("vowkeeper:potato_timer", cx - 16f, cy - 92f, 32);
		g.textScaledCentered(Gfx.t("TIMING A HABIT"), cx, cy - 54, 1.5f, 0xFF8FD27A, true);
		g.textCentered(g.fit(L.habitTimer.title, Math.min(320, width - 40)), cx, cy - 38, 0xFFF0E6CC, true);
		g.textScaledCentered(Pomodoro.clock(r[0]), cx, cy - 20, 3f, 0xFFF0E6CC, true);
		int pct = pctNow(r[0], r[1]);
		int bw = Math.min(240, width - 60);
		g.bar(cx - bw / 2, cy + 12, bw, 6, Math.min(1, r[0] / (r[1] * 60000.0)), 0xFF8FD27A, 0xFF203020);
		g.textCentered("Usually " + Grading.durationText((int) r[1]) + ". Reward so far: " + pct + " %", cx, cy + 24, 0xFFFFD86A, false);
		g.textCentered("The game is paused. Go and do it; come back and press Done (or Esc).", cx, cy + 38, 0xFF9A8F74, false);
		ui.button(g, cx - 104, cy + 56, 100, "Done", true, () -> { handled = true; stop(); onClose(); },
			"Stops the timer. The reward follows the time: under 25 % of the usual length doesn't count, longer pays more (up to double).");
		ui.button(g, cx + 4, cy + 56, 100, "Cancel", true, () -> { handled = true; cancel(); onClose(); }, "Stops the timer without counting anything.");
		Reminders.banner(g, ui, width, 8);
		ui.drawTooltip(g, width, height);
	}

	@Override
	public void onClose() {
		// resuming the game (Esc) stops the timer, as if Done was pressed
		if (!handled && running() != null) { handled = true; stop(); }
		super.onClose();
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (ui.click(event.x(), event.y(), false)) return true;
		return super.mouseClicked(event, doubleClick);
	}
}
