package justfatlard.spawn_lock;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import justfatlard.pandorical.api.Capabilities;
import justfatlard.pandorical.api.ComponentBuilder;
import justfatlard.pandorical.api.ComponentType;
import justfatlard.pandorical.api.ComponentUpdateBuilder;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.ScreenBuilder;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.level.ServerPlayer;

/**
 * The password typed into a box of its own, for a game with Pandorical: a field and an Enter
 * button, on a screen the server can see is open.
 *
 * <p>That is the point of it. Chat is the client's own and the server never learns it is open, so
 * a player typing slowly into it, on a controller's on-screen keyboard say, races the clock with
 * no way to say they are mid-word. This box is a Pandorical screen, so the server knows while it is
 * open and the door's clock stands still for that long (see {@link Gate#tick}), up to the cap in
 * the config. Chat and {@code /login} still work for everyone, a stock client included.
 *
 * <p>Nothing is checked as it is typed: the field reports every keystroke, and answering on a
 * match would hand a modded client a way to try words without spending tries. Only the Enter
 * button says it, and that costs a try like chat does.
 */
public final class PasswordBox {
	private PasswordBox() {}

	public static final String TYPE = "spawn-lock-justfatlard:password";
	private static final String FIELD = "password";
	private static final String ENTER = "enter";
	private static final String STATUS = "status";

	private static final int WIDTH = 200;
	private static final int HEIGHT = 96;
	private static final int PAD = 8;
	private static final String INK = "#FF404040";

	/** The box each player was given, by its screen id, and what is in its field now. */
	private record Open(String screenId, String typed) {}

	private static final Map<UUID, Open> open = new ConcurrentHashMap<>();

	public static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> clear());
		PandoricalApi.screens().onAction(TYPE, FIELD, (player, data) -> {
			Open box = open.get(player.getUUID());
			if (box == null) return;
			String text = data.getOrDefault("text", "");
			open.put(player.getUUID(), new Open(box.screenId(), text));
		});
		PandoricalApi.screens().onAction(TYPE, ENTER, (player, data) -> {
			Open box = open.get(player.getUUID());
			if (box == null || !isOpen(player)) return;
			String said = box.typed().trim();
			if (said.isEmpty()) return;
			if (!Gate.answer(player, said, Main.config)) {
				// Still at the door: the field emptied for the next try, and why said in the box.
				if (Gate.isAtDoor(player)) {
					open.put(player.getUUID(), new Open(box.screenId(), ""));
					PandoricalApi.screens().update(player, box.screenId(), List.of(
						new ComponentUpdateBuilder(FIELD).prop(ComponentType.PROP_VALUE, "").prop(ComponentType.PROP_FOCUSED, "true").build(),
						new ComponentUpdateBuilder(STATUS).prop(ComponentType.PROP_TEXT, Gate.triesLeftLine(player, Main.config)).build()));
				}
			}
		});
	}

	/** Whether this player's game can be shown the box at all. */
	public static boolean canShow(ServerPlayer player) {
		return PandoricalApi.hasCapability(player, Capabilities.SCREENS);
	}

	/** The box, opened over whatever is up, with the field taking typing at once. */
	public static void show(ServerPlayer player) {
		if (!canShow(player)) return;
		ScreenBuilder screen = new ScreenBuilder(TYPE).title("Password").pauseGame(false).size(WIDTH, HEIGHT);
		screen.panel("dialog", 0, 0, WIDTH, HEIGHT, Map.of(ComponentType.PROP_BORDER, "beveled"));
		screen.component(new ComponentBuilder("ask", ComponentType.TEXT).pos(PAD, PAD)
			.prop(ComponentType.PROP_TEXT, "This server needs a password.")
			.prop(ComponentType.PROP_COLOR, INK));
		screen.component(new ComponentBuilder(FIELD, ComponentType.TEXT_INPUT)
			.bounds(PAD, PAD + 16, WIDTH - PAD * 2, 18)
			.prop(ComponentType.PROP_MAX_LENGTH, "128")
			.prop(ComponentType.PROP_PLACEHOLDER, "Type it here")
			.prop(ComponentType.PROP_FOCUSED, "true")
			.prop(ComponentType.PROP_SUBMITS, ENTER));
		screen.component(new ComponentBuilder(ENTER, ComponentType.BUTTON)
			.bounds(WIDTH - PAD - 60, PAD + 40, 60, 20)
			.prop(ComponentType.PROP_LABEL, "Enter"));
		screen.component(new ComponentBuilder(STATUS, ComponentType.TEXT).pos(PAD, HEIGHT - PAD - 18)
			.prop(ComponentType.PROP_TEXT, "The clock stops while this is open.")
			.prop(ComponentType.PROP_WRAP_WIDTH, String.valueOf(WIDTH - PAD * 2))
			.prop(ComponentType.PROP_COLOR, INK));
		open.put(player.getUUID(), new Open(screen.screenId(), ""));
		PandoricalApi.screens().open(player, screen.build());
	}

	/** Whether the box this player was given is the screen they have open right now. */
	public static boolean isOpen(ServerPlayer player) {
		Open box = open.get(player.getUUID());
		return box != null && box.screenId().equals(PandoricalApi.getOpenScreenId(player.getUUID()));
	}

	/** The id of the box this player was given, open or not; null if none. */
	public static String screenId(ServerPlayer player) {
		Open box = open.get(player.getUUID());
		return box == null ? null : box.screenId();
	}

	/** The line under the field, once a second, so it says how the clock stands. */
	public static void status(ServerPlayer player, String line) {
		Open box = open.get(player.getUUID());
		if (box == null || !isOpen(player)) return;
		PandoricalApi.screens().update(player, box.screenId(), List.of(
			new ComponentUpdateBuilder(STATUS).prop(ComponentType.PROP_TEXT, line).build()));
	}

	/** Let in, shown out or gone: the box closes if it is open, and is forgotten either way. */
	public static void forget(ServerPlayer player) {
		Open box = open.remove(player.getUUID());
		if (box != null && box.screenId().equals(PandoricalApi.getOpenScreenId(player.getUUID()))) {
			PandoricalApi.screens().close(player, box.screenId());
		}
	}

	/** Gone from the server: forgotten, with nothing sent to a connection that is closing. */
	public static void drop(ServerPlayer player) {
		open.remove(player.getUUID());
	}

	public static void clear() {
		open.clear();
	}
}
