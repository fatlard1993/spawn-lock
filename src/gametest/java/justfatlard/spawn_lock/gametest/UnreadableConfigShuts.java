package justfatlard.spawn_lock.gametest;

import java.nio.file.Files;
import java.nio.file.Path;
import justfatlard.spawn_lock.SpawnLockConfig;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;

/**
 * A config file that is there and will not read shuts the door: no password, empty or otherwise,
 * opens it, the file is left as it was with a copy beside it, and nothing saved writes over it.
 * It used to be replaced by a fresh config, which has no password, so the door stood open.
 *
 * <p>Only the file is looked at, so nothing is built in the world. All of it happens inside the one
 * call, on the server thread, so no other test's save can land on the file in the middle; the run's
 * own config is put back after, pass or fail.
 */
public class UnreadableConfigShuts {
	private static final String GARBLED = "{ \"password\": \"swordfish\", \"remembered\": ";

	@GameTest
	public void anUnreadableConfigShutsTheDoor(GameTestHelper helper) throws Exception {
		Path file = FabricLoader.getInstance().getConfigDir().resolve("spawn-lock.json");
		Path bad = file.resolveSibling("spawn-lock.json.bad");
		byte[] before = Files.exists(file) ? Files.readAllBytes(file) : null;
		try {
			Files.createDirectories(file.getParent());
			Files.writeString(file, GARBLED);
			SpawnLockConfig config = SpawnLockConfig.load();
			check(helper, config.unreadable(), "an unreadable file was not noticed");
			check(helper, config.enabled(), "an unreadable file left the door open");
			check(helper, !config.accepts("") && !config.accepts(" ") && !config.accepts("swordfish"), "a word opened a door nobody knows the word for");
			check(helper, Files.readString(file).equals(GARBLED), "the unreadable file was written over");
			check(helper, Files.exists(bad) && Files.readString(bad).equals(GARBLED), "the unreadable file was not copied aside");
			config.remember("Stranger", "127.0.0.1", System.currentTimeMillis());
			check(helper, Files.readString(file).equals(GARBLED), "a save wrote over the unreadable file");

			Files.writeString(file, "");
			check(helper, SpawnLockConfig.load().enabled(), "an empty file left the door open");
			check(helper, Files.readString(file).isEmpty(), "the empty file was written over");
		} finally {
			Files.deleteIfExists(bad);
			if (before != null) Files.write(file, before);
			else Files.deleteIfExists(file);
		}
		helper.succeed();
	}

	private static void check(GameTestHelper helper, boolean ok, String complaint) {
		helper.assertTrue(ok, Component.literal(complaint));
	}
}
