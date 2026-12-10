package justfatlard.spawn_lock;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * The spawn, heard as a calm place: whoever stands in it is told so by their richer ambience
 * ({@code spawn-lock-justfatlard:at_spawn}, 1 there and 0 elsewhere), and the strands this mod ships
 * in {@code assets/spawn-lock-justfatlard/ambience/} listen for it: a low, soft air beneath
 * everything, and now and then a few quiet notes of a harp or a chime.
 *
 * <p>The spawn is the pen's ground, held or not: the square of {@code penRadius} around the world
 * spawn, and the whole of the lobby. Told only when it changes, once a second, and again after a
 * player's handshake, since anything sent before it is dropped. {@code spawnAmbience: false} in the
 * config turns it off.
 *
 * <p>Nature is hushed there too, birds and insects quieter, by {@code spawnHush} (0.6 unless set):
 * sent as {@code spawn-lock|hush}, one source of hush among others, not {@code pandorical:hush},
 * which a village's standing also sets and the spawn would talk over.
 */
public final class SpawnAmbience {
	private SpawnAmbience() {}

	public static final String AT_SPAWN = Main.MOD_ID + ":at_spawn";
	/** Blocks above or below the spawn still counted as standing in it: not the mine under it. */
	private static final double HEIGHT = 32.0;

	/**
	 * How hushed nature is around a player standing at the spawn, as one source among several:
	 * Pandorical takes the strongest {@code <source>|hush} it has been sent, so a village that shuns
	 * the player and the spawn both have their say without talking over each other.
	 */
	public static final String HUSH = "spawn-lock|hush";

	/** What each player was last told, by name. Absent is 0, which is also what a client starts with. */
	private static final Map<UUID, Map<String, Float>> told = new HashMap<>();

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 20 == 0) tellEveryone(server, Main.config);
		});
		PandoricalApi.onPlayerReady(player -> told.remove(player.getUUID()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> told.remove(handler.getPlayer().getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> told.clear());
	}

	private static void tellEveryone(MinecraftServer server, SpawnLockConfig config) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) tell(player, config);
	}

	/** Tell one player whether they stand at the spawn, and how hushed it is there, as far as either has changed. */
	public static void tell(ServerPlayer player, SpawnLockConfig config) {
		boolean there = config.spawnAmbience && atSpawn(player, config);
		send(player, AT_SPAWN, there ? 1.0F : 0.0F);
		send(player, HUSH, there && !Float.isNaN(config.spawnHush) ? Math.clamp(config.spawnHush, 0.0F, 1.0F) : 0.0F);
	}

	private static void send(ServerPlayer player, String name, float value) {
		Float was = told.computeIfAbsent(player.getUUID(), id -> new HashMap<>()).put(name, value);
		if ((was == null ? 0.0F : was) == value) return;
		PandoricalApi.setAmbience(player, name, value);
	}

	/** What this player was last sent under this name, 0 if nothing: for the tests. */
	public static float lastSent(ServerPlayer player, String name) {
		Map<String, Float> values = told.get(player.getUUID());
		Float value = values == null ? null : values.get(name);
		return value == null ? 0.0F : value;
	}

	/** Whether a player stands on the pen's ground: anywhere in the lobby, or the square around the world spawn. */
	public static boolean atSpawn(ServerPlayer player, SpawnLockConfig config) {
		if (Lobby.is(player.level())) return true;
		MinecraftServer server = player.level().getServer();
		var spawn = server.overworld().getRespawnData();
		if (!player.level().dimension().equals(spawn.dimension())) return false;
		Vec3 middle = Vec3.atBottomCenterOf(spawn.globalPos().pos());
		double reach = Math.max(2, config.penRadius);
		return Math.abs(player.getX() - middle.x) <= reach
			&& Math.abs(player.getZ() - middle.z) <= reach
			&& Math.abs(player.getY() - middle.y) <= HEIGHT;
	}
}
