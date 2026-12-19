# Changelog

## 0.1.0

First public release.

- Forge, bellows, anvil forging scene, scale, wire brush and broom.
- Annealing barrel, polishing stone, quench tub with special liquids.
- Assembly table for tools, swords and armor; disassembly.
- Crucibles, melting furnace, bloomery, casting stand.
- Mithril and adamantium ores and alloys.
- Smithed light, medium and heavy armor with paddings, plates and set bonuses.
- Three guide books with advancement-locked chapters, in English and Russian.
- JEI categories; Iris shader compatibility.
- Vanilla crafting recipes for iron tools and iron armor are disabled; iron gear is made at the forge.

### Fixes before release

- Rabbit hide wrap on a tool handle now gives each tool its own bonus: pickaxe +10% ore XP, axe 10% sapling from a living tree's log, shovel 10% extra flint from gravel, hoe +10% XP (sculk). Tooltips show the bonus of the actual tool.
- Weapon quench rebalance: sea brine gives +2 damage underwater (attacker or target with head in water) instead of against aquatic mobs; slime no longer adds knockback, a weapon gets the same "some hits cost no durability"; mead is now lifesteal — 5% of damage dealt, at least half a heart — instead of healing on kill.
- Handle rebalance: bone rod — tools +5% mining speed, sword grip +20% attack speed, both −20% durability; blaze rod — sword +10% attack speed in the Nether and while burning (tools keep +10% mining in the Nether); breeze rod — +10% attack speed and hits launch a grounded target about 2 blocks up with a wind-charge gust (no more extra knockback); prismarine — sword +20% attack speed underwater; armadillo scute wrap — +1 block reach (attack reach on a sword, block reach on a tool). Slime + scute resonance line is hidden until it gets a new effect.
- Nether tear armor, 4 pieces: "Tear" no longer recharges on a timer — it recharges once you sleep through the night in a bed. The ability icon shows "Zz" while it waits.
- The "Hot" / "Very hot — it will burn your hand" warning is no longer a separate label under the crosshair: it is a line in the apron hints (forge, anvil, melting furnace, crucible, casting stand, cooling rack, blank stack, sand barrel, quench tub). The forge, anvil and bloomery apron hints now hang next to the block with a pointer line, like the barrel and tub hints.
- Handle resonances finished: ink + rabbit hide — sneak or back attacks are always critical; tools dig 1.5× faster in the dark. Slime + scute — +0.5 more reach (weapon and tools); hoe saves durability 1.5× more often. Mead + leather — pickaxe ore also gives saturation; axe apples 1.5× more often with a 1% golden apple; hoe food 1.5× more often. Spider venom + string — pickaxe mines deepslate and tuff 3×3. Chorus + breeze — tools get +25% XP straight to you; hoe tills and harvests ripe crops 3×3 and replants them. Glow ink + phantom on a shovel — its paths give +20% walking speed. Spider venom + string on a shovel — sand, gravel, clay and mud are dug 3×3; on a hoe — farmland it tills has no pests, crops on it grow about 25% faster. Mead + leather on a shovel — digging dirt sometimes restores a point of food, like a pickaxe on ore. Each tool now shows only its own resonance line.
- A raw wrap on the assembly table lists its bonus for each tool: sword, pickaxe, axe, shovel and hoe.
- The heat scale in the guide book no longer starts with a flat grey block: the cold end now darkens smoothly into dark red, like the apron scale.
- All chapters of the three guide books are open from the start.
- Stations (anvil, assembly table, crucible, mortar) open from about 2 blocks away instead of 5. When a scene opens, the smith walks up to the working side of the station (its front, the side the scene is viewed from) and turns to face it; at the assembly table they stand in the middle of its two halves. If the front is blocked, they use the nearest free side.
- Third-person smithing pose: the hammer now strikes the metal with its head and the tongs reach down to the workpiece.
- The melting furnace no longer drops itself as an item when broken in creative mode.
- In creative mode, metal, blanks, parts and crucibles put into the forge, anvil, melting furnace, casting stand, cooling rack, sand barrel, quench tub, tool rack or a blank stack now leave your inventory, and come back when you take them out, instead of being copied.
- The assembly table icon now shows the table as it looks in the world: both halves, the blueprints and the desk props.
- Removed the "Free your hand or use tongs" hint at the forge and the anvil.
- License changed to the GNU LGPL v3: addons, resource packs and modpacks are welcome.
- Tools hanging on the apron are now visible to other players.
- A cooled crucible can be taken by hand from a cold forge or melting furnace (Shift + right click with an empty hand).
- Hot items can always be picked up; above the safe limit (orange heat with gloves) they burn your hand. A "Hot" / "Very hot" line in the apron hints replaces the old refusal messages.
- The forge shows the melting progress bar of a crucible; melting pauses instead of resetting when the crucible cools or is moved to the casting stand.
- Iron melts twice as fast in crucibles.
- Mortar: Shift + click fills the mortar with as much as fits; new "Fill the jars" button pours the powder into matching or empty jars nearby; Shift + right click with an empty bucket takes the oil instead of opening the mortar.
- Armor plate tooltips say "armor piece durability" instead of "tool durability".
- The assembly table no longer drops as an item when broken in creative mode.
- Leather padding tooltip explains what enchantability does.
- Axe: doubled logs, apples and night experience come only from living trees (no more duping with placed logs); the axe no longer smelts ore or gives food from ore like a pickaxe.
- The annealing barrel shows the temperature of every part.
- The wrap on a handle lying on the assembly table no longer disappears at some camera angles.
- Other players now see the smith at work: at the anvil the hammer is raised, comes down in time with the sparks and bounces off the metal while the other hand holds the workpiece by its edge with tongs; at the mortar the pestle moves up and down and the arm follows it; when polishing, both arms are raised (the part and the stone).
