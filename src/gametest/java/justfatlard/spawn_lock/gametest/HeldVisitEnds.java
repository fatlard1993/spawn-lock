package justfatlard.spawn_lock.gametest;

import java.util.Set;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.VisitApi;
import justfatlard.pandorical.gametest.ServerSmoke;
import justfatlard.spawn_lock.Gate;
import justfatlard.spawn_lock.Main;
import justfatlard.spawn_lock.SpawnLockConfig;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/**
 * With the pen at the spawn, the default, a player held while on a visit to another mod's
 * doors-only world (the stand-in arena) is taken out of it that mod's own way first, an operator's
 * for jail and outranked at the door, and then to the pen; where the keeper will not let them go,
 * they stay where they stand, and are not dragged about inside that world afterwards either.
 */
public class HeldVisitEnds {
	private static final Vec3 IN_ARENA = new Vec3(100.5, 0, 100.5);

	@GameTest
	public void aJailedPlayerIsTakenOutOfTheirVisitAndPenned(GameTestHelper helper) {
		ServerPlayer player = ServerSmoke.player(helper, "spawnlock-arena-jail", GameType.SURVIVAL);
		String pen = Main.config.pen;
		try {
			Main.config.pen = SpawnLockConfig.PEN_SPAWN;
			intoArena(helper, player, true);
			Gate.jail(player, Main.config, -1);
			check(helper, HeldArena.ASKED.get(player.getUUID()) == VisitApi.Reason.OPERATOR,
				"the arena's keeper was not asked to let a jailed player go for an operator: " + HeldArena.ASKED.get(player.getUUID()));
			check(helper, !HeldArena.HOLDING.containsKey(player.getUUID()), "the arena's keeper still holds the jailed player");
			inPen(helper, player, "a jailed player taken out of the arena");
		} finally {
			cleanUp(player, pen);
		}
		helper.succeed();
	}

	@GameTest
	public void aNewcomerIsTakenOutOfTheirVisitOutranked(GameTestHelper helper) {
		ServerPlayer player = ServerSmoke.player(helper, "spawnlock-arena-door", GameType.SURVIVAL);
		String pen = Main.config.pen;
		try {
			Main.config.pen = SpawnLockConfig.PEN_SPAWN;
			intoArena(helper, player, true);
			Gate.arrive(player, Main.config);
			check(helper, HeldArena.ASKED.get(player.getUUID()) == VisitApi.Reason.OUTRANKED,
				"the arena's keeper was not asked to let a newcomer go, outranked: " + HeldArena.ASKED.get(player.getUUID()));
			inPen(helper, player, "a newcomer taken out of the arena");
		} finally {
			cleanUp(player, pen);
		}
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void aVisitThatWillNotEndHoldsThemWhereTheyStand(GameTestHelper helper) {
		ServerPlayer player = ServerSmoke.player(helper, "spawnlock-arena-stuck", GameType.SURVIVAL);
		String pen = Main.config.pen;
		try {
			Main.config.pen = SpawnLockConfig.PEN_SPAWN;
			intoArena(helper, player, false);
			Gate.jail(player, Main.config, -1);
			check(helper, HeldArena.ASKED.get(player.getUUID()) == VisitApi.Reason.OPERATOR,
				"the arena's keeper was never asked to let the jailed player go: " + HeldArena.ASKED.get(player.getUUID()));
			check(helper, Gate.isWaiting(player), "a jailed player whose visit would not end was not held");
			stillInArena(helper, player, "on being jailed");
		} catch (RuntimeException | AssertionError e) {
			cleanUp(player, pen);
			throw e;
		} finally {
			Main.config.pen = pen;
		}
		helper.startSequence()
			.thenIdle(5)
			.thenExecute(() -> stillInArena(helper, player, "five ticks after being jailed"))
			.thenExecute(() -> cleanUp(player, null))
			.thenSucceed();
	}

	private static void intoArena(GameTestHelper helper, ServerPlayer player, boolean lets) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerLevel arena = server.getLevel(HeldArena.ARENA);
		check(helper, arena != null, "the stand-in arena is missing from the test server");
		check(helper, PandoricalApi.realms().has(arena, justfatlard.pandorical.api.RealmApi.Trait.DOORS_ONLY), "the stand-in arena is not doors-only");
		PandoricalApi.visits().throughDoor(() -> player.teleportTo(arena, IN_ARENA.x, IN_ARENA.y, IN_ARENA.z, Set.of(), 0, 0, true));
		check(helper, player.level() == arena, "could not get into the stand-in arena");
		HeldArena.ASKED.remove(player.getUUID());
		HeldArena.HOLDING.put(player.getUUID(), lets);
	}

	private static void inPen(GameTestHelper helper, ServerPlayer player, String who) {
		MinecraftServer server = helper.getLevel().getServer();
		var spawn = server.overworld().getRespawnData();
		Vec3 middle = Vec3.atBottomCenterOf(spawn.globalPos().pos());
		check(helper, player.level().dimension().equals(spawn.dimension()), who + " was not in the pen's world but in " + player.level().dimension().identifier());
		double radius = Math.max(2, Main.config.penRadius);
		check(helper, Math.abs(player.getX() - middle.x) <= radius && Math.abs(player.getZ() - middle.z) <= radius,
			who + " was not in the pen at " + middle + " but at " + player.position());
		check(helper, Gate.isWaiting(player), who + " was not held");
	}

	private static void stillInArena(GameTestHelper helper, ServerPlayer player, String when) {
		check(helper, player.level().dimension().equals(HeldArena.ARENA), "a player whose visit would not end was moved out of the arena " + when
			+ ", to " + player.level().dimension().identifier());
		check(helper, player.position().distanceTo(IN_ARENA) < 1e-6, "a player whose visit would not end was moved inside the arena " + when
			+ ", to " + player.position());
	}

	private static void cleanUp(ServerPlayer player, String pen) {
		HeldArena.HOLDING.remove(player.getUUID());
		HeldArena.ASKED.remove(player.getUUID());
		Gate.release(player, Main.config);
		if (pen != null) Main.config.pen = pen;
		ServerSmoke.leave(player);
	}

	private static void check(GameTestHelper helper, boolean ok, String complaint) {
		helper.assertTrue(ok, Component.literal(complaint));
	}
}
