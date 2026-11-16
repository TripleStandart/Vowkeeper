package net.vowkeeper;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.file.Path;

/**
 * Every server-side Minecraft call that is likely to change between versions lives here, so a build error
 * after a Minecraft update points at one small file. Written for Minecraft 26.3 + Fabric API 0.165.
 */
public final class McCompat {
	private McCompat() {}

	public static Identifier id(String path) { return Identifier.fromNamespaceAndPath(Vowkeeper.MOD_ID, path); }

	public static Item item(String id) {
		Identifier key = Identifier.tryParse(id);
		if (key == null) return Items.AIR;
		return BuiltInRegistries.ITEM.getValue(key);
	}

	public static boolean itemExists(String id) {
		Identifier key = Identifier.tryParse(id);
		return key != null && BuiltInRegistries.ITEM.containsKey(key);
	}

	public static String itemId(ItemStack stack) { return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(); }

	public static String plainName(ItemStack stack) { return stack.getHoverName().getString(); }

	/** world/vowkeeper */
	public static Path dataDir(MinecraftServer server) { return server.getWorldPath(LevelResource.ROOT).resolve("vowkeeper"); }

	// ------------------------------------------------------------------ item stacks <-> text (for the Collector's vault)

	public static String saveStack(MinecraftServer server, ItemStack stack) {
		try {
			JsonElement j = ItemStack.CODEC.encodeStart(server.registryAccess().createSerializationContext(JsonOps.INSTANCE), stack).getOrThrow();
			return j.toString();
		} catch (Exception e) {
			return itemId(stack) + " " + stack.getCount();
		}
	}

	public static ItemStack loadStack(MinecraftServer server, String s) {
		if (s == null || s.isEmpty()) return ItemStack.EMPTY;
		if (s.startsWith("{")) {
			try {
				return ItemStack.CODEC.parse(server.registryAccess().createSerializationContext(JsonOps.INSTANCE), JsonParser.parseString(s))
					.result().orElse(ItemStack.EMPTY);
			} catch (Exception ignored) {
				return ItemStack.EMPTY;
			}
		}
		String[] p = s.split(" ");
		int n = p.length > 1 ? Integer.parseInt(p[1]) : 1;
		return new ItemStack(item(p[0]), n);
	}

	// ------------------------------------------------------------------ giving

	/** give a stack; whatever doesn't fit drops at the player's feet */
	public static void give(ServerPlayer player, ItemStack stack) {
		if (stack.isEmpty()) return;
		// add to the inventory; whatever doesn't fit pops out at the player's feet
		player.getInventory().add(stack);
		if (!stack.isEmpty()) net.minecraft.world.level.block.Block.popResource(level(player), player.blockPosition(), stack);
	}

	public static void enchant(ServerPlayer player, ItemStack stack, ResourceKey<Enchantment> key, int level) {
		try {
			Holder<Enchantment> h = player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key);
			stack.enchant(h, level);
		} catch (Exception ignored) {
			// the enchantment isn't there (data pack removed it): a plain Diligent tool is fine too
		}
	}

	// ------------------------------------------------------------------ attributes

	public static void setModifier(ServerPlayer player, Holder<net.minecraft.world.entity.ai.attributes.Attribute> attr,
		Identifier id, double amount, AttributeModifier.Operation op) {
		AttributeInstance inst = player.getAttribute(attr);
		if (inst == null) return;
		if (Math.abs(amount) < 1e-6) { inst.removeModifier(id); return; }
		AttributeModifier cur = inst.getModifier(id);
		if (cur != null && Math.abs(cur.amount() - amount) < 1e-6) return;
		inst.addOrUpdateTransientModifier(new AttributeModifier(id, amount, op));
	}

	public static void clearModifiers(ServerPlayer player) {
		setModifier(player, Attributes.MOVEMENT_SPEED, id("speed"), 0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		setModifier(player, Attributes.JUMP_STRENGTH, id("jump"), 0, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
	}

	// ------------------------------------------------------------------ world

	public static ServerLevel level(ServerPlayer p) { return (ServerLevel) p.level(); }

	public static boolean isNight(ServerLevel level) { return level.isDarkOutside(); }

	/** a number that changes once per in-game day (for "once per night") */
	public static long dayCount(ServerLevel level) { return level.getGameTime() / 24000L; }

	public static void particles(ServerPlayer p, net.minecraft.core.particles.ParticleOptions type, int count, double spread, double speed) {
		level(p).sendParticles(type, p.getX(), p.getY() + 1.0, p.getZ(), count, spread, spread, spread, speed);
	}

	/** where Homeward Step goes: the player's bed / respawn anchor in the overworld, else world spawn */
	public static boolean sendHome(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		if (server == null) return false;
		ServerLevel over = server.overworld();
		BlockPos target = null;
		try {
			var cfg = player.getRespawnConfig();
			if (cfg != null && cfg.respawnData() != null) target = cfg.respawnData().pos();
		} catch (Throwable ignored) {
			// API moved: fall back to world spawn
		}
		if (target == null) target = over.getRespawnData().pos();
		player.teleportTo(over, target.getX() + 0.5, target.getY() + 0.6, target.getZ() + 0.5, java.util.Set.of(), player.getYRot(), player.getXRot(), true);
		return true;
	}

	/** One zombie named "The Collector's Hound", 10-16 blocks away on the surface. */
	public static boolean spawnHound(ServerPlayer player) {
		ServerLevel level = level(player);
		var rnd = level.getRandom();
		for (int tries = 0; tries < 12; tries++) {
			double ang = rnd.nextDouble() * Math.PI * 2;
			double dist = 10 + rnd.nextDouble() * 6;
			BlockPos probe = BlockPos.containing(player.getX() + Math.cos(ang) * dist, player.getY(), player.getZ() + Math.sin(ang) * dist);
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, probe);
			if (Math.abs(top.getY() - player.getY()) > 8) continue;
			var z = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.MOB_SUMMONED);
			if (z == null) return false;
			z.setPos(top.getX() + 0.5, top.getY(), top.getZ() + 0.5);
			z.setCustomName(Component.translatable("entity.vowkeeper.collectors_hound").withColor(0xEF7A68));
			z.setCustomNameVisible(true);
			z.setTarget(player);
			level.addFreshEntity(z);
			return true;
		}
		return false;
	}

	/** may this player add and remove custom Altar wares? (singleplayer / LAN: yes; dedicated server: listed names) */
	public static boolean canEditWares(ServerPlayer p, java.util.List<String> editors) {
		MinecraftServer server = p.level().getServer();
		if (server != null && server.isSingleplayer()) return true;
		return editors != null && editors.contains(p.getName().getString());
	}

	/** how many of this item fit in one stack */
	public static int maxStack(String id) { return Math.max(1, new ItemStack(item(id)).getMaxStackSize()); }

	public static void message(ServerPlayer p, String text, int rgb) {
		String shown = net.vowkeeper.core.L10n.tr(ServerState.lang(p), text);
		p.sendSystemMessage(Component.literal("[Vowkeeper] ").withColor(0xFFD86A).append(Component.literal(shown).withColor(rgb)));
	}
}
