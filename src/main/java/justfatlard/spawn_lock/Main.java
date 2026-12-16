package justfatlard.spawn_lock;

import net.minecraft.commands.arguments.StringArgument;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.commands.suggestions.SuggestionContext;
/**
 * A lock on the spawn.
 *
 * <p>Two uses of one pen. A password at the door, for a server on a public address that runs
 * in offline mode, where a name is a claim and a whitelist is a list of claims: the password
 * is said in chat, so a stock client can say it, and until it is said the newcomer is held at
 * the spawn and can touch nothing. And a jail, for an operator to put somebody in the same pen
 * for a while, or until let out.
 */
public class Main implements ModInitializer {
	public static final String MOD_ID = "spawn-lock-justfatlard";
	public static final Logger LOGGER = LoggerFactory.getLogger("spawn-lock");

	public static SpawnLockConfig config = new SpawnLockConfig();

	/** Joined, and not yet looked at: see the JOIN handler for why the wait. */
	private static final java.util.Set<java.util.UUID> arriving = new java.util.HashSet<>();

	@Override
	public void onInitialize() {
		justfatlard.pandorical.api.PandoricalApi.commandHelp().describe("/login", "Say the server's password to be let in; saying it in chat works too");
		justfatlard.pandorical.api.PandoricalApi.commandHelp().describe("/jail", "For operators: hold a player in the pen, for some minutes or until /unjail");
		justfatlard.pandorical.api.PandoricalApi.commandHelp().describe("/unjail", "For operators: let a jailed player out");
		justfatlard.pandorical.api.PandoricalApi.commandHelp().describe("/spawnlock", "For operators: set or remove the server's password, and let players in by name");
		// Held here means held from everything, including whatever Pandorical would say to
		// somebody on the way in. A penned player is being asked for a password; the list of every
		// mod on the server is neither useful to them yet nor ours to hand out before they answer.
		PandoricalApi.heldWhile(Gate::isWaiting);
		// The lobby, as a realm only its own door crosses, and the pen as the keeper of whoever it holds.
		Lobby.register();
		// The spawn's own ambience: the strands in assets/ go out to Pandorical clients, and the
		// value they listen for is told to whoever stands there.
		PandoricalApi.content().registerModAssets(MOD_ID);
		SpawnAmbience.register();
		PasswordBox.register();
		// A newcomer whose game finished its handshake after they were taken to the door: the box
		// now, since it could not be shown before.
		PandoricalApi.onPlayerReady(player -> {
			if (Gate.isAtDoor(player) && !PasswordBox.isOpen(player)) PasswordBox.show(player);
		});

		config = SpawnLockConfig.load();
		if (config.unreadable()) {
			// Said already, at length, by load; once more where the startup summary is read.
			LOGGER.error("[spawn-lock] config/spawn-lock.json could not be read: the door is shut to everyone until it is fixed");
		} else if (!config.enabled()) {
			LOGGER.warn("No password set: the door is open. Set one in config/spawn-lock.json or with /spawnlock set");
		}

		// Taken in hand a tick after joining, not on the join itself. Fabric's join fires partway
		// through vanilla's own, before the player has been added to the level they logged out in,
		// and a teleport to another dimension from there left them split between the two: moved
		// to the spawn, then added to the old level by the rest of the join. Anybody who logged
		// out anywhere but the overworld came back half in each, and the next teleport failed.
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> arriving.add(handler.getPlayer().getUUID()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			arriving.remove(handler.getPlayer().getUUID());
			Gate.leave(handler.getPlayer());
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!arriving.isEmpty()) {
				for (java.util.UUID id : java.util.List.copyOf(arriving)) {
					arriving.remove(id);
					ServerPlayer player = server.getPlayerList().getPlayer(id);
					if (player != null) greet(player);
				}
			}
			Gate.tick(server, config);
			if (server.getTickCount() % 1200 == 0) config.wipeIfDue(System.currentTimeMillis());
		});

		// What is said at the door is the password, or an attempt at it, and never chat.
		ServerMessageEvents.ALLOW_CHAT_MESSAGE.register((message, sender, params) -> {
			if (!Gate.isAtDoor(sender)) return true;
			Gate.answer(sender, message.signedContent(), config);
			return false;
		});

		// Nothing done at the door counts. And the lobby is operators' ground, like vanilla's spawn
		// protection: only they change a block of it.
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> held(player) || Lobby.guarded(player, level) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseItemCallback.EVENT.register((player, level, hand) -> held(player) || Lobby.guarded(player, level) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> held(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> held(player) || Lobby.guarded(player, level) ? InteractionResult.FAIL : InteractionResult.PASS);
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> held(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> !held(player) && !Lobby.guarded(player, level));
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
			!(entity instanceof ServerPlayer player && Gate.isWaiting(player)));

		CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> {
			dispatcher.register(Commands.literal("jail")
				.requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
				.then(Commands.argument("player", net.minecraft.commands.arguments.EntityArgument.player())
					.executes(context -> jail(context.getSource(),
						net.minecraft.commands.arguments.EntityArgument.getPlayer(context, "player"), -1))
					.then(Commands.argument("minutes", net.minecraft.commands.arguments.IntegerArgument.integer(1))
						.executes(context -> jail(context.getSource(),
							net.minecraft.commands.arguments.EntityArgument.getPlayer(context, "player"),
							System.currentTimeMillis() + 60_000L * net.minecraft.commands.arguments.IntegerArgument.getInteger(context, "minutes"))))));
			dispatcher.register(Commands.literal("unjail")
				.requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
				.then(Commands.argument("player", StringArgument.word())
					// A word and not a player, because the jailed are mostly not online to be one;
					// the suggestions are the jail roll, and whoever is standing in it right now.
					.suggests(SuggestionProviders.serverOnly((server, context, builder) -> {
						java.util.Set<String> names = new java.util.TreeSet<>(config.jails.keySet());
						for (ServerPlayer online : server.getPlayerList().getPlayers()) {
							if (Gate.isWaiting(online) && !Gate.isAtDoor(online)) names.add(online.getGameProfile().name());
						}
						return SuggestionContext.suggest(names, builder);
					}))
					.executes(context -> unjail(context.getSource(), StringArgument.getString(context, "player")))));
			dispatcher.register(Commands.literal("login")
				// With nothing after it, the password box again, for a game that closed it.
				.executes(context -> {
					ServerPlayer player = context.getSource().getPlayerOrException();
					if (!Gate.isAtDoor(player)) {
						context.getSource().sendSuccess(() -> Component.literal("You are already in."), false);
						return 1;
					}
					if (!PasswordBox.canShow(player)) {
						context.getSource().sendFailure(Component.literal("Say /login <password>, or type the password in chat."));
						return 0;
					}
					PasswordBox.show(player);
					return 1;
				})
				.then(Commands.argument("password", StringArgument.greedyString())
					.executes(context -> {
						ServerPlayer player = context.getSource().getPlayerOrException();
						if (!Gate.isWaiting(player)) {
							context.getSource().sendSuccess(() -> Component.literal("You are already in."), false);
							return 1;
						}
						return Gate.answer(player, StringArgument.getString(context, "password"), config) ? 1 : 0;
					})));
			dispatcher.register(Commands.literal("spawnlock")
				.requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
				.then(Commands.literal("set")
					.then(Commands.argument("password", StringArgument.greedyString())
						.executes(context -> {
							config.replaceUnreadable();
							config.password = StringArgument.getString(context, "password").trim();
							config.forgetEveryone();
							context.getSource().sendSuccess(() -> Component.literal("Password set; everyone will be asked again.")
								.withStyle(ChatFormatting.GREEN), true);
							return 1;
						})))
				.then(Commands.literal("forget")
					.executes(context -> {
						config.forgetEveryone();
						context.getSource().sendSuccess(() -> Component.literal("Everyone will be asked again."), true);
						return 1;
					}))
				// For a file edited by hand while the server runs: read it again rather than
				// have the next save overwrite it with what memory held.
				.then(Commands.literal("reload")
					.executes(context -> {
						config = SpawnLockConfig.load();
						Gate.repen(context.getSource().getServer(), config);
						if (config.unreadable()) {
							context.getSource().sendFailure(Component.literal("config/spawn-lock.json still cannot be read; the door stays"
								+ " shut to everyone. The server log says why."));
							return 0;
						}
						int known = config.remembered.size();
						context.getSource().sendSuccess(() -> Component.literal("Reloaded: " + known + " remembered, "
							+ config.jails.size() + " jailed, door " + (config.enabled() ? "closed" : "open")), true);
						return 1;
					}))
				// Let a name in from anywhere, no password: for the household and the friends
				// you would have told the word to anyway.
				.then(Commands.literal("allow")
					.then(Commands.argument("player", StringArgument.word())
						.executes(context -> {
							String name = StringArgument.getString(context, "player");
							config.allow(name, System.currentTimeMillis());
							ServerPlayer waiting = context.getSource().getServer().getPlayerList().getPlayerByName(name);
							if (waiting != null && Gate.isAtDoor(waiting)) {
								Gate.release(waiting, config);
								waiting.sendSystemMessage(Component.literal("Welcome in.").withStyle(ChatFormatting.GREEN));
							}
							context.getSource().sendSuccess(() -> Component.literal(name + " may come in without the password."), true);
							return 1;
						})))
				.then(Commands.literal("disallow")
					.then(Commands.argument("player", StringArgument.word())
						.executes(context -> {
							String name = StringArgument.getString(context, "player");
							boolean known = config.forget(name);
							context.getSource().sendSuccess(() -> Component.literal(known
								? name + " will be asked for the password again." : name + " was not on the list."), true);
							return known ? 1 : 0;
						})))
				.then(Commands.literal("off")
					.executes(context -> {
						config.replaceUnreadable();
						config.password = "";
						config.save();
						context.getSource().sendSuccess(() -> Component.literal("Password removed: the door is open.")
							.withStyle(ChatFormatting.RED), true);
						return 1;
					})));
		});

		if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("pandorical")) MenuPage.register();

		LOGGER.info("[spawn-lock] Loaded ({})", config.unreadable() ? "config unreadable, door shut to everyone"
			: config.enabled() ? "door closed" : "no password set");
	}

	private static int jail(net.minecraft.commands.CommandSourceStack source, ServerPlayer player, long until) {
		if (Gate.isWaiting(player) && !Gate.isAtDoor(player)) {
			source.sendFailure(Component.literal(player.getName().getString() + " is already jailed."));
			return 0;
		}
		config.jails.put(player.getName().getString(), until);
		config.save();
		Gate.release(player, config);
		Gate.jail(player, config, until);
		String term = until < 0 ? "until let out" : "for " + ((until - System.currentTimeMillis() + 59_999L) / 60_000L) + " minute(s)";
		source.sendSuccess(() -> Component.literal("Jailed " + player.getName().getString() + " " + term + "."), true);
		LOGGER.info("[spawn-lock] {} jailed {} {}", source.getTextName(), player.getName().getString(), term);
		return 1;
	}

	private static int unjail(net.minecraft.commands.CommandSourceStack source, String name) {
		boolean known = config.jails.remove(name) != null;
		config.save();
		ServerPlayer player = source.getServer().getPlayerList().getPlayerByName(name);
		boolean freed = player != null && !Gate.isAtDoor(player) && Gate.release(player, config);
		if (freed) player.sendSystemMessage(Component.literal("You have been let out.").withStyle(ChatFormatting.GREEN));
		if (!known && !freed) {
			source.sendFailure(Component.literal(name + " is not jailed."));
			return 0;
		}
		source.sendSuccess(() -> Component.literal("Freed " + name + "."), true);
		return 1;
	}

	private static boolean held(net.minecraft.world.entity.player.Player player) {
		return player instanceof ServerPlayer serverPlayer && Gate.isWaiting(serverPlayer);
	}

	/** What the door makes of somebody who has just come in. */
	private static void greet(ServerPlayer player) {
		if (config.unreadable()) {
			LOGGER.error("[spawn-lock] {} is held at the door with no way in: config/spawn-lock.json could not be read",
				player.getName().getString());
		}
		if (!config.enabled()) {
			if (config.isJailed(player.getName().getString(), System.currentTimeMillis())) {
				Gate.jail(player, config, config.jails.get(player.getName().getString()));
			} else if (Lobby.is(player.level())) {
				// Shown out of the lobby pen mid-wait, and the door has been opened since.
				Gate.sendHome(player, config);
			}
			return;
		}
		long now = System.currentTimeMillis();
		// A sentence outlives a relog.
		if (config.isJailed(player.getName().getString(), now)) {
			Gate.jail(player, config, config.jails.get(player.getName().getString()));
			return;
		}
		if (config.isRemembered(player.getName().getString(), Gate.addressOf(player), now)
				|| Passes.carried(player, config)) {
			// Recognised by address or by pass, the game is handed the pass if it lacks one, so a
			// household known only by its address today is still known when the address moves.
			Passes.hand(player, config);
			// Shown out mid-wait last time and remembered since: they are saved at the door.
			Gate.sendHome(player, config);
			return;
		}
		Gate.arrive(player, config);
	}
}
