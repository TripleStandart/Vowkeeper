package net.vowkeeper.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.DoubleSupplier;
import java.util.function.Predicate;

/** Loot Caches, Boons and Patrons. Pure data + rolling (no game calls). Item ids are vanilla Minecraft. */
public final class Loot {
	private Loot() {}

	public static final String[] RARITIES = {"common", "uncommon", "rare", "legendary"};

	public static int rarityIndex(String r) {
		return switch (r == null ? "" : r) { case "uncommon" -> 2; case "rare" -> 3; case "legendary" -> 4; default -> 1; };
	}

	/** ARGB */
	public static int rarityColor(String r) {
		return switch (r == null ? "" : r) {
			case "uncommon" -> 0xFF6FB0FF; case "rare" -> 0xFFC58CFF; case "legendary" -> 0xFFFFB84A; default -> 0xFF8FD27A;
		};
	}

	public static String cap(String s) { return s == null || s.isEmpty() ? "" : Character.toUpperCase(s.charAt(0)) + s.substring(1); }

	public record Patron(String id, int color, String icon, String blurb) {}

	public static final List<Patron> PATRONS = List.of(
		new Patron("Miner", 0xFFF0B860, "minecraft:diamond_pickaxe", "Ores, ingots, gems. Boons: Prospector's Eye and Steady Hands."),
		new Patron("Hunter", 0xFFEF7A68, "minecraft:bow", "Arrows, leather, meat. Boons: Mending and Night Eyes."),
		new Patron("Farmer", 0xFF8FD27A, "minecraft:wheat", "Bread, seeds, golden food. Boons: Forager's Luck and Well-Fed."),
		new Patron("Wanderer", 0xFF6FB0FF, "minecraft:compass", "Pearls, maps, torches. Boons: Swift Foot, Spring Step, Treasure Sense.")
	);

	public record BoonDef(String id, String label, String desc, String patron, String icon) {}

	/** Boons: buffs that run for minutes of play. Their Patron makes them 3x as likely. */
	public static final List<BoonDef> BOONS = List.of(
		new BoonDef("prospector", "Prospector's Eye", "25 % chance of double drops from ores", "Miner", "minecraft:raw_gold"),
		new BoonDef("haste", "Steady Hands", "Faster mining (Haste)", "Miner", "minecraft:golden_pickaxe"),
		new BoonDef("treasure", "Treasure Sense", "Digging sometimes turns up iron and gold nuggets", "Wanderer", "minecraft:gold_nugget"),
		new BoonDef("swift", "Swift Foot", "+15 % walk speed", "Wanderer", "minecraft:feather"),
		new BoonDef("spring", "Spring Step", "+20 % jump height", "Wanderer", "minecraft:rabbit_foot"),
		new BoonDef("mending", "Mending", "Heal half a heart every 6 seconds", "Hunter", "minecraft:glistering_melon_slice"),
		new BoonDef("nightvision", "Night Eyes", "See in the dark", "Hunter", "minecraft:golden_carrot"),
		new BoonDef("wellfed", "Well-Fed", "Hunger slowly refills", "Farmer", "minecraft:bread"),
		new BoonDef("forager", "Forager's Luck", "30 % chance of double drops from crops and plants", "Farmer", "minecraft:wheat"),
		new BoonDef("luck", "Fortune's Favour", "Better fishing and chest loot (Luck)", null, "minecraft:rabbit_foot")
	);

	public static BoonDef boon(String id) {
		for (BoonDef b : BOONS) if (b.id.equals(id)) return b;
		return null;
	}

	public record TokenDef(String label, String desc, String icon) {}

	public static final Map<String, TokenDef> TOKENS = Map.of(
		"ward", new TokenDef("Ward", "Turns the Collector away once", "minecraft:shield"),
		"shield", new TokenDef("Streak Shield", "Saves your streak or a habit day once", "minecraft:blaze_powder"),
		"reroll", new TokenDef("Reroll", "Re-deal the cards of one Loot Cache", "minecraft:recovery_compass")
	);

	/** One row of a loot table. kind = item | favor | boon | token */
	public record Entry(String kind, String name, int count, String patron, boolean diligent, int min, int max, int minutes) {
		static Entry item(String id, int count, String patron) { return new Entry("item", "minecraft:" + id, count, patron, false, 0, 0, 0); }
		static Entry diligent(String id, String patron) { return new Entry("item", "minecraft:" + id, 1, patron, true, 0, 0, 0); }
		static Entry favor(int min, int max) { return new Entry("favor", null, 0, null, false, min, max, 0); }
		static Entry boon(int minutes) { return new Entry("boon", null, 0, null, false, 0, 0, minutes); }
		static Entry token(String id) { return new Entry("token", id, 0, null, false, 0, 0, 0); }
	}

	public static final Map<String, List<Entry>> TABLES = new LinkedHashMap<>();

	static {
		TABLES.put("common", List.of(
			Entry.item("iron_ingot", 3, "Miner"), Entry.item("coal", 12, "Miner"), Entry.item("copper_ingot", 6, "Miner"),
			Entry.item("bread", 5, "Farmer"), Entry.item("wheat_seeds", 10, "Farmer"), Entry.item("bone_meal", 8, "Farmer"),
			Entry.item("arrow", 16, "Hunter"), Entry.item("leather", 4, "Hunter"), Entry.item("cooked_beef", 4, "Hunter"),
			Entry.item("torch", 24, "Wanderer"), Entry.item("apple", 5, "Wanderer"), Entry.item("map", 2, "Wanderer"),
			Entry.favor(20, 35), Entry.boon(15)));
		TABLES.put("uncommon", List.of(
			Entry.item("iron_ingot", 8, "Miner"), Entry.item("gold_ingot", 4, "Miner"), Entry.item("redstone", 16, "Miner"),
			Entry.item("lapis_lazuli", 12, "Miner"), Entry.item("golden_carrot", 4, "Farmer"), Entry.item("pumpkin_pie", 4, "Farmer"),
			Entry.item("arrow", 32, "Hunter"), Entry.item("cooked_mutton", 6, "Hunter"), Entry.item("ender_pearl", 2, "Wanderer"),
			Entry.item("name_tag", 1, "Wanderer"), Entry.item("experience_bottle", 4, null),
			Entry.favor(50, 80), Entry.boon(30), Entry.token("ward")));
		TABLES.put("rare", List.of(
			Entry.item("diamond", 2, "Miner"), Entry.item("gold_block", 1, "Miner"), Entry.item("emerald", 6, null),
			Entry.item("golden_apple", 2, "Farmer"), Entry.item("golden_carrot", 12, "Farmer"), Entry.diligent("bow", "Hunter"),
			Entry.item("saddle", 1, "Hunter"), Entry.item("obsidian", 10, "Wanderer"), Entry.item("ender_pearl", 6, "Wanderer"),
			Entry.item("experience_bottle", 12, null), Entry.favor(120, 180), Entry.boon(60), Entry.token("shield"), Entry.token("reroll")));
		TABLES.put("legendary", List.of(
			Entry.item("diamond", 8, "Miner"), Entry.item("netherite_ingot", 1, "Miner"), Entry.diligent("diamond_pickaxe", "Miner"),
			Entry.item("enchanted_golden_apple", 1, "Farmer"), Entry.item("totem_of_undying", 1, "Hunter"),
			Entry.diligent("diamond_sword", "Hunter"), Entry.item("elytra", 1, "Wanderer"), Entry.item("emerald", 24, null),
			Entry.favor(400, 600), Entry.boon(120)));
	}

	/** Rolling environment: rng, which items exist, which boons work, how many cards (3, or 4 at level 10). */
	public static class Env {
		public DoubleSupplier rng;
		public Predicate<String> exists = s -> true;
		public Predicate<String> boonOk = s -> true;
		public int options = 3;
	}

	private record W<T>(T v, double w) {}

	private static <T> int pickWeighted(List<W<T>> list, DoubleSupplier rng) {
		double total = 0;
		for (W<T> e : list) total += e.w;
		double r = rng.getAsDouble() * total;
		for (int i = 0; i < list.size(); i++) {
			r -= list.get(i).w;
			if (r <= 0) return i;
		}
		return list.size() - 1;
	}

	private record PoolItem(Entry e, BoonDef boon) {}

	public static Ledger.Pick roll(String rarity, String patron, String source, Env env, boolean boonsOnly) {
		DoubleSupplier rng = env.rng;
		List<BoonDef> boons = new ArrayList<>();
		for (BoonDef b : BOONS) if (env.boonOk.test(b.id)) boons.add(b);
		List<W<PoolItem>> pool = new ArrayList<>();
		if (boonsOnly) {
			for (BoonDef b : boons) pool.add(new W<>(new PoolItem(Entry.boon(30), b), patron != null && patron.equals(b.patron) ? 3 : 1));
		} else {
			for (Entry e : TABLES.getOrDefault(rarity, TABLES.get("common"))) {
				if (e.kind.equals("item") && !env.exists.test(e.name)) continue;
				if (e.kind.equals("boon") && boons.isEmpty()) continue;
				pool.add(new W<>(new PoolItem(e, null), e.patron != null && e.patron.equals(patron) ? 3 : 1));
			}
		}
		Ledger.Pick pick = new Ledger.Pick();
		pick.rarity = rarity;
		pick.source = source;
		Set<String> usedBoon = new HashSet<>();
		while (pick.options.size() < env.options && !pool.isEmpty()) {
			PoolItem it = pool.remove(pickWeighted(pool, rng)).v;
			Entry e = it.e;
			Ledger.PickOption o = new Ledger.PickOption();
			o.kind = e.kind;
			switch (e.kind) {
				case "item" -> { o.name = e.name; o.count = e.count; o.diligent = e.diligent; }
				case "favor" -> {
					o.amount = e.min + (int) Math.floor(rng.getAsDouble() * (e.max - e.min + 1));
					o.label = o.amount + " Favor";
				}
				case "boon" -> {
					BoonDef b = it.boon;
					if (b == null) {
						List<W<BoonDef>> bp = new ArrayList<>();
						for (BoonDef x : boons) if (!usedBoon.contains(x.id)) bp.add(new W<>(x, patron != null && patron.equals(x.patron) ? 3 : 1));
						if (!bp.isEmpty()) b = bp.get(pickWeighted(bp, rng)).v;
					}
					if (b == null) { o = null; break; }
					usedBoon.add(b.id);
					o.boon = b.id; o.minutes = e.minutes;
					o.label = b.label + " (" + e.minutes + " min)";
					o.desc = b.desc;
				}
				case "token" -> {
					TokenDef t = TOKENS.get(e.name);
					o.token = e.name; o.label = t.label; o.desc = t.desc;
				}
				default -> o = null;
			}
			if (o != null) pick.options.add(o);
		}
		return pick;
	}
}
