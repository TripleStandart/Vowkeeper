package net.vowkeeper.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import net.vowkeeper.core.Ledger;
import net.vowkeeper.core.Pomodoro;

/**
 * The lock: while a Potato Timer session runs with "lock me out" chosen, this screen covers the game.
 * It is a pause screen, so a singleplayer world stands still. If it gets closed (Esc), the client tick puts it
 * straight back. The only way out is the end of the session, or "Stop the flow".
 */
public class PotatoLockScreen extends Screen {
	/** when this screen last drew a frame (the client tick reopens it when that stops) */
	public static long lastDrawn = 0;
	/** set when the player stops the flow here, so a state packet still on its way can't lock again */
	public static long stoppedAt = 0;

	final Ui ui = new Ui();
	long confirmUntil = 0;
	boolean closing = false;

	public PotatoLockScreen() { super(Component.literal("Potato Timer")); }

	/** should the game be locked right now? */
	public static boolean locked() {
		Ledger L = ClientState.ledger();
		if (L == null || L.pomo == null) return false;
		Ledger.Pomo p = L.pomo;
		if (!Pomodoro.working(p) || !p.lock) return false;
		if (System.currentTimeMillis() - stoppedAt < 5000) return false;
		// a Task Flow is over as soon as its last task is finished in SP
		if (Pomodoro.flow(p) && ClientState.flowCurrent() == null) return false;
		return p.phaseEnd - ClientState.now() > 0;
	}

	@Override
	public boolean isPauseScreen() { return true; }

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		lastDrawn = System.currentTimeMillis();
		if (!locked()) {
			// session over (or stopped): back to the game
			if (!closing) { closing = true; Minecraft.getInstance().execute(this::onClose); }
			return;
		}
		Ledger.Pomo p = ClientState.ledger().pomo;
		Gfx g = new Gfx(graphics);
		ui.begin(mouseX, mouseY);
		g.rect(0, 0, width, height, 0xF00C0906);
		Hud.vignette(g, 0, 0, width, height, 0x3A2A10, 120);
		int cx = width / 2, cy = height / 2;
		long left = p.phaseEnd - ClientState.now();
		long total = Math.max(1, p.phaseEnd - p.phaseStart);

		boolean fl = Pomodoro.flow(p);
		g.item(fl ? "vowkeeper:flow_glass" : "vowkeeper:potato_timer", cx - 16f, cy - 92f, 32);
		g.textCentered(fl ? "TASK FLOW: SESSION " + (p.done + 1) : "POTATO SESSION " + (p.done + 1) + " OF " + p.planned, cx, cy - 52, 0xFFFFD86A, true);
		g.textScaledCentered(Pomodoro.clock(left), cx, cy - 36, 4f, 0xFFF0E6CC, true);
		int bw = Math.min(260, width - 60);
		g.bar(cx - bw / 2, cy + 8, bw, 8, 1 - left / (double) total, 0xFF8FD27A, 0xFF203020);
		// one pip per planned session
		int pips = p.planned, px = cx - (pips * 12 - 4) / 2;
		for (int i = 0; i < pips; i++) {
			g.rect(px + i * 12, cy + 22, 8, 8, i < p.done ? 0xFF8FD27A : i == p.done ? 0xFFFFD86A : 0xFF3A3028);
		}
		Ledger.FlowTask cur = fl ? ClientState.flowCurrent() : null;
		if (cur != null) {
			int n = p.queue.indexOf(cur) + 1;
			g.textCentered(g.fit("Now (" + n + " of " + p.queue.size() + "): " + cur.title + "  -  planned " + cur.est + " min", width - 30), cx, cy + 40, 0xFFF0E6CC, true);
			Ledger.FlowTask next = n < p.queue.size() ? p.queue.get(n) : null;
			g.textCentered(g.fit(next != null ? "Tick it off in Super Productivity. Next: " + next.title : "Tick it off in Super Productivity. It's the last one.", width - 30),
				cx, cy + 51, 0xFF9A8F74, false);
		} else {
			g.textCentered("The game is locked until this session ends. Go do the thing.", cx, cy + 40, 0xFFC8B88A, false);
		}
		if (cur == null) g.textCentered("Then: a " + ((p.done + 1) % Pomodoro.LONG_EVERY == 0 ? p.longMin + "-minute long" : p.shortMin + "-minute") + " break, and your reward.",
			cx, cy + 51, 0xFF9A8F74, false);

		g.textCentered((fl ? "Planned end of the flow: about " : "The run is finished at about ")
			+ Reminders.clock(System.currentTimeMillis() + Pomodoro.remaining(p, ClientState.now())) + (fl ? "" : "."), cx, cy + 61, 0xFF9A8F74, false);
		boolean confirm = System.currentTimeMillis() < confirmUntil;
		ui.button(g, cx - 70, cy + 76, 140, confirm ? "Click again to stop" : fl ? "Stop the flow" : "Stop the run", true, () -> {
			if (System.currentTimeMillis() < confirmUntil) {
				stoppedAt = System.currentTimeMillis();
				p.phase = null;
				ClientState.action("pomo_stop");
			} else confirmUntil = System.currentTimeMillis() + 5000;
		}, fl ? "Ends the Task Flow. The session you're in pays nothing; tasks you finished keep their rewards." : "Ends the whole run. The session you're in pays nothing.", "Asks twice.");
		Reminders.banner(g, ui, width, 8);
		ui.drawTooltip(g, width, height);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (ui.click(event.x(), event.y(), false)) return true;
		return super.mouseClicked(event, doubleClick);
	}
}
