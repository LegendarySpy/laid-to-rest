<h1 align="center">
  <img src="docs/images/icon.png" width="160" alt="Laid to Rest icon"><br>
  Laid to Rest
</h1>

<p align="center">
  <b>Your body stays where you fell, tells how you died, and keeps your things safe until you come back.</b><br>
  Minecraft 1.21.1, 26.1, 26.2, 26.3, 26.4 · Fabric, and NeoForge through 26.3
</p>

<p align="center">
  <img src="docs/images/overview.jpg" width="720" alt="A row of bodies, each showing a different death">
</p>

When you die, your items don't scatter on the ground and despawn. They stay with your body: your own skin, your armor, lying where you fell. The body shows how you died. Burned in lava, it's charred with embers still glowing. Drowned, it floats face down, waterlogged and tangled in kelp. Shot, the arrows are still in it. Walk back, right-click, and take your things.

## Features

- **Nothing is lost.** Every item that would have dropped goes into your body instead, including items from other mods. Bodies don't burn, despawn, fall into the void, or get pushed by pistons.
- **Gear goes back where it was.** *Take all* (or Shift + right-click) puts each item back in its original slot if that slot is empty, then fills your inventory. Gear you've picked up since respawning is never replaced, and anything that doesn't fit stays in the body.
- **A death you can read.** Each cause of death has its own scene, painted onto your actual skin and armor at the pixel level, so it still looks like you. See the gallery below.
- **Bodies that behave.** They rest on slabs and stairs, float in water and lava without drifting away, and can be buried by falling sand or gravel. A shallow burial leaves an arm reaching out of the pile, and you can recover from it directly.
- **A clean recovery screen.** It's laid out like your own inventory, with your worn gear on top and the hotbar at the bottom. You can only take items out, never put them in.
- **A full lifecycle.** After an hour of loaded time, a body you haven't come back for turns to a skeleton, still wearing your armor. Once emptied, a body decays, turns to bones, sinks into the ground and crumbles away. Punch it a few times to clear it sooner.
- **Death history.** `/laidtorest history` lists your recent deaths: how you died, where, and what you had, with anything already taken shown faded. The chat line on death opens it too.
- **Owner-only by default.** Only you and server operators can loot your body. Servers can switch this to team or public access.

## Death scenes

| | | |
|:---:|:---:|:---:|
| ![Lava](docs/images/lava.jpg)<br>**Lava**: charred from the side that touched it, embers that cool over time, an ash ring | ![Drowning](docs/images/drowning.jpg)<br>**Drowning**: face down, waterlogged, kelp; dries out slowly on land | ![Fall](docs/images/fall.jpg)<br>**Fall**: face down, dusty, helmet knocked off, cracked ground |
| ![Explosion](docs/images/explosion.jpg)<br>**Explosion**: soot on the side facing the blast, scorch mark | ![Lightning](docs/images/lightning.jpg)<br>**Lightning**: branching burn lines across skin and armor | ![Arrows](docs/images/projectile.jpg)<br>**Arrows**: the arrows that hit you, still stuck in the body |
| ![Freezing](docs/images/freezing.jpg)<br>**Freezing**: huddled, frost creeping in from the hands and feet | ![Warden](docs/images/sonic.jpg)<br>**Warden**: sculk-tinted, ripple rings, glowing flecks | ![Poison](docs/images/poison.jpg)<br>**Poison**: sickly pallor with dark veins |
| ![Melee](docs/images/melee.jpg)<br>**Slain**: armor slashed through, bruises on the side that took the hits | ![Bee stings](docs/images/sting.jpg)<br>**Bee stings**: swollen welts, stingers still in | ![Spider](docs/images/cobweb.jpg)<br>**Spider**: wrapped in web |
| ![Wither](docs/images/withered.jpg)<br>**Wither**: blackened, ashen, flaking | ![Mace](docs/images/mace.jpg)<br>**Mace**: dented chestplate, crater in the ground | ![Burial](docs/images/burial.jpg)<br>**Buried**: an arm reaching out of the gravel |

Also: fire, starvation, cactus and berry bushes, anvils and falling blocks, stalactites, tridents and suffocation. Every body closes its eyes and gets a small random variation of pose, so no two lie the same way.

## How to use it

| Action | What it does |
|---|---|
| Right-click a body | Opens the recovery screen |
| Shift + right-click a body | Takes everything that fits, without opening the screen |
| *Take all* button | Same as Shift + right-click, from inside the screen |
| Shift-click a stack | Takes just that stack |
| Punch an empty body (3 hits) | Clears it away |
| `/laidtorest history` | Shows your recent deaths and what you had |

## Commands

Operators (permission level 2 or higher) get a few extra commands for running a server:

| Command | Description |
|---|---|
| `/laidtorest history <player>` | Shows another player's recent deaths |
| `/laidtorest list [owner]` | Lists every unrecovered body, optionally filtered by owner |
| `/laidtorest inspect <id>` | Shows a body's contents, state and origin slots |
| `/laidtorest tp <id>` | Teleports you to a body |
| `/laidtorest repair <id>` | Puts back a body that's missing from the world; its items are kept |
| `/laidtorest delete <id> confirm` | Deletes a body and its contents (admin only, logged) |

Body IDs appear when you click an entry in `/laidtorest list`.

## Configuration

Both files are created in your `config` folder on first launch.

**`laidtorest-server.properties`**: server rules. Restart the server after editing.

| Setting | Default | Description |
|---|---|---|
| `access` | `OWNER` | Who can loot a body: `OWNER`, `TEAM` (the owner's scoreboard team), or `PUBLIC` |
| `operatorAccess` | `true` | Operators can always open bodies |
| `emptyBodySeconds` | `300` | Seconds of loaded time an emptied body takes to decay and crumble away |
| `skeletonAfterMinutes` | `60` | Minutes of loaded time before a body becomes a skeleton (`0` disables) |
| `burialMarkerAccess` | `true` | Allow recovering a shallow-buried body through its marker |
| `reach` | `4.5` | How close you have to be to use a body, in blocks |
| `fallbackToLastSafePosition` | `true` | Void deaths place the body at your last safe spot |
| `replaceOtherCorpseMods` | `true` | Turns bodies and graves from other corpse mods into Laid to Rest bodies (see below) |

**`laidtorest-client.properties`**: how bodies look to you.

| Setting | Default | Description |
|---|---|---|
| `deathScenes` | `true` | Show death scenes. `false` draws a plain body |
| `reducedMotion` | `false` | Turns off the floating bob |

## Installation

| Loader | Requires |
|---|---|
| Fabric | Minecraft 1.21.1, 26.1, 26.2, 26.3 or 26.4, Fabric Loader 0.20.1+, Fabric API |
| NeoForge | Minecraft 1.21.1, 26.1.2, 26.2 or 26.3, with the matching NeoForge release |

Install it on both the server and every client.

## Good to know

- **keepInventory** is respected: if the game rule keeps your items, no body is created.
- **Totems** work as normal; a death you survive doesn't leave a body.
- **Items from other mods** that drop on death go into the body too. Accessory items go back to their original slots too, if the slot is empty and still accepts them: Curios on NeoForge, Trinkets Updated on Fabric 26.x, and the original Trinkets on Fabric 1.21.1. Anything else comes back into your inventory.
- **Other corpse or grave mods:** with the mods below installed, new deaths leave a Laid to Rest body instead, and their existing bodies and graves become Laid to Rest bodies with the same owner and items as their chunks load. Corpse bodies are taken over even after Corpse is removed. Keep GraveStone or Universal Graves installed until every place with one of their graves has been loaded once. Set `replaceOtherCorpseMods=false` to leave them alone. Other mods that capture death drops still conflict.

  | Mod | Loader | Minecraft |
  |---|---|---|
  | [Corpse](https://modrinth.com/mod/corpse) | NeoForge | 1.21.1, 26.1, 26.2, 26.3 |
  | [GraveStone](https://modrinth.com/mod/gravestone-mod) | NeoForge | 1.21.1, 26.1, 26.2, 26.3 |
  | [Universal Graves](https://modrinth.com/mod/universal-graves) | Fabric | 1.21.1, 26.1, 26.2, 26.3, 26.4 |
- **Resource packs** that change armor or skin layouts fall back to plain textures if a scene can't be painted onto them.
- **Saves:** bodies are stored per world in `<world>/laidtorest/`, one small file each, with a backup copy kept on every write.

## Building from source

Requires Java 25 (Java 21 for 1.21.1).

```sh
./gradlew build
```

The Fabric and NeoForge jars are written to `fabric/build/libs` and `neoforge/build/libs`. Pass `-Pmc=1.21.1`, `-Pmc=26.1`, `-Pmc=26.2`, `-Pmc=26.3` (the default) or `-Pmc=26.4` (Fabric only) to build for another Minecraft version. To run a development client, use `./gradlew :fabric:runClient` or `./gradlew :neoforge:runClient`. Add `dev_username` and `dev_uuid` to your user-level `~/.gradle/gradle.properties` to see your own skin in development.

## License

[MIT](LICENSE). The icon and screenshots use Minecraft textures, which belong to Mojang.
