# Wathe API Notes

Verified against the Wathe sources in `/tmp/Wathe` (Minecraft 1.21.1, Yarn
`1.21.1+build.3`). Only public classes and methods are listed. Wathe is ARR, so these
notes describe how to call it, not how it is implemented.

## Identity

`dev.doctor4t.wathe.Wathe` provides:

- `public static final String MOD_ID = "wathe"` and `LOGGER`
- `public static @NotNull Identifier id(String name)` - namespaced identifiers
- `isSkyVisibleAdjacent(Entity)` and `isExposedToWind(Entity)` are unrelated helpers

Use `Wathe.id(...)` only for identifiers in Wathe's namespace; this mod should mint its
own with `Identifier.of("wathe_utils", ...)`.

## Roles

`dev.doctor4t.wathe.api.Role` is a final class:

```java
public Role(Identifier identifier, int color, boolean isInnocent,
            boolean canUseKiller, Role.MoodType moodType,
            int maxSprintTime, boolean canSeeTime)
```

Accessors: `identifier()`, `color()`, `isInnocent()`, `canUseKiller()`,
`getMoodType()`, `getMaxSprintTime()`, `canSeeTime()`. `Role.MoodType` is
`NONE`, `REAL`, or `FAKE`.

`dev.doctor4t.wathe.api.WatheRoles`:

- `public static final ArrayList<Role> ROLES`
- `public static Role registerRole(Role role)`
- Built-in constants: `DISCOVERY_CIVILIAN`, `CIVILIAN`, `VIGILANTE`, `KILLER`,
  `SECRET_KILLER`, `LOOSE_END`

Registration order and identity matter: `GameWorldComponent` compares roles by reference
(`playerRole == role`), not by identifier.

## Game modes

`dev.doctor4t.wathe.api.GameMode` is abstract with public final fields `identifier`,
`defaultStartTime` (minutes), and `minPlayerCount`. Methods:

```java
public void tickCommonGameLoop()
public void tickClientGameLoop()
public abstract void tickServerGameLoop(ServerWorld world, GameWorldComponent game)
public abstract void initializeGame(ServerWorld world, GameWorldComponent game,
                                    List<ServerPlayerEntity> players)
public void finalizeGame(ServerWorld world, GameWorldComponent game)
```

`dev.doctor4t.wathe.api.WatheGameModes`:

- `public static final HashMap<Identifier, GameMode> GAME_MODES`
- `public static GameMode registerGameMode(Identifier identifier, GameMode gameMode)`
- Identifiers `MURDER_ID`, `DISCOVERY_ID`, `LOOSE_ENDS_ID`, `SECRET_MURDER_ID`
- Instances `MURDER`, `DISCOVERY`, `LOOSE_ENDS`, `SECRET_MURDER`

## Map effects

`dev.doctor4t.wathe.api.MapEffect` is abstract with a public final `identifier` and:

```java
public abstract void initializeMapEffects(ServerWorld world, List<ServerPlayerEntity> players)
public abstract void finalizeMapEffects(ServerWorld world, List<ServerPlayerEntity> players)
```

`dev.doctor4t.wathe.api.WatheMapEffects`:

- `public static final HashMap<Identifier, MapEffect> MAP_EFFECTS`
- `public static MapEffect registerMapEffect(Identifier identifier, MapEffect mapEffect)`
- Identifiers `HARPY_EXPRESS_LOBBY_ID`, `HARPY_EXPRESS_NIGHT_ID`,
  `HARPY_EXPRESS_DAY_ID`, `HARPY_EXPRESS_SUNDOWN_ID`, `GENERIC_ID`
- Instances `HARPY_EXPRESS_LOBBY`, `HARPY_EXPRESS_NIGHT`, `HARPY_EXPRESS_DAY`,
  `HARPY_EXPRESS_SUNDOWN`, `GENERIC`

## Events

`dev.doctor4t.wathe.api.event.GameEvents` exposes Fabric `Event` instances:

- `ON_GAME_START` / `OnGameStart.onGameStart(GameMode gameMode)`
- `ON_GAME_STOP` / `OnGameStop.onGameStop(GameMode gameMode)`
- `ON_FINISH_INITIALIZE` / `OnFinishInitialize.onFinishInitialize(World world,
  GameWorldComponent gameComponent)`
- `ON_FINISH_FINALIZE` / `OnFinishFinalize.onFinishFinalize(World world,
  GameWorldComponent gameComponent)`

Register with `GameEvents.ON_GAME_START.register(listener)`; the initialization/finalize
events receive the world and the already-populated game component.

Adjacent event interfaces under `dev.doctor4t.wathe.api.event` are
`AllowPlayerDeath`, `AllowPlayerOpenLockedDoor`, `AllowPlayerPunching`, `CanSeePoison`,
and `ShouldDropOnDeath`.

## Cardinal Components

`dev.doctor4t.wathe.cca.WatheComponents` implements `WorldComponentInitializer`,
`EntityComponentInitializer`, and `ScoreboardComponentInitializer`. Wathe registers it as
the `cardinal-components` entrypoint and advertises its component IDs in
`fabric.mod.json` under `custom.cardinal-components`.

World components: `TrainWorldComponent`, `GameWorldComponent`,
`MapVariablesWorldComponent`, `WorldBlackoutComponent`, `GameTimeComponent`,
`AutoStartComponent`, `GameRoundEndComponent`.

Entity components (on `PlayerEntity`, respawn strategy `NEVER_COPY`):
`PlayerMoodComponent`, `PlayerShopComponent`, `PlayerPoisonComponent`,
`PlayerPsychoComponent`, `PlayerNoteComponent`, `PlayerVariablesComponent`.

Scoreboard component: `ScoreboardRoleSelectorComponent`.

### GameWorldComponent

`KEY = ComponentRegistry.getOrCreate(Wathe.id("game"), GameWorldComponent.class)`.
Implements `AutoSyncedComponent`, `ServerTickingComponent`, `ClientTickingComponent`.

Access: `GameWorldComponent.KEY.get(world)` (client or server).

Useful read-only queries:

- `boolean isRunning()`
- `GameStatus getGameStatus()` - `INACTIVE`, `STARTING`, `ACTIVE`, `STOPPING`
- `Role getRole(PlayerEntity player)` / `@Nullable Role getRole(UUID uuid)`
- `HashMap<UUID, Role> getRoles()`
- `List<UUID> getAllWithRole(Role role)` (reference equality)
- `List<UUID> getAllKillerTeamPlayers()`
- `boolean canUseKillerFeatures(PlayerEntity player)`
- `boolean isInnocent(PlayerEntity player)`
- `GameMode getGameMode()` / `MapEffect getMapEffect()`

Mutating methods (`setGameMode`, `setGameStatus`, `addRole`, `setRoles`, `sync`, ...)
exist but are for Wathe's own commands and game loop; utilities should only call them
when the feature explicitly owns that state.

### GameTimeComponent

`KEY = ComponentRegistry.getOrCreate(Wathe.id("time"), GameTimeComponent.class)`.
Auto-synced and ticks only while a game is running.

- `int getTime()` - remaining time in ticks
- `boolean hasTime()`
- `void addTime(int ticks)`
- public fields `resetTime`, `time`

Wathe's `TimeRenderer` reads it on the client as
`GameTimeComponent.KEY.get(player.getWorld()).getTime()`, which confirms client
availability.

### PlayerVariablesComponent

`KEY = ComponentRegistry.getOrCreate(Wathe.id("playervariables"),
PlayerVariablesComponent.class)`. Auto-synced on the player.

- `int getInnocentKills()`
- `void incrementInnocentKills()` / `void setInnocentKills(int value)`

Read-only use of `getInnocentKills()` is safe for overlays; setters trigger a sync and
should be left to Wathe.

## Networking

Payloads live in `dev.doctor4t.wathe.network` and are `CustomPayload` records with a
static `Id` and `PacketCodec`, for example:

```java
public record ShootMuzzleS2CPayload(String shooterId) implements CustomPayload {
    public static final Id<ShootMuzzleS2CPayload> ID = new Id<>(Wathe.id("shoot_muzzle_s2c"));
    public static final PacketCodec<PacketByteBuf, ShootMuzzleS2CPayload> CODEC = ...;
}
```

Registration happens in `Wathe.onInitialize()`:

- S2C via `PayloadTypeRegistry.playS2C().register(ID, CODEC)`: `ShootMuzzleS2CPayload`,
  `GunDropPayload`, `TaskCompletePayload`, `AnnounceWelcomePayload`,
  `AnnounceEndingPayload`, plus `PoisonUtils.PoisonOverlayPayload`
- C2S via `PayloadTypeRegistry.playC2S().register(ID, CODEC)`: `KnifeStabPayload`,
  `GunShootPayload`, `StoreBuyPayload`, `NoteEditPayload`, `AttackUsePayload`
- C2S receivers via `ServerPlayNetworking.registerGlobalReceiver(...)`

These payload classes are public but are not a documented API; prefer reading synced CCA
components. If a feature truly needs a packet, register a payload in this mod's own
`wathe_utils` namespace rather than reusing Wathe IDs.
