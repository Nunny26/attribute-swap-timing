# Attribute Swap Timing

Client-side Fabric mod for Minecraft 1.21.11, for practicing attribute swapping. When you hit something and swap from a fast item (empty hand, totem, blocks) to a weapon, the action bar shows how far off the swap was in ticks and milliseconds. It also tracks lunge swaps.

```
Perfect Swap (0 ticks / 14ms)
Too Early (-1 tick / -42ms)
Too Slow (+2 ticks / +105ms)
```

Negative means the swap came before the attack. Display only: it sends no packets and doesn't touch your inputs.

## Install

Drop the jar in your `mods` folder along with [Fabric API](https://modrinth.com/mod/fabric-api) for 1.21.11.

The toggle key is unbound by default. Set it in Options > Controls > Key Binds, under "Attribute Swap Timing".

## How timing works

The server updates your attributes once per tick. If the slot change and the attack reach it before that update, the hit uses the new weapon with the old item's attributes. That's a perfect swap.

- **Hotbar keys:** the client sends the slot change one tick late, or right before an attack. Pressing the key one tick before you attack still counts as 0 ticks.
- **Scroll wheel:** no spare tick. One tick before the attack is too early.
- **Spears:** no spare tick. They need a full charge, so the client refuses the attack one tick after a swap.

Ticks are measured on your client. Lag can change how the server groups the packets. The ms value is only as precise as your frame time.

## Lunge swaps

A spear has to be fully charged to lunge. In the tick you swap, the game still checks the charge of the item you came from. So if that item is charged, swapping to a spear with Lunge and left-clicking in the same tick lunges right away. An empty hand or totem recharges in 5 ticks, a sword in 13, an iron spear in 19.

Lunge swaps count from any item and don't need a target.

```
Perfect Lunge Swap (0 ticks / 14ms)
Lunge Too Early (-1 tick / -42ms)
Lunge Too Slow (+2 ticks / +105ms)
Lunge Not Charged (3 ticks left)
No Lunge (low food)
```

- **Too Early / Too Slow:** tracked up to 1000ms apart, instead of the 200ms for normal swaps. Change it with `lungeWindowMs`.
- **Not Charged:** the swap was on time but the old item hadn't recharged, or you clicked again while the spear itself was recharging.
- **Not Charged (waiting for server):** the item is ready, but the client hasn't received its attack speed from the server yet. Higher ping makes this take longer.
- **No Lunge:** the game blocked it. That happens at 6 food or less, in water, while riding or gliding, and while using an item such as a shield.

Clicking again within half a second doesn't replace the last message with Not Charged.

## Config

`config/attributeswaptiming.json`, created on first launch. To reload it in game, press the toggle key twice.

| Option | Default | Description |
| --- | --- | --- |
| `enabled` | `true` | Same as the toggle key |
| `detectionWindowMs` | `200` | Max gap between swap and attack |
| `perfectToleranceTicks` | `0` | Ticks off that still show as perfect |
| `nearMissTicks` | `1` | Misses up to this are yellow, larger ones red |
| `minSourceAttackSpeed` | `3.0` | Min attack speed of the item you swap from. Hand is 4.0, sword 1.6 |
| `targetWeapons` | swords, axes, spears, mace, trident | Item IDs, or tags starting with `#` |
| `includeAllDamageItems` | `false` | Count any item that adds attack damage |
| `detectLungeSwaps` | `true` | Track lunge swaps |
| `lungeWindowMs` | `1000` | Like `detectionWindowMs`, for lunge swaps |

Set `minSourceAttackSpeed` to `1.5` to include sword to mace swaps.

## Building

```
.\gradlew.bat build     # Windows
./gradlew build         # Linux/macOS
```

The jar ends up in `build/libs`. Gradle needs JDK 25 and compiles with JDK 21; it downloads either one if it's missing. The project uses Mojang mappings.

`gradlew runClientGameTest` plays each kind of swap in a real client and checks the result against the server.
