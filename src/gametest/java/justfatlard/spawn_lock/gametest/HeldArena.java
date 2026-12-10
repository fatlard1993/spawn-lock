package justfatlard.spawn_lock.gametest;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RealmApi;
import justfatlard.pandorical.api.VisitApi;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * What PvP Dimensions registers for its arenas, stood in for: the test data pack's world told to
 * Pandorical as a doors-only realm that holds a player's things, and a keeper for visits there that
 * a test holds a player on, lets go or refuses, and hears the reason it was asked for.
 */
public final class HeldArena implements ModInitializer {
	static final ResourceKey<Level> ARENA = ResourceKey.create(Registries.DIMENSION,
		Identifier.fromNamespaceAndPath("spawn-lock-gametest", "arena"));

	/** Who the stand-in keeper holds, and whether it lets them go when asked. */
	static final Map<UUID, Boolean> HOLDING = new ConcurrentHashMap<>();
	/** Why each player's keeper was asked to let them go, the last time it was. */
	static final Map<UUID, VisitApi.Reason> ASKED = new ConcurrentHashMap<>();
	/** Where the keeper's own way out sets a player down: in the overworld, well away from the spawn. */
	static final Vec3 OUT = new Vec3(200.5, 0, 200.5);

	@Override
	public void onInitialize() {
		PandoricalApi.visits().register(new VisitApi.Keeper() {
			@Override
			public Identifier id() {
				return Identifier.fromNamespaceAndPath("spawn-lock-gametest", "arena");
			}

			@Override
			public boolean holds(ServerPlayer player) {
				return HOLDING.containsKey(player.getUUID());
			}

			/** Out its own way, through its door to the overworld, or not at all. */
			@Override
			public boolean leave(ServerPlayer player, VisitApi.Reason why) {
				ASKED.put(player.getUUID(), why);
				if (!HOLDING.getOrDefault(player.getUUID(), false)) return false;
				ServerLevel overworld = player.level().getServer().overworld();
				PandoricalApi.visits().throughDoor(() -> player.teleportTo(overworld, OUT.x, OUT.y, OUT.z, Set.of(), 0, 0, true));
				HOLDING.remove(player.getUUID());
				return true;
			}
		});
		PandoricalApi.realms().register(RealmApi.Realm.covering(Identifier.fromNamespaceAndPath("spawn-lock-gametest", "arena"),
			Component.literal("a held test arena"), Set.of(ARENA), RealmApi.Trait.DOORS_ONLY, RealmApi.Trait.HOLDS_PACK));
	}
}
