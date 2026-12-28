# LibreHaptics for Minecraft (`mod-Minecraft`)

Official multi-version **Fabric** client mod for **LibreHaptics (ABI v1.1 & LHFX v1.1)** supporting **QuestCraft (Meta Quest)**, **PCVR (Vivecraft)**, and **PC Flat** (automatic fallback without Vivecraft) from a single codebase.

Streams 64-byte `LH_EventPacket` frames over local UDP (`127.0.0.1:19800`) to **LibreHaptics Player Lite** / **Player Core**. Works strictly client-side (including multiplayer servers).

---

## Supported Minecraft Versions

| Minecraft | Java | Fabric Loader | Release JAR |
|---|---|---|---|
| `1.20.1` | `>= 17` | `>= 0.16.0` | `librehaptics-minecraft-1.1.3+mc1.20.1.jar` |
| `1.20.4` | `>= 17` | `>= 0.16.0` | `librehaptics-minecraft-1.1.3+mc1.20.4.jar` |
| `1.21.1` | `>= 21` | `>= 0.16.0` | `librehaptics-minecraft-1.1.3+mc1.21.1.jar` |
| `1.21.4` | `>= 21` | `>= 0.16.0` | `librehaptics-minecraft-1.1.3+mc1.21.4.jar` *(QuestCraft 6.0.0 default)* |
| `1.21.5` | `>= 21` | `>= 0.16.10` | `librehaptics-minecraft-1.1.3+mc1.21.5.jar` |
| `1.21.8` | `>= 21` | `>= 0.16.14` | `librehaptics-minecraft-1.1.3+mc1.21.8.jar` |
| `1.21.10` | `>= 21` | `>= 0.17.0` | `librehaptics-minecraft-1.1.3+mc1.21.10.jar` |
| `1.21.11` | `>= 21` | `>= 0.17.3` | `librehaptics-minecraft-1.1.3+mc1.21.11.jar` |
| `26.1.2` | `>= 25` | `>= 0.18.4` | `librehaptics-minecraft-1.1.3+mc26.1.2.jar` *(26.1-26.1.2)* |
| `26.2` | `>= 25` | `>= 0.18.4` | `librehaptics-minecraft-1.1.3+mc26.2.jar` |
| `26.3` | `>= 25` | `>= 0.19.3` | `librehaptics-minecraft-1.1.3+mc26.3.jar` |
| `26.4.1` | `>= 25` | `>= 0.20.0` | `librehaptics-minecraft-1.1.3+mc26.4.1.jar` *(26.4-26.4.1)* |

---

## Installation

### Meta Quest (QuestCraft)
- **In-Game Mod Manager (Modrinth):** Open **QuestCraft** → **Mod Manager**, search for **LibreHaptics**, and install the matching Fabric build for your Minecraft instance.
- **Manual (GitHub Releases / ADB):** Download `librehaptics-minecraft-<ver>+mc<mc_ver>.jar` from **GitHub Releases** and copy it into `/sdcard/Android/data/com.qcxr.qcxr/files/instances/<version>/mods/`, or run:
  ```bash
  ./deploy-to-quest.sh 1.21.5 1.21.5
  ```

### PCVR (Fabric + Vivecraft) & PC Flat (Fabric)
1. Install **Fabric Loader** and **Fabric API** (plus **Vivecraft** for PCVR; optional for PC Flat).
2. Drop the matching `librehaptics-minecraft-<ver>+mc<mc_ver>.jar` into your instance's `mods/` folder.
3. Run your **LibreHaptics** receiver on UDP `127.0.0.1:19800` (configurable via `config/librehaptics.json` or `LH_UDP_HOST` / `LH_UDP_PORT`).

---

## Supported Haptic Effects

- **3D Directional Damage:** Melee hits, arrows/projectiles & headshots, explosions, fall impact (feet + waist), fire/lava, lightning (torso + dual arms), drowning, freezing, cactus/berries/thorns, Warden Sonic Boom, magic/poison/wither, and starvation.
- **Weapons, Shield & Tools (Left / Right):** Bow draw notches & release, crossbow charge lock & fire, sword/axe/mace/trident/tool/fist strikes (scaled by charge & crits), shield block/disable, item throws (trident, pearl, wind charge, snowball, egg, rod), block mining ticks & break pop, and armor/tool breakage.
- **Environment & Weather:** Nearby explosion shockwaves, distant thunder rumble, soft landings, optional raindrops, and portal transitions.
- **VR Trackers & Locomotion:** Climbing latches, over-shoulder backpack holster, boat rowing, minimal full-vest underwater surround, Riptide Trident spiral launch, teleport whoosh, Elytra wind & firework boost, and XP level-up.
- **Player Vitals:** Dynamic low-HP heartbeat (*lub-dub*, 72-126 BPM), low underwater oxygen, fire crackle, freezing shiver, hunger growl, eating/drinking & beneficial/harmful potions, Totem of Undying, and player death.

---

## In-Game Commands & Configuration

Config file: `config/librehaptics.json` (auto-created on first launch). Target endpoint priority: `LH_UDP_HOST` / `LH_UDP_PORT` env vars → `config/librehaptics.json` → `127.0.0.1:19800`.

| Command | Action |
|---|---|
| `/lh status` | Show mod status, UDP target, intensity scale, VR/Flat mode, and packet counters |
| `/lh toggle` | Toggle haptics on/off |
| `/lh intensity <0.0..2.0>` | Set global intensity scale |
| `/lh reload` | Reload `config/librehaptics.json` |
| `/lh debug` | Toggle packet debug logging (including `effect_hash`) |
| `/lh test <effect>` | Trigger test pulse: `front`, `back`, `left`, `right`, `headshot`, `bow`, `crossbow`, `sword`, `shield`, `explosion`, `fall`, `lightning`, `heartbeat`, `riptide`, `totem`, `death` |

---

## Custom `.lhfx` Overrides (`effect_hash`)

Every packet stamps a 32-bit **FNV-1a (ASCII lowercase)** `effect_hash` at byte offset `0x3C` (canonical parity vectors: `"Flashlight"` → `0xE7060113`, `"Shotgun2x"` → `0x850757E7`). Multi-zone events share one hash per datagram for clean `.lhfx` override or mute deduplication.

| Effect (`metadata.id`) | `effect_hash` | Effect (`metadata.id`) | `effect_hash` |
|---|---|---|---|
| `DamageProjectile` | `0x770A6D87` | `ExplosionShockwave` | `0x6177B65B` |
| `DamageMelee` | `0x2385141C` | `ThunderRumble` | `0x41AF1D80` |
| `DamageHeadshot` | `0x6FE2D18A` | `SoftLanding` | `0x6CF7682C` |
| `DamageExplosion` | `0x2DA06677` | `BurningPulse` | `0x6DD54481` |
| `DamageFall` | `0x767A9B29` | `FreezingPulse` | `0xBC43B6FE` |
| `DamageFire` | `0xC0476E64` | `LowAirPulse` | `0xEA4705A4` |
| `DamageLightning` | `0x6FAB4742` | `HeartbeatLub` | `0xCA40A97A` |
| `DamageDrowning` | `0x1E0FA32E` | `HeartbeatDub` | `0x53A9A962` |
| `DamageFreezing` | `0x039E849C` | `HungerGrowl` | `0xBA3E3797` |
| `DamagePrickly` | `0x7BEB520C` | `ConsumeEatTick` | `0x4F93CD50` |
| `DamageSonicBoom` | `0x96151B87` | `ConsumeDrinkTick` | `0xE4979DF4` |
| `DamageMagic` | `0xB5AFB1D3` | `PotionBeneficial` | `0x70A7E672` |
| `DamageStarvation` | `0x32B75833` | `PotionHarmful` | `0xE19FB213` |
| `DamageGeneric` | `0x56F0CD4D` | `ConsumeComplete` | `0x084DB3DE` |
| `BowDraw` | `0x3A15D019` | `ClimbLatch` | `0x82E1E80C` |
| `BowFullDraw` | `0xE44D05A0` | `BackpackHolster` | `0x9588304E` |
| `BowRelease` | `0xFC8A17D8` | `SwimStroke` | `0x8838E03D` |
| `CrossbowLoaded` | `0x75117134` | `RowStroke` | `0xA7CC5C43` |
| `CrossbowFire` | `0x5C0916F5` | `TeleportWhoosh` | `0x388CE42C` |
| `MeleeSword` | `0x498F7998` | `ElytraWind` | `0x86F93F9E` |
| `MeleeAxe` | `0x9B185CC5` | `FireworkBoost` | `0xC80DD8CF` |
| `MeleeMace` | `0x6A6C1251` | `RainDrop` | `0x0D4B890A` |
| `MeleeTrident` | `0xF862389D` | `TotemPop` | `0x3638E925` |
| `MeleeTool` | `0x8B181C15` | `PlayerDeath` | `0xE84091E2` |
| `MeleeFist` | `0x20CC06DD` | `PortalWarp` | `0x37D47355` |
| `ShieldBlock` | `0x9FB60501` | `ArmorBreakHead` | `0x04B77729` |
| `ItemThrow` | `0x3BCB9B26` | `ToolBreak` | `0x838D841A` |
| `MiningTick` | `0x14F685D8` | `ArmorBreakFeet` | `0x2D0D38CF` |
| `BlockBreak` | `0x32ABE409` | `ArmorBreakTorso` | `0x8F7C6BCE` |
| `WaterSplash` | `0xF195F45F` | `LevelUp` | `0x79D56398` |
| `RiptideLaunch` | `0x3609A903` | | |

---

## Building & Adding a New Minecraft Version

Requires **JDK 25**:

```bash
./build-all.sh          # test & build all configured MC versions into dist/
./build-all.sh 1.21.4   # build a single version
```

**Adding a new MC version (3 steps):**
1. Add one entry to [`versions.json`](versions.json) (`mc`, `java`, `fabricApi`, `loaderVersion`, `loaderMin`, `minecraftDependency`, and `unobfuscated: true` for MC 26.1+).
2. Run `./build-all.sh <mc_version>` (add a Stonecutter `//? if >=<ver> { ... //?}` guard only if Mojang changed an API).
3. Commit and push a `vX.Y.Z` tag - GitHub Actions automatically builds and attaches all `.jar` + `.sha256` files to the release.

---

## EMS Safety Notice

Some combat and weapon effects include EMS modality hints (`LH_FLAG_PREFER_EMS`) for compatible hardware (such as TrueGear arm cuffs or OWO suits). Do not use EMS hardware if you have a pacemaker, implanted medical device, heart condition, or epilepsy, or if you are pregnant. You can disable EMS at any time in LibreHaptics Player settings.

## Disclaimer

This is an unofficial community mod and is not affiliated with, endorsed by, or sponsored by Mojang Studios or Microsoft. All trademarks belong to their respective owners.

---

## License

[MIT](LICENSE) © 2026 LibreHaptics
