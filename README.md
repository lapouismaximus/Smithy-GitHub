# Smithed & Smitten

Hands-on blacksmithing for Minecraft 1.21.1 (NeoForge). Heat metal in a forge, work it on the anvil with a hammer and tongs, anneal, polish and quench the parts, then assemble tools, weapons and armor by hand. Every step happens in the world, not in a crafting grid.

*Русская версия ниже.*

## Features

- **Forge and bellows**: coal-fired forge; pump the bellows to push the heat higher. Metal glows from dull red to white as it heats and cools in real time.
- **Anvil forging**: work the blank in a close-up scene. Strike in rhythm while the metal is hot enough, clear scale with a wire brush, and sweep the anvil with a broom.
- **Annealing, polishing, quenching**: cool parts slowly in a sand barrel, grind them with a polishing stone, and quench them in a tub. Each quench liquid gives the finished tool its own effect.
- **Assembly table**: put heads, handles, guards, wraps and plates together into tools, swords and armor. The table remembers the parts, so you can take a tool apart again.
- **Casting and smelting**: crucibles, a melting furnace, a bloomery and a casting stand for ingots and alloys.
- **Mithril and adamantium**: new ores and alloys, each with its own heat window and behaviour.
- **Smithed armor**: light, medium and heavy sets with paddings, plates and set bonuses (GeckoLib models).
- **Three in-game guide books** (Patchouli), every chapter open from the start.
- **JEI support** for every station, and works with Iris shaders.

Languages: English, Russian, German, Ukrainian.

## Requirements

| Mod | Version | |
|---|---|---|
| Minecraft | 1.21.1 | required |
| NeoForge | 21.1.x | required |
| [Diegesis](https://www.curseforge.com/minecraft/mc-mods/diegesis) | 1.0.0-beta.4+ | required |
| [GeckoLib](https://www.curseforge.com/minecraft/mc-mods/geckolib) | 4.9+ | required |
| [Patchouli](https://www.curseforge.com/minecraft/mc-mods/patchouli) | 1.21.1-93+ | required |
| [JEI](https://www.curseforge.com/minecraft/mc-mods/jei) | 19.x | optional |
| Sodium / Iris | 0.6 / 1.8 | optional |

## Building

Java 21 is required (Gradle downloads it automatically if missing).

```
gradlew build        # jar in build/libs/
gradlew runClient    # development client
gradlew runClient -PwithShaders   # with Sodium and Iris, to test shader compatibility
```

## Project layout

```
src/main/java/com/immersivesmithing/
  ImmersiveSmithing.java   mod entry point, wires the registries
  registry/      deferred registers: blocks, items, components, sounds, tabs
  smithing/      core rules: heat, alloys, forging, scale, annealing, quenching, parts, armor sets
  recipe/        recipe types (anvil forging, assembly, tool damaging, mortar)
  block/         blocks;  block/entity/  their block entities and tick logic
  item/          items (hammer, tongs, polishing stone, armor, guide books...)
  station/       server side of the close-up work scenes (anvil, table, crucible, mortar)
  event/         game event handlers
  advancement/   custom advancement trigger
  network/       packets
  compat/        Iris; compat/jei/ JEI plugin
  client/        client-only code
    scene/       close-up scenes (Diegesis)
    render/      block entity renderers
    item/        item renderers and models
    armor/       armor, apron and gloves rendering
    hud/         hints, heat bar, overlays
    particle/    particles
    book/        Patchouli page components
src/main/resources/
  assets/immersivesmithing/   models, textures, sounds, lang, guide book pages
  data/immersivesmithing/     recipes, tags, loot, worldgen, advancements, book definitions
```

Each Java package has a `package-info.java` with a short description. Code comments are in Russian.

## Credits

Smithed & Smitten is built on these mods. Thanks to their authors:

- [Diegesis](https://github.com/Pocky-l/diegesis) by **Pocky** (MIT): the close-up work scenes.
- [GeckoLib](https://geckolib.com/) by **Gecko, Eliot, AzureDoom, DerToaster, Tslat, Witixin** (MIT): armor models and animations.
- [Patchouli](https://www.curseforge.com/minecraft/mc-mods/patchouli) by **Vazkii** (CC BY-NC-SA 3.0): the guide books.

Inspired by [Tinkers' Construct](https://www.curseforge.com/minecraft/mc-mods/tinkers-construct) (SlimeKnights) and [Ars Nouveau](https://www.curseforge.com/minecraft/mc-mods/ars-nouveau) (Bailey).

## License

Made by **lapouismaximus**. Copyright (c) 2026 lapouismaximus. Smithed & Smitten is free software under the [GNU LGPL v3](LICENSE) (`LGPL-3.0-only`), code and assets alike; the LGPL builds on the [GNU GPL v3](COPYING).

Source code: <https://github.com/lapouismaximus/Smithed-and-Smitten>. Bugs and ideas: <https://github.com/lapouismaximus/Smithed-and-Smitten/issues>.

**16x Armor.** The mod ships an optional built-in resource pack that draws the armor in vanilla-style 16x pixels. It is off by default; turn it on in Options → Resource Packs.

**Addons are welcome.** An addon that depends on Smithed & Smitten and uses its classes, tags, recipes or data can be released under any license you like, open or closed, and you do not need to ask. If you change Smithed & Smitten itself and share the result, that changed version has to stay under the LGPL with its source available. Credit is appreciated.

---

# Smithed & Smitten (по-русски)

Кузнечное дело своими руками для Minecraft 1.21.1 (NeoForge). Нагрей металл в горне, откуй деталь молотом и клещами на наковальне, отожги, отшлифуй и закали её, а потом собери инструмент, оружие или броню. Всё делается в мире, а не в сетке крафта.

- **Горн и мехи**: металл раскаляется и остывает по-настоящему, цвет каления виден сразу.
- **Ковка на наковальне**: ковка в отдельной сцене, удары в ритм, окалина, щётка и веник.
- **Отжиг, шлифовка, закалка**: бочка с песком, полировальный камень и чан, у каждой жидкости свой эффект.
- **Верстак сборки**: навершия, рукояти, гарды, обмотки и пластины складываются в инструменты, мечи и броню.
- **Литьё и плавка**: тигли, плавильная печь, штукофен и литейная подставка.
- **Мифрил и адамантий**: новые руды и сплавы.
- **Кованая броня**: лёгкая, средняя и тяжёлая, с подкладками, пластинами и бонусами комплекта.
- **Три книги-справочника** в игре, все главы доступны сразу.
- **JEI** и совместимость с шейдерами Iris.

Обязательные зависимости: NeoForge 21.1, Diegesis, GeckoLib, Patchouli.

**Лицензия: GNU LGPL v3.** Аддоны к Smithed & Smitten можно выпускать под любой лицензией, спрашивать разрешения не нужно. Если ты меняешь сам Smithed & Smitten и выкладываешь изменённую версию, она должна оставаться под LGPL с открытым кодом.

**Благодарности.** Smithed & Smitten построен на этих модах, спасибо их авторам:

- **Diegesis** (Pocky): сцены работы крупным планом.
- **GeckoLib** (Gecko, Eliot, AzureDoom, DerToaster, Tslat, Witixin): модели и анимации брони.
- **Patchouli** (Vazkii): книги-справочники.

Вдохновение: **Tinkers' Construct** (SlimeKnights) и **Ars Nouveau** (Bailey).
