# Blarkov

A top-down 2D extraction shooter for Android.

## Install on your phone

You don't need Android Studio. Every push to `main` builds the app and publishes it as `blarkov.apk` on the [latest release](https://github.com/essewell/blarkov/releases/tag/latest).

1. On your phone, open the [latest release](https://github.com/essewell/blarkov/releases/tag/latest) in Chrome and tap **blarkov.apk** to download it.
2. Open the downloaded file. Android asks to allow installs from Chrome: tap **Settings**, turn on **Allow from this source**, then go back.
3. Tap **Install**. If Play Protect warns about an unknown app, tap **More details**, then **Install anyway**.
4. To update, download and install the new `blarkov.apk` the same way; it installs over the old version.

## Building it yourself (optional)

GitHub Actions builds the APK with `./gradlew assembleDebug` (JDK 17, Android SDK 34). Locally, open the folder in Android Studio and press **Run**.

## Controls (Landscape Layout)

```
+-------------------------------------------------------------+
| WEAPON NAME          RAID TIMER          [MINIMAP]        |  <- Top Bar
|                                                      ____   |
|  [BODY                     |                           |  |   |
|   DIAGRAM]                 |                           |  |   |  <- Left: Body
|                            |      GAME WORLD           |  |   |     diagram
|  [JOYSTICK]                |      VIEWPORT             |  |   |
|                            |                           |__|   |  <- Right: Aim
|     [S]                    |                                |     joystick
|  (Stance)                  |          [R]    [FIRE]        |
|                            |        (Reload)               |
|                            |              [USE]            |  <- Bottom-center:
+-------------------------------------------------------------+      Interact

Left side: Movement joystick (floating), Stance toggle
Right side: Aim joystick, Fire button (red), Reload button
Bottom-center: Interact button (USE)
```

**Touch Controls:**
- **Left half of screen**: Movement joystick (floats to where you touch)
- **Right half of screen**: Aim joystick (controls facing direction)
- **Fire button** (bottom-right red): Tap to fire (semi-auto) or hold (full-auto)
- **Reload button** (above fire): Tap to reload
- **Stance button** (above left joystick): Toggle stand/crouch
- **Interact button** (bottom-center): Loot containers, open doors, extract

## Feature List

### Implemented (Core Systems)

| Feature | Status |
|---------|--------|
| Core raid loop (deploy → loot → fight → extract → post-raid) | IMPLEMENTED |
| Fixed timestep game loop (60Hz update, render as fast as possible) | IMPLEMENTED |
| Landscape-only orientation with locked viewport | IMPLEMENTED |
| Procedural pixel-art tile rendering (12 tile types) | IMPLEMENTED |
| Procedural character sprites (Player, Scav, PMC, Boss, Guards) | IMPLEMENTED |
| Multi-shape sprite composition (5-20 shapes per sprite) | IMPLEMENTED |
| Complete ballistics system (penetration, armor degradation, fragmentation) | IMPLEMENTED |
| Body part health system (head, thorax, stomach, 4 limbs) | IMPLEMENTED |
| AI state machine (8 states: IDLE through FLEE) | IMPLEMENTED |
| Three AI tiers (Scav, PMC, Boss+Guards) with distinct behaviors | IMPLEMENTED |
| Line-of-sight detection (DDA algorithm) | IMPLEMENTED |
| A* pathfinding on tile grid | IMPLEMENTED |
| Virtual dual joystick input system | IMPLEMENTED |
| Jetpack Compose HUD (timer, health, ammo, minimap, extraction) | IMPLEMENTED |
| Blood decals (persistent for raid duration) | IMPLEMENTED |
| Muzzle flash and wall hit effects | IMPLEMENTED |
| Bullet tracers with fade gradients | IMPLEMENTED |
| 80x60 tile "Industrial Customs" map with named zones | IMPLEMENTED |
| 3 extraction zones (RUAF Gate, ZIL Vehicle, Warehouse Gate) | IMPLEMENTED |
| Loot container system (8 container types) | IMPLEMENTED |
| Post-raid status (Survived/Run Through/KIA/MIA) | IMPLEMENTED |
| All 8 weapons with distinct stats | IMPLEMENTED |
| 9 ammo types with full ballistics profiles | IMPLEMENTED |
| 6 armor/helmet items with class-based protection | IMPLEMENTED |
| Character screen with body diagram | IMPLEMENTED |
| Stash with secure container | IMPLEMENTED |
| Loadout/gear selection screen | IMPLEMENTED |
| Trader screen (3 traders) | IMPLEMENTED |
| Quest tracking screen | IMPLEMENTED |
| Settings screen | IMPLEMENTED |
| Color palette system (all colors centralized) | IMPLEMENTED |
| DataStore persistence layer | IMPLEMENTED |

### Partial Implementation

| Feature | Status | Notes |
|---------|--------|-------|
| Inventory grid drag-and-drop | STUBBED | Grid displays items but no drag-and-drop |
| Audio/SFX | STUBBED | Volume controls exist, no actual audio playback |
| Quest progression tracking | STUBBED | Quests display but don't track in-raid progress |
| Healing system | STUBBED | Med items exist but healing not implemented |
| Grenades | STUBBED | System designed but not implemented |
| Weapon jams | STUBBED | Jam chance defined but not active |
| Scav karma | STUBBED | System stubbed for future expansion |
| Flea market | STUBBED | Out of scope for initial build |
| Hideout upgrades | STUBBED | Planned feature |

## Known Limitations

1. **No external assets**: All visuals are procedural Canvas drawings. This is by design.
2. **No network**: Single-player only, fully offline.
3. **Audio**: Sound effects and music are not implemented (stubs present).
4. **Inventory management**: Items display in grid but cannot be dragged.
5. **Save/load**: DataStore layer exists but auto-save after raid is not wired.
6. **Map generation**: Procedural per tile rather than a fully hand-crafted layout.

## GameConfig.kt Tunable Values

Key values you can modify in `app/src/main/java/com/tarkov/mobile/config/GameConfig.kt`:

| Constant | Default | Description |
|----------|---------|-------------|
| RAID_DURATION_MINUTES | 25 | Raid timer length |
| RAID_DURATION_MINUTES_DEBUG | 5 | Short timer for testing |
| EXTRACTION_WAIT_SECONDS | 4 | Seconds to stand in extract zone |
| SCAV_COUNT_PER_RAID | 8 | Number of AI scavs |
| AI_PMC_COUNT_PER_RAID | 3 | Number of AI PMCs |
| BOSS_SPAWN_CHANCE | 0.35 | 35% chance boss spawns |
| PLAYER_MOVE_SPEED | 4.0 | Base movement (tiles/sec) |
| DEBUG_MODE | false | Enable debug features |
| DEBUG_GOD_MODE | false | Player takes no damage |

## Architecture

```
com.tarkov.mobile/
├── MainActivity.kt          # Compose entry, screen navigation
├── TarkovApplication.kt     # Application class
├── config/
│   ├── GameConfig.kt        # All tunable constants
│   └── ColorPalette.kt      # All colors, procedural textures
├── data/
│   ├── models/              # AmmoType, ArmorItem, Weapon, Item, BodyHealth, Enums
│   └── persistence/
│       └── GameRepository.kt # DataStore read/write
├── game/
│   ├── GameState.kt         # Single source of truth
│   ├── GameLoop.kt          # Fixed timestep update loop
│   ├── systems/
│   │   ├── CombatSystem.kt  # Ballistics, projectiles
│   │   ├── AISystem.kt      # State machines, pathfinding
│   │   ├── LootSystem.kt    # Container management
│   │   └── EconomySystem.kt # Trader pricing (stub)
│   ├── map/
│   │   └── MapData.kt       # 80x60 tile map, spawns, patrols
│   └── entities/
│       └── Entity.kt        # Player, AI entities
├── rendering/
│   ├── GameSurfaceView.kt   # SurfaceView + render thread
│   ├── MapRenderer.kt       # Procedural tile rendering
│   ├── SpriteRenderer.kt    # Character sprites, loot containers
│   └── EffectsRenderer.kt   # Particles, tracers, blood
├── input/
│   └── InputHandler.kt      # Touch input, virtual joysticks
└── ui/
    ├── screens/             # All Compose screens
    ├── components/          # BodyDiagram, etc.
    └── theme/
        └── GameTheme.kt     # Compose theme
```

## Thread Safety

- **GameState**: Mutated only on the game update coroutine (Dispatchers.Default)
- **Render thread**: Reads via `createRenderSnapshot()` (immutable copy), never writes
- **Compose UI**: Observes GameState via `StateFlow.collectAsState()`, read-only
- **Input**: Posted via `InputHandler` callbacks, consumed on update thread

## Performance Notes

- Map culling: Only visible tiles rendered (~30x20 instead of 80x60)
- Entity count: ~8-12 AI per raid (configurable)
- Projectile count: O(n) collision via distance checks (spatial hashing stubbed)
- AI pathfinding: A* recomputed only when target moves >3 tiles
- Blood decals: Persistent but capped (old ones could be pruned if needed)
