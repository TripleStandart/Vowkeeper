package net.vowkeeper.core;

import java.util.List;

/** The Vow Altar's wares (same prices as Oathbound). kind: item | service | token | boon | cache. */
public final class Shop {
	private Shop() {}

	public record Ware(String id, String kind, String item, int count, int price, String label, String desc, String cat,
		int level, String icon, String rarity, String token) {

		static Ware item(String id, String item, int count, int price, String label, String desc, String cat, int level) {
			return new Ware(id, "item", "minecraft:" + item, count, price, label, desc, cat, level, "minecraft:" + item, null, null);
		}
		static Ware service(String id, int price, String label, String desc, String icon) {
			return new Ware(id, "service", null, 0, price, label, desc, "Services", 0, icon, null, null);
		}
	}

	public static final List<String> CATEGORIES = List.of("Provisions", "Materials", "Services", "Tokens", "Prestige");

	public static final List<Ware> WARES = List.of(
		Ware.item("bread", "bread", 6, 15, "Bread", "Six fresh loaves", "Provisions", 0),
		Ware.item("beef", "cooked_beef", 5, 25, "Steak", "Five cooked steaks", "Provisions", 0),
		Ware.item("gcarrot", "golden_carrot", 4, 45, "Golden Carrots", "The best food there is", "Provisions", 2),
		Ware.item("seeds", "wheat_seeds", 12, 10, "Seeds", "A pouch of wheat seeds", "Provisions", 0),
		Ware.item("iron", "iron_ingot", 4, 45, "Iron Ingots", "Four ingots, ready to use", "Materials", 0),
		Ware.item("gold", "gold_ingot", 3, 50, "Gold Ingots", "Three ingots", "Materials", 0),
		Ware.item("copper", "copper_ingot", 8, 30, "Copper Ingots", "Eight ingots", "Materials", 0),
		Ware.item("coal", "coal", 16, 25, "Coal", "Sixteen lumps", "Materials", 0),
		Ware.item("redstone", "redstone", 16, 40, "Redstone", "Sixteen dust", "Materials", 0),
		Ware.item("lapis", "lapis_lazuli", 10, 40, "Lapis Lazuli", "For enchanting", "Materials", 0),
		Ware.item("leather", "leather", 5, 25, "Leather", "Five hides", "Materials", 0),
		Ware.item("arrows", "arrow", 24, 30, "Arrows", "Twenty-four arrows", "Materials", 0),
		Ware.item("obsidian", "obsidian", 4, 60, "Obsidian", "Four blocks", "Materials", 2),
		Ware.item("emerald", "emerald", 3, 60, "Emeralds", "Villagers love them", "Materials", 2),
		Ware.item("diamond", "diamond", 1, 120, "Diamond", "One flawless diamond", "Materials", 3),
		Ware.item("xp", "experience_bottle", 6, 40, "Bottles o' Enchanting", "Six bottles of experience", "Services", 0),
		Ware.service("repair", 50, "Repair", "Mend the item in your main hand", "minecraft:anvil"),
		Ware.service("homeward", 60, "Homeward Step", "Teleport to your bed (or world spawn)", "minecraft:red_bed"),
		Ware.service("feast", 20, "Feast", "Fill your hunger bar", "minecraft:cake"),
		new Ware("ward", "token", null, 0, 80, "Ward", "Turns the Collector away once", "Tokens", 0, "minecraft:shield", null, "ward"),
		new Ware("shield", "token", null, 0, 70, "Streak Shield", "Saves your streak or a habit day once", "Tokens", 0, "minecraft:blaze_powder", null, "shield"),
		new Ware("boondraught", "boon", null, 0, 90, "Boon Draught", "Pick 1 of 3 boons (30 min)", "Tokens", 0, "minecraft:potion", null, null),
		new Ware("cache_u", "cache", null, 0, 150, "Uncommon Cache", "Open it and pick 1 of 3", "Tokens", 4, "minecraft:chest", "uncommon", null),
		new Ware("cache_r", "cache", null, 0, 400, "Rare Cache", "Open it and pick 1 of 3", "Tokens", 8, "minecraft:ender_chest", "rare", null),
		Ware.item("gapple", "enchanted_golden_apple", 1, 500, "Enchanted Golden Apple", "Legendary food", "Prestige", 6),
		Ware.item("totem", "totem_of_undying", 1, 600, "Totem of Undying", "Cheat death once", "Prestige", 7),
		Ware.item("elytra", "elytra", 1, 900, "Elytra", "Wings", "Prestige", 10)
	);

	/** A ware the player added: any item id (also from other mods), a stack size and a price. Saved in config/vowkeeper-wares.json. */
	public static class Custom {
		public String item;
		public int count = 1;
		public int price = 50;
		public String label;
	}

	public static final String CUSTOM_PREFIX = "custom:";

	public static Ware byId(String id) {
		for (Ware w : WARES) if (w.id.equals(id)) return w;
		return null;
	}
}
