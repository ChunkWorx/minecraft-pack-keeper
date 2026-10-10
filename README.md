# Pack Keeper

A client-only [NeoForge](https://neoforged.net/) 1.21.1 mod that keeps a
modpack's resource packs switched on, in the modpack's order, from a list
in the modpack's config. The modpack never has to ship anyone's
`options.txt`. An optional named update can set just render distance and entity
distance once, preserving keybinds, sound levels and every unrelated option.

## For modpack authors

Put the packs in `resourcepacks/` as usual and list them in
`config/packkeeper.json`, **first on top** -- the way the game's own pack
screen shows them, where the top pack wins wherever two packs paint the
same thing:

```json
{
  "resource_packs": [
    "SubWild-Pixlli-Patch.zip",
    "Pixlli V57 26.3-1.13 128x.zip",
    "3D Default 1.20+ v1.15.0.zip"
  ]
}
```

Names are file names under `resourcepacks/` (a `.zip` or a folder), not
paths. On every launch the listed packs are selected and marked as kept:
the pack screen shows them as *(kept on by the modpack)* and does not let
them be switched off or moved. Anything the player adds themselves stays
on top of them. A listed pack that says it is for another game version is
kept on all the same -- listing it is the modpack's acceptance. A listed
pack that is not there is named in the log and skipped; a file that is not
a pack (no `pack.mcmeta`) likewise.

### Packs everyone must see as shipped: `on_top`

A pack listed under `on_top` is kept on like the others but sits **above
everything, the player's own packs included** (1.3.0, D-0005) -- for what
the whole server must see exactly as the modpack ships it, whatever a
player adds:

```json
{
  "resource_packs": [ "Pixlli V57 26.3-1.13 128x.zip" ],
  "on_top": [ "hector-creeper-1.21.1.zip" ]
}
```

It is required and fixed in place: the pack screen does not let it be
switched off or moved, by mouse or keyboard, nor anything moved above it,
and a pack the player switches on later goes beneath it. First on top, as
`resource_packs`. A name may be in one list only.

If the config file is missing the mod writes an empty one and keeps
nothing on.

### Seeding files a new player should start with

Some files are a player's own from the moment they exist -- shader
settings, the shader pack they have picked -- and a modpack must never
ship them under `overrides/`, where every update puts the pack's copy back
over theirs. Ship them as seeds instead: anything under
`config/packkeeper/seed/` is copied to the same path under the game folder
on launch, **only where nothing exists yet**, and never touched again.

```
config/packkeeper/seed/config/iris.properties
config/packkeeper/seed/shaderpacks/ComplementaryUnbound_r5.8.1.zip.txt
```

gives a new player the pack's shader pack switched on with the pack's
settings, and leaves everyone who already has either exactly as they were.
Seeding happens at mixin bootstrap, before the game reads its options --
Iris reads its properties there too -- so it takes effect on the very
first launch. A path that would land outside the game folder is refused
and named in the log.

### Updating the two distance settings once

Pack Keeper 1.2.0 also accepts this optional section in `config/packkeeper.json`,
alongside `resource_packs`:

```json
{
  "options_update": {
    "id": "server-visibility-2026-09",
    "render_distance": 24,
    "entity_distance_scaling": 2.0
  }
}
```

On the first launch with that id, existing and new players receive 24-chunk
render distance and 200% Entity Distance Scaling. Only those two keys change.
The update runs before Minecraft reads options, so it takes effect immediately.
Players can change either value afterward; subsequent launches and pack updates
with the same id preserve their choices. Changing values under the same id does
not reapply them. Use a new id only for an explicitly intended new migration.

The original options, when present, and a completion receipt remain under
`config/packkeeper/applied-options/<id>/`. Never ship this personal directory in
pack overrides. An interrupted attempt is logged and never automatically replayed
over later preferences. For manual recovery, close Minecraft, inspect the original
backup and current options, and remove that id's receipt directory only if retrying
the two-setting update is intended.

These are client drawing settings. The dedicated server still controls simulation
distance and which chunks and entities it sends. At 24 chunks, player visibility
is capped at roughly 384 horizontal blocks even with 200% entity scaling. Other
entities can benefit from the larger client draw range, within server limits.

## For players

Your other resource packs and personal settings remain yours. If the modpack
includes a named distance update, those two values change once, then remain yours
to adjust. Seed files are copied only when missing. The log records both actions.

## How it works

The seeding runs from the mixin config's plugin, the earliest hook a mod
gets: `Seeder` runs from its `onLoad`. The config's one mixin keeps a
fixed pack where it is on the pack screen: the screen's mouse already
offers a fixed, required pack no arrows, but Shift and an arrow key asked
only whether the pack the other side was fixed.

The game discovers the packs in `resourcepacks/` itself and lists them as
optional. When it asks mods for more packs, Pack Keeper hands it the
listed ones again under the same ids, marked *required* and *fixed* --
the later source wins, so each pack appears once; a required pack is
always selected; a fixed one keeps its place beneath whatever the game
adds later. Then it puts the saved pack list in the modpack's order --
the kept packs above the game's own and beneath the player's, the ones
kept on top above all -- which the game reads right after. The reasoning, with the alternatives,
is in `knowledge/decisions/`.

## Building and checking

Java 21. `./gradlew build` produces `build/libs/packkeeper-<version>.jar`.

`./gradlew check` runs the plain-JUnit tests against the pure layer and
the booth: a real client boots on generated fixtures -- three kept packs,
one kept on top, two of the player's own (one not yet switched on), a
saved list in the wrong order, a seed whose target is missing and one
whose target is the player's -- and asserts what the game selected, that
the top kept pack paints dirt over the one beneath, the player's pack
gravel over the kept ones and the pack kept on top stone over the
player's, that a pack switched on later goes beneath the one on top, that
on the pack screen nothing moves above it nor can it move or be switched
off, that the kept packs appear once, and that only the missing seed was
put in place. It checks the distance
update and preservation of volume, brightness and a custom keybind. A second
real client launch verifies that later player changes survive. Both launches
use master volume zero and quit automatically. It needs a display;
`-PskipBooth` leaves these client runs out. The booth's
photo of the pack screen lands in `run/booth/screenshots/`.

`./gradlew runPackTrial` boots whatever is laid out in `run/trial` (a real
modpack's `resourcepacks/` and `config/packkeeper.json`, as a launcher
would install them) and checks that every listed pack is selected, in
order, and required; that the packs kept on top are the top of the
selection; and that every file a pack kept on top carries is the one the
game uses and every sound its `sounds.json` replaces is the one heard,
whatever lies beneath. It is how a modpack's list is checked before it
ships.

## License

GNU Affero General Public License v3.0 or later. Copyright (C) 2026 Rusty
Shackleford and nfx.
