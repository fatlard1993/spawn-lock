# Spawn Lock

<a href="https://fatlard1993.github.io/ender-index/mod/github/fatlard1993/spawn-lock"><img src="https://fatlard1993.github.io/ender-index/badge.svg" alt="Get it on ender index"></a>

A pen at the spawn, for two kinds of people: the ones who have not said the password yet, and the ones an operator has put there.

![A newcomer's view at the door: a box reading This server needs a password, with a field to type in, an Enter button and The clock stops while this is open: 90s left, over a blurred world](screenshots/password.jpg)

**A password at the door.** A newcomer is held at the spawn, unseen, and asked for the password big on the screen, in the action bar with a countdown, and in chat. They say it in chat, or as `/login <password>`, so a stock client with no mods can say it, and what is said at the door never reaches anyone else. They have a minute and a half and three tries; then they are back at the server list. A name together with the address it came from is remembered after that and walks straight in, for good unless the server wipes the memory now and then and asks again. A game with Pandorical is also handed a pass when it is let in, and the pass lets that name back in from any address, so a household whose provider hands it a new address every few days is not asked again each time. A game without Pandorical is known by its address alone.

**More time to type.** A game with Pandorical is also shown a box at the door to type the password into, with an Enter button (the Enter key sends it too, from a Pandorical new enough to know how), and the clock stands still while the box is open, so somebody typing slowly, on a controller's on-screen keyboard say, is not shown out mid-word. It stands still for five minutes in all at most, then runs again with the box open, so a box left open is no way to wait at the door forever. Closed, the box comes back with `/login` on its own. Chat does not stop the clock: the server cannot tell when somebody has it open.

**A jail.** An operator's `/jail <player>` puts them in the pen until `/unjail <player>` lets them out; `/jail <player> <minutes>` lets them out on its own after that long. A jailed player is visible, can talk, and can do nothing else, commands included. A sentence outlives a relog: they come back into the pen.

**The pen.** Whoever is held is taken to the world spawn and kept within sixteen blocks of it, which is vanilla's own spawn protection: ground nobody but an operator can change. The edge is drawn as a world-border wall that only they can see and cannot walk through. Inside it they cannot break, place, use or hit anything, and nothing can hurt them: every kind of damage is refused, fire is put out, and air does not run out. Let out, they go back exactly where they were taken from, dimension and all. That spot is kept with the player, so somebody who leaves mid-hold is put back on their next visit rather than left in the pen. Nothing takes a held player out of the pen but an operator: not a teleport, and not another mod's call ([Learning Blocks](https://github.com/fatlard1993/learning-blocks)' lessons, a dream to wake from), which Pandorical asks the pen first. Somebody held while on a visit to another mod's world, a PvP arena say, is first taken out of it that mod's own way, with their things handed back, and then to the pen, at the spawn or in the lobby alike; where that mod will not let them go, they are held where they stand. Some servers keep the pen in a lobby of its own instead: a seven-block square of smooth stone in an empty void, walled the same way, with the same rules.

**A calm spawn.** A player whose game has Pandorical's richer ambience hears the spawn as a quiet place while they stand in it, held or not: the pen's square at the world spawn, or anywhere in the lobby. A low, soft air sits beneath everything, and now and then a few quiet notes drift by, a harp by day and a far-off chime at night. Nature is hushed there, birds and insects quieter, alongside whatever else hushes it, such as a village that shuns the player: the strongest hush wins. Nothing in it claims a creature or a bell that is not there. A game without Pandorical hears only vanilla.

## For server owners

The password is for a server on a public address that runs in offline mode, where a name is anything a player types and a whitelist is a list of names. Every setting named below is in `config/spawn-lock.json`, the memory wiped on a schedule included (`clearEveryDays`).

**The pen in a lobby.** Set `pen` to `lobby` and the pen is a platform in a dimension of its own, `spawn-lock-justfatlard:lobby`: empty void, with a seven-block square of smooth stone at its middle. The held stand on it, the wall drawn round its edge so a stock client cannot walk off into the void, and the same rules hold there as at the spawn: nothing broken, placed, used or hit, no damage, air kept full, fire put out, and no commands for the jailed. The lobby is entered and left only by Spawn Lock's own door: no `/tp` crosses into or out of it, except an operator's, who is not held, since the lobby is theirs to build. Only operators change a block of it, as with vanilla's spawn protection; what they build on the platform stays, and the platform is laid again only where it is missing when somebody is sent there with nothing under the arrival spot. The pen at the spawn, `spawn`, is the default and is just as it always was. Changing it moves whoever is held to the new pen, keeping their way back.

**Letting somebody in by name.** `/spawnlock allow <player>` as an operator admits that name from anywhere, no password asked; `/spawnlock disallow <player>` takes it back, pass and all. The Spawn Lock page of the Pandorical mods menu shows every name that may walk in, with where it is known from and a button to forget it. Operators only.

### Setting the password

`/spawnlock set <password>` as an operator, or edit `config/spawn-lock.json` and restart. Setting it forgets everyone, passes and all, so the new word is asked of all. `/spawnlock forget` asks everyone again without changing it. `/spawnlock off` removes it, and the server says so in its log at every start until one is set again: an open door is never quiet. A config file that is there but cannot be read never counts as no password: it is copied aside to `spawn-lock.json.bad`, left untouched, and the door shuts to everyone, with no word that opens it, until the file is fixed and `/spawnlock reload` is run from the console, or a new password is set with `/spawnlock set`. The log says so at the start and at every arrival. The jail works with or without a password.

The same file holds where the pen is (`pen`: `spawn`, the default, or `lobby`; also on the Spawn Lock page of the Pandorical mods menu, for operators), the timeout (`timeoutSeconds`, 90), how long in all the clock may stand still while the password box is open (`typingSeconds`, 300, 0 to never stop it), the number of tries (`attempts`, 3), the pen radius at the spawn (`penRadius`, 16), whether the spawn has its calm ambience (`spawnAmbience`, true) and how hushed nature is there (`spawnHush`, 0.6), how often the memory is wiped (`clearEveryDays`, 0 for never), the current jails, the passes, and the memory itself, so a name can be let in ahead of time by writing it there with the address it will come from. Edit it while the server runs and say `/spawnlock reload`, or the next save writes over your edit.

### Pandorical

[Pandorical](https://github.com/fatlard1993/pandorical) is required on the server, with [Fabric API](https://modrinth.com/mod/fabric-api). Not needed on the client: the door and the jail are chat, a border packet and a teleport, and a stock client sees all of it. A client with Pandorical gets the password box, with the clock stopped while it is open, and carries the pass described above; without it the address rule stands. Operators get the allowed list on the mod's page of the mods menu, with a button to forget each name, and the choice of where the pen is. A client with Pandorical and its richer ambience on hears the calm spawn described above.

### Mods that do the same job

EasyAuth asks for a password at the door too, with its own `/login`. Each is listed as a conflict in this mod's manifest, so the loader says so at startup.

### Development

Installing and the map of the source are in [DEVELOPMENT.md](DEVELOPMENT.md).

### License

MIT, see [LICENSE](LICENSE).
