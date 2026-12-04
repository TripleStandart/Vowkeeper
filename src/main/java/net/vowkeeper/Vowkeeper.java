package net.vowkeeper;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Vowkeeper: your Super Productivity tasks and habits, judged in Minecraft. Keep your vows for Favor,
 * Loot Caches and Boons; break them and the Collector comes for your ores. Read-only toward SP.
 */
public class Vowkeeper implements ModInitializer {
	public static final String MOD_ID = "vowkeeper";
	public static final Logger LOG = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		ServerState.loadConfig();
		ServerState.loadWares();
		ModContent.register();
		Net.register();

		ServerPlayNetworking.registerGlobalReceiver(Net.SnapChunk.TYPE, (payload, ctx) ->
			ctx.server().execute(() -> ServerState.onChunk(ctx.player(), payload)));
		ServerPlayNetworking.registerGlobalReceiver(Net.Action.TYPE, (payload, ctx) ->
			ctx.server().execute(() -> {
				try { Actions.handle(ctx.player(), payload); }
				catch (Exception e) { LOG.error("Vowkeeper action {} failed", payload.action(), e); }
			}));

		ServerLifecycleEvents.SERVER_STARTED.register(s -> { ServerState.server = s; KweztLink.onStart(); });
		ServerLifecycleEvents.SERVER_STOPPING.register(s -> ServerState.onStop());
		ServerTickEvents.END_SERVER_TICK.register(ServerState::onServerTick);
		ServerTickEvents.END_SERVER_TICK.register(KweztLink::onServerTick); // boons from the Kwezt app
		ServerPlayConnectionEvents.JOIN.register((handler, sender, s) -> ServerState.onJoin(handler.getPlayer()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, s) -> ServerState.onLeave(handler.getPlayer()));

		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, be) -> {
			if (!(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel sl)) return;
			ServerState.PD d = ServerState.PLAYERS.get(sp.getUUID());
			if (d == null || d.L.boons.isEmpty()) return;
			if (Effects.onBreak(sl, sp, pos, state, be, d.L)) ServerState.sound(sp, "pling", 0.5f, 1.6f);
		});

		LOG.info("Vowkeeper loaded");
	}
}
