package net.vowkeeper.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import net.vowkeeper.core.Pomodoro;

/**
 * A break the player chose to take (it only ever opens from their key press). It is a pause screen, so a singleplayer
 * world stands still while they're away. It counts down; afterwards they claim the reward. "Back to the game" leaves
 * at any time without one.
 */
public class BreakScreen extends Screen {
	final Ui ui = new Ui();
	final String kind, title, advice;
	final int seconds, reward;
	final long startedAt = System.currentTimeMillis();
	boolean chimed = false, claimed = false;

	public BreakScreen(String kind, int seconds, int reward, String title, String advice) {
		super(Component.literal("Break"));
		this.kind = kind;
		this.seconds = Math.max(5, seconds);
		this.reward = reward;
		this.title = title == null ? "Break" : title;
		this.advice = advice == null ? "" : advice;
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
		g.rect(0, 0, width, height, 0xE60A100C);
		Hud.vignette(g, 0, 0, width, height, 0x1C3A24, 110);
		int cx = width / 2, cy = height / 2;
		long total = seconds * 1000L;
		long left = Math.max(0, startedAt + total - System.currentTimeMillis());
		boolean done = left == 0;
		if (done && !chimed) { chimed = true; Sfx.play("chime", 0.9f, 1f); Sfx.play("waiting", 0.7f, 1f); }

		String icon = switch (kind) { case "rest" -> "minecraft:white_bed"; case "move" -> "minecraft:leather_boots"; default -> "minecraft:spyglass"; };
		g.item(icon, cx - 16f, cy - 86f, 32);
		g.textScaledCentered(Gfx.t(title).toUpperCase(java.util.Locale.ROOT), cx, cy - 48, 1.5f, 0xFF8FD27A, true);
		int ly = cy - 30;
		for (String l : g.wrap(advice, Math.min(320, width - 40))) { g.textCentered(l, cx, ly, 0xFFF0E6CC, false); ly += 10; }
		if (!done) {
			g.textScaledCentered(Pomodoro.clock(left), cx, cy - 2, 3f, 0xFFF0E6CC, true);
			int bw = Math.min(240, width - 60);
			g.bar(cx - bw / 2, cy + 30, bw, 6, 1 - left / (double) total, 0xFF8FD27A, 0xFF203020);
			g.textCentered(minecraft != null && minecraft.isPaused() ? "The game is paused. Nothing can happen to you."
				: "The world keeps running here, so stand somewhere safe.", cx, cy + 44, 0xFF9A8F74, false);
			ui.button(g, cx - 60, cy + 62, 120, "Back to the game", true, this::onClose, "Leave without the reward. This kind of reminder comes again at its usual time.");
		} else {
			g.textScaledCentered("Welcome back!", cx, cy, 2f, 0xFFFFD86A, true);
			ui.button(g, cx - 70, cy + 34, 140, "Claim +" + reward + " Favor", true, this::claim, "Thanks for looking after yourself.");
		}
		Reminders.banner(g, ui, width, 8);
		ui.drawTooltip(g, width, height);
	}

	void claim() {
		if (claimed) return;
		claimed = true;
		ClientState.action("break_done", kind, 0);
		Hud.flash(false);
		onClose();
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (ui.click(event.x(), event.y(), false)) return true;
		return super.mouseClicked(event, doubleClick);
	}
}
