package justfatlard.spawn_lock;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;

/**
 * The password and the people who have already said it.
 *
 * <p>One file, {@code config/spawn-lock.json}, written by hand or by {@code /spawnlock
 * set}. An empty password turns the door off, loudly, so a server that forgot to set one does
 * not quietly stand open. A file that is there and will not read shuts the door instead. Remembered logins are name and address together: in offline mode a
 * name is a claim anyone can make, and the address is what makes it the same person coming
 * back rather than the same name. Anyone remembered walks straight in, for good by default;
 * a server that wants the word said again now and then sets how often the memory is wiped.
 */
public final class SpawnLockConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("spawn-lock.json");
	/** The name this mod had before it learned to jail; read once if the new file is not there. */
	private static final Path OLD_FILE = FabricLoader.getInstance().getConfigDir().resolve("server-password.json");

	public String password = "";
	/** Seconds a newcomer has to say it before being shown out. */
	public int timeoutSeconds = 90;
	/**
	 * Seconds in all the clock may stand still while a newcomer has the password box open, on top
	 * of {@link #timeoutSeconds}; past that it runs with the box open. 0 never stops it.
	 */
	public int typingSeconds = 300;
	/** Wrong answers before being shown out. */
	public int attempts = 3;
	public static final String PEN_SPAWN = "spawn";
	public static final String PEN_LOBBY = "lobby";
	/**
	 * Where the pen is: {@code "spawn"}, the world spawn, or {@code "lobby"}, the platform in the
	 * lobby dimension. Anything else is the spawn.
	 */
	public String pen = PEN_SPAWN;
	/** How far, in blocks, a newcomer may wander from where they arrived while at the door, in the spawn pen. */
	public int penRadius = 16;
	/**
	 * Whether players with Pandorical's richer ambience hear the spawn as a calm place while they
	 * stand in it, the pen's ground at the spawn or anywhere in the lobby: a low, soft air, and now
	 * and then a few quiet notes. See {@link SpawnAmbience}.
	 */
	public boolean spawnAmbience = true;
	/**
	 * How hushed nature is at the spawn while the ambience is on, from 0 (birds and insects as
	 * anywhere) to 1 (still). Values outside are held to that range.
	 */
	public float spawnHush = 0.6F;
	/** Days between wipes of the memory, so everyone is asked again; 0 never wipes it. */
	public int clearEveryDays = 0;
	/** When the memory was last wiped, epoch milliseconds. */
	public long lastCleared = 0;
	/** "name@address" to the epoch millisecond they were let in. */
	public Map<String, Long> remembered = new HashMap<>();
	/**
	 * Name to the pass their game carries: handed over when they are let in, and what lets them
	 * back in when their address has changed. An address alone forgot a whole household every
	 * time a satellite link handed it a new one, which it does every few days.
	 */
	public Map<String, String> passes = new HashMap<>();
	/**
	 * Where each player standing at the door came from: dimension, x, y, z, yaw, pitch. The way
	 * back is kept on the player now ({@link Lobby#HOME}); this is only read, and emptied, for
	 * players who were held when the server last ran an older spawn-lock, so they still go back
	 * where they came from.
	 */
	public Map<String, String> homes = new HashMap<>();
	/** Jailed players by name: the epoch millisecond they are freed, or -1 for until an operator says so. */
	public Map<String, Long> jails = new HashMap<>();

	/**
	 * The file is there and could not be read. The door then stays shut with no word that opens
	 * it, and nothing is written over the file, until it reads again or an operator sets a new
	 * password or turns the door off. Never saved: transient.
	 */
	private transient boolean unreadable;

	public static SpawnLockConfig load() {
		// "Not known to be missing" rather than "known to be there": a file the server may not
		// look at is a file that is there, and reading it is what finds out it cannot be read.
		Path source = !Files.notExists(FILE) ? FILE : Files.exists(OLD_FILE) ? OLD_FILE : null;
		if (source == null) {
			SpawnLockConfig fresh = new SpawnLockConfig();
			fresh.save();
			return fresh;
		}
		try {
			SpawnLockConfig read = GSON.fromJson(Files.readString(source), SpawnLockConfig.class);
			// An empty file reads as null: a write cut short, or a file emptied by hand. Either
			// way the password it held is not known, which is not the same as there being none.
			if (read == null) throw new IOException("it is empty");
			if (read.remembered == null) read.remembered = new HashMap<>();
			if (read.passes == null) read.passes = new HashMap<>();
			if (read.homes == null) read.homes = new HashMap<>();
			if (read.jails == null) read.jails = new HashMap<>();
			if (read.pen == null) read.pen = PEN_SPAWN;
			if (source == OLD_FILE) read.save();
			return read;
		} catch (IOException | RuntimeException e) {
			return unreadable(source, e);
		}
	}

	/**
	 * A file that will not read. It used to be followed by a fresh config saved over it, which has
	 * no password, so a typo in the file opened the door to everyone and forgot who had been let
	 * in. Now it is copied aside to {@code .bad}, left where it is, and the door shuts.
	 */
	private static SpawnLockConfig unreadable(Path source, Exception why) {
		Path aside = source.resolveSibling(source.getFileName() + ".bad");
		try {
			Files.copy(source, aside, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException | RuntimeException e) {
			Main.LOGGER.error("[spawn-lock] Could not copy {} aside to {}: {}", source, aside, e.toString());
		}
		Main.LOGGER.error("[spawn-lock] {} could not be read ({}). The door is SHUT and no password opens it: everyone is held"
			+ " at the spawn until the file is fixed and /spawnlock reload is run from the console, or a new password is set"
			+ " with /spawnlock set. Nothing will be written over the file until then; a copy is at {}", source, why.toString(), aside);
		SpawnLockConfig shut = new SpawnLockConfig();
		shut.unreadable = true;
		return shut;
	}

	/** Whether the file could not be read, and the door is shut until it is put right. */
	public boolean unreadable() {
		return unreadable;
	}

	/**
	 * An operator has chosen what the door is now, by setting a password or turning it off: the
	 * unreadable file may be written over, its copy aside kept.
	 */
	public void replaceUnreadable() {
		if (!unreadable) return;
		unreadable = false;
		Main.LOGGER.warn("[spawn-lock] {} is being written over by an operator's choice; what it held is in {}.bad", FILE, FILE.getFileName());
	}

	public void save() {
		if (unreadable) {
			Main.LOGGER.error("[spawn-lock] Not saving: {} could not be read, and saving would write over it. Fix it and /spawnlock reload", FILE);
			return;
		}
		try {
			Files.createDirectories(FILE.getParent());
			// Written beside it and moved over it whole: a write cut short in place leaves an empty
			// file, which reads as no file, and the fresh config saved over it opens the door.
			Path tmp = FILE.resolveSibling(FILE.getFileName() + ".tmp");
			Files.writeString(tmp, GSON.toJson(this));
			Files.move(tmp, FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException e) {
			Main.LOGGER.warn("Could not write {}: {}", FILE, e.getMessage());
		}
	}

	/** Whether the door is shut: a password is set, or the file could not be read. */
	public boolean enabled() {
		return unreadable || password != null && !password.isEmpty();
	}

	/** Whether this is the password. Never, while the file cannot be read: nobody knows the word. */
	public boolean accepts(String said) {
		return !unreadable && password != null && !password.isEmpty() && said.trim().equals(password);
	}

	/** Whether this name is jailed right now; a served sentence is forgotten on the way. */
	public boolean isJailed(String name, long now) {
		Long until = jails.get(name);
		if (until == null) return false;
		if (until >= 0 && until <= now) {
			jails.remove(name);
			save();
			return false;
		}
		return true;
	}

	/** The address that stands for any address: a name an operator let in outright. */
	public static final String ANYWHERE = "*";

	public boolean isRemembered(String name, String address, long now) {
		wipeIfDue(now);
		return remembered.containsKey(name + "@" + address) || remembered.containsKey(name + "@" + ANYWHERE);
	}

	/** An operator lets a name in from anywhere, no password asked. */
	public void allow(String name, long now) {
		if (lastCleared == 0) lastCleared = now;
		remembered.put(name + "@" + ANYWHERE, now);
		save();
	}

	/** Forget every entry for this name, wherever it came from, and the pass with it. @return whether there was one */
	public boolean forget(String name) {
		boolean any = remembered.keySet().removeIf(key -> key.startsWith(name + "@"));
		any |= passes.remove(name) != null;
		if (any) save();
		return any;
	}

	/** Forget one "name@address" entry. The name's pass goes too: it is the same permission. */
	public void forgetEntry(String key) {
		if (remembered.remove(key) == null) return;
		int at = key.lastIndexOf('@');
		if (at > 0) passes.remove(key.substring(0, at));
		save();
	}

	/** Everyone asked again: every address and every pass. */
	public void forgetEveryone() {
		remembered.clear();
		passes.clear();
		save();
	}

	public void remember(String name, String address, long now) {
		if (lastCleared == 0) lastCleared = now;
		remembered.put(name + "@" + address, now);
		save();
	}

	/** Forget everyone, on the schedule if there is one. */
	public void wipeIfDue(long now) {
		if (clearEveryDays <= 0) return;
		if (lastCleared == 0) {
			lastCleared = now;
			save();
			return;
		}
		if (now - lastCleared < clearEveryDays * 86_400_000L) return;
		remembered.clear();
		passes.clear();
		lastCleared = now;
		save();
		Main.LOGGER.info("[spawn-lock] Memory wiped on schedule: everyone will be asked again");
	}
}
