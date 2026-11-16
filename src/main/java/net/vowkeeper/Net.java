package net.vowkeeper;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;

/**
 * Network messages. The client reads Super Productivity and sends what it found (gzip JSON, in chunks because
 * serverbound packets are limited to 32 KiB); the server judges and sends back the Vowbook view and juice cues.
 * The SP token never leaves the client.
 */
public final class Net {
	private Net() {}

	/** client -> server: one piece of a gzip'd SpData JSON */
	public record SnapChunk(int seq, int index, int total, boolean first, byte[] data) implements CustomPacketPayload {
		public static final Type<SnapChunk> TYPE = new Type<>(McCompat.id("snap_chunk"));
		public static final StreamCodec<RegistryFriendlyByteBuf, SnapChunk> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, SnapChunk::seq,
			ByteBufCodecs.VAR_INT, SnapChunk::index,
			ByteBufCodecs.VAR_INT, SnapChunk::total,
			ByteBufCodecs.BOOL, SnapChunk::first,
			ByteBufCodecs.BYTE_ARRAY, SnapChunk::data,
			SnapChunk::new);
		@Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
	}

	/** client -> server: something the player did in the Vowbook (never touches SP) */
	public record Action(String action, String arg, int num) implements CustomPacketPayload {
		public static final Type<Action> TYPE = new Type<>(McCompat.id("action"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Action> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, Action::action,
			ByteBufCodecs.STRING_UTF8, Action::arg,
			ByteBufCodecs.VAR_INT, Action::num,
			Action::new);
		@Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
	}

	/** server -> client: the whole view (ledger + rows), gzip'd JSON */
	public record State(byte[] data) implements CustomPacketPayload {
		public static final Type<State> TYPE = new Type<>(McCompat.id("state"));
		public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(
			ByteBufCodecs.BYTE_ARRAY, State::data, State::new);
		@Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
	}

	/** server -> client: a toast, sound or screen flash (small JSON, see {@link Juice}) */
	public record Cue(String json) implements CustomPacketPayload {
		public static final Type<Cue> TYPE = new Type<>(McCompat.id("cue"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Cue> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, Cue::json, Cue::new);
		@Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(SnapChunk.TYPE, SnapChunk.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Action.TYPE, Action.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(State.TYPE, State.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Cue.TYPE, Cue.CODEC);
	}

	/** what a Cue says */
	public static class Juice {
		public String type;   // toast | sound | flash | chat
		public String text;
		public int color = 0xFFFFD86A;
		public String icon;   // item id
		public String sound;  // a name from the client's Sfx table
		public float pitch = 1f, volume = 1f;
		public boolean bad;

		public static Juice toast(String text, int color, String icon) {
			Juice j = new Juice(); j.type = "toast"; j.text = text; j.color = color; j.icon = icon; return j;
		}
		public static Juice sound(String sound, float volume, float pitch) {
			Juice j = new Juice(); j.type = "sound"; j.sound = sound; j.volume = volume; j.pitch = pitch; return j;
		}
		public static Juice flash(boolean bad) { Juice j = new Juice(); j.type = "flash"; j.bad = bad; return j; }
	}
}
