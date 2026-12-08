package justfatlard.spawn_lock.gametest;

import justfatlard.pandorical.gametest.ServerSmoke;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;

import net.minecraft.commands.ParseContext;
/**
 * The mod loads on a server, its entrypoint runs, its mixin binds, and its commands are there.
 *
 * <p>A server test because the mod is server-only: a client gametest never loaded it at all, and
 * its tests passed with it absent.
 */
public class SmokeTest {

	@GameTest
	public void loadsAndRegistersItsCommands(GameTestHelper helper) {
		ServerSmoke.loaded(helper, "spawn-lock-justfatlard");
		var server = helper.getLevel().getServer();
		for (String command : new String[] {"login", "spawnlock", "jail", "unjail"}) {
			helper.assertTrue(!server.getCommands().parseBox().parse(command, ParseContext.of(server.createCommandSourceStack())).isEmpty(), Component.literal("the /" + command + " command was not registered"));
		}
		helper.succeed();
	}
}
