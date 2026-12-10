package justfatlard.spawn_lock.gametest;

import java.nio.charset.StandardCharsets;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.ServerSmoke;
import justfatlard.spawn_lock.Lobby;
import justfatlard.spawn_lock.Main;
import justfatlard.spawn_lock.SpawnAmbience;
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
 * The spawn's ambience: a player standing at the world spawn, or in the lobby, is at the spawn, one
 * past the pen's square or far below it is not; nature is hushed at the spawn and not once they
 * leave it, nor with the ambience off; the setting is on unless turned off; and every strand
 * the mod ships is registered for Pandorical to send its clients, listening for the value the mod tells.
 */
public class SpawnAmbienceHeard {
	private static final String[] STRANDS = {"spawn_air", "spawn_harp", "spawn_chime"};

	@GameTest
	public void theSpawnAndTheLobbyAreTheSpawnAndNowhereElseIs(GameTestHelper helper) {
		ServerPlayer player = ServerSmoke.player(helper, "spawnlock-ambience", GameType.SPECTATOR);
		try {
			MinecraftServer server = helper.getLevel().getServer();
			var spawn = server.overworld().getRespawnData();
			ServerLevel spawnLevel = server.getLevel(spawn.dimension());
			Vec3 middle = Vec3.atBottomCenterOf(spawn.globalPos().pos());
			SpawnLockConfig config = Main.config;
			int reach = Math.max(2, config.penRadius);

			player.teleportTo(spawnLevel, middle.x + reach - 1, middle.y, middle.z, java.util.Set.of(), 0, 0, false);
			check(helper, SpawnAmbience.atSpawn(player, config), "a player inside the pen's square was not at the spawn");
			player.teleportTo(spawnLevel, middle.x + reach + 4, middle.y, middle.z, java.util.Set.of(), 0, 0, false);
			check(helper, !SpawnAmbience.atSpawn(player, config), "a player past the pen's square was at the spawn");
			player.teleportTo(spawnLevel, middle.x, middle.y - 60, middle.z, java.util.Set.of(), 0, 0, false);
			check(helper, !SpawnAmbience.atSpawn(player, config), "a player far below the spawn was at the spawn");

			ServerLevel lobby = server.getLevel(Lobby.KEY);
			check(helper, lobby != null, "the lobby dimension is not loaded");
			PandoricalApi.visits().throughDoor(() -> player.teleportTo(lobby, 40.5, 64, 40.5, java.util.Set.of(), 0, 0, false));
			check(helper, Lobby.is(player.level()) && SpawnAmbience.atSpawn(player, config), "a player in the lobby was not at the spawn");
		} finally {
			ServerSmoke.leave(player);
		}
		helper.succeed();
	}

	@GameTest
	public void natureIsHushedAtTheSpawnAndNotAwayFromIt(GameTestHelper helper) {
		ServerPlayer player = ServerSmoke.player(helper, "spawnlock-hush", GameType.SPECTATOR);
		boolean on = Main.config.spawnAmbience;
		try {
			MinecraftServer server = helper.getLevel().getServer();
			var spawn = server.overworld().getRespawnData();
			ServerLevel spawnLevel = server.getLevel(spawn.dimension());
			Vec3 middle = Vec3.atBottomCenterOf(spawn.globalPos().pos());
			SpawnLockConfig config = Main.config;
			float hush = Math.clamp(config.spawnHush, 0.0F, 1.0F);
			check(helper, new SpawnLockConfig().spawnHush > 0, "the spawn hushes nothing by default");
			config.spawnAmbience = true;

			player.teleportTo(spawnLevel, middle.x, middle.y, middle.z, java.util.Set.of(), 0, 0, false);
			SpawnAmbience.tell(player, config);
			check(helper, SpawnAmbience.lastSent(player, SpawnAmbience.AT_SPAWN) == 1.0F, "a player at the spawn was not told so");
			check(helper, SpawnAmbience.lastSent(player, SpawnAmbience.HUSH) == hush,
				"a player at the spawn was sent a hush of " + SpawnAmbience.lastSent(player, SpawnAmbience.HUSH) + ", not " + hush);

			config.spawnAmbience = false;
			SpawnAmbience.tell(player, config);
			check(helper, SpawnAmbience.lastSent(player, SpawnAmbience.HUSH) == 0.0F, "the spawn stayed hushed with its ambience turned off");
			config.spawnAmbience = true;
			SpawnAmbience.tell(player, config);

			player.teleportTo(spawnLevel, middle.x + Math.max(2, config.penRadius) + 4, middle.y, middle.z, java.util.Set.of(), 0, 0, false);
			SpawnAmbience.tell(player, config);
			check(helper, SpawnAmbience.lastSent(player, SpawnAmbience.AT_SPAWN) == 0.0F, "a player who left the spawn was still told they are there");
			check(helper, SpawnAmbience.lastSent(player, SpawnAmbience.HUSH) == 0.0F, "a player who left the spawn was left hushed");
		} finally {
			Main.config.spawnAmbience = on;
			ServerSmoke.leave(player);
		}
		helper.succeed();
	}

	@GameTest
	public void theAmbienceIsOnByDefaultAndItsStrandsAreSent(GameTestHelper helper) {
		check(helper, new SpawnLockConfig().spawnAmbience, "the spawn's ambience is off by default");
		for (String name : STRANDS) {
			String path = "assets/" + Main.MOD_ID + "/ambience/" + name + ".json";
			var sent = PandoricalApi.content().asset(path);
			check(helper, sent.isPresent(), path + " is not registered for Pandorical to send its clients");
			String json = new String(sent.get(), StandardCharsets.UTF_8);
			check(helper, json.contains("value(\\\"" + SpawnAmbience.AT_SPAWN + "\\\")"), path + " does not listen for " + SpawnAmbience.AT_SPAWN);
			check(helper, json.contains("\"subtitle\""), path + " has no subtitle of its own");
		}
		helper.succeed();
	}

	private static void check(GameTestHelper helper, boolean ok, String complaint) {
		helper.assertTrue(ok, Component.literal(complaint));
	}
}
