# Charon step 3: open and smashed `Wooden_Windows` windows keep their sprite-config info (server half)

Correction (2026-12-07, Mosaic): the title said "player-built windows". Wrong: the affected windows are ordinary MAP
windows. See section 1, "Which windows carry the entity".

Status: PASSED on Mosaic 2026-12-07 (section 6, steps 0-5); offline checks pass (section 8). Server half done.
Not committed. Names settled (Glazier, Omen 2026-12-07). Plan reviewed against the
42.22.2 decompile and `javap -c -p` 2026-12-07 (Claude). No decisions open. Engine: 42.22.2 (3d39148846).
Client half comes later as a separate jar (Omen, 2026-12-07: "both, server first").

## 1. The bug (read, not guessed)

- Console line: `WARN : General at SpriteConfig.initObjectInfo > Invalid SpriteConfig object! scripted object = Wooden_Windows`.
  1,080 of them in Omen's client logs (Dec 4 sessions). Same warning, smaller counts: MetalSmallWireFence 272,
  DirtFloor 36, DoubleWireGate 12, GravelFloor 12 (NOT in this step; see section 7).
- `SpriteConfig.initObjectInfo` (SpriteConfig.java:55-75; bytecode 50-99) finds the object's face and tile by the
  object's CURRENT sprite name: `objectInfo.getFaceForSprite(sprite.name)`, then `face.getTileInfoForSprite(sprite.name)`.
  No match -> warning, and all three info fields are wiped (`resetObjectInfo`).
- The `Wooden_Windows` script lists only the two closed tiles:
  `media/scripts/generated/entities/furniture/entity_wood_windowglass.txt` -> face W `fixtures_windows_01_0`,
  face N `fixtures_windows_01_1`.
- Which windows carry the entity (found on Mosaic 2026-12-07, after the first step-0 attempt with crafted windows
  showed nothing):
  - MAP windows do. At script load SpriteConfigManager stamps `fixtures_windows_01_0` and `_1` with
    `IsoFlagType.EntityScript` and `EntityScriptName=Wooden_Windows` (SpriteConfigManager.java:139-142). When a map
    cell is first created, `CellLoader` builds an `IsoWindow` for every window-flagged tile (CellLoader.java:173),
    makes it smashed / glass-removed if the map tile says so (:104-112, 174-179), then `AddSpecialObject` attaches
    the entity of any flagged sprite (:567-568 -> GameEntityFactory.java:86-104). So every house window on those two
    tiles is a `Wooden_Windows` entity, and one generated already broken warns the moment its cell is created.
  - CRAFTED windows do not. `BuildRecipeCode.windowGlass.OnCreate` replaces the built object with a plain
    `IsoWindow.new(...)` and returns `replaceObject` (buildRecipeCode.lua:542-551; ISBuildIsoEntity.lua:748-770);
    nothing attaches the entity to the new window. Three crafted windows (closed, open, smashed) loaded on the
    server with no warning, server or client.
- An IsoWindow swaps its sprite to the open / smashed / glass-removed tile (IsoWindow.java:276, 721, 756, 1289).
  Those tiles are the closed tile + an offset taken from the closed tile's properties `OpenTileOffset`,
  `SmashedTileOffset`, `GlassRemovedOffset` (IsoWindow.java:99-119, via `IsoSprite.getSprite(manager, sprite, offset)`,
  IsoSprite.java:206-213).
- When it fires:
  - every chunk load, client AND server: `IsoObject.load` (IsoObject.java:1391) -> `loadEntity` -> `GameEntity.addComponent`
    -> `onAddedToOwner` (GameEntity.java:268, 544-548; only when the component did not exist yet, which is the
    case for an object fresh off disk);
  - every entity sync packet, CLIENT only: `GameEntity.receiveSyncEntity` (GameEntity.java:695-719). This is the flood.

## 2. Why not "look it up by the closed sprite"

That was my first idea. It fails on load: `loadEntity` runs inside `IsoObject.load` (IsoObject.java ~1391), which
IsoWindow calls first (IsoWindow.java:489). IsoWindow reads its own `closedSprite` only afterwards (IsoWindow.java:501).
So at the moment the lookup runs on load, `closedSprite` is still null.

## 3. The fix (root, not a guard)

The defect: the sprite-config table only knows a window's closed tile, but a window legitimately shows three
other tiles. Teach the table those tiles once, when it is built from the scripts:

- Where: `SpriteConfigManager$FaceInfo.CreateTile(Ljava/lang/String;IIIZ)L...$TileInfo;` (private).
  It is the only place a tile enters the face's `sprites` map: `this.sprites.put(sprite, tileInfo)` (bytecode 123-133;
  SpriteConfigManager.java:470). Runs once at startup: `IsoWorld` loads every tile definition
  (IsoWorld.java:1865-1883), then calls `ScriptManager.PostTileDefinitions` (IsoWorld.java:1887) ->
  `InitScriptsPostTileDef` (ScriptManager.java:369). So tile properties are readable, on the main thread, before any
  chunk loads.
- Change: right after that `put` (+`pop`), call one Charon hook with `this.sprites`, the tile name and the new TileInfo.
- The hook: look up the tile's IsoSprite in `IsoSpriteManager.instance.namedMap` (not `getSprite(String)`, which
  creates a sprite for an unknown name, IsoSpriteManager.java:53-57; found while implementing). Act only on a window tile (`IsoFlagType.windowW` or `windowN`), the same
  filter the game's own window-sprite pass uses (IsoWorld.java:1514). For each of the three offset properties the tile
  HAS, parse the offset with `PZMath.tryParseInt(value, 0)` and skip an offset of 0, as IsoWorld.java:1517-1522 does.
  Compute the variant with the same call IsoWindow uses (`IsoSprite.getSprite(IsoSpriteManager.instance, sprite,
  offset)`). If the variant exists, is not the tile itself, and is not already in this face's map, put
  `variantName -> same TileInfo`. Tiles that fail any of these checks: nothing happens (most of the table).
  These are precondition checks, not catches: bad tile data is skipped, never thrown and caught. The catch is kept for
  what we cannot prevent. Note `IsoSprite.getSprite(manager, sprite, offset)` itself throws on a name whose last `_`
  part is not a number (IsoSprite.java:207-210); a window tile with such a name would break IsoWindow the same way,
  so it is not checked separately.
- Answered 2026-12-07: they do. CellLoader makes an IsoWindow from a map tile only when it carries
  `IsoFlagType.windowW/windowN` (CellLoader.java:173), and the map windows on these tiles are IsoWindows carrying the
  entity (section 1). The skip line below stays as the alarm if that ever changes.
- Was not proven offline (found while implementing): whether the scripted window tiles carry `IsoFlagType.windowW/windowN`
  at this point. Tile definitions can set it through the generic flag path (`PropertyContainer.set` ->
  `IsoFlagType.FromString`, PropertyContainer.java:109-116, via IsoWorld.java:860) and also have a special
  `windowW` branch that sets a property instead (IsoWorld.java:924-931). IsoWorld's own pass relies on the flag, so
  vanilla windows most likely have it, but the tiledefs are binary. So a tile that has offsets but no window flag is
  not skipped silently: the hook says `[Charon] glazier: <tile> has window offsets but no window flag; skipped`.
  If Mosaic shows that line, the filter is wrong and comes back here.
- Result: open, smashed and glass-removed windows find their face and tile on load AND on sync. No warning, and the
  window keeps its sprite-config info. No per-frame or per-packet cost (runs once at script load).
- What else changes once an open/smashed window's SpriteConfig is valid (read 2026-12-07; write it in the code comment):
  - `TileInfo.verifyObject` (SpriteConfigManager.java:576-579) still compares the object's current sprite to the
    closed tile name. It is NOT only a multi-square check: `getMultiSquareMaster` uses it for 1x1 objects too
    (SpriteConfig.java:144-147). So `IsoObject.getMasterObject()` (IsoObject.java:5511-5517; Lua callers
    `ISContextEntity.lua:16`, `ISButtonPrompt.lua:627`) still returns nil for an open or smashed window. It returns
    nil today as well (config invalid), so this is unchanged, not a regression. Not in this step.
  - `getAllMultiSquareObjects` now returns the window itself instead of an empty list. Its callers
    `isObjectNoContainerOrEmpty` (IsoObject.java:6243-6256) and the content dump (IsoObjectUtils.java:186-198) now see
    the window's own components, which they skipped before. That is the correct behaviour.
  - `getObjectInfoFromSprite` (SpriteConfigManager.java:86-92) has two callers, both Lua: `onBarricade`
    (ISWorldObjectContextMenu.lua:3083, barricade sprites) and `MORainCollectorBarrel.lua:57` (barrel sprites). No
    window tile reaches either, so no effect.
- Known limits (write them in the code comment):
  - "Never overwrite" only covers one face's map. If a later face of the same script, or a modded script parsed
    later, uses a window's open/smashed tile as its own tile, our variant is in first and `getObjectInfoFromSprite` could match either object
    (HashMap order). The hook cannot see that conflict: scripts are parsed one by one and `registeredScriptedSprites`
    fills as it goes (SpriteConfigManager.java:126-135). Vanilla has no such case: only `entity_wood_windowglass.txt`
    names a `fixtures_windows_01_*` tile.
  - Lua that changes the offset properties in `OnLoadedTileDefinitions` runs after this table is built
    (IsoWorld.java:1887-1889). The hook does not see those changes.
  - IsoWindow reloads its open/smashed/glass-removed sprites from the save by sprite ID (IsoWindow.java:497-508), not
    by offset. A window saved under different tile definitions can show a tile the offset no longer gives; it still
    warns.

## 4. Files (Charon repo, VS Code)

- NEW `src/rftd/charon/GlazierPatch.java` - extends `Patch`.
  - `feature()`  -> `"glazier"` (Omen, 2026-12-07)
  - `targetClass()` -> `"zombie/entity/components/spriteconfig/SpriteConfigManager$FaceInfo"`
  - `targetMethod()` -> `"CreateTile"`, `targetDescriptor()` -> `"(Ljava/lang/String;IIIZ)Lzombie/entity/components/spriteconfig/SpriteConfigManager$TileInfo;"`
  - `code()`: a CodeTransform that, after the ONE `invokevirtual java/util/HashMap.put` + its `pop`, emits:
    `aload_0; getfield sprites:Ljava/util/HashMap;; aload_1; aload 6; invokestatic rftd/charon/Glazier.addVariants(Ljava/util/HashMap;Ljava/lang/String;Ljava/lang/Object;)V`
    (slot 6 = the TileInfo local; pass it as Object so Charon never names the private nested type).
    Read in 42.22.2 with `javap -c -p -l` (2026-12-07): one `HashMap.put` at 130, `pop` at 133; TileInfo is stored to
    slot 6 on both branches (`astore 6` at 67 and 108; LocalVariableTable slot 6 `tileInfo`).
    The transform does not trust that reading on later builds. It requires, in this order and nowhere else in the method,
    the exact sequence `aload_0; getfield sprites:Ljava/util/HashMap;; aload_1; aload 6; invokevirtual HashMap.put; pop`,
    and throws if it finds it zero times, twice, or with a different shape (feature off). So a build that moves the local
    turns the feature off instead of passing the wrong value.
  - `purpose()` -> "open, smashed and glass-removed windows keep their sprite-config info".
- NEW `src/rftd/charon/Glazier.java` - the hook (one job: add a tile's window-state variants to a face map).
  - First thing: `if (!Patches.isOn("glazier")) return;` so after one failure the later tiles do nothing instead of
    failing and logging again.
  - Throwable boundary #3 (hook in game code): catch, `Agent.say` the feature + tile + exception, mark the feature off
    (`Patches.markOff`, below), return normally.
  - Visibility: the hook runs once per tile and cannot know when the table is finished, so there is no "total" moment.
    Instead it says one line for each tile that gained variants, with the names:
    `[Charon] glazier: fixtures_windows_01_0 + <variant>, <variant>`. Bounded by the number of scripted window tiles
    (2 in vanilla). (A total would need a second patch at the end of `InitScriptsPostTileDef`; the framework is one
    patch per feature, so not this step.)
  - Game classes it touches: `IsoSpriteManager.instance`, `IsoSprite.getProperties()`, `IsoFlagType.windowW/windowN`,
    `PZMath.tryParseInt`, the three property keys `IsoPropertyType.OPEN_TILE_OFFSET`, `SMASHED_TILE_OFFSET`,
    `GLASS_REMOVED_OFFSET`. Checked in the jar with `javap -p`: `PropertyContainer.has(IsoPropertyType)`,
    `PropertyContainer.get(IsoPropertyType)` -> String, `PZMath.tryParseInt(String, int)`,
    `IsoSprite.getSprite(IsoSpriteManager, IsoSprite, int)` all exist and are public.
- EDIT `src/rftd/charon/Patches.java`:
  - `all()` - add `new GlazierPatch()`.
  - NEW `static void markOff(String feature, String reason)` - sets the feature's state to `off: <reason>`. Feature
    states are private to `Patches` today (only `isOn` and `report` exist), so a hook has no way to turn its feature off
    without this. First real user: Glazier. It belongs in `Patches` because `Patches` owns the feature states.
  - Off after a partial run - DECIDED (Omen, 2026-12-07: keep them): if the hook fails on tile N, the variants already
    added for tiles before it stay in their maps. They were computed the same way IsoWindow computes its own sprites,
    so they are correct. The reason says so: `off: failed on <tile> after <n> tile(s) taught: <exception>`. Not chosen:
    undoing them, which needs the hook to remember every put; more code for a state that is already correct.
- EDIT `test/rftd/charon/CharonChecks.java` (run by `test.bat`, which itself does not change). Checks:
  - applies to the real `SpriteConfigManager$FaceInfo`;
  - refuses a class without `CreateTile`;
  - refuses a `CreateTile` with two `HashMap.put` calls;
  - refuses a `CreateTile` whose put takes its value from a slot other than 6;
  - the variant lookup itself is game-object work (IsoSpriteManager), so it is proven on Mosaic, not offline.
- This file (`STEP3.md`): the plan + the Mosaic results.

## 5. What could break

- Wrong local slot / bytecode shape -> the patch's own sequence check throws -> feature off, vanilla runs. (That's the
  design.)
- A variant tile name that is ALSO a closed tile: in the same face, we never overwrite (put only if absent). In another
  script, not covered; see the known limits in section 3.
- `getObjectInfoFromSprite` (SpriteConfigManager.java:86-92) will now also resolve variant tiles to Wooden_Windows.
  Callers read 2026-12-07: none of them passes a window tile (section 3).
- Hook throws at script load -> boundary catches, feature off, server keeps starting.
- The call site itself is outside the boundary. If `rftd.charon.Glazier` cannot be linked (`NoClassDefFoundError`,
  `VerifyError`, `ExceptionInInitializerError`), that `Error` escapes `CreateTile`. Every catch above it is
  `catch (Exception)`: `parseSpriteConfigScript` (SpriteConfigManager.java:216), `parseEntityScript` (:150),
  `ScriptManager.PostTileDefinitions` (ScriptManager.java:1640). So an `Error` there stops the server from starting.
  LuaInitPatch has the same exposure in `LuaManager.init`. Mitigation: `Glazier` has no static initializer that can
  fail, and it names only game classes that BuildPin's approved jar is known to have (checked with `javap` above).
  BuildPin keeps it off any other jar.

## 6. Verification on Mosaic (C:\Mosaic\ProjectZomboidDedicatedServer, log C:\Mosaic\pzdata\server-console.txt)

Charon's lines printed before the game starts copying output into its log (`agent started`, `game build approved`,
`on: lua-bridge`) are not in the log (commands.md, GameServer.java:461-468). Glazier's lines print later, during
script load, so they should be in it.

0. BEFORE (Charon without this patch): open and smash ordinary house windows (map windows; crafted ones carry no
   entity, section 1). Restart the server, walk to them. Record whether the server console shows the
   `Wooden_Windows` warning (proves the server side has it).
   RESULT 2026-12-07, PASSED (Dec 6 Charon jar, lua-bridge only, no Glazier):
   - First attempt with three crafted windows (closed, open, smashed): 0 warnings on server and client. Led to the
     section 1 finding.
   - House windows near the player (Omen: "broke a few, opened maybe one or two"), server restarted, player walked
     back: the server logged `WARN : General f:1038 ... at SpriteConfig.initObjectInfo > Invalid SpriteConfig
     object! scripted object = Wooden_Windows` once as the chunk loaded; the client console logged it once too.
     One warning for several windows: most of them are presumably on other window tiles, which carry no entity (only
     `fixtures_windows_01_0/_1` do). Not checked which window it was. Baseline for step 3: 1 server warning at this
     spot.
1. Build + `test.bat` pass. PASSED 2026-12-07 (rebuilt after the wording fix; dist jar SHA-256 `3587348b...`).
2. Start: expect `[Charon] on: glazier - ...` and one `[Charon] glazier: <tile> + ...` line per Wooden_Windows tile
   (2 lines: `fixtures_windows_01_0` and `_1`). Expected variants per tile: open + smashed, plus glass-removed if it
   differs from smashed. Not confirmed offline (tile definitions are binary); record the real names here.
   Check that no variant name is the other face's closed tile (`_0` / `_1`); see the known limits in section 3.
   If instead you see `glazier: <tile> has window offsets but no window flag; skipped`, stop: the filter is wrong.
   If you see `off: glazier - failed on ...`, record it; vanilla carried on.
   RESULT 2026-12-07, PASSED (deployed jar SHA-256 `3587348b...`, checked on the server). Server console:
   ```
   170:  [Charon] on: glazier - open, smashed and glass-removed windows keep their sprite-config info
   1882: LoadTileDefinitions end
   1883: [Charon] glazier: fixtures_windows_01_1 + fixtures_windows_01_3, fixtures_windows_01_5, fixtures_windows_01_7
   1884: [Charon] glazier: fixtures_windows_01_0 + fixtures_windows_01_2, fixtures_windows_01_4, fixtures_windows_01_6
   1885: triggerEvent OnLoadedTileDefinitions
   ```
   Three variants per face (open, smashed and glass-removed are three different tiles), six in all. None is the other
   face's closed tile. No skip line, no `off:` line. The hook ran between `LoadTileDefinitions end` and
   `OnLoadedTileDefinitions`, as IsoWorld.java:1885-1889 says.
3. Restart, walk to the open and smashed windows: no `Wooden_Windows` warning in the server console.
   RESULT 2026-12-07, PASSED: player at the step-0 spot (and opened a few more windows there): 0
   `Invalid SpriteConfig` lines in the server console, against 1 at the same spot in step 0. The client logged 1 in
   this session (client console line 5566, after reconnect at 5276), so a broken/open `Wooden_Windows` window was in
   that chunk while the server loaded it cleanly.
4. `Charon_report` lists `glazier: on`.
   RESULT 2026-12-07, PASSED: `[RFTDCore] Charon: build: approved (42.22.2-3d39148846); lua-bridge: on; glazier: on`.
5. Client console WILL still warn (client half not built). Expected.
   RESULT 2026-12-07, as expected: 1 client warning this session (step 3).

Not tested on Mosaic: the hook's failure path (`markOff`) and the refusal path on a changed build (those are
covered only offline, section 8); a never-visited map area where pre-broken map windows are generated fresh
(CellLoader.java:174-181); glass-removed windows specifically.

## 7. Not in this step (separate, one at a time)

MetalSmallWireFence (272), DirtFloor, GravelFloor, DoubleWireGate: same warning, cause not read yet. Gates probably
have open tiles too; floors are likely something else. Investigate after this one is proven.

## 8. Implementation record (2026-12-07, Claude)

Files:
- NEW `src/rftd/charon/GlazierPatch.java` - the patch. Its `PutThenHook` transform requires the exact put sequence
  once, then emits the Glazier call after the `pop`. It refuses: no map put, more than one, wrong arguments (slot or
  field), or a put whose result is not popped right away.
- NEW `src/rftd/charon/Glazier.java` - the hook. No static initializer; game classes are touched only inside the
  guarded method bodies (section 5).
- EDIT `src/rftd/charon/Patches.java` - `all()` adds `GlazierPatch`; NEW `markOff(feature, reason)`, which also logs
  `[Charon] off: <feature> - <reason>`, the same shape as a patch that fails to apply.
- EDIT `test/rftd/charon/CharonChecks.java` - checks 5-10 below.

Offline checks (`test.bat`, Zulu 25.0.5.1, pinned 42.22.2 jar), all PASS:
- glazier applies to FaceInfo.CreateTile: 0 Glazier calls before, exactly 1 after, and the 6 instructions before
  it are `put; pop; aload_0; getfield sprites; aload_1; aload 6`.
- glazier: patched FaceInfo passes the verifier: the patched class is defined in a throwaway loader and linked, so
  the JVM's own verifier checks the regenerated stack maps. The check was itself tested: a FaceInfo whose CreateTile
  was rewritten without stack maps FAILS it (`VerifyError: Expecting a stackmap frame at branch target 67`).
- glazier refuses: a class without CreateTile; a CreateTile with two map puts; a put from slot 7 instead of 6; a
  CreateTile with no map put (stand-in classes built with java.lang.classfile).
- `build.bat` builds `dist/Charon.jar` with `Glazier` and `GlazierPatch`, no `-Xlint:all` warnings.

Not checked offline: the variant lookup itself (needs the game's loaded tile definitions). That is section 6.
