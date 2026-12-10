package justfatlard.spawn_lock;

import java.util.Set;
import justfatlard.pandorical.api.Home;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RealmApi;
import justfatlard.pandorical.api.VisitApi;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The lobby: a void dimension with a small platform at its middle, where the pen is when the
 * config says {@code "pen": "lobby"}.
 *
 * <p>A Pandorical realm, sealed and doors-only: no teleport crosses its edge but spawn-lock's own,
 * made through {@link VisitApi#throughDoor}, and an operator's. It holds nothing of the player's,
 * because the pen never took anything. The platform is seven blocks square, laid where it is
 * missing whenever somebody is sent there, and the whole lobby is operators' ground, like vanilla's
 * spawn protection: they may build on it, nobody else changes a block.
 */
public final class Lobby {
	private Lobby() {}

	public static final ResourceKey<Level> KEY = ResourceKey.create(Registries.DIMENSION,
		Identifier.fromNamespaceAndPath(Main.MOD_ID, "lobby"));
	public static final Identifier REALM = Identifier.fromNamespaceAndPath(Main.MOD_ID, "lobby");
	public static final Identifier KEEPER = Identifier.fromNamespaceAndPath(Main.MOD_ID, "pen");

	/** Where the held stand: on the middle of the platform. */
	public static final Vec3 ARRIVAL = new Vec3(0.5, 64, 0.5);
	/** Blocks from the middle to the platform's edge; the wall drawn around a held player is the platform's own edge. */
	public static final int PLATFORM_RADIUS = 3;
	private static final int FLOOR_Y = 63;

	/**
	 * Where a held player is put back from: the way back, as Pandorical's shared record. Kept on the
	 * player, so it is saved with them and a player shown out mid-hold is put back on their next visit.
	 */
	public static final AttachmentType<Home> HOME = AttachmentRegistry.<Home>builder()
		.persistent(Home.CODEC)
		.copyOnDeath()
		.buildAndRegister(Identifier.fromNamespaceAndPath(Main.MOD_ID, "home"));

	static void register() {
		PandoricalApi.realms().register(RealmApi.Realm.covering(REALM, Component.literal("The lobby"), Set.of(KEY),
			RealmApi.Trait.SEALED, RealmApi.Trait.DOORS_ONLY));
		PandoricalApi.visits().register(new Keeper());
	}

	public static boolean is(Level level) {
		return level != null && level.dimension().equals(KEY);
	}

	public static boolean is(ResourceKey<Level> dimension) {
		return KEY.equals(dimension);
	}

	/** The pen is in the lobby by the config. */
	public static boolean chosen(SpawnLockConfig config) {
		return SpawnLockConfig.PEN_LOBBY.equals(config.pen);
	}

	public static boolean isOperator(Player player) {
		return player instanceof ServerPlayer server && server.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
	}

	/** In the lobby, and not an operator: no block of it is theirs to change. */
	public static boolean guarded(Player player, Level level) {
		return is(level) && !isOperator(player);
	}

	/**
	 * The platform, where it is missing. Only the air in its square is filled, so what an operator
	 * built on it stays; and only when the block under the arrival spot is gone, so a platform an
	 * operator has reshaped is left alone as long as there is somewhere to stand.
	 */
	public static void ensurePlatform(ServerLevel lobby) {
		if (!lobby.getBlockState(BlockPos.containing(ARRIVAL).below()).isAir()) return;
		for (int x = -PLATFORM_RADIUS; x <= PLATFORM_RADIUS; x++) {
			for (int z = -PLATFORM_RADIUS; z <= PLATFORM_RADIUS; z++) {
				BlockPos pos = new BlockPos(x, FLOOR_Y, z);
				if (lobby.getBlockState(pos).isAir()) lobby.setBlockAndUpdate(pos, Blocks.SMOOTH_STONE.defaultBlockState());
			}
		}
	}

	/** Below the platform: fallen off it, through a hole an operator left. */
	public static boolean fallen(ServerPlayer player) {
		return player.getY() < FLOOR_Y - 4;
	}

	/** The pen to the rest of the suite: who it holds, and that nothing takes them out but an operator. */
	private static final class Keeper implements VisitApi.Keeper {
		@Override
		public Identifier id() {
			return KEEPER;
		}

		@Override
		public boolean holds(ServerPlayer player) {
			return Gate.isWaiting(player);
		}

		/**
		 * Nothing pulls a held player out, lessons and dreams included: a newcomer has not said the
		 * password, and a jailed player is serving a sentence. Only an operator's word lets them out.
		 */
		@Override
		public boolean leave(ServerPlayer player, VisitApi.Reason why) {
			if (why != VisitApi.Reason.OPERATOR) return false;
			String name = player.getName().getString();
			if (!Gate.isAtDoor(player) && Main.config.jails.remove(name) != null) Main.config.save();
			return Gate.release(player, Main.config);
		}

		/** An operator, not held, goes in and out of the lobby as they like: it is theirs to build. */
		@Override
		public boolean mayCross(ServerPlayer player, ServerLevel to) {
			return !Gate.isWaiting(player) && isOperator(player) && (is(to) || is(player.level()));
		}

		@Override
		public @Nullable Component refuseTeleport(ServerPlayer player, ServerLevel to, Vec3 at) {
			if (!Gate.isWaiting(player)) return null;
			String name = player.getGameProfile().name();
			return Component.literal(Gate.isAtDoor(player)
				? name + " is held at the door until they say the password."
				: name + " is in jail. /unjail " + name + " lets them out.");
		}
	}
}
