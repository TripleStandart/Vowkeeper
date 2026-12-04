package net.vowkeeper;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.enchantment.Enchantments;

import net.vowkeeper.core.Days;
import net.vowkeeper.core.Engine;
import net.vowkeeper.core.Event;
import net.vowkeeper.core.Ledger;
import net.vowkeeper.core.Loot;
import net.vowkeeper.core.Moment;
import net.vowkeeper.core.Shop;

import java.util.List;

/** Things the player does in the Vowbook. None of them ever touch Super Productivity. */
public final class Actions {
	private Actions() {}

	public static void handle(ServerPlayer p, Net.Action a) {
		ServerState.PD d = ServerState.pd(p);
		Ledger L = d.L;
		String arg = a.arg();
		switch (a.action()) {
			case "hello" -> {
				gifts(p, L);
				// no habit call right at the start of a session
				L.nextCallAt = Math.max(L.nextCallAt, System.currentTimeMillis() + 10 * 60000L);
				if (ServerState.own(d)) ServerState.runOwn(p); else ServerState.sendState(p);
				return;
			}
			case "zone" -> {
				try { L.prefs.zone = java.time.ZoneId.of(arg).getId(); } catch (Exception ignored) { }
				return;
			}
			case "source" -> {
				ServerState.setSource(p, a.num() == 1);
				ServerState.sound(p, "page", 0.6f, 1f);
				ServerState.toast(p, a.num() == 1 ? "Your vows now come from Vowkeeper's own list" : "Your vows now come from Super Productivity",
					0xFFFFD86A, "vowkeeper:vowbook");
				return;
			}
			case "vow_make", "vow_edit", "vow_done", "vow_delete", "routine_make", "routine_edit", "routine_log", "routine_delete" -> {
				ownList(p, d, a.action(), arg, a.num());
				return;
			}
			case "reveal" -> L.moments.removeIf(m -> arg.equals(m.id));
			case "reveal_all" -> L.moments.clear();
			case "claim" -> claim(p, L, arg, a.num());
			case "reroll" -> reroll(p, L, arg);
			case "buy" -> buy(p, d, arg);
			case "ransom" -> ransom(p, L, arg);
			case "patron" -> patron(p, L, arg);
			case "rest" -> rest(p, d);
			case "vacation" -> vacation(p, L);
			case "promise" -> {
				int days = Math.max(1, Math.min(14, a.num()));
				if (Engine.promise(L, arg, days, System.currentTimeMillis())) {
					ServerState.sound(p, "claim", 0.6f, 1f);
					ServerState.toast(p, "Promise: give \"" + titleOf(L, arg) + "\" a deadline in SP within " + (days == 1 ? "a day" : days + " days"), 0xFF6FB0FF, "minecraft:map");
				}
			}
			case "decide" -> {
				// the answer to "does it need a deadline?": 1 = yes, its date in SP is a real deadline; 2 = no deadline needed;
				// 3 = it's a list or a note; 0 = undecided again
				String kind = switch (a.num()) { case 1 -> "deadline"; case 2 -> "free"; case 3 -> "note"; default -> null; };
				if (Engine.decide(L, arg, kind, System.currentTimeMillis())) {
					String t = titleOf(L, arg);
					if ("deadline".equals(kind)) {
						ServerState.sound(p, "claim", 0.6f, 1f);
						ServerState.toast(p, "Deadline set: \"" + t + "\". Its date in SP counts from now on.", 0xFFF0B860, "minecraft:clock");
					} else if ("free".equals(kind)) {
						ServerState.toast(p, "No deadline needed: \"" + t + "\". It can't be missed, and still pays when done.", 0xFF8FD27A, "minecraft:oak_sapling");
					} else if ("note".equals(kind)) {
						ServerState.toast(p, "Kept as a list / note: \"" + t + "\". No rewards, no penalties, no questions.", 0xFFC8B88A, "minecraft:paper");
					}
					ServerState.run(p, false);
				}
			}
			case "pomo_start" -> {
				if (L.habitTimer != null) { deny(p, "\"" + L.habitTimer.title + "\" is being timed. Stop that first."); return; }
				// arg = "session:short:long:planned:lock" (minutes; lock 1/0). The lock can only be chosen here, at the start.
				try {
					String[] v = arg.split(":");
					net.vowkeeper.core.Pomodoro.start(L, Integer.parseInt(v[0]), Integer.parseInt(v[1]), Integer.parseInt(v[2]),
						Integer.parseInt(v[3]), "1".equals(v[4]), System.currentTimeMillis());
					ServerState.sound(p, "chime", 0.9f, 1f);
					ServerState.toast(p, "Potato run started: " + L.pomo.planned + " x " + L.pomo.workMin + " minutes" + (L.pomo.lock ? " (locked)" : ""), 0xFF8FD27A, "vowkeeper:potato_timer");
				} catch (Exception e) { deny(p, null); }
			}
			case "pomo_stop" -> {
				if (net.vowkeeper.core.Pomodoro.active(L.pomo)) {
					boolean fl = net.vowkeeper.core.Pomodoro.flow(L.pomo);
					net.vowkeeper.core.Pomodoro.stop(L);
					ServerState.sound(p, "fizzle", 0.6f, 1f);
					ServerState.toast(p, fl ? "Task Flow stopped" : "Potato run stopped", 0xFFC8B88A, fl ? "vowkeeper:flow_glass" : "vowkeeper:potato_timer");
				}
			}
			case "session" -> {
				// the play time chosen when joining (minutes; 0 = no limit)
				L.sessionMin = Math.max(0, Math.min(12 * 60, a.num()));
				L.sessionStart = System.currentTimeMillis();
			}
			case "habit_time" -> {
				// timed habits: 1 = start timing habit `arg`, 0 = stop (pays by the time spent), 2 = cancel (nothing counted)
				long now = System.currentTimeMillis();
				if (a.num() == 1) {
					net.vowkeeper.core.Snapshot.SHabit h = null;
					if (d.snap != null) for (net.vowkeeper.core.Snapshot.SHabit x : d.snap.habits) if (x.id.equals(arg)) h = x;
					String err = Engine.startTimer(L, h, ServerState.today(d), now);
					if (err != null) { deny(p, err); return; }
					ServerState.sound(p, "chime", 0.8f, 1.1f);
					ServerState.toast(p, "Timing: " + h.title + " (usually " + net.vowkeeper.core.Grading.durationText(h.propMin) + ")", 0xFF8FD27A, "vowkeeper:potato_timer");
				} else if (L.habitTimer != null) {
					String title = L.habitTimer.title;
					int min = Engine.stopTimer(L, now, a.num() == 2);
					if (a.num() == 2) {
						ServerState.sound(p, "fizzle", 0.6f, 1f);
						ServerState.toast(p, "Timer cancelled: " + title, 0xFFC8B88A, "vowkeeper:potato_timer");
					} else if (min < 1) {
						ServerState.toast(p, "Less than a minute: nothing counted for " + title, 0xFFC8B88A, "vowkeeper:potato_timer");
					} else {
						ServerState.sound(p, "claim", 0.7f, 1f);
						ServerState.toast(p, title + ": " + net.vowkeeper.core.Grading.durationText(min) + " timed. Open your Vowbook for the reward.", 0xFFFFD86A, "vowkeeper:potato_timer");
					}
					if (ServerState.own(d)) ServerState.runOwn(p); else ServerState.run(p, false);
					return;
				}
			}
			case "flow_start" -> {
				if (L.habitTimer != null) { deny(p, "\"" + L.habitTimer.title + "\" is being timed. Stop that first."); return; }
				// arg = "session:short:long:lock|taskId=minutes,taskId=minutes,..." in the order they'll be done.
				// An estimate from SP wins; the minutes sent here are the player's own estimate for tasks that have none.
				try {
					String[] halves = arg.split("\\|", 2);
					String[] v = halves[0].split(":");
					List<Ledger.FlowTask> queue = new java.util.ArrayList<>();
					for (String part : halves[1].split(",")) {
						if (part.isEmpty()) continue;
						String[] kv = part.split("=", 2);
						net.vowkeeper.core.SpData.Task t = d.data == null ? null : d.data.task(kv[0]);
						if (t == null || t.done) continue;
						int mine = kv.length > 1 ? Integer.parseInt(kv[1]) : 0;
						long min = t.est > 0 ? (t.est + 59999) / 60000 : mine;
						if (min <= 0) continue;
						if (t.est <= 0) L.est.put(t.id, net.vowkeeper.core.Pomodoro.roundUp(min));
						Ledger.FlowTask q = new Ledger.FlowTask();
						q.id = t.id; q.title = t.title; q.est = (int) Math.min(480, min);
						queue.add(q);
					}
					if (net.vowkeeper.core.Pomodoro.startFlow(L, Integer.parseInt(v[0]), Integer.parseInt(v[1]), Integer.parseInt(v[2]),
						"1".equals(v[3]), queue, System.currentTimeMillis())) {
						ServerState.sound(p, "chime", 0.9f, 1f);
						ServerState.toast(p, "Task Flow started: " + queue.size() + (queue.size() == 1 ? " task, " : " tasks, ") + L.pomo.planned
							+ " x " + L.pomo.workMin + " minutes" + (L.pomo.lock ? " (locked)" : ""), 0xFF8FD27A, "vowkeeper:flow_glass");
					} else deny(p, "The flow couldn't start: pick 1 to " + net.vowkeeper.core.Pomodoro.MAX_FLOW_TASKS + " open tasks that fit into "
						+ net.vowkeeper.core.Pomodoro.MAX_FLOW_SESSIONS + " sessions.");
				} catch (Exception e) { deny(p, null); }
			}
			case "parent" -> {
				// 1 = only the main task counts (subtasks are steps), 2 = each subtask (the main task is the heading), 3 = both
				String count = a.num() == 1 ? "steps" : a.num() == 2 ? "parts" : a.num() == 3 ? "both" : null;
				java.util.List<String> family = new java.util.ArrayList<>();
				if (d.data != null) {
					family.add(arg);
					for (int i = 0; i < family.size(); i++) for (net.vowkeeper.core.SpData.Task t : d.data.tasks) if (family.get(i).equals(t.parent) && !family.contains(t.id)) family.add(t.id);
					family.remove(arg);
				}
				String err = count == null ? "?" : Engine.answerParent(L, arg, count, family);
				if (err != null) { deny(p, err); return; }
				if (ServerState.own(d)) ServerState.runOwn(p); else ServerState.run(p, false);
			}
			case "break_done" -> {
				int got = net.vowkeeper.core.Wellness.done(L, arg, System.currentTimeMillis(), ServerState.cfg);
				if (got > 0) {
					ServerState.sound(p, "claim", 0.6f, 1.2f);
					ServerState.toast(p, "Break taken: +" + got + " Favor. Welcome back!", 0xFF8FD27A, "minecraft:spyglass");
					if (L.stats.breaks >= 20) {
						List<Event> ev = new java.util.ArrayList<>();
						Engine.grantDeed(L, "fresh_air", System.currentTimeMillis(), ev);
						if (!ev.isEmpty()) ServerState.handleEvents(p, d, ev, false);
					}
				} else ServerState.toast(p, "Break done. This kind was paid a short while ago, so no Favor this time.", 0xFF9A8F74, "minecraft:clock");
			}
			case "ware_add" -> wareAdd(p, arg);
			case "ware_remove" -> wareRemove(p, arg);
			case "snooze" -> Engine.snooze(L, arg, Math.max(1, Math.min(60, a.num())), System.currentTimeMillis());
			case "someday" -> Engine.someday(L, arg); // 1.1.0 clients
			case "grade" -> {
				// the difficulty is always the player's: 1..5, or 0 to forget the in-game grade (there's no "skip")
				int g = Math.max(0, Math.min(5, a.num()));
				if (g == 0) L.grades.remove(arg); else L.grades.put(arg, g);
				L.awaiting.remove(arg);
				ServerState.run(p, false);
			}
			case "pref" -> {
				if (arg.equals("chat")) L.prefs.chat = a.num() != 0;
				if (arg.equals("parentMode")) {
					// finished tasks with subtasks: 0 = ask each time, 1 = always reward the main task, 2 = never
					L.prefs.parentMode = a.num() == 1 ? "steps" : a.num() == 2 ? "parts" : a.num() == 3 ? "both" : "ask";
					ServerState.run(p, false);
				}
				if (arg.equals("lang")) L.prefs.lang = a.num() == 1 ? "de" : "en";
				if (arg.equals("habitCalls")) { L.prefs.habitCalls = a.num() != 0; if (!L.prefs.habitCalls) L.call = null; }
				if (arg.equals("wellEye")) L.well.eye = a.num() != 0;
				if (arg.equals("wellMove")) L.well.move = a.num() != 0;
				if (arg.equals("wellRest")) L.well.rest = a.num() != 0;
				if (arg.equals("access")) {
					if (!ServerState.cfg.accessMode.isEmpty()) { deny(p, "This server sets how Vowkeeper opens for everyone."); return; }
					L.prefs.access = a.num() == 1 ? "slight" : a.num() == 2 ? "full" : "relaxed";
					ServerState.toast(p, switch (L.prefs.access) {
						case "slight" -> "Slightly immersive: Vowkeeper opens only with its items and the altar";
						case "full" -> "Fully immersive: each item opens only its own part";
						default -> "Relaxed: Vowkeeper opens any way (K, /vow, items, altar)";
					}, 0xFFC8B88A, "vowkeeper:vowbook");
				}
			}
			case "reset" -> reset(p, d);
			case "celebrate" -> celebrate(L);
			default -> { return; }
		}
		d.dirty = true;
		afterFavorChange(p, d);
		ServerState.sendState(p);
	}

	static String titleOf(Ledger L, String id) {
		Ledger.TaskRec r = L.tasks.get(id);
		return r != null && r.title != null ? r.title : "the task";
	}

	/** Favor from loot or deeds can level you up outside a sync */
	static void afterFavorChange(ServerPlayer p, ServerState.PD d) {
		if (d.L.created == 0) return;
		List<Event> ev = Engine.checkLevels(d.L, ServerState.api(p, d, ServerState.today(d)), System.currentTimeMillis());
		if (!ev.isEmpty()) ServerState.handleEvents(p, d, ev, false);
	}

	static void gifts(ServerPlayer p, Ledger L) {
		if (L.gifts && !L.giftPotato) {
			// worlds from before 1.2.0: the Potato Timer is new
			L.giftPotato = true;
			McCompat.give(p, new ItemStack(ModContent.POTATO_TIMER));
			ServerState.toast(p, "New: a Potato Timer is in your inventory", 0xFFFFD86A, "vowkeeper:potato_timer");
			ServerState.dirty(p);
		}
		// since 1.11.0 the Potato Timer also runs Task Flows (left click); no Flow Glass is given any more
		L.giftFlow = true;
		if (L.gifts) return;
		L.gifts = true;
		McCompat.give(p, new ItemStack(ModContent.VOWBOOK));
		McCompat.give(p, new ItemStack(ModContent.VOW_ALTAR_ITEM));
		McCompat.give(p, new ItemStack(ModContent.POTATO_TIMER));
		L.giftPotato = true;
		ServerState.toast(p, "Your Vowbook and a Vow Altar are in your inventory", 0xFFFFD86A, "vowkeeper:vowbook");
		McCompat.message(p, "Welcome! Open your Vowbook with K, the Vowbook item, or a Vow Altar. Super Productivity is read automatically.", 0xF0E6CC);
		ServerState.dirty(p);
	}

	// ------------------------------------------------------------------ Vowkeeper's own list

	/** what the client sends to make or change a vow or routine */
	static final class VowForm {
		String id, title, parent, period;
		int grade, est, n = 1, every = 2;
		int propMin;
		Long deadline, scheduled;
		boolean note, paused;
		boolean[] weekdays;
	}

	static void ownList(ServerPlayer p, ServerState.PD d, String action, String arg, int num) {
		Ledger L = d.L;
		if (!ServerState.own(d)) { deny(p, "Your vows come from Super Productivity. Switch to Vowkeeper's own list in the Setup tab first."); return; }
		long now = System.currentTimeMillis();
		net.vowkeeper.core.OwnVows own = L.own;
		String err;
		switch (action) {
			case "vow_make" -> {
				VowForm f = form(arg);
				if (f == null) { deny(p, null); return; }
				String[] id = new String[1];
				err = own.make(f.title, f.parent, f.grade, f.est, f.deadline, f.scheduled, f.note, now, id);
				if (err == null) {
					if (f.grade > 0 && !f.note) L.grades.put(id[0], Math.min(5, f.grade));
					ServerState.sound(p, "deed", 0.7f, 0.8f);
					ServerState.sound(p, "chime", 0.8f, 0.7f);
					ServerState.toast(p, f.note ? "Noted: " + own.vow(id[0]).title : (f.parent != null ? "Subtask sworn: " : "Vow sworn: ") + own.vow(id[0]).title,
						0xFFFFD86A, f.note ? "minecraft:paper" : "minecraft:writable_book");
				}
			}
			case "vow_edit" -> {
				VowForm f = form(arg);
				if (f == null) { deny(p, null); return; }
				net.vowkeeper.core.OwnVows.Vow before = own.vow(f.id);
				boolean wasNote = before != null && before.note;
				err = own.edit(f.id, f.title, f.est, f.deadline, f.scheduled, f.note, now);
				if (err == null) {
					Ledger.TaskRec r = L.tasks.get(f.id);
					if (r != null && wasNote != f.note) Engine.decide(L, f.id, f.note ? "note" : "free", now);
					if (r != null) r.title = own.vow(f.id).title;
					ServerState.sound(p, "page", 0.6f, 1f);
				}
			}
			case "vow_done" -> {
				err = own.done(arg, num == 1, now, ServerState.cfg.vowSettleMinutes);
				if (err == null) ServerState.sound(p, num == 1 ? "tick" : "page", 0.6f, num == 1 ? 1.4f : 0.9f);
			}
			case "vow_delete" -> {
				err = own.delete(arg, now);
				if (err == null) ServerState.sound(p, "fizzle", 0.5f, 1f);
			}
			case "routine_make", "routine_edit" -> {
				VowForm f = form(arg);
				if (f == null) { deny(p, null); return; }
				String[] id = new String[1];
				err = action.equals("routine_make")
					? own.makeRoutine(f.title, f.grade, f.period, f.n, f.every, f.weekdays, now, id)
					: own.editRoutine(f.id, f.title, f.grade, f.period, f.n, f.every, f.weekdays, f.paused);
				if (err == null) {
					own.setTiming(action.equals("routine_make") ? id[0] : f.id, f.propMin);
					ServerState.sound(p, "chime", 0.8f, 0.9f);
					if (action.equals("routine_make")) ServerState.toast(p, "Routine sworn: " + own.routine(id[0]).title, 0xFF8FD27A, "minecraft:oak_sapling");
				}
			}
			case "routine_log" -> {
				// 1 = done today, 0 = not done today
				err = own.logRoutine(arg, ServerState.today(d), num == 1);
				if (err == null) ServerState.sound(p, num == 1 ? "tick" : "page", 0.6f, num == 1 ? 1.2f : 0.9f);
			}
			case "routine_delete" -> {
				err = own.deleteRoutine(arg);
				if (err == null) ServerState.sound(p, "fizzle", 0.5f, 1f);
			}
			default -> err = null;
		}
		if (err != null) { deny(p, err); return; }
		ServerState.dirty(p);
		ServerState.runOwn(p);
	}

	static VowForm form(String json) {
		try { return net.vowkeeper.core.Json.GSON.fromJson(json, VowForm.class); } catch (Exception e) { return null; }
	}

	static void deny(ServerPlayer p, String msg) {
		ServerState.sound(p, "deny", 0.6f, 1f);
		if (msg != null) McCompat.message(p, msg, 0xEF7A68);
	}

	// ------------------------------------------------------------------ loot

	static void claim(ServerPlayer p, Ledger L, String pickId, int idx) {
		for (int i = 0; i < L.picks.size(); i++) {
			Ledger.Pick pk = L.picks.get(i);
			if (!pk.id.equals(pickId)) continue;
			if (idx < 0 || idx >= pk.options.size()) return;
			Ledger.PickOption o = pk.options.get(idx);
			String text = "?";
			switch (o.kind) {
				case "item" -> {
					ItemStack st = new ItemStack(McCompat.item(o.name), Math.max(1, o.count));
					if (o.diligent) {
						diligent(p, st, pk.forTitle != null ? pk.forTitle : L.lastTitle);
						text = "Diligent " + McCompat.plainName(new ItemStack(st.getItem()));
					} else text = st.getCount() + " " + McCompat.plainName(st);
					McCompat.give(p, st);
				}
				case "favor" -> { L.favor += o.amount; L.lifetime += o.amount; text = o.amount + " Favor"; }
				case "boon" -> { Effects.addBoon(L, o.boon, o.minutes); text = o.label; }
				case "token" -> {
					switch (o.token) {
						case "ward" -> L.wards++;
						case "shield" -> L.shields++;
						case "reroll" -> L.rerolls++;
						default -> { }
					}
					text = o.label;
				}
				default -> { }
			}
			L.picks.remove(i);
			L.stats.caches++;
			Engine.log(L, System.currentTimeMillis(), text, "Loot: " + pk.rarity, "favor".equals(o.kind) ? o.amount : 0);
			ServerState.sound(p, "claim", 0.9f, 1f);
			boolean legendary = "legendary".equals(pk.rarity);
			McCompat.particles(p, legendary ? ParticleTypes.TOTEM_OF_UNDYING : ParticleTypes.HAPPY_VILLAGER, legendary ? 80 : 30, 0.7, legendary ? 0.5 : 0.1);
			if (legendary) { McCompat.particles(p, ParticleTypes.FIREWORK, 60, 0.4, 0.25); ServerState.sound(p, "legendary", 1f, 1f); }
			ServerState.toast(p, "Took: " + text, Loot.rarityColor(pk.rarity), iconOf(o));
			return;
		}
	}

	static String iconOf(Ledger.PickOption o) {
		return switch (o.kind) {
			case "item" -> o.name;
			case "favor" -> "minecraft:gold_nugget";
			case "boon" -> { Loot.BoonDef b = Loot.boon(o.boon); yield b == null ? "minecraft:potion" : b.icon(); }
			case "token" -> { Loot.TokenDef t = Loot.TOKENS.get(o.token); yield t == null ? "minecraft:paper" : t.icon(); }
			default -> "minecraft:chest";
		};
	}

	/** a tool named after the task that earned it */
	static void diligent(ServerPlayer p, ItemStack st, String title) {
		String base = McCompat.plainName(st);
		// translatable, so the name follows each viewer's game language; the item keeps its own name inside
		st.set(DataComponents.CUSTOM_NAME, Component.translatable("item.vowkeeper.diligent", st.getHoverName().copy()).withStyle(ChatFormatting.GOLD).withStyle(s -> s.withItalic(false)));
		st.set(DataComponents.LORE, new ItemLore(List.of(title == null
			? Component.translatable("lore.vowkeeper.earned_by_vows").withColor(0xC8B88A)
			: Component.translatable("lore.vowkeeper.earned_by", title).withColor(0xC8B88A))));
		String id = McCompat.itemId(st);
		var ench = id.contains("bow") ? Enchantments.POWER : id.contains("sword") ? Enchantments.SHARPNESS : Enchantments.EFFICIENCY;
		McCompat.enchant(p, st, ench, 3);
		McCompat.enchant(p, st, Enchantments.UNBREAKING, 3);
	}

	static void reroll(ServerPlayer p, Ledger L, String pickId) {
		if (L.rerolls <= 0) { deny(p, null); return; }
		for (Ledger.Pick pk : L.picks) {
			if (!pk.id.equals(pickId)) continue;
			Ledger.Pick fresh = ServerState.roll(L, pk.rarity, pk.source, pk.options.stream().allMatch(o -> o.kind.equals("boon")));
			pk.options = fresh.options;
			L.rerolls--;
			ServerState.sound(p, "shuffle", 0.9f, 1f);
			return;
		}
	}

	// ------------------------------------------------------------------ the Altar's wares

	// ------------------------------------------------------------------ custom wares: any item, also from other mods

	/** arg = "price:count"; the item is whatever the player holds in the main hand */
	static void wareAdd(ServerPlayer p, String arg) {
		if (!McCompat.canEditWares(p, ServerState.cfg.wareEditors)) { deny(p, "Only the world's owner can change the Altar's wares."); return; }
		ItemStack held = p.getMainHandItem();
		if (held.isEmpty()) { deny(p, "Hold the item you want to sell at the Altar in your main hand."); return; }
		int price = 50, count = 1;
		try {
			String[] parts = arg.split(":");
			price = Integer.parseInt(parts[0].trim());
			if (parts.length > 1) count = Integer.parseInt(parts[1].trim());
		} catch (Exception ignored) { }
		String id = McCompat.itemId(held);
		Shop.Custom w = null;
		for (Shop.Custom x : ServerState.WARES) if (id.equals(x.item)) w = x;
		if (w == null) { w = new Shop.Custom(); w.item = id; ServerState.WARES.add(w); }
		w.price = Math.max(1, Math.min(100000, price));
		w.count = Math.max(1, Math.min(McCompat.maxStack(id), count));
		w.label = McCompat.plainName(new ItemStack(held.getItem()));
		ServerState.saveWares();
		ServerState.sound(p, "purchase", 0.7f, 1f);
		ServerState.toast(p, "The Altar now sells " + w.count + " x " + w.label + " for " + w.price + " Favor", 0xFFFFD86A, id);
	}

	static void wareRemove(ServerPlayer p, String item) {
		if (!McCompat.canEditWares(p, ServerState.cfg.wareEditors)) { deny(p, "Only the world's owner can change the Altar's wares."); return; }
		if (ServerState.WARES.removeIf(x -> item.equals(x.item))) {
			ServerState.saveWares();
			ServerState.toast(p, "Removed from the Altar", 0xFFC8B88A, item);
		}
	}

	static void buyCustom(ServerPlayer p, Ledger L, String item) {
		Shop.Custom w = null;
		for (Shop.Custom x : ServerState.WARES) if (item.equals(x.item)) w = x;
		if (w == null) return;
		if (!McCompat.itemExists(w.item)) { deny(p, "That item isn't in the game right now (is its mod installed?)."); return; }
		if (L.favor < w.price) { deny(p, null); return; }
		McCompat.give(p, new ItemStack(McCompat.item(w.item), Math.max(1, w.count)));
		L.favor -= w.price;
		String label = w.label == null ? w.item : w.label;
		Engine.log(L, System.currentTimeMillis(), label, "Bought", -w.price);
		ServerState.sound(p, "purchase", 0.8f, 1f);
		McCompat.particles(p, ParticleTypes.WAX_ON, 20, 0.5, 0.1);
		ServerState.toast(p, "-" + w.price + " Favor  -  " + label, 0xFFFFD86A, w.item);
	}

	static void buy(ServerPlayer p, ServerState.PD d, String id) {
		Ledger L = d.L;
		if (id.startsWith(Shop.CUSTOM_PREFIX)) { buyCustom(p, L, id.substring(Shop.CUSTOM_PREFIX.length())); return; }
		Shop.Ware s = Shop.byId(id);
		if (s == null) return;
		if (s.level() > L.level) { deny(p, s.label() + " unlocks at Diligence level " + s.level() + "."); return; }
		if (L.favor < s.price()) { deny(p, null); return; }
		String msg = null;
		switch (s.kind()) {
			case "item" -> McCompat.give(p, new ItemStack(McCompat.item(s.item()), s.count()));
			case "service" -> {
				switch (s.id()) {
					case "repair" -> {
						ItemStack st = p.getMainHandItem();
						if (st.isEmpty() || !st.isDamaged()) { deny(p, "Hold a worn tool in your main hand first."); return; }
						st.setDamageValue(0);
						msg = "Your " + McCompat.plainName(st) + " is good as new.";
					}
					case "feast" -> {
						p.getFoodData().setFoodLevel(20);
						p.getFoodData().setSaturation(20f);
						msg = "You feel full.";
					}
					case "homeward" -> {
						if (!McCompat.sendHome(p)) { deny(p, "There's no bed or spawn point to return to."); return; }
						ServerState.sound(p, "teleport", 0.9f, 1f);
						McCompat.particles(p, ParticleTypes.PORTAL, 80, 0.5, 0.5);
						msg = "Homeward Step: back home.";
					}
					default -> { return; }
				}
			}
			case "token" -> { if ("ward".equals(s.token())) L.wards++; else if ("shield".equals(s.token())) L.shields++; }
			case "boon" -> Engine.addPick(L, ServerState.api(p, d, ServerState.today(d)), "uncommon", "Boon Draught", true);
			case "cache" -> Engine.addPick(L, ServerState.api(p, d, ServerState.today(d)), s.rarity(), "the Vow Altar", false);
			default -> { return; }
		}
		L.favor -= s.price();
		Engine.log(L, System.currentTimeMillis(), s.label(), "Bought", -s.price());
		ServerState.sound(p, "purchase", 0.8f, 1f);
		McCompat.particles(p, ParticleTypes.WAX_ON, 20, 0.5, 0.1);
		ServerState.toast(p, "-" + s.price() + " Favor  -  " + s.label() + (msg != null ? "  -  " + msg : ""), 0xFFFFD86A, s.icon());
	}

	static void ransom(ServerPlayer p, Ledger L, String vid) {
		for (int i = 0; i < L.vault.size(); i++) {
			Ledger.VaultEntry v = L.vault.get(i);
			if (!v.id.equals(vid)) continue;
			if (L.favor < v.ransom) { deny(p, null); return; }
			L.favor -= v.ransom;
			Collector.giveBack(p, v);
			L.vault.remove(i);
			Engine.log(L, System.currentTimeMillis(), v.taskTitle == null ? "?" : v.taskTitle, "Ransom paid", -v.ransom);
			ServerState.sound(p, "unlock", 0.9f, 1f);
			McCompat.particles(p, ParticleTypes.ENCHANT, 40, 0.6, 0.5);
			ServerState.toast(p, "The Collector returned " + String.join(", ", v.labels), 0xFF6FB0FF, v.names.isEmpty() ? "minecraft:chest" : v.names.get(0));
			return;
		}
	}

	static void patron(ServerPlayer p, Ledger L, String patron) {
		long now = System.currentTimeMillis();
		if (L.patron != null && now < L.patronSet + 7 * Days.DAY) { deny(p, "You can change your Patron once a week."); return; }
		if (Loot.PATRONS.stream().noneMatch(x -> x.id().equals(patron))) return;
		L.patron = patron;
		L.patronSet = now;
		ServerState.sound(p, "claim", 0.8f, 1f);
		ServerState.toast(p, "The " + patron + " is now your Patron", 0xFFF0B860, "minecraft:totem_of_undying");
	}

	static void rest(ServerPlayer p, ServerState.PD d) {
		String tomorrow = Days.addDays(ServerState.today(d), 1);
		String why = Engine.setRestDay(d.L, tomorrow);
		if (why == null) {
			ServerState.sound(p, "habit", 0.6f, 1f);
			ServerState.toast(p, "Tomorrow is a rest day: nothing is judged", 0xFF8FD27A, "minecraft:white_bed");
		} else deny(p, why.equals("already") ? "Tomorrow is already a rest day." : "No rest days left this month (two per month).");
	}

	static void vacation(ServerPlayer p, Ledger L) {
		if (L.vacation) {
			L.vacation = false;
			ServerState.toast(p, "Vacation ended. Vowkeeper is watching again.", 0xFFF0B860, "minecraft:clock");
		} else {
			L.vacation = true;
			L.vacationFrom = System.currentTimeMillis() + Days.DAY;
			ServerState.toast(p, "Vacation starts in 24 hours", 0xFF8FD27A, "minecraft:oak_boat");
		}
	}

	static void reset(ServerPlayer p, ServerState.PD d) {
		Ledger old = d.L;
		int returned = 0;
		for (Ledger.VaultEntry v : old.vault) { Collector.giveBack(p, v); returned += v.count; }
		Ledger fresh = new Ledger();
		fresh.prefs = old.prefs;
		fresh.gifts = old.gifts;
		d.L = fresh;
		d.firstPending = true;
		Effects.clear(p);
		McCompat.message(p, "Vowkeeper was reset: Favor, Debt, streaks, loot, boons, Patron, deeds and history are cleared."
			+ (returned > 0 ? " The Collector gave back everything it held." : "")
			+ " Tasks already finished or missed won't count; new ones will.", 0xF0E6CC);
		ServerState.run(p, true);
	}

	static void celebrate(Ledger L) {
		Moment m = new Moment();
		m.kind = "done"; m.id = "preview_" + System.currentTimeMillis(); m.preview = true; m.headline = "VOW KEPT (PREVIEW)"; m.title = "Write report section";
		m.favor = 64; m.grade = 4; m.lucky = true; m.cache = "rare"; m.streak = 6;
		m.bonuses = new java.util.ArrayList<>(List.of("Streak x1.30", "Combo x1.2", "Early bird x1.2", "Bounty x2", "Roll 104%"));
		L.moments.removeIf(x -> x.preview);
		L.moments.add(0, m);
	}
}
