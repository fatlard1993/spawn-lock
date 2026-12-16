# Spawn Lock - Development Guide

For what the mod is and how it plays, see [README.md](README.md).

## Source Map

| File | What is in it |
|---|---|
| `Main.java` | The events that hold a player at the door, and the commands: `/login`, `/spawnlock`, `/jail`, `/unjail` |
| `Gate.java` | Who is held, why and for how long: the pen, the wall, the countdown, the way home |
| `Lobby.java` | The lobby dimension as a Pandorical realm, its platform, the way back kept on the player, and the pen as a keeper that only an operator's word gets anyone out of |
| `SpawnLockConfig.java` | The password, the memory of who said it, the passes, the jails, and the file they live in |
| `PasswordBox.java` | The password box a Pandorical client is shown at the door, which the clock stands still for while it is open |
| `Passes.java` | The pass a Pandorical client keeps once let in, through Pandorical's keepsakes |
| `MenuPage.java` | The allowed list and where the pen is, on the Pandorical mods menu, operators only |
| `mixin/ChatCommandMixin.java` | While held, at the door or in the jail, the only command is `/login` |
| `generate_icon.py` | The mod menu icon, cut from vanilla's own textures |

## Building

`./gradlew build`; the jar lands in `build/libs/`. The suite's `mc-build spawn-lock` does the
same and reports one line. Pandorical is compiled against as a sibling project
(`../pandorical`), the way every suite mod that touches it does.

## Testing

`./gradlew runGameTest` runs the gametests on a headless server, no window and no xvfb;
`./gradlew verify` compiles and runs them; `-Ptest.level=full` is the thorough run. They are
server tests because the mod is server-only and a client never loads it. They live in
`src/gametest`, listed under `fabric-gametest` in its `fabric.mod.json`.

## Trying it

Set a password with `/spawnlock set <word>` as an operator, log out and back in, and you are
at the door. `/spawnlock forget` empties the memory so you can go through it again;
`/jail <you> 1` is a one-minute look at the jail from inside. `"pen": "lobby"` in the config, or
the setting on the mod's page, puts the pen in the lobby dimension.
