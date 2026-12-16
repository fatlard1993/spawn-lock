package justfatlard.spawn_lock.gametest;

import java.util.HashSet;
import java.util.Map;
import justfatlard.pandorical.api.Capabilities;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.ServerSmoke;
import justfatlard.pandorical.protocol.ScreenActionC2S;
import justfatlard.spawn_lock.Gate;
import justfatlard.spawn_lock.Main;
import justfatlard.spawn_lock.PasswordBox;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

/**
 * The door's clock stands still while the password box is open, runs again once it is closed, and
 * runs with it open once the box has had its time, so a box left open is no way to wait forever.
 *
 * <p>The player is the test kit's, with the capabilities a Pandorical client would hand over in its
 * handshake given to it by hand, so the door opens the box for it as it would for a real one. What
 * the client would send back, the box closed, is handed to Pandorical's own action handler as the
 * packet's contents, on the server thread where the real one is run.
 *
 * <p>A game test server runs its ticks as fast as it can, so time is moved on rather than waited
 * for: the door's clock is the wall clock plus however far the test has moved it, and only ever
 * forward, so another test's door or jail running beside this one sees time pass a little quicker
 * and nothing worse. The checks allow half a second either way for the real time a tick takes.
 */
public class TypingStopsTheClock {
	private static final long SLACK = 500;

	private int typingBefore;
	/** How far the test has moved the door's clock on. */
	private long ahead;

	@GameTest(maxTicks = 100)
	public void theClockStopsWhileTheBoxIsOpen(GameTestHelper helper) {
		if (!ServerSmoke.full()) {
			helper.succeed();
			return;
		}
		typingBefore = Main.config.typingSeconds;
		Gate.clock = () -> System.currentTimeMillis() + ahead;
		ServerPlayer player = ServerSmoke.player(helper, "spawnlock-typist", GameType.SURVIVAL);
		PandoricalApi.registerPlayerCapabilities(player.getUUID(), new HashSet<>(Capabilities.CLIENT));
		Gate.arrive(player, Main.config);
		long full = Main.config.timeoutSeconds * 1000L;
		long[] mark = new long[1];

		helper.startSequence()
			.thenExecute(() -> check(helper, player, PasswordBox.isOpen(player), "a game with Pandorical was not shown the password box at the door"))
			// The door sees the box open, and three seconds go by: none of them come off.
			.thenIdle(1)
			.thenExecute(() -> ahead += 3000)
			.thenIdle(1)
			.thenExecute(() -> {
				long left = Gate.timeLeft(player, Main.config);
				check(helper, player, left >= full - SLACK, "the clock ran while the password box was open: " + left + "ms left of " + full);
				// The client closes the box, as Escape does.
				PandoricalApi.screensImpl().handleAction(player,
					new ScreenActionC2S(PasswordBox.screenId(player), "_screen", "close", Map.of()));
				check(helper, player, !PasswordBox.isOpen(player), "the box was still counted open after it was closed");
			})
			// The door sees it closed, and two seconds go by: they come off.
			.thenIdle(1)
			.thenExecute(() -> {
				mark[0] = Gate.timeLeft(player, Main.config);
				ahead += 2000;
			})
			.thenIdle(1)
			.thenExecute(() -> {
				long left = Gate.timeLeft(player, Main.config);
				check(helper, player, Math.abs((mark[0] - left) - 2000) <= SLACK, "the clock did not run with the box closed: "
					+ (mark[0] - left) + "ms came off in 2000ms");
				// The box again, with one second of stopping left to give: three were spent already.
				Main.config.typingSeconds = 4;
				PasswordBox.show(player);
			})
			// The door sees it open, and three seconds go by: one stands still, two come off.
			.thenIdle(1)
			.thenExecute(() -> {
				mark[0] = Gate.timeLeft(player, Main.config);
				ahead += 1000;
			})
			.thenIdle(1)
			.thenExecute(() -> ahead += 2000)
			.thenIdle(1)
			.thenExecute(() -> {
				long left = Gate.timeLeft(player, Main.config);
				check(helper, player, PasswordBox.isOpen(player), "the box closed on its own");
				check(helper, player, Math.abs((mark[0] - left) - 2000) <= SLACK, "the clock did not run again once the box had had its time: "
					+ (mark[0] - left) + "ms came off in 3000ms with 1000ms of stopping left to give");
				done(player);
			})
			.thenSucceed();
	}

	private void check(GameTestHelper helper, ServerPlayer player, boolean ok, String complaint) {
		if (!ok) done(player);
		helper.assertTrue(ok, Component.literal(complaint));
	}

	/** Out of the pen and off the server, the config as it was, so nothing outlasts the test. */
	private void done(ServerPlayer player) {
		Main.config.typingSeconds = typingBefore;
		Gate.clock = System::currentTimeMillis;
		Gate.release(player, Main.config);
		ServerSmoke.leave(player);
	}
}
