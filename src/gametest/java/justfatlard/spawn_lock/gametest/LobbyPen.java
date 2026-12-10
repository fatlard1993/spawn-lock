package justfatlard.spawn_lock.gametest;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.VisitApi;
import justfatlard.pandorical.gametest.ServerSmoke;
import justfatlard.spawn_lock.Gate;
import justfatlard.spawn_lock.Lobby;
import justfatlard.spawn_lock.Main;
import justfatlard.spawn_lock.SpawnLockConfig;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/**
 * The pen in the lobby: a newcomer is taken to the lobby's platform and, once the password is said,
 * back exactly where they stood; a jailed player is in the lobby; no teleport takes a held player
 * out of it; and nothing but an operator pulls a held player out of the pen, in either place.
 *
 * <p>Each test does all of its work inside one call, on the server thread, with the pen setting and
 * the password put back before it returns, so no other test running alongside ever sees them.
 */
public class LobbyPen {
	private static final String WORD = "lobbytest";

	@GameTest
	public void aNewcomerWaitsInTheLobbyAndGoesBackWhereTheyWere(GameTestHelper helper) {
		ServerPlayer player = ServerSmoke.player(helper, "spawnlock-lobby", GameType.SURVIVAL);
		String pen = Main.config.pen;
		String password = Main.config.password;
		try {
			Main.config.pen = SpawnLockConfig.PEN_LOBBY;
			Main.config.password = WORD;
			var from = player.level().dimension();
			Vec3 at = player.position();
			float yaw = player.getYRot();

			Gate.arrive(player, Main.config);
			check(helper, Lobby.is(player.level()), "a newcomer was not taken to the lobby but left in " + player.level().dimension().identifier());
			check(helper, player.position().distanceTo(Lobby.ARRIVAL) < 0.01, "a newcomer was not put on the lobby's platform: " + player.position());
			check(helper, !player.level().getBlockState(BlockPos.containing(Lobby.ARRIVAL).below()).isAir(), "there is no platform under the lobby's arrival spot");

			check(helper, Gate.answer(player, WORD, Main.config), "the password did not open the door");
			check(helper, !Gate.isWaiting(player), "the newcomer was still held after the password");
			check(helper, player.level().dimension().equals(from), "the newcomer was not sent back to " + from.identifier()
				+ " but left in " + player.level().dimension().identifier());
			check(helper, player.position().distanceTo(at) < 1e-6 && player.getYRot() == yaw,
				"the newcomer was not put back exactly where they stood: " + player.position() + " not " + at);
		} finally {
			Gate.release(player, Main.config);
			Main.config.pen = pen;
			Main.config.password = password;
			Main.config.forget(player.getName().getString());
			ServerSmoke.leave(player);
		}
		helper.succeed();
	}

	@GameTest
	public void aJailedPlayerIsInTheLobby(GameTestHelper helper) {
		ServerPlayer player = ServerSmoke.player(helper, "spawnlock-jailed", GameType.SURVIVAL);
		String pen = Main.config.pen;
		try {
			Main.config.pen = SpawnLockConfig.PEN_LOBBY;
			var from = player.level().dimension();
			Gate.jail(player, Main.config, -1);
			check(helper, Lobby.is(player.level()), "a jailed player was not in the lobby but in " + player.level().dimension().identifier());
			Gate.release(player, Main.config);
			check(helper, player.level().dimension().equals(from), "a freed player was not sent back out of the lobby");
		} finally {
			Gate.release(player, Main.config);
			Main.config.pen = pen;
			ServerSmoke.leave(player);
		}
		helper.succeed();
	}

	@GameTest
	public void aTeleportOutOfTheLobbyIsRefused(GameTestHelper helper) {
		ServerPlayer player = ServerSmoke.player(helper, "spawnlock-tp", GameType.SURVIVAL);
		String pen = Main.config.pen;
		String password = Main.config.password;
		try {
			Main.config.pen = SpawnLockConfig.PEN_LOBBY;
			Main.config.password = WORD;
			Gate.arrive(player, Main.config);
			check(helper, Lobby.is(player.level()), "a newcomer was not taken to the lobby");
			MinecraftServer server = helper.getLevel().getServer();
			server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),
				"execute in minecraft:overworld run tp " + player.getGameProfile().name() + " 0 100 0");
			check(helper, Lobby.is(player.level()), "/tp took a held player out of the lobby");
			check(helper, Gate.isWaiting(player), "a held player stopped being held after a /tp");
		} finally {
			Gate.release(player, Main.config);
			Main.config.pen = pen;
			Main.config.password = password;
			ServerSmoke.leave(player);
		}
		helper.succeed();
	}

	@GameTest
	public void nothingButAnOperatorPullsAHeldPlayerOut(GameTestHelper helper) {
		ServerPlayer player = ServerSmoke.player(helper, "spawnlock-pulled", GameType.SURVIVAL);
		String password = Main.config.password;
		try {
			Main.config.password = WORD;
			// The default pen, at the spawn: the pen is a keeper wherever it is.
			Gate.arrive(player, Main.config);
			VisitApi.Result outranked = PandoricalApi.visits().leave(player, VisitApi.Reason.OUTRANKED);
			check(helper, outranked == VisitApi.Result.REFUSED, "a held player asked out for lessons came back " + outranked + ", not REFUSED");
			check(helper, Gate.isWaiting(player), "a held player was let out by a keeper's leave");
			VisitApi.Result operator = PandoricalApi.visits().leave(player, VisitApi.Reason.OPERATOR);
			check(helper, operator == VisitApi.Result.LEFT && !Gate.isWaiting(player), "an operator's leave did not let a held player out: " + operator);
		} finally {
			Gate.release(player, Main.config);
			Main.config.password = password;
			ServerSmoke.leave(player);
		}
		helper.succeed();
	}

	private static void check(GameTestHelper helper, boolean ok, String complaint) {
		helper.assertTrue(ok, Component.literal(complaint));
	}
}
