# LibreHaptics for Minecraft (`mod-Minecraft`)

Oficjalny, wielowersyjny i wieloplatformowy mod kliencki **Fabric** ekosystemu **LibreHaptics (ABI v1.1 & LHFX v1.1)** dla Minecraft Java Edition.

Z **jednej wspólnej bazy kodu** obsługuje wszystkie 3 platformy:
- **Meta Quest Standalone** (**QuestCraft**, Fabric + Vivecraft OpenXR),
- **PCVR** (Minecraft Java + Fabric + Vivecraft),
- **PC Flat** (Minecraft Java + Fabric — automatyczny, bezpieczny fallback gdy Vivecraft nie jest zainstalowany lub VR jest wyłączony).

Wysyła ścisłe 64-bajtowe pakiety fizyczno-semantyczne `LH_EventPacket` z deterministycznym hashem `effect_hash` (FNV-1a 32-bit na offsecie `0x3C`) bezpośrednio przez lokalny UDP (`127.0.0.1:19800`) do **LibreHaptics Player Lite** (Meta Quest) lub przyszłego **LibreHaptics Player Core** (PC).

- **Zero wątków tła** (100% synchronicznie na wątku klienta Minecrafta).
- **Zero alokacji w gorącej ścieżce UDP** (ponownie używany bufor TX i `DatagramPacket`).
- **Zero zewnętrznych bibliotek** (czysty mod kliencki — działa również na serwerach multiplayer bez pluginów po stronie serwera).

---

## Architektura komunikacji

```text
Minecraft (QuestCraft / PCVR Vivecraft / PC Flat + Fabric)
  └── librehaptics-minecraft-<ver>+mc<mc_ver>.jar
        ├── Mixiny (obrażenia 3D, eksplozje, tarcza, walka wręcz, kopanie, jedzenie, totem, pioruny)
        ├── VivecraftBridge (miękka refleksja VR: bodyYaw, reverseHands, Bow/Climb/Backpack/Row/Teleport; fallback PC Flat)
        ├── TcsProjection (World 3D → czysty jednostkowy cylinder TCS (ux, y, uz), głowa Y=+1.35, stopy Y=-1.25, ramiona ±1.40)
        ├── HapticSynthesizer (ABI v1.1: jawne PREFER_EMS / SUPPRESS_EMS, brak PENETRATION na PARAMETRIC, FNV-1a effect_hash)
        └── LHUdpClient ──[N × 64 B LH_EventPacket @ 127.0.0.1:19800]──>
              LibreHaptics Player Lite / Core (:loom_service / UdpEventReceiver)
                └── LhfxAssetRegistry (effect_hash override/mute) → LoomMixer → H-VBAP → FleshEQ → SafetyGuard
                      ├── TrueGear Vest (40 silników + opaski EMS ramion L/P)
                      ├── bHaptics TactSuit X40 / X16
                      ├── OWO Skin (10 elektrod EMS)
                      └── DIY HAL v1 (UDP 19900)
```

---

## Wspierane wersje Minecrafta

Wszystkie wersje budowane są automatycznie z jednej bazy kodu dzięki **Stonecutter + Fabric Loom** na podstawie pojedynczego źródła prawdy [`versions.json`](versions.json):

| Minecraft | Wymagana Java | Fabric Loader | Plik artefaktu w GitHub Release | Główne przeznaczenie |
|---|---|---|---|---|
| `1.20.1` | Java `>= 17` | `>= 0.16.0` | `librehaptics-minecraft-1.1.0+mc1.20.1.jar` | Modpacki PCVR Vivecraft / PC Flat, starszy QuestCraft |
| `1.20.4` | Java `>= 17` | `>= 0.16.0` | `librehaptics-minecraft-1.1.0+mc1.20.4.jar` | QuestCraft 5.x, PCVR / PC |
| `1.21.1` | Java `>= 21` | `>= 0.16.0` | `librehaptics-minecraft-1.1.0+mc1.21.1.jar` | Nowoczesne modpacki Fabric/Vivecraft, QuestCraft Pojlib |
| `1.21.4` | Java `>= 21` | `>= 0.16.0` | `librehaptics-minecraft-1.1.0+mc1.21.4.jar` | **QuestCraft 6.0.0 (domyślna)**, PCVR / PC |
| `1.21.5` | Java `>= 21` | `>= 0.16.10` | `librehaptics-minecraft-1.1.0+mc1.21.5.jar` | Nowe wydania Fabric/Vivecraft (API tagów `ItemTags`, dźwięk tarczy) |
| `1.21.8` | Java `>= 21` | `>= 0.16.14` | `librehaptics-minecraft-1.1.0+mc1.21.8.jar` | Nowoczesny Fabric / Vivecraft |
| `1.21.11` | Java `>= 21` | `>= 0.17.3` | `librehaptics-minecraft-1.1.0+mc1.21.11.jar` | Najnowsze stabilne wydanie 1.21.x |

---

## Instalacja

### 1. Meta Quest Standalone (**QuestCraft 6.0.0**)

#### Opcja A — 1-Click przez LibreHaptics Player Lite *(zalecana)*
1. Otwórz **LibreHaptics Player Lite** na goglach Meta Quest i odśwież katalog (`↻ GitHub`).
2. Wybierz **Minecraft (QuestCraft / Vivecraft / Fabric)** i kliknij **Zainstaluj** (przy pierwszym razie wskaż folder `mods` instancji QuestCrafta przez selektor SAF).
3. Połącz kamizelkę w Player Lite, a następnie uruchom **QuestCraft**.

#### Opcja B — Ręczna instalacja przez ADB
1. Pobierz plik `.jar` odpowiadający wersji Minecrafta w Twojej instancji (dla QuestCraft 6.0.0: `librehaptics-minecraft-1.1.0+mc1.21.4.jar`) z **GitHub Releases** lub zbuduj lokalnie.
2. Wgraj przez dołączony skrypt (automatycznie czyści starsze `librehaptics-minecraft-*.jar` oraz legacy `librehaptics-questcraft-*.jar`):
   ```bash
   ./deploy-to-quest.sh              # domyślnie: MC 1.21.4, instancja 1.21.4
   ./deploy-to-quest.sh 1.21.1 1.21.1
   ```
   lub ręcznie:
   ```bash
   adb push dist/librehaptics-minecraft-1.1.0+mc1.21.4.jar \
     "/sdcard/Android/data/com.qcxr.qcxr/files/instances/1.21.4/mods/"
   ```

### 2. PCVR (Minecraft Java + Fabric + Vivecraft)
1. Zainstaluj **Fabric Loader**, **Fabric API** oraz **Vivecraft** dla wybranej wersji Minecrafta (np. `1.20.1`, `1.21.1`, `1.21.4`, `1.21.8`).
2. Pobierz odpowiadający wersji Minecrafta plik `librehaptics-minecraft-1.1.0+mc<wersja>.jar` z **GitHub Releases** i wrzuć go do katalogu `mods/` Twojej instancji (Prism Launcher / Modrinth App / oficjalny launcher).
3. Uruchom odbiornik **LibreHaptics** na porcie UDP `19800` (lokalnie `127.0.0.1:19800` albo zdalnie poprzez `config/librehaptics.json` / `LH_UDP_HOST` + `LH_UDP_PORT`).

### 3. PC Flat (Minecraft Java + Fabric bez VR)
1. Zainstaluj **Fabric Loader** oraz **Fabric API** dla swojej wersji Minecrafta — **Vivecraft NIE jest wymagany**.
2. Wrzuć odpowiedni plik `librehaptics-minecraft-1.1.0+mc<wersja>.jar` do katalogu `mods/`.
3. Mod automatycznie wykrywa brak Vivecrafta (albo wyłączony tryb VR) i przełącza się na tryb **PC Flat**, używając standardowej orientacji kamery gracza (`player.getYRot()`) i mapowania ręki dominującej (`MAIN_HAND` / `OFF_HAND`).

---

## Komendy czatu w grze

Działają wyłącznie lokalnie po stronie klienta (również na serwerach multiplayer):

| Komenda | Działanie |
|---|---|
| `/lh status` | Wyświetla stan moda, docelowy adres UDP, mnożnik mocy, tryb (`VR Active` / `Vivecraft Standby` / `PC Flat`) i statystyki pakietów |
| `/lh toggle` | Włącza / wyłącza haptykę i zapisuje ustawienie |
| `/lh intensity <0.0..2.0>` | Ustawia globalny mnożnik siły i zapisuje do `config/librehaptics.json` |
| `/lh reload` | Przeładowuje `config/librehaptics.json` bez restartu gry |
| `/lh debug` | Przełącza szczegółowe logowanie pakietów (w tym `hash=0x...`) do logu gry |
| `/lh test <efekt>` | Wysyła natychmiastowy impuls testowy: `front`, `back`, `left`, `right`, `headshot`, `bow`, `crossbow`, `sword`, `shield`, `explosion`, `fall`, `lightning`, `heartbeat`, `totem`, `death` |

---

## Konfiguracja (`config/librehaptics.json`) i zmienne środowiskowe

Plik `config/librehaptics.json` jest tworzony automatycznie przy pierwszym uruchomieniu gry (zachowana pełna zgodność ścieżki dla dotychczasowych testerów).

Priorytet docelowego adresu UDP:
1. Zmienne środowiskowe **`LH_UDP_HOST`** oraz **`LH_UDP_PORT`** (jeśli ustawione i poprawne),
2. Wartości `host` / `port` w **`config/librehaptics.json`**,
3. Domyślny endpoint kanoniczny: **`127.0.0.1:19800`**.

---

## Obsługiwane zdarzenia haptyczne

| Kategoria | Szyna Loom | Szczegóły |
|---|---|---|
| **Obrażenia kierunkowe 3D** | `CriticalImpact (0)` | Czysta projekcja World → jednostkowy cylinder TCS `(ux, y, uz)` względem realnego obrotu torsu VR (`VRData.getBodyYawRad()`) z fallbackiem `hurtDir` dla serwerów multiplayer. Projekcja boków kamizelki i efektów dookolnych realizowana po stronie silnika Loom (zero spłaszczania `Z` i zero duplikacji pakietów). Rozróżnia: strzały/pociski (`PREFER_EMS`, bez bitu `PENETRATION` na pakiecie `PARAMETRIC`, z wykrywaniem headshota), ciosy wręcz, eksplozje, upadek (stopy + pas), ogień/lawę, piorun (tors + oba ramiona EMS), tonięcie, zamarzanie, kaktus/ciernie, Warden Sonic Boom, magię/truciznę i głód. |
| **Broń, tarcza i narzędzia (L/P)** | `WeaponRecoil (1)` | Naciąg cięciwy łuku (`BowTracker` 6 stopni + klik pełnego naciągu), odrzut strzału, naciąg i strzał z kuszy, trafienia mieczem/siekierą/młotem/trójzębem/narzędziem/pięścią (klasyfikacja przez `ItemTags`, zgodna z MC `1.20.1`–`1.21.11+`), blok tarczą na właściwym ramieniu (EMS + bark; na MC `1.21.5+` przez `SoundEvents.SHIELD_BLOCK`/`SHIELD_BREAK`), rzuty (perła, trójząb, Wind Charge, śnieżka, jajko, wędka), rytmiczne kopanie skalowane twardością bloku + trzask rozbicia, pęknięcie broni/zbroi. |
| **Eksplozje i środowisko** | `Environment (2)` | Kierunkowa fala podmuchu sub-basowego (`26 Hz`) od pobliskich eksplozji TNT/Creepera (do 18 bloków), grzmoty piorunów (do 42 bloków), miękkie lądowania, opcjonalne krople deszczu, przejście przez portal. |
| **Lokomocja i ciało VR** | `UiFeedback (4)` / `Environment (2)` | Wspinaczka (`ClimbTracker` L/P), sięganie do plecaka za plecy (`BackpackTracker` L/P), wiosłowanie (`RowTracker` L/P), pływanie, teleportacja, wiatr podczas lotu Elytrą + odrzut fajerwerki na plecach, awans poziomu XP. |
| **Parametry życiowe** | `PlayerVitals (3)` / `UiFeedback (4)` | Dynamiczne podwójne bicie serca (*lub-dub*, 72–126 BPM) na kanonicznym punkcie górnej lewej klatki `(-0.30, 0.65, 0.95)`, `spread = 0.42` (rzędy `R0+R1`, bez zahaczania o `R2`), ostrzeżenie niskiego tlenu pod wodą, skwierczenie ognia, dreszcze mrozu, burczenie brzucha, żucie/picie mikstur (korzystne vs szkodliwe), Totem Nieśmiertelności i śmierć gracza. |

---

## Tabela `effect_hash` dla twórców paczek `.lhfx` (ABI v1.1 & LHFX v1.1)

Każdy wysyłany pakiet parametryczny `LH_EventPacket` zapisuje deterministyczny 32-bitowy hash **FNV-1a (ASCII lowercase)** pod offsetem `0x3C..0x3F` (Little-Endian). Wektory kontrolne zgodności z całym ekosystemem: `"Flashlight"` → `0xE7060113`, `"Shotgun2x"` → `0x850757E7`.

- **Deduplikacja pakietów wielostrefowych:** wszystkie pakiety należące do jednego zdarzenia w jednym datagramie UDP (np. `DamageFall`, `DamageLightning`, `MeleeSword`, `ShieldBlock`, `BowRelease`, `TotemPop`) niosą ten sam `effect_hash`, więc nadpisanie lub wyciszenie zasobem `.lhfx` obejmuje cały efekt atomowo.
- **Dziedziczenie współrzędnych 3D:** ustaw `spatial.default_position: null` oraz `spatial.mode: "tcs_point"` w zasobie `.lhfx`, aby odziedziczyć żywy kierunek trafienia 3D z Minecrafta.
- **Wyciszenie efektu (Mute):** utwórz zasób `.lhfx` o pasującym `metadata.id` z wyłączonymi warstwami (`"enabled": false` lub `"is_muted": true`).

| Kategoria | Nazwa efektu (`metadata.id`) | `effect_hash` (FNV-1a 32-bit) | Szyna / Pakiety | EMS |
|---|---|---|---|---|
| **Obrażenia 3D** | `DamageProjectile` | `0x770A6D87` | `CriticalImpact` (1 pkt) | `PREFER_EMS` |
| **Obrażenia 3D** | `DamageMelee` | `0x2385141C` | `CriticalImpact` (1 pkt) | `PREFER_EMS` |
| **Obrażenia 3D** | `DamageHeadshot` | `0x6FE2D18A` | `CriticalImpact` (1 pkt) | `PREFER_EMS` |
| **Obrażenia 3D** | `DamageExplosion` | `0x2DA06677` | `CriticalImpact` (1 pkt) | `SUPPRESS_EMS` |
| **Obrażenia 3D** | `DamageFall` | `0x767A9B29` | `CriticalImpact` (2 pkt: stopy + pas) | `SUPPRESS_EMS` |
| **Obrażenia 3D** | `DamageFire` | `0xC0476E64` | `CriticalImpact` (1 pkt) | `SUPPRESS_EMS` |
| **Obrażenia 3D** | `DamageLightning` | `0x6FAB4742` | `CriticalImpact` (3 pkt: tors + ramiona L/P) | `PREFER_EMS` |
| **Obrażenia 3D** | `DamageDrowning` | `0x1E0FA32E` | `CriticalImpact` (1 pkt) | `SUPPRESS_EMS` |
| **Obrażenia 3D** | `DamageFreezing` | `0x039E849C` | `CriticalImpact` (1 pkt) | `SUPPRESS_EMS` |
| **Obrażenia 3D** | `DamagePrickly` | `0x7BEB520C` | `CriticalImpact` (1 pkt) | `PREFER_EMS` |
| **Obrażenia 3D** | `DamageSonicBoom` | `0x96151B87` | `CriticalImpact` (1 pkt) | `SUPPRESS_EMS` |
| **Obrażenia 3D** | `DamageMagic` | `0xB5AFB1D3` | `CriticalImpact` (1 pkt) | `SUPPRESS_EMS` |
| **Obrażenia 3D** | `DamageStarvation` | `0x32B75833` | `CriticalImpact` (1 pkt) | `SUPPRESS_EMS` |
| **Obrażenia 3D** | `DamageGeneric` | `0x56F0CD4D` | `CriticalImpact` (1 pkt) | `SUPPRESS_EMS` |
| **Broń i tarcza** | `BowDraw` | `0x3A15D019` | `WeaponRecoil` (2 pkt: ramię + bark) | `SUPPRESS_EMS` |
| **Broń i tarcza** | `BowFullDraw` | `0xE44D05A0` | `WeaponRecoil` (2 pkt: ramię + bark) | Ramię: `PREFER_EMS`, bark: `SUPPRESS_EMS` |
| **Broń i tarcza** | `BowRelease` | `0xFC8A17D8` | `WeaponRecoil` (2 pkt: ramię + bark) | Ramię: `PREFER_EMS`, bark: `SUPPRESS_EMS` |
| **Broń i tarcza** | `CrossbowLoaded` | `0x75117134` | `WeaponRecoil` (2 pkt: ramię + bark) | `SUPPRESS_EMS` |
| **Broń i tarcza** | `CrossbowFire` | `0x5C0916F5` | `WeaponRecoil` (2 pkt: ramię + bark) | Ramię: `PREFER_EMS`, bark: `SUPPRESS_EMS` |
| **Broń i tarcza** | `MeleeSword` | `0x498F7998` | `WeaponRecoil` (2 pkt: ramię + bark) | Ramię: `PREFER_EMS`, bark: `SUPPRESS_EMS` |
| **Broń i tarcza** | `MeleeAxe` | `0x9B185CC5` | `WeaponRecoil` (2 pkt: ramię + bark) | Ramię: `PREFER_EMS`, bark: `SUPPRESS_EMS` |
| **Broń i tarcza** | `MeleeMace` | `0x6A6C1251` | `WeaponRecoil` (2 pkt: ramię + bark) | Ramię: `PREFER_EMS`, bark: `SUPPRESS_EMS` |
| **Broń i tarcza** | `MeleeTrident` | `0xF862389D` | `WeaponRecoil` (2 pkt: ramię + bark) | Ramię: `PREFER_EMS`, bark: `SUPPRESS_EMS` |
| **Broń i tarcza** | `MeleeTool` | `0x8B181C15` | `WeaponRecoil` (2 pkt: ramię + bark) | Krytyk: `PREFER_EMS`, zwykły: `SUPPRESS_EMS` |
| **Broń i tarcza** | `MeleeFist` | `0x20CC06DD` | `WeaponRecoil` (2 pkt: ramię + bark) | Krytyk: `PREFER_EMS`, zwykły: `SUPPRESS_EMS` |
| **Broń i tarcza** | `ShieldBlock` | `0x9FB60501` | `WeaponRecoil` (2 pkt: ramię + bark) | Ramię: `PREFER_EMS`, bark: `SUPPRESS_EMS` |
| **Broń i tarcza** | `ItemThrow` | `0x3BCB9B26` | `WeaponRecoil` (2 pkt: ramię + bark) | Silny rzut: `PREFER_EMS`, lekki: `SUPPRESS_EMS` |
| **Kopanie** | `MiningTick` | `0x14F685D8` | `WeaponRecoil` (2 pkt: ramię + bark) | `SUPPRESS_EMS` |
| **Kopanie** | `BlockBreak` | `0x32ABE409` | `WeaponRecoil` (2 pkt: ramię + bark) | `SUPPRESS_EMS` |
| **Środowisko** | `ExplosionShockwave` | `0x6177B65B` | `Environment` (1 pkt) | `SUPPRESS_EMS` |
| **Środowisko** | `ThunderRumble` | `0x41AF1D80` | `Environment` (1 pkt) | `SUPPRESS_EMS` |
| **Środowisko** | `SoftLanding` | `0x6CF7682C` | `Environment` (1 pkt) | `SUPPRESS_EMS` |
| **Środowisko** | `RainDrop` | `0x0D4B890A` | `Environment` (1 pkt) | `SUPPRESS_EMS` |
| **Środowisko** | `PortalWarp` | `0x37D47355` | `Environment` (1 pkt) | `SUPPRESS_EMS` |
| **Parametry życiowe** | `BurningPulse` | `0x6DD54481` | `PlayerVitals` (1 pkt) | `SUPPRESS_EMS` |
| **Parametry życiowe** | `FreezingPulse` | `0xBC43B6FE` | `PlayerVitals` (1 pkt) | `SUPPRESS_EMS` |
| **Parametry życiowe** | `LowAirPulse` | `0xEA4705A4` | `PlayerVitals` (1 pkt) | `SUPPRESS_EMS` |
| **Parametry życiowe** | `HeartbeatLub` | `0xCA40A97A` | `PlayerVitals` (1 pkt) | `SUPPRESS_EMS` |
| **Parametry życiowe** | `HeartbeatDub` | `0x53A9A962` | `PlayerVitals` (1 pkt) | `SUPPRESS_EMS` |
| **Parametry życiowe** | `HungerGrowl` | `0xBA3E3797` | `PlayerVitals` (1 pkt) | `SUPPRESS_EMS` |
| **Jedzenie i mikstury** | `ConsumeEatTick` | `0x4F93CD50` | `UiFeedback` (1 pkt) | `SUPPRESS_EMS` |
| **Jedzenie i mikstury** | `ConsumeDrinkTick` | `0xE4979DF4` | `UiFeedback` (1 pkt) | `SUPPRESS_EMS` |
| **Jedzenie i mikstury** | `PotionBeneficial` | `0x70A7E672` | `UiFeedback` (1 pkt) | `SUPPRESS_EMS` |
| **Jedzenie i mikstury** | `PotionHarmful` | `0xE19FB213` | `PlayerVitals` (1 pkt) | `SUPPRESS_EMS` |
| **Jedzenie i mikstury** | `ConsumeComplete` | `0x084DB3DE` | `UiFeedback` (1 pkt) | `SUPPRESS_EMS` |
| **Lokomocja i VR** | `ClimbLatch` | `0x82E1E80C` | `UiFeedback` (2 pkt: ramię + bark) | `SUPPRESS_EMS` |
| **Lokomocja i VR** | `BackpackHolster` | `0x9588304E` | `UiFeedback` (1 pkt) | `SUPPRESS_EMS` |
| **Lokomocja i VR** | `SwimStroke` | `0x8838E03D` | `Environment` (1 pkt) | `SUPPRESS_EMS` |
| **Lokomocja i VR** | `RowStroke` | `0xA7CC5C43` | `Environment` (2 pkt: bark + ramię) | `SUPPRESS_EMS` |
| **Lokomocja i VR** | `TeleportWhoosh` | `0x388CE42C` | `UiFeedback` (1 pkt) | `SUPPRESS_EMS` |
| **Lokomocja i VR** | `ElytraWind` | `0x86F93F9E` | `Environment` (1 pkt) | `SUPPRESS_EMS` |
| **Lokomocja i VR** | `FireworkBoost` | `0xC80DD8CF` | `WeaponRecoil` (1 pkt) | `SUPPRESS_EMS` |
| **Wydarzenia krytyczne** | `TotemPop` | `0x3638E925` | `CriticalImpact` (3 pkt: tors + ramiona L/P) | `PREFER_EMS` |
| **Wydarzenia krytyczne** | `PlayerDeath` | `0xE84091E2` | `CriticalImpact` (1 pkt) | `SUPPRESS_EMS` |
| **Ekwipunek i XP** | `ArmorBreakHead` | `0x04B77729` | `CriticalImpact` (1 pkt) | `SUPPRESS_EMS` |
| **Ekwipunek i XP** | `ToolBreak` | `0x838D841A` | `WeaponRecoil` (2 pkt: ramię + bark) | Ramię: `PREFER_EMS`, bark: `SUPPRESS_EMS` |
| **Ekwipunek i XP** | `ArmorBreakFeet` | `0x2D0D38CF` | `CriticalImpact` (1 pkt) | `PREFER_EMS` |
| **Ekwipunek i XP** | `ArmorBreakTorso` | `0x8F7C6BCE` | `CriticalImpact` (1 pkt) | `PREFER_EMS` |
| **Ekwipunek i XP** | `LevelUp` | `0x79D56398` | `UiFeedback` (1 pkt) | `SUPPRESS_EMS` |

---

## Kompilacja i testy lokalne

Wymagany **JDK 21** (do uruchomienia Gradle + Fabric Loom; wersje MC `1.20.x` są automatycznie kompilowane z `--release 17` do bajtkodu Java 17):

```bash
# Zbuduj, przetestuj (JUnit 5) i zweryfikuj WSZYSTKIE wersje Minecrafta do dist/
./build-all.sh

# Lub zbuduj jedną wybraną wersję (np. pod szybki test QuestCrafta)
./build-all.sh 1.21.4
```

Wynikowe pliki (wyłącznie zremapowane `.jar` + sumy `.sha256`, bez `-sources.jar` i `-dev.jar`) trafiają do gitignored katalogu `dist/`.

---

## Jak dodać nową wersję Minecrafta (w 3 krokach)

1. **Dopisz 1 wpis w [`versions.json`](versions.json)** z numerem wersji MC, wymaganą wersją Javy (`17` lub `21`), pasującą wersją `fabricApi` oraz `loaderVersion` / `loaderMin`:
   ```json
   {
     "mc": "1.21.12",
     "java": 21,
     "fabricApi": "0.xxx.x+1.21.12",
     "loaderVersion": "0.18.4",
     "loaderMin": "0.17.3",
     "minecraftDependency": "1.21.12"
   }
   ```
2. **Uruchom lokalny build i testy dla nowej wersji:**
   ```bash
   ./build-all.sh 1.21.12
   ```
   *(Jeśli Mojang zmienił sygnaturę któregoś API, dodaj minimalny blok Stonecutter `//? if >=1.21.12 { ... //?}` w odpowiednim miejscu `PlayerHapticsController.java` lub mixinów.)*
3. **Zatwierdź i otaguj wydanie** (`git tag vX.Y.Z && git push origin main vX.Y.Z`) — workflow GitHub Actions (`.github/workflows/release.yml`) automatycznie odczyta nową wersję z `versions.json`, uruchomi testy i opublikuje wszystkie `.jar` + `.sha256` w jednym GitHub Release.

---

## Licencja

[MIT](LICENSE) © 2026 LibreHaptics
