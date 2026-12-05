# Radical Cobblemon Trainers — Fabric 26.3 community port

> **Experimental source candidate.** This is an unofficial Minecraft 26.3 /
> Fabric adaptation of [Radical Cobblemon Trainers](https://gitlab.com/srcmc/rct/mod)
> by HDainester and contributors. It is not an official RCT release. Back up
> worlds and use the same port build on every client and the server.

> **Known issue in public.1:** a client may reject trainer-data synchronization
> for teams with held-item entries. The public.2 candidate corrects this and
> needs to be used on both client and server.

> **public.3:** protects the client renderer from malformed trainer IDs such
> as IDs containing `:`. The fallback applies when loading trainer textures;
> malformed IDs still do not identify a valid trainer.

| Minecraft | Loader | Java | Port baseline |
| --- | --- | --- | --- |
| 26.3 | Fabric 0.19.5+ | 25 | RCT 0.19.2-beta |

This port requires compatible 26.3 builds of [Cobblemon](https://github.com/hugolsramos01-bit/cobblemon-26.3-fabric-port),
[RCT API](https://github.com/hugolsramos01-bit/rctapi-26.3-fabric-port),
Fabric API, Architectury and Forge Config API Port. Builds made for Minecraft
1.21.1 are not interchangeable with these ports. An experimental
[public.3 pre-release](https://github.com/hugolsramos01-bit/rctmod-26.3-fabric-port/releases/tag/rctmod-0.19.2-26.3-public.3)
is available; see [the porting notes](PORTING-26.3.md) for source-build setup,
test results and limitations. NeoForge and TBCS are not validated.

On 2 December 2026, `:common:test`, `:fabric:installableDevJar` and
`:fabric:runGameTest` passed from this source candidate with the locally
prepared Cobblemon **1.8.2** development runtime and RCT API. The `dev.public1`
candidate uses a distinct internal version. The public.2 source passed 19 unit
tests and 15 required server GameTests, including a round-trip of all 1,559
loaded trainers and their held items. An external offline client connected to
a dedicated server and confirmed loading all 1,559 trainer records. These cover
selected paths, not authenticated multiplayer or every trainer interaction.

On 5 December, a client GameTest exercised the malformed-ID fallback through
the actual entity renderer, and all 15 required server GameTests passed. These
development tests used the local Cobblemon 1.8.2 runtime; see the release notes
for the separate public 1.8.4 package test. In an isolated external client and
server with the public 1.8.4 pack dependencies, the new JAR rendered a trainer
with a malformed ID using the fallback and stayed connected; the client also
received 1,559 trainer records. This is not a complete trainer battle test.

The original [Mod Community License](LICENSE.txt) remains applicable. It is a
source-available license and explicitly does not claim to be FOSS. Trainer
textures and data remain those of the upstream project unless documented
otherwise. See the [community port index](https://github.com/hugolsramos01-bit/cobblemon-26.3-ecosystem)
for related projects. Original project description follows.

---

# Radical Cobblemon Trainers

Over **1500** unique and **challenging** trainers, from the Pokemon ROM hacks *Radical Red* (v3.02) and *Unbound* (v2.0.3.2) as well as the main series games *Brilliant Diamond/Shining Pearl*, that will spawn naturally in your world.

## Supported By

[![bisecthosting](https://www.bisecthosting.com/partners/custom-banners/5ea61298-7966-4331-945f-da7b80663a38.webp)](https://bisecthosting.com/hd42)

## Description

**Trainer spawning**: Encounter different trainers in different biomes.

![trainer_group](https://cdn.modrinth.com/data/lRwTUnD7/images/90fde6cb08864dd235c49405e74adfb313aa8bb8.png)

> Textures were procedurally generated in advance so trainer appearances do not resemble any specific figures.

---

**Story Mode**: Defeat leaders, rivals and many more to become the ultimate champion.

![trainer_battle_start](https://cdn.modrinth.com/data/lRwTUnD7/images/fc88a7cb14538738ca900eb965b74e40e7ecf42c.png)

---

![trainer_card_arrow](https://cdn.modrinth.com/data/lRwTUnD7/images/6fb1b46e6004992f928c19513e52e864bf945bd9.png)

---

**Choose your path**: Seek out the *Trainer Association* to start a journey of your choice.

![trainer_association](https://cdn.modrinth.com/data/lRwTUnD7/images/93ac7a356f7254d2fdc11b186ac1266bbdbe8af7.png)

---

![trainer_association_trades](https://cdn.modrinth.com/data/lRwTUnD7/images/7fc5a4e06aeec77cc53477b24b2ac6a800571349.png)

---

![advancements](https://srcmc.gitlab.io/rct/docs/latest/img/advancements.gif)

---

**Player Progression**: Limits how far players can progress by preventing pokemon in their party, below a certain level (*level cap*), to gain any exp until they have defeated the next key trainer (e. g. leader).

![player_level_cap](https://cdn.modrinth.com/data/lRwTUnD7/images/0fbd04c6fbf1a3a7624015390f78447af5ae286d.png)

---

**Trainer Card**: The Trainer Card will help you to keep track of your progress, find information about trainers and to locate the next key trainer to increase your level cap, when they spawn nearby.

![trainer_card_recipe](https://cdn.modrinth.com/data/lRwTUnD7/images/29ec64c73cdea36e15885143c611d3f60d6e002a.png)

---

![trainer_card_list](https://cdn.modrinth.com/data/lRwTUnD7/images/7b8e14473b9b9258348299156bd5d3d8d421ad28.png)

---

**Endgame**: There are many challenging trainers for you to encounter, even after becoming a champion. Seek out stronger trainers for better loot, or complete multiple series (again) to permanently boost your luck!

![trainer_silhouettes](https://cdn.modrinth.com/data/lRwTUnD7/images/87405f1ddcea4dd0db4c1a3a67603ec555cbff97.png)

---

## Youtube Guides

Overview of the *series feature* (added with **0.14**) by Pocketcraft:

<iframe width="560" height="315" src="https://www.youtube-nocookie.com/embed/qdBjZ7OPQFQ" title="YouTube video player" frameborder="0" allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share" allowfullscreen></iframe>

---

Awesome guide by Jonathan's Playroom (**applies to version 0.13 for the most part**):

<iframe width="560" height="315" src="https://www.youtube-nocookie.com/embed/Dzk3DTmBQDE" title="YouTube video player" frameborder="0" allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share" allowfullscreen></iframe>

---

Another great guide for **0.13** by Pocketcraft:

<iframe width="560" height="315" src="https://www.youtube-nocookie.com/embed/a9Ztr9dUOMo" title="YouTube video player" frameborder="0" allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share" allowfullscreen></iframe>

## Configuration/Documentation

The mod contains many config options and has an extensive data pack support. Please refer to the [documentation](https://srcmc.gitlab.io/rct/docs) for more information, guides and the FAQ.

## Dependencies

- [Cobblemon](https://modrinth.com/mod/cobblemon)
- [Radical Cobblemon Trainers API](https://modrinth.com/mod/rctapi)
- [Forge Config API Port](https://modrinth.com/mod/forge-config-api-port) (**only on fabric**)

## Data Packs (official)

- Loot tables for badges from *Cobblemon Pokemon Badges*: [RCT Badges - Cobblemon Pokemon Badges](https://modrinth.com/datapack/rct-badges-cobblemonpokemonbadges)
- Loot tables for badges from *PKGBadges*: [RCT Badges - PKGBadges](https://modrinth.com/datapack/rct-badges-pkgbadges)
- Loot tables for badges from *Elemental Effects Badges*: [RCT Badges - Elemental Effects Badges](https://modrinth.com/datapack/rct-badges-elemental-effects-badges)

> Only install one of these.

## Other Addons

- [Radical Gyms & Structures](https://modrinth.com/datapack/radical-gyms-cobblemon) adds structures for gym leaders that will generate in your world.
- [Run and Bun](https://modrinth.com/mod/cobblemon-recobbled-(advanced-trainer-ai)) is an advanced trainer battle AI and provides an alternative option to configure your trainers with.
- [More Radical Trainers](https://modrinth.com/datapack/more-radical-trainers) will add many themed shorter series for you to conquer.
- [Failrun](https://modrinth.com/datapack/failrun) is another series data pack with custom trainers and a long progression-focused series.
- The mod is to easy for you? Check out [Cobblemon: Mega Showdown](https://modrinth.com/mod/cobblemon-mega-showdown), while it will enable you to use gimmicks like mega evolutions, so will it also enable these features for trainers from the core series of this mod.
- Not happy with the textures? [Trainer Texture Pack](https://modrinth.com/resourcepack/rct-trainer-textures-plus) provides many pokemon franchise inspired skins for trainers.
- [ToolTipFix](https://modrinth.com/mod/tooltipfix) fixes issues with tooltips of the Trainer Card being to large to properly read (**only on fabric**).

> These are just some suggestions. There are most likely many more exciting addons out there.

## Known Issues

- The Trainer Card arrow will not render when "Emissive Textures" is enabled in *Continuity*
- Trainers fail to spawn with *Convenient Decors* installed
- There have been complications when trying to pick up trainers with mods like *Carry On* (trainers may not be temporarily removed from worlds or the spawing system can run into unexpected issues)

## Planned features

- ~~More/Better/Fixed assets (Teams, Textures, Mobs, Dialogs, Loot tables, ...)~~
- Clear distinction between male and female trainers (textures)
- Clear distinction between adult and child trainers (models)
- ~~More config and datapack options to allow trainers beeing used in advancement like scenarios:~~
  - ~~disable despawning~~
  - ~~max trainer defeats/wins per player~~
  - ~~infinite trainer defeats/wins (e.g. by setting (global) max wins/defeats to `0`)~~
  - ~~loot condition for n'th (e.g. 1st) defeat (`defeat_count`)~~
- ~~Advancements~~
- ~~More user feedback in certain situations (e.g. when a player gains a badge)~~
- ~~Some config options~~
- ~~More commands~~
- ~~Fabric~~

## Discord

You can find a [Discord Channel](https://discord.com/channels/934267676354834442/1234121411275133031) for this mod in the [Cobblemon Discord Server](https://discord.gg/cobblemon).

## License

Copyright (c) 2026 HDainester. See [LICENSE.txt](https://gitlab.com/srcmc/rct/mod/-/raw/HEAD/LICENSE.txt) for details.
