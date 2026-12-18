# Spawn Lock

<a href="https://fatlard1993.github.io/ender-index/mod/github/fatlard1993/spawn-lock"><img src="https://fatlard1993.github.io/ender-index/badge.svg" alt="Get it on ender index"></a>

A pen at the spawn, for two kinds of people: the ones who have not said the password yet, and the ones an operator has put there.

![A newcomer's view at the door: a box reading This server needs a password, with a field to type in, an Enter button and The clock stops while this is open: 90s left, over a blurred world](screenshots/password.jpg)

- **A password at the door.** A newcomer is held at the spawn, unseen, and asked for the password. They say it in chat, or as `/login <password>`, so a stock client with no mods can say it. They have a minute and a half and three tries. A name together with the address it came from is remembered after that and walks straight in.
- **A pass.** A game with Pandorical is also handed a pass when it is let in, and the pass lets that name back in from any address. It is shown a box at the door to type the password into, and the clock stands still while the box is open.
- **A jail.** An operator's `/jail <player>` puts them in the pen until `/unjail <player>` lets them out; `/jail <player> <minutes>` lets them out on its own after that long.
- **The pen.** Whoever is held is kept within sixteen blocks of the world spawn, behind a world-border wall that only they can see, and nothing can hurt them. Let out, they go back exactly where they were taken from, dimension and all.
- **A calm spawn.** A player whose game has Pandorical's richer ambience hears the spawn as a quiet place while they stand in it.

## Learn more

- [The door, the jail and the pen](docs/the-door-and-the-pen.md): the password at the door, more time to type, the jail, the pen and its rules, and the calm spawn.
- [The lobby, the password and the config file](docs/settings.md): for server owners, the pen in a lobby of its own, setting the password, and every setting in `config/spawn-lock.json`.

## For server owners

The password is for a server on a public address that runs in offline mode, where a name is anything a player types and a whitelist is a list of names. Every [setting](docs/settings.md) is in `config/spawn-lock.json`, the memory wiped on a schedule included (`clearEveryDays`).

**Letting somebody in by name.** `/spawnlock allow <player>` as an operator admits that name from anywhere, no password asked; `/spawnlock disallow <player>` takes it back, pass and all. The Spawn Lock page of the Pandorical mods menu shows every name that may walk in, with where it is known from and a button to forget it. Operators only.

### Pandorical

[Pandorical](https://github.com/fatlard1993/pandorical) is required on the server, with [Fabric API](https://modrinth.com/mod/fabric-api). Not needed on the client: the door and the jail are chat, a border packet and a teleport, and a stock client sees all of it. A client with Pandorical gets the password box, with the clock stopped while it is open, and carries the pass described above; without it the address rule stands. Operators get the allowed list on the mod's page of the mods menu, with a button to forget each name, and the choice of where the pen is. A client with Pandorical and its richer ambience on hears the calm spawn described above.

### Mods that do the same job

EasyAuth asks for a password at the door too, with its own `/login`. Each is listed as a conflict in this mod's manifest, so the loader says so at startup.

### Development

Installing and the map of the source are in [DEVELOPMENT.md](DEVELOPMENT.md).

### License

MIT, see [LICENSE](LICENSE).
