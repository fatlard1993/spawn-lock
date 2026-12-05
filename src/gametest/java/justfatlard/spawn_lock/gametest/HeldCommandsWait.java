package justfatlard.spawn_lock.gametest;

import java.util.Optional;
import justfatlard.pandorical.gametest.ServerSmoke;
import justfatlard.spawn_lock.Gate;
import justfatlard.spawn_lock.Main;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.level.GameType;

/**
 * A command typed at the door is not run, and the same command is once let in: handed to the
 * player's connection as the packet a client sends, so it goes through the handler and onto the
 * server thread the way a player's does, and the hold is checked where the command runs.
 *
 * <p>The player is the test kit's, joined to the server with no client behind it. The packet is
 * handed in on the server thread, where a real one arrives on the network thread; the hand-off to
 * the server thread and the hold being read there are the same either way.
 */
public class HeldCommandsWait {
	private static final String HELD = "spawnlock_ran_held";
	private static final String FREE = "spawnlock_ran_free";

	@GameTest(maxTicks = 100)
	public void aCommandAtTheDoorWaits(GameTestHelper helper) {
		ServerPlayer player = ServerSmoke.player(helper, "spawnlock-door", GameType.SURVIVAL);
		NameAndId name = new NameAndId(player.getGameProfile());
		// An operator, so /tag is a command they may run, and only the door stands in the way. Named
		// at game-master level: a test server's operators default to ALL, which runs nothing.
		helper.getLevel().getServer().getPlayerList().op(name, Optional.of(LevelBasedPermissionSet.GAMEMASTER), Optional.empty());
		Gate.arrive(player, Main.config);

		helper.startSequence()
			.thenIdle(5)
			.thenExecute(() -> type(player, "tag @s add " + HELD))
			.thenIdle(20)
			.thenExecute(() -> {
				boolean ran = player.entityTags().contains(HELD);
				if (ran) done(helper, player, name);
				helper.assertFalse(ran, Component.literal("a command typed at the door was run"));
				Gate.release(player, Main.config);
			})
			.thenIdle(5)
			.thenExecute(() -> type(player, "tag @s add " + FREE))
			.thenIdle(20)
			.thenExecute(() -> {
				boolean ran = player.entityTags().contains(FREE);
				done(helper, player, name);
				helper.assertTrue(ran, Component.literal("a command typed once let in was not run"));
			})
			.thenSucceed();
	}

	/** What a client sends for a command with nothing in it to sign. */
	private static void type(ServerPlayer player, String command) {
		player.connection.handleChatCommand(new ServerboundChatCommandPacket(command));
	}

	/** Out of the operators, out of the pen and off the server, so nothing outlasts the test. */
	private static void done(GameTestHelper helper, ServerPlayer player, NameAndId name) {
		helper.getLevel().getServer().getPlayerList().deop(name);
		Gate.release(player, Main.config);
		ServerSmoke.leave(player);
	}
}
