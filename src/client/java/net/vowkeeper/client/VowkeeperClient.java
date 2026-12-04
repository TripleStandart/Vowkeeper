package net.vowkeeper.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;

import net.vowkeeper.McCompat;
import net.vowkeeper.ModContent;
import net.vowkeeper.Net;
import net.vowkeeper.core.Grading;
import net.vowkeeper.core.Ledger;
import net.vowkeeper.core.View;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

/** The client half: reads Super Productivity, shows the HUD, opens the Vowbook on K. */
public class VowkeeperClient implements ClientModInitializer {
	public static KeyMapping OPEN_KEY, BREAK_KEY, SKIP_KEY;

	@Override
	public void onInitializeClient() {
		KeyMapping.Category category = KeyMapping.Category.register(McCompat.id("vowkeeper"));
		OPEN_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.vowkeeper.open", InputConstants.KEY_K, category));

		BREAK_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.vowkeeper.break", InputConstants.KEY_B, category));
		SKIP_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.vowkeeper.skip_break", InputConstants.KEY_N, category));

		ModContent.clientOpener = () -> Minecraft.getInstance().execute(() -> open("book"));
		ModContent.clientAltarOpener = () -> Minecraft.getInstance().execute(() -> { VowbookScreen.tab = "altar"; open("altar"); });
		// Potato Timer: right click = the Potato Timer (or stops a habit being timed), left click = Task Flow
		ModContent.clientTimerOpener = () -> Minecraft.getInstance().execute(() -> {
			Ledger L = ClientState.ledger();
			if (L != null && L.habitTimer != null) { HabitTimerScreen.stop(); return; }
			VowbookScreen.tab = "timer";
			if (!"habit".equals(VowbookScreen.timerMode)) VowbookScreen.timerMode = "potato";
			open("timer");
		});
		ModContent.clientFlowOpener = () -> Minecraft.getInstance().execute(() -> { VowbookScreen.tab = "timer"; VowbookScreen.timerMode = "flow"; open("timer"); });

		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, McCompat.id("hud"), Hud::extract);

		ClientPlayNetworking.registerGlobalReceiver(Net.State.TYPE, (payload, ctx) -> ctx.client().execute(() -> ClientState.onState(payload.data())));
		ClientPlayNetworking.registerGlobalReceiver(Net.Cue.TYPE, (payload, ctx) -> ctx.client().execute(() -> ClientState.onCue(payload.json())));

		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> ClientState.onJoin());
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ClientState.onLeave());

		// Potato Timer: a left click (attack) while holding it opens the Task Flow instead of hitting
		ClientTickEvents.START_CLIENT_TICK.register(client -> {
			try {
				if (client.player == null || !client.player.getMainHandItem().is(ModContent.POTATO_TIMER)) return;
				boolean clicked = false;
				while (client.options.keyAttack.consumeClick()) clicked = true;
				if (clicked) ModContent.clientFlowOpener.run();
			} catch (Exception e) { net.vowkeeper.Vowkeeper.LOG.error("Vowkeeper left click failed", e); }
		});

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			try { Session.tick(client); } catch (Exception e) { net.vowkeeper.Vowkeeper.LOG.error("Vowkeeper session time failed", e); }
			while (OPEN_KEY.consumeClick()) {
				if (client.player != null) open();
			}
			// a break reminder is only a card on the HUD: one key takes it, one says "not now"
			while (BREAK_KEY.consumeClick()) {
				if (client.player != null) Breaks.take(client);
			}
			while (SKIP_KEY.consumeClick()) Breaks.notNow();
			// the three break clocks: each counts only time at the screen, on its own
			try { Breaks.tick(client); } catch (Exception e) { net.vowkeeper.Vowkeeper.LOG.error("Vowkeeper break clock failed", e); }
			ClientState.tick();
			ClientState.language(client);
			// tasks scheduled for a time of day: a heads-up card, and a short pause when it's time
			try { Reminders.tick(client); } catch (Exception e) { net.vowkeeper.Vowkeeper.LOG.error("Vowkeeper reminder failed", e); }
			// Potato Timer lock: while a locked session runs, the lock screen stays up (it comes straight back if closed)
			if (client.player != null && PotatoLockScreen.locked() && System.currentTimeMillis() - PotatoLockScreen.lastDrawn > 400) {
				client.gui.setScreen(new PotatoLockScreen());
			}
		});

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> dispatcher.register(ClientCommands.literal("vow")
			.executes(c -> { Minecraft.getInstance().execute(VowkeeperClient::open); return 1; })
			.then(ClientCommands.literal("access")
				.then(ClientCommands.literal("relaxed").executes(c -> { ClientState.action("pref", "access", 0); return 1; }))
				.then(ClientCommands.literal("slight").executes(c -> { ClientState.action("pref", "access", 1); return 1; }))
				.then(ClientCommands.literal("full").executes(c -> { ClientState.action("pref", "access", 2); return 1; })))
			.then(ClientCommands.literal("sync").executes(c -> { ClientState.syncSoon(); c.getSource().sendFeedback(msg("Reading Super Productivity...")); return 1; }))
			.then(ClientCommands.literal("token").then(ClientCommands.argument("token", StringArgumentType.greedyString()).executes(c -> {
				TokenStore.set(StringArgumentType.getString(c, "token"));
				ClientState.syncSoon();
				c.getSource().sendFeedback(msg("Token saved (only on this PC). Reading Super Productivity..."));
				return 1;
			})))
			.then(ClientCommands.literal("check").executes(c -> {
				c.getSource().sendFeedback(msg("Checking Super Productivity..."));
				runCheck(r -> { });
				return 1;
			}))
			.then(ClientCommands.literal("celebrate").executes(c -> {
				ClientState.action("celebrate");
				Minecraft.getInstance().execute(VowkeeperClient::open);
				return 1;
			}))
			.then(ClientCommands.literal("status").executes(c -> {
				Ledger L = ClientState.ledger();
				String sp = SpClient.error != null ? SpClient.error : SpClient.lastOk > 0 ? "connected" : "connecting";
				c.getSource().sendFeedback(msg(L == null ? "Not linked yet. SP: " + sp
					: "Favor " + L.favor + ", Debt " + L.debt + " (" + Grading.tier(L.debt) + "), streak " + L.streak + ", level " + L.level + ". SP: " + sp));
				return 1;
			}))));
	}

	static Component msg(String s) { return Component.literal("[Vowkeeper] ").withColor(0xFFD86A).append(Component.literal(Gfx.t(s)).withColor(0xF0E6CC)); }

	/** K or /vow */
	public static void open() { open("key"); }

	public static void open(String via) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		if ("key".equals(via) && !"relaxed".equals(VowbookScreen.access())) {
			mc.player.sendSystemMessage(msg("Immersive mode: open Vowkeeper with the Vowbook, the Vow Altar or the Potato Timer. (\"/vow access relaxed\" switches back.)"));
			return;
		}
		VowbookScreen.via = via;
		if (!ClientPlayNetworking.canSend(Net.Action.TYPE)) {
			mc.player.sendSystemMessage(msg("This server doesn't have Vowkeeper installed."));
			return;
		}
		mc.gui.setScreen(new VowbookScreen());
	}

	/** the screen for placing the status panel anywhere */
	public static void openMover() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) mc.gui.setScreen(new HudMoveScreen());
	}

	/** runs the SP check, prints it in chat and saves vowkeeper-check.txt in the game folder */
	public static void runCheck(Consumer<String> summary) {
		SpClient.check().thenAccept(lines -> Minecraft.getInstance().execute(() -> {
			Path out = FabricLoader.getInstance().getGameDir().resolve("vowkeeper-check.txt");
			try { Files.write(out, lines); lines.add("Saved to " + out); } catch (Exception e) { lines.add("Couldn't save the file: " + e.getMessage()); }
			var p = Minecraft.getInstance().player;
			if (p != null) for (String l : lines) p.sendSystemMessage(Component.literal(l).withColor(0xC8B88A));
			summary.accept(String.join("\n", lines));
			ClientState.syncSoon();
		}));
	}
}
