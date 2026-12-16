package justfatlard.spawn_lock;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import justfatlard.pandorical.api.Home;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.VisitApi;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Who is held at the spawn, why, and for how long.
 *
 * <p>Two reasons. A newcomer at the door, until they say the password in chat or their time
 * runs out. And a jailed player, until their sentence is served or an operator frees them.
 * Either way they are taken to the pen and kept there, drawn a wall only they can see, unhurt,
 * and unable to break, place, use or hit anything. Released, they go straight back to wherever
 * they were taken from. The pen is at the world spawn, or on the lobby's platform when the config
 * chooses it (see {@link Lobby}).
 */
public final class Gate {
	private Gate() {}

	public enum Reason { DOOR, JAIL }

	/**
	 * @param until epoch millisecond the hold ends on its own; 0 for the door's own clock, -1 for never
	 * @param stopped milliseconds the door's clock has stood still for so far, while the password box was open
	 * @param stoppedSince when the clock last stopped, if it is stopped now; 0 while it runs
	 */
	private record Waiting(Reason reason, ResourceKey<Level> level, Vec3 pen, long since, long until, int wrong,
			long stopped, long stoppedSince) {
		Waiting(Reason reason, ResourceKey<Level> level, Vec3 pen, long since, long until, int wrong) {
			this(reason, level, pen, since, until, wrong, 0, 0);
		}

		Waiting withWrong(int wrong) {
			return new Waiting(reason, level, pen, since, until, wrong, stopped, stoppedSince);
		}

		Waiting at(ResourceKey<Level> level, Vec3 pen) {
			return new Waiting(reason, level, pen, since, until, wrong, stopped, stoppedSince);
		}

		/** How long the clock has stood still, the stretch going on now included, at most {@code cap}. */
		long stoppedFor(long now, long cap) {
			return Math.min(cap, stopped + (stoppedSince > 0 ? now - stoppedSince : 0));
		}
	}

	/** Where the pen is: the level, its middle, and how far from it a held player may go. */
	private record Pen(ServerLevel level, Vec3 middle, double reach) {}

	private static final Map<UUID, Waiting> waiting = new HashMap<>();

	/**
	 * The wall clock the door's time is kept by, epoch milliseconds. A test moves it on rather than
	 * waiting: a game test server runs its ticks as fast as it can, so a second of ticks there is
	 * not a second.
	 */
	public static java.util.function.LongSupplier clock = System::currentTimeMillis;

	public static boolean isWaiting(ServerPlayer player) {
		return waiting.containsKey(player.getUUID());
	}

	public static boolean isAtDoor(ServerPlayer player) {
		Waiting at = waiting.get(player.getUUID());
		return at != null && at.reason() == Reason.DOOR;
	}

	/** A newcomer arrives: their spot written down, taken to the pen, held there, told what to do. */
	public static void arrive(ServerPlayer player, SpawnLockConfig config) {
		hold(player, config, Reason.DOOR, 0);
		// A game with Pandorical gets the box too, the clock standing still while it is open. One
		// whose handshake has not landed yet gets it when it does (see Main).
		PasswordBox.show(player);
		player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket(10, 100, 20));
		player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket(
			Component.literal("Password required").withStyle(ChatFormatting.YELLOW)));
		player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket(
			Component.literal("Open chat (T) and type the password")));
		player.sendSystemMessage(Component.literal("This server needs a password. Open chat with T and type it, or /login <password>.")
			.withStyle(ChatFormatting.YELLOW));
	}

	/** A player is jailed: taken to the pen and kept there until the time, or until freed. */
	public static void jail(ServerPlayer player, SpawnLockConfig config, long until) {
		hold(player, config, Reason.JAIL, until);
		player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket(10, 100, 20));
		player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket(
			Component.literal("Jailed").withStyle(ChatFormatting.RED)));
		player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket(
			Component.literal(until < 0 ? "Until an operator lets you out" : "For " + minutesLeft(until) + " more minute(s)")));
	}

	private static long minutesLeft(long until) {
		return Math.max(1, (until - System.currentTimeMillis() + 59_999L) / 60_000L);
	}

	private static Pen penFor(net.minecraft.server.MinecraftServer server, SpawnLockConfig config) {
		if (Lobby.chosen(config)) {
			ServerLevel lobby = server.getLevel(Lobby.KEY);
			if (lobby != null) return new Pen(lobby, Lobby.ARRIVAL, Lobby.PLATFORM_RADIUS + 0.5);
			Main.LOGGER.error("[spawn-lock] The pen is set to the lobby, but the lobby dimension is not loaded; holding at the spawn");
		}
		var spawn = server.overworld().getRespawnData();
		ServerLevel spawnLevel = server.getLevel(spawn.dimension());
		if (spawnLevel == null) spawnLevel = server.overworld();
		// The pen: as far as they may wander from the spawn. Sixteen by default, vanilla's own
		// spawn protection radius, inside which an ordinary player could not change anything even
		// if this mod let them.
		return new Pen(spawnLevel, Vec3.atBottomCenterOf(spawn.globalPos().pos()), Math.max(2, config.penRadius));
	}

	private static void hold(ServerPlayer player, SpawnLockConfig config, Reason reason, long until) {
		// Whatever visit another mod has them on ends first, its own way, so its things are handed
		// back before the pen, wherever the pen is: our move would otherwise carry them out of it
		// without them, or be refused at a doors-only realm's edge.
		boolean stuck = false;
		if (PandoricalApi.visits().heldBy(player) != null) {
			VisitApi.Result out = PandoricalApi.visits().leave(player, reason == Reason.JAIL ? VisitApi.Reason.OPERATOR : VisitApi.Reason.OUTRANKED);
			if (out != VisitApi.Result.LEFT && out != VisitApi.Result.NOT_HELD) {
				stuck = true;
				Main.LOGGER.warn("[spawn-lock] {} could not be taken out of their visit ({}); held where they stand", player.getName().getString(), out);
			}
		}
		Pen pen = place(player, config, stuck);
		waiting.put(player.getUUID(), new Waiting(reason, pen.level().dimension(), pen.middle(), clock.getAsLong(), until, 0));
		// Unseen at the door, so a stranger learns nothing about who is about; a jailed player
		// is somebody everyone knows, and is left visible to be laughed at.
		player.setInvisible(reason == Reason.DOOR);
		showPen(player, pen.middle(), pen.reach());
	}

	/**
	 * Into the pen, their spot written down first if they are coming from anywhere else.
	 *
	 * @param stuck a visit that would not end holds them: they stay where they stand
	 */
	private static Pen place(ServerPlayer player, SpawnLockConfig config, boolean stuck) {
		Pen pen = penFor(player.level().getServer(), config);
		// Only somebody who is not already in the pen has anywhere to go back to.
		boolean lobby = Lobby.is(pen.level());
		boolean away = player.level() != pen.level() || (lobby
			? Math.abs(player.getX() - pen.middle().x) > pen.reach() || Math.abs(player.getZ() - pen.middle().z) > pen.reach()
			: player.position().distanceToSqr(pen.middle()) > (double) config.penRadius * config.penRadius);
		if (away) {
			if (!hasHome(player, config)) player.setAttached(Lobby.HOME, Home.of(player));
			// A visit we could not end, or a world only its own door leaves, wherever the pen is: stay put.
			stuck |= !Lobby.is(player.level()) && player.level() != pen.level()
				&& PandoricalApi.realms().has(player.level(), justfatlard.pandorical.api.RealmApi.Trait.DOORS_ONLY);
			if (!stuck) {
				if (lobby) Lobby.ensurePlatform(pen.level());
				move(player, pen.level(), pen.middle().x, pen.middle().y, pen.middle().z, player.getYRot(), player.getXRot());
			}
		}
		return pen;
	}

	/** A move of spawn-lock's own: through the lobby's door when it goes in or out of it. */
	private static void move(ServerPlayer player, ServerLevel level, double x, double y, double z, float yaw, float pitch) {
		Runnable trip = () -> player.teleportTo(level, x, y, z, java.util.Set.of(), yaw, pitch, false);
		if (Lobby.is(level) || Lobby.is(player.level())) PandoricalApi.visits().throughDoor(trip);
		else trip.run();
	}

	/**
	 * The pen setting changed: everyone held now is moved to where the pen is, the way back they
	 * already had kept.
	 */
	public static void repen(net.minecraft.server.MinecraftServer server, SpawnLockConfig config) {
		for (ServerPlayer player : java.util.List.copyOf(server.getPlayerList().getPlayers())) {
			Waiting at = waiting.get(player.getUUID());
			if (at == null) continue;
			Pen pen = place(player, config, false);
			waiting.put(player.getUUID(), at.at(pen.level().dimension(), pen.middle()));
			showPen(player, pen.middle(), pen.reach());
		}
	}

	private static boolean hasHome(ServerPlayer player, SpawnLockConfig config) {
		return player.hasAttached(Lobby.HOME) || config.homes.containsKey(player.getName().getString());
	}

	/**
	 * The way back, taken: the record on the player, or the line the config kept for them before
	 * this mod kept it on the player, so an upgrade mid-hold still puts them back where they were.
	 */
	private static @Nullable Home takeHome(ServerPlayer player, SpawnLockConfig config) {
		Home home = player.removeAttached(Lobby.HOME);
		String old = config.homes.remove(player.getName().getString());
		if (old != null) {
			config.save();
			if (home == null) home = parseOldHome(player, old);
		}
		return home;
	}

	private static @Nullable Home parseOldHome(ServerPlayer player, String line) {
		try {
			String[] parts = line.split(",");
			var key = ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
				net.minecraft.resources.Identifier.parse(parts[0]));
			return new Home(key, Double.parseDouble(parts[1]), Double.parseDouble(parts[2]), Double.parseDouble(parts[3]),
				Float.parseFloat(parts[4]), Float.parseFloat(parts[5]));
		} catch (RuntimeException e) {
			Main.LOGGER.warn("Could not read where {} came from ({})", player.getName().getString(), line, e);
			return null;
		}
	}

	/** Let a player out, wherever they were held for; false if they were not held. */
	public static boolean release(ServerPlayer player, SpawnLockConfig config) {
		Waiting at = waiting.remove(player.getUUID());
		if (at == null) return false;
		PasswordBox.forget(player);
		player.setInvisible(false);
		hidePen(player);
		sendHome(player, config);
		hidePen(player);
		return true;
	}

	/**
	 * The pen drawn as a wall: the world border, sent to this one player, sized to the pen. The
	 * client draws it, warns as it is approached and will not walk through it, and nobody else
	 * sees a thing. The real border goes back out when they are let in.
	 */
	private static void showPen(ServerPlayer player, Vec3 pen, double reach) {
		net.minecraft.world.level.border.WorldBorder wall = new net.minecraft.world.level.border.WorldBorder();
		wall.setCenter(pen.x, pen.z);
		wall.setSize(reach * 2.0);
		wall.setWarningBlocks(2);
		player.connection.send(new net.minecraft.network.protocol.game.ClientboundInitializeBorderPacket(wall));
	}

	private static void hidePen(ServerPlayer player) {
		player.connection.send(new net.minecraft.network.protocol.game.ClientboundInitializeBorderPacket(
			player.level().getWorldBorder()));
	}

	/** Back to wherever they were before the door, if they were anywhere else. */
	public static void sendHome(ServerPlayer player, SpawnLockConfig config) {
		Home home = takeHome(player, config);
		ServerLevel level = home == null ? null : player.level().getServer().getLevel(home.dimension());
		if (level != null) {
			try {
				move(player, level, home.x(), home.y(), home.z(), home.yaw(), home.pitch());
			} catch (RuntimeException e) {
				Main.LOGGER.warn("Could not send {} home ({})", player.getName().getString(), home, e);
			}
			return;
		}
		// Nowhere to go back to, and standing in the lobby: out to the world spawn, unless it is an
		// operator, whose ground the lobby is.
		if (Lobby.is(player.level()) && !Lobby.isOperator(player)) {
			ServerLevel spawnLevel = player.level().getServer().getLevel(player.level().getServer().overworld().getRespawnData().dimension());
			if (spawnLevel == null) spawnLevel = player.level().getServer().overworld();
			Vec3 spawn = Vec3.atBottomCenterOf(player.level().getServer().overworld().getRespawnData().globalPos().pos());
			move(player, spawnLevel, spawn.x, spawn.y, spawn.z, player.getYRot(), player.getXRot());
		}
	}

	/** Somebody said something at the door. @return whether the door opened */
	public static boolean answer(ServerPlayer player, String said, SpawnLockConfig config) {
		Waiting at = waiting.get(player.getUUID());
		if (at == null || at.reason() != Reason.DOOR) return true;
		if (config.accepts(said)) {
			admit(player, config);
			return true;
		}
		int wrong = at.wrong() + 1;
		if (wrong >= config.attempts) {
			player.connection.disconnect(Component.literal("Wrong password."));
			return false;
		}
		waiting.put(player.getUUID(), at.withWrong(wrong));
		player.sendSystemMessage(Component.literal(triesLeftLine(player, config)).withStyle(ChatFormatting.RED));
		return false;
	}

	/** "Not it. 2 more tries." for the tries this player has left. */
	public static String triesLeftLine(ServerPlayer player, SpawnLockConfig config) {
		Waiting at = waiting.get(player.getUUID());
		int left = config.attempts - (at == null ? 0 : at.wrong());
		return "Not it. " + left + " more " + (left == 1 ? "try" : "tries") + ".";
	}

	/**
	 * Milliseconds this player has left at the door before they are shown out, the time the clock
	 * stood still for the password box taken off; -1 for anyone not at the door.
	 */
	public static long timeLeft(ServerPlayer player, SpawnLockConfig config) {
		Waiting at = waiting.get(player.getUUID());
		if (at == null || at.reason() != Reason.DOOR) return -1;
		long now = clock.getAsLong();
		return config.timeoutSeconds * 1000L - (now - at.since() - at.stoppedFor(now, typingCap(config)));
	}

	private static long typingCap(SpawnLockConfig config) {
		return Math.max(0, config.typingSeconds) * 1000L;
	}

	private static void admit(ServerPlayer player, SpawnLockConfig config) {
		config.remember(player.getName().getString(), addressOf(player), System.currentTimeMillis());
		Passes.hand(player, config);
		release(player, config);
		player.sendSystemMessage(Component.literal("Welcome in.").withStyle(ChatFormatting.GREEN));
		Main.LOGGER.info("{} gave the password", player.getName().getString());
	}

	public static void leave(ServerPlayer player) {
		waiting.remove(player.getUUID());
		PasswordBox.drop(player);
	}

	/** Every tick: hold everyone at the door where they are, and show out anyone who has waited too long. */
	public static void tick(net.minecraft.server.MinecraftServer server, SpawnLockConfig config) {
		if (waiting.isEmpty()) return;
		long now = clock.getAsLong();
		// Over a copy: a disconnect below removes the player from the live list mid-walk.
		for (ServerPlayer player : java.util.List.copyOf(server.getPlayerList().getPlayers())) {
			Waiting at = waiting.get(player.getUUID());
			if (at == null) continue;
			if (at.reason() == Reason.DOOR) {
				// The clock stands still while the password box is open, so a slow hand on an
				// on-screen keyboard is not shown out mid-word. Only so long in all, though: past the
				// cap it runs with the box open, so a box left open is not a way to wait forever.
				long cap = typingCap(config);
				boolean typing = PasswordBox.isOpen(player) && at.stoppedFor(now, cap) < cap;
				if (typing != (at.stoppedSince() > 0)) {
					at = typing
						? new Waiting(at.reason(), at.level(), at.pen(), at.since(), at.until(), at.wrong(), at.stopped(), now)
						: new Waiting(at.reason(), at.level(), at.pen(), at.since(), at.until(), at.wrong(), at.stoppedFor(now, cap), 0);
					waiting.put(player.getUUID(), at);
				}
				long elapsed = now - at.since() - at.stoppedFor(now, cap);
				if (elapsed > config.timeoutSeconds * 1000L) {
					player.connection.disconnect(Component.literal("No password given."));
					continue;
				}
				if (server.getTickCount() % 20 == 0) {
					long left = config.timeoutSeconds - elapsed / 1000L;
					boolean boxed = PasswordBox.isOpen(player);
					String line = typing ? "Clock stopped while you type: " + left + "s left"
						: boxed ? "Type the password in the box: " + left + "s left"
						: PasswordBox.canShow(player) ? "Press T and type the password, or /login for the box: " + left + "s left"
						: "Press T and type the password: " + left + "s left";
					player.sendOverlayMessage(Component.literal(line).withStyle(ChatFormatting.YELLOW));
					if (boxed) PasswordBox.status(player, typing ? "The clock stops while this is open: " + left + "s left."
						: "The clock is running: " + left + "s left.");
				}
			} else {
				if (at.until() >= 0 && now >= at.until()) {
					config.jails.remove(player.getName().getString());
					config.save();
					release(player, config);
					player.sendSystemMessage(Component.literal("Time served.").withStyle(ChatFormatting.GREEN));
					continue;
				}
				if (server.getTickCount() % 20 == 0) {
					player.sendOverlayMessage(Component.literal(at.until() < 0
						? "Jailed until an operator lets you out"
						: "Jailed: " + minutesLeft(at.until()) + " min left").withStyle(ChatFormatting.RED));
				}
			}
			double reach = Lobby.is(at.level()) ? Lobby.PLATFORM_RADIUS + 0.5 : Math.max(2, config.penRadius);
			if (Lobby.is(at.level())) {
				// Out of the lobby without being let out: respawned somewhere, say. Back in, unless
				// they stand in another mod's world, which only its own way out leaves.
				if (!Lobby.is(player.level())) {
					if (server.getTickCount() % 20 == 0 && PandoricalApi.realms().of(player.level().dimension()) == null) {
						ServerLevel lobby = server.getLevel(Lobby.KEY);
						if (lobby != null) {
							Lobby.ensurePlatform(lobby);
							move(player, lobby, at.pen().x, at.pen().y, at.pen().z, player.getYRot(), player.getXRot());
						}
					}
					continue;
				}
				// Off the platform, through a hole an operator left: back on it.
				if (Lobby.fallen(player)) {
					Lobby.ensurePlatform((ServerLevel) player.level());
					player.teleportTo(at.pen().x, at.pen().y, at.pen().z);
				}
			} else if (!player.level().dimension().equals(at.level()) && PandoricalApi.realms().of(player.level().dimension()) != null) {
				// Held where they stand in another mod's world, whose visit would not end: not walled
				// in, or dragged across it, at the spawn's spot in a world that is not the spawn's.
				continue;
			}
			// The wall, again, once a second: the join sequence and a content sync both hand the
			// client a border of their own after ours, and the last one sent is the one drawn.
			if (server.getTickCount() % 20 == 0) showPen(player, at.pen(), reach);
			// Unhurt is refused in Main; unbothered is here: no burning screen, no air running out.
			if (player.isOnFire()) player.clearFire();
			if (player.getAirSupply() < player.getMaxAirSupply()) player.setAirSupply(player.getMaxAirSupply());
			// Square, like the wall they can see.
			if (Math.abs(player.getX() - at.pen().x) > reach || Math.abs(player.getZ() - at.pen().z) > reach) {
				player.teleportTo(at.pen().x, at.pen().y, at.pen().z);
			}
		}
	}

	public static String addressOf(ServerPlayer player) {
		String raw = player.connection.getRemoteAddress() == null ? "?" : player.connection.getRemoteAddress().toString();
		// "/1.2.3.4:5678" or "/[::1]:5678": the address without the slash and the port.
		int colon = raw.lastIndexOf(':');
		String host = colon > 0 ? raw.substring(0, colon) : raw;
		return host.replace("/", "");
	}
}
