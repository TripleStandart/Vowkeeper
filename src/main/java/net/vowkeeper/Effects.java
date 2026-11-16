package net.vowkeeper;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import net.vowkeeper.core.Engine;
import net.vowkeeper.core.Grading;
import net.vowkeeper.core.Ledger;
import net.vowkeeper.core.Loot;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * What Favor and Debt do to you: Boons, Momentum and the Debt tiers' debuffs. Every effect is gentle and never
 * lethal: hunger drain stops when you're low, and the Hound doesn't come when you're hurt.
 */
public final class Effects {
	private Effects() {}

	private static final class Timers { double mend, fed, hunger, potion; }
	private static final Map<UUID, Timers> TIMERS = new HashMap<>();

	public static boolean hasBoon(Ledger L, String id) {
		for (Ledger.Boon b : L.boons) if (b.id.equals(id) && b.left > 0) return true;
		return false;
	}

	public static void addBoon(Ledger L, String id, int minutes) {
		for (Ledger.Boon b : L.boons) {
			if (b.id.equals(id)) { b.left += minutes * 60; b.total = Math.max(b.total, b.left); return; }
		}
		L.boons.add(new Ledger.Boon(id, minutes * 60));
	}

	/** once a second for each player with a ledger; returns the ids of boons that just faded */
	public static java.util.List<String> tick(ServerPlayer p, Ledger L, double dt) {
		java.util.List<String> faded = new java.util.ArrayList<>();
		if (!p.isAlive()) return faded;
		Timers t = TIMERS.computeIfAbsent(p.getUUID(), k -> new Timers());

		// boons tick down only while playing
		for (int i = L.boons.size() - 1; i >= 0; i--) {
			Ledger.Boon b = L.boons.get(i);
			b.left -= dt;
			if (b.left <= 0) { L.boons.remove(i); faded.add(b.id); }
		}

		int tier = Grading.tierIndex(L.debt);
		int stacks = Engine.momentumStacks(L, System.currentTimeMillis());
		double speed = (hasBoon(L, "swift") ? 0.15 : 0) + 0.02 * stacks + (tier >= 3 ? -0.10 : 0);
		McCompat.setModifier(p, Attributes.MOVEMENT_SPEED, McCompat.id("speed"), speed, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		McCompat.setModifier(p, Attributes.JUMP_STRENGTH, McCompat.id("jump"), hasBoon(L, "spring") ? 0.2 : 0, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);

		float hp = p.getHealth(), max = p.getMaxHealth();
		t.mend += dt;
		if (t.mend >= 6) {
			t.mend = 0;
			if (hasBoon(L, "mending") && hp < max) p.heal(1.0f);
		}

		t.fed += dt;
		if (t.fed >= 30) {
			t.fed = 0;
			if (hasBoon(L, "wellfed") && p.getFoodData().getFoodLevel() < 20) p.addEffect(new MobEffectInstance(MobEffects.SATURATION, 1, 0, true, false));
		}

		// status-effect boons: refreshed every 10 s with 20 s left, so Night Vision never starts flickering
		t.potion += dt;
		if (t.potion >= 10) {
			t.potion = 0;
			if (hasBoon(L, "haste")) p.addEffect(new MobEffectInstance(MobEffects.HASTE, 400, 0, true, false, true));
			if (hasBoon(L, "nightvision")) p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 400, 0, true, false, true));
			if (hasBoon(L, "luck")) p.addEffect(new MobEffectInstance(MobEffects.LUCK, 400, 0, true, false, true));
		}

		// Debt makes you hungrier, but never below 6 hunger points or 25 % health
		t.hunger += dt;
		if (t.hunger >= 10) {
			t.hunger = 0;
			if (tier >= 1 && p.getFoodData().getFoodLevel() > 6 && hp > max * 0.25f && !L.protectedNow) {
				p.causeFoodExhaustion(tier == 1 ? 0.3f : tier == 2 ? 0.6f : 1.0f);
			}
		}
		return faded;
	}

	public static void clear(ServerPlayer p) {
		TIMERS.remove(p.getUUID());
		McCompat.clearModifiers(p);
	}

	// ------------------------------------------------------------------ digging boons

	private static final TagKey<Block> ORES = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("c", "ores"));

	/** returns true when a boon fired (the client plays a pling) */
	public static boolean onBreak(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state, BlockEntity be, Ledger L) {
		ItemStack tool = player.getMainHandItem();
		var rnd = level.getRandom();
		boolean hit = false;
		if (hasBoon(L, "prospector") && state.is(ORES) && rnd.nextDouble() < 0.25) hit = dup(level, player, pos, state, be, tool);
		if (!hit && hasBoon(L, "forager") && (state.is(BlockTags.CROPS) || state.is(BlockTags.FLOWERS)) && rnd.nextDouble() < 0.30)
			hit = dup(level, player, pos, state, be, tool);
		if (!hit && hasBoon(L, "treasure") && (state.is(BlockTags.MINEABLE_WITH_PICKAXE) || state.is(BlockTags.MINEABLE_WITH_SHOVEL))
			&& rnd.nextDouble() < 0.03) {
			Block.popResource(level, pos, new ItemStack(rnd.nextDouble() < 0.15 ? Items.GOLD_NUGGET : Items.IRON_NUGGET));
			hit = true;
		}
		return hit;
	}

	private static boolean dup(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state, BlockEntity be, ItemStack tool) {
		var drops = Block.getDrops(state, level, pos, be, player, tool);
		for (ItemStack d : drops) Block.popResource(level, pos, d);
		return !drops.isEmpty();
	}

	public static String boonLabel(String id) {
		Loot.BoonDef b = Loot.boon(id);
		return b == null ? id : b.label();
	}
}
