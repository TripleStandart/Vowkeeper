package net.vowkeeper;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import net.vowkeeper.core.Config;
import net.vowkeeper.core.Ledger;
import net.vowkeeper.core.Snapshot;
import net.vowkeeper.core.View;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Collector: takes a share of the carried valuables (ores, raw ores, ingots, nuggets, gems, dusts and the
 * storage blocks of those) from the main inventory. Never tools, weapons, armor, food or seeds; never
 * armor slots or the offhand. At most 40 % of one item type per day.
 */
public final class Collector {
	private Collector() {}

	private static TagKey<Item> c(String path) { return TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", path)); }

	private static final List<TagKey<Item>> TAGS = List.of(c("ores"), c("raw_materials"), c("ingots"), c("nuggets"), c("gems"), c("dusts"));
	private static final TagKey<Item> SEEDS = c("seeds");

	private static Set<Item> extras;

	private static Set<Item> extras() {
		if (extras == null) {
			// copper blocks are a "collection" (all weathering stages) in 26.x, so look that one up by id
			extras = Set.of(Items.COAL, Items.CHARCOAL, Items.LAPIS_LAZULI, Items.EMERALD, Items.DIAMOND, Items.REDSTONE,
				Items.QUARTZ, Items.AMETHYST_SHARD, Items.NETHERITE_SCRAP, Items.ANCIENT_DEBRIS,
				Items.IRON_BLOCK, Items.GOLD_BLOCK, Items.DIAMOND_BLOCK, Items.EMERALD_BLOCK, Items.LAPIS_BLOCK,
				Items.REDSTONE_BLOCK, Items.NETHERITE_BLOCK, Items.COAL_BLOCK, McCompat.item("minecraft:copper_block"),
				Items.RAW_IRON_BLOCK, Items.RAW_GOLD_BLOCK, Items.RAW_COPPER_BLOCK);
		}
		return extras;
	}

	/** main inventory only (not armor or offhand) */
	public static final int MAIN_SLOTS = 36;

	public static boolean isValuable(ItemStack st) {
		if (st.isEmpty()) return false;
		// never tools, weapons, armor, food or seeds
		if (st.has(DataComponents.FOOD) || st.has(DataComponents.TOOL) || st.has(DataComponents.EQUIPPABLE)
			|| st.has(DataComponents.MAX_DAMAGE) || st.has(DataComponents.WEAPON) || st.is(SEEDS)) return false;
		if (extras().contains(st.getItem())) return true;
		for (TagKey<Item> t : TAGS) if (st.is(t)) return true;
		return false;
	}

	/** valuables carried right now (item id -> count), recorded when an unrated task's deadline passes */
	public static Map<String, Integer> carried(ServerPlayer player) {
		Map<String, Integer> out = new LinkedHashMap<>();
		var inv = player.getInventory();
		for (int i = 0; i < MAIN_SLOTS; i++) {
			ItemStack st = inv.getItem(i);
			if (isValuable(st)) out.merge(McCompat.itemId(st), st.getCount(), Integer::sum);
		}
		return out;
	}

	/** What a miss of this share would take right now. */
	public static View.Stake preview(ServerPlayer player, Ledger L, Config cfg, double share, String today) {
		if (share <= 0) return View.Stake.NONE;
		Map<String, Double> used = today.equals(L.takenDay) ? L.takenFrac : Map.of();
		Map<String, Integer> agg = new LinkedHashMap<>();
		Map<String, String> names = new LinkedHashMap<>();
		int total = 0;
		var inv = player.getInventory();
		for (int i = 0; i < MAIN_SLOTS; i++) {
			ItemStack st = inv.getItem(i);
			if (!isValuable(st)) continue;
			String id = McCompat.itemId(st);
			if (used.getOrDefault(id, 0.0) >= cfg.dailyCapPerStack) continue;
			int n = Math.min(st.getCount(), Math.max(1, (int) Math.ceil(st.getCount() * share)));
			agg.merge(id, n, Integer::sum);
			names.putIfAbsent(id, McCompat.plainName(st));
			total += n;
		}
		List<String> labels = new ArrayList<>();
		for (var e : agg.entrySet()) labels.add(e.getValue() + " " + names.get(e.getKey()));
		return new View.Stake(labels, new ArrayList<>(agg.keySet()), total);
	}

	/** The Collector takes {@code share} of every valuable stack. Returns a vault entry or null. */
	public static Ledger.VaultEntry take(ServerPlayer player, Ledger L, Config cfg, double share, Snapshot.STask task, String today, String taskTitle) {
		if (share <= 0 || player == null) return null;
		if (!today.equals(L.takenDay)) { L.takenDay = today; L.takenFrac.clear(); }
		Ledger.VaultEntry v = new Ledger.VaultEntry();
		v.id = "v" + System.currentTimeMillis() + (int) (Math.random() * 9000 + 1000);
		v.task = task == null ? null : task.id;
		v.taskTitle = task == null ? taskTitle : task.title;
		Map<String, Integer> agg = new LinkedHashMap<>();
		Map<String, String> names = new LinkedHashMap<>();
		var inv = player.getInventory();
		var server = player.level().getServer();
		for (int i = 0; i < MAIN_SLOTS; i++) {
			ItemStack st = inv.getItem(i);
			if (!isValuable(st)) continue;
			String id = McCompat.itemId(st);
			if (L.takenFrac.getOrDefault(id, 0.0) >= cfg.dailyCapPerStack) continue;
			int count = st.getCount();
			int n = Math.min(count, Math.max(1, (int) Math.ceil(count * share)));
			ItemStack taken = st.split(n);
			inv.setItem(i, st);
			if (taken.isEmpty()) continue;
			v.stacks.add(McCompat.saveStack(server, taken));
			v.count += taken.getCount();
			L.takenFrac.merge(id, taken.getCount() / (double) count, Double::sum);
			agg.merge(id, taken.getCount(), Integer::sum);
			names.putIfAbsent(id, McCompat.plainName(taken));
		}
		if (v.count == 0) return null;
		inv.setChanged();
		for (var e : agg.entrySet()) v.labels.add(e.getValue() + " " + names.get(e.getKey()));
		v.names.addAll(agg.keySet());
		return v;
	}

	public static void giveBack(ServerPlayer player, Ledger.VaultEntry v) {
		var server = player.level().getServer();
		for (String s : v.stacks) McCompat.give(player, McCompat.loadStack(server, s));
	}
}
