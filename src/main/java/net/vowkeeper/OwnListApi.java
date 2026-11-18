package net.vowkeeper;

import net.minecraft.server.level.ServerPlayer;

/**
 * For other mods (The Veiled's "Make a vow" rite): Vowkeeper's own list, when the player uses it instead of
 * Super Productivity. Server side only.
 */
public final class OwnListApi {
	private OwnListApi() {}

	/** the player's vows come from Vowkeeper's own list (so vows can be made in the game) */
	public static boolean usesOwnList(ServerPlayer p) { return ServerState.own(ServerState.pd(p)); }

	/** makes a vow (grade 1..5, deadline in ms or null) and returns its id, or null when it can't be made */
	public static String makeVow(ServerPlayer p, String title, int grade, Long deadline) {
		ServerState.PD d = ServerState.pd(p);
		if (!ServerState.own(d)) return null;
		String[] id = new String[1];
		String err = d.L.own.make(title, null, grade, 0, deadline, null, false, System.currentTimeMillis(), id);
		if (err != null) return null;
		if (grade > 0) d.L.grades.put(id[0], Math.min(5, grade));
		d.dirty = true;
		ServerState.runOwn(p);
		return id[0];
	}
}
