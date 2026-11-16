package net.vowkeeper.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Vowkeeper's sounds are vanilla sounds played as UI sounds (no extra files to install). Some vanilla constants are
 * {@code Holder<SoundEvent>} and some plain {@code SoundEvent}; {@link #resolve} accepts both, so a change in that
 * detail between versions doesn't break the build. A name that doesn't exist plays nothing.
 */
public final class Sfx {
	private Sfx() {}

	private record S(Supplier<Object> sound, float pitch) {}

	private static final Map<String, S> TABLE = new HashMap<>();

	private static void put(String name, Supplier<Object> s, float pitch) { TABLE.put(name, new S(s, pitch)); }

	static {
		put("coin", () -> SoundEvents.EXPERIENCE_ORB_PICKUP, 1f);
		put("pop", () -> SoundEvents.NOTE_BLOCK_PLING, 1f);
		put("pling", () -> SoundEvents.NOTE_BLOCK_PLING, 1.6f);
		put("chime", () -> SoundEvents.AMETHYST_BLOCK_CHIME, 1f);
		put("waiting", () -> SoundEvents.AMETHYST_BLOCK_CHIME, 1.2f);
		put("open", () -> SoundEvents.BOOK_PAGE_TURN, 1f);
		put("page", () -> SoundEvents.BOOK_PAGE_TURN, 1.3f);
		put("click", () -> SoundEvents.UI_BUTTON_CLICK, 1f);
		put("lucky", () -> SoundEvents.FIREWORK_ROCKET_TWINKLE, 1f);
		put("boom", () -> SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, 1f);
		put("cache", () -> SoundEvents.CHEST_OPEN, 1f);
		put("flip", () -> SoundEvents.BOOK_PAGE_TURN, 1.6f);
		put("claim", () -> SoundEvents.PLAYER_LEVELUP, 1.2f);
		put("legendary", () -> SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f);
		put("levelup", () -> SoundEvents.PLAYER_LEVELUP, 1f);
		put("deed", () -> SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.1f);
		put("miss", () -> SoundEvents.BEACON_DEACTIVATE, 0.7f);
		put("drone", () -> SoundEvents.BEACON_AMBIENT, 0.5f);
		put("collector", () -> SoundEvents.ENDERMAN_TELEPORT, 0.6f);
		put("crumble", () -> SoundEvents.GRAVEL_BREAK, 0.8f);
		put("fizzle", () -> SoundEvents.FIRE_EXTINGUISH, 1f);
		put("shield", () -> SoundEvents.SHIELD_BLOCK, 1f);
		put("deny", () -> SoundEvents.VILLAGER_NO, 1f);
		put("purchase", () -> SoundEvents.VILLAGER_YES, 1f);
		put("unlock", () -> SoundEvents.ENCHANTMENT_TABLE_USE, 1f);
		put("habit", () -> SoundEvents.COMPOSTER_FILL_SUCCESS, 1f);
		put("tick", () -> SoundEvents.NOTE_BLOCK_HAT, 1f);
		put("whisper", () -> SoundEvents.AMBIENT_CAVE, 1f);
		put("teleport", () -> SoundEvents.ENDERMAN_TELEPORT, 1f);
		put("shuffle", () -> SoundEvents.BOOK_PAGE_TURN, 0.8f);
		put("sparkle", () -> SoundEvents.AMETHYST_CLUSTER_BREAK, 1.4f);
	}

	static SoundEvent resolve(Object o) {
		if (o instanceof Holder<?> h) return (SoundEvent) h.value();
		if (o instanceof SoundEvent e) return e;
		return null;
	}

	/** play by name; pitch multiplies the table's pitch; volume is scaled by the player's setting */
	public static void play(String name, float volume, float pitch) {
		S s = TABLE.get(name);
		if (s == null) return;
		float master = ClientConfig.get().volume;
		if (master <= 0) return;
		try {
			SoundEvent ev = resolve(s.sound.get());
			if (ev == null) return;
			float p = Math.max(0.5f, Math.min(2.0f, s.pitch * pitch));
			Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(ev, p, Math.min(1f, volume * master)));
		} catch (Throwable ignored) {
			// a sound missing in this version must never break the game
		}
	}

	public static void play(String name) { play(name, 1f, 1f); }
}
