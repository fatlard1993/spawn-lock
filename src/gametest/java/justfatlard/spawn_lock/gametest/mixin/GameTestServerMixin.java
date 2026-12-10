package justfatlard.spawn_lock.gametest.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.serialization.Lifecycle;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.server.WorldLoader;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.WorldDimensions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The test server's world with the data packs' dimensions in it, as a real server's has. Vanilla's
 * test server bakes its world with an empty list of them, so the lobby, a data pack dimension, was
 * never there to be tested; with this the tests use the lobby the mod ships, not a stand-in.
 */
@Mixin(GameTestServer.class)
public class GameTestServerMixin {
	@WrapOperation(method = "*", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/level/levelgen/WorldDimensions;bake(Lnet/minecraft/core/Registry;)Lnet/minecraft/world/level/levelgen/WorldDimensions$Complete;"))
	private static WorldDimensions.Complete spawnLock$withDataPackDimensions(WorldDimensions dimensions, Registry<LevelStem> none,
			Operation<WorldDimensions.Complete> bake, @Local(argsOnly = true) WorldLoader.DataLoadContext context) {
		// Only the mods' own: vanilla's overworld from the data pack would replace the test's flat one.
		Registry<LevelStem> packs = context.datapackDimensions().lookupOrThrow(Registries.LEVEL_STEM);
		MappedRegistry<LevelStem> mods = new MappedRegistry<>(Registries.LEVEL_STEM, Lifecycle.stable());
		for (var entry : packs.entrySet()) {
			if (!entry.getKey().identifier().getNamespace().equals("minecraft")) mods.register(entry.getKey(), entry.getValue(), RegistrationInfo.BUILT_IN);
		}
		return bake.call(dimensions, mods.freeze());
	}
}
