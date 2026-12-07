# TODO-NOISE: console noise worth fixing

Repeated bug-shaped console lines, ranked by volume. Kept apart from `TODO.md` (Omen, 2026-12-07):
these are candidates to investigate, not confirmed debt. Each entry says what is known, what is
guessed, and whose fix it would be. Same rules as `TODO.md`: one entry per line of noise, paid
items struck through, never deleted. Nothing here is approved work; each one gets its own
`STEPn.md` plan first, as Glazier did.

Evidence: client DebugLogs `%USERPROFILE%\Zomboid\Logs\logs_2026-12-04_20-30` and
`logs_2026-12-05_23-40` (live play, about 39,500 lines each), and the Mosaic server and client
consoles of 2026-12-07. Engine citations are 42.22.2. Found by Claude, 2026-12-07.

## Open

- **AnimSets / actiongroups walk: one full stack trace per missing mod folder** (Charon candidate, top
  priority per Omen: "fires on every mod, and the server has 160 mods, most of which don't have
  animation sets").
  - Seen: `ERROR: General ... AdvancedAnimator$1.visitFileFailed> Exception thrown
    java.nio.file.NoSuchFileException: ...\mods\<Mod>\common\media\AnimSets`, each with a stack trace.
    738 exceptions over 588 distinct paths in the Dec 4 client log; the same count on Dec 5.
  - Read: `collectModFiles` (AdvancedAnimator.java:718-731) runs `loadModMedia` on every mod's common dir
    AND version dir; `loadModMedia` (:698-716) walks `media/AnimSets` and `media/actiongroups` in each,
    so four walks per mod. `searchFolders` (:648-678) calls `Files.walkFileTree` without checking the
    folder exists. On a missing start path the JDK reports it through `visitFileFailed`, which prints
    the full exception (:667-670). A missing optional folder is not an error.
  - Fix shape: at the start of `searchFolders`, a folder that does not exist contributes no files and
    logs nothing. Real I/O failures inside an existing folder keep their log line. Check against
    bytecode, plus a check that the checksum file list (`buildChecksum`, :733-746) is unchanged.
  - Both sides run it: the dedicated server at startup for its checksum (GameServer.java:1436) and the
    client (Core.java:3504). AdvancedAnimator.load (:752-761) returns early only when neither server nor
    client. So the fix belongs in the server jar and, later, the client jar.
  - Why Mosaic shows 0: the RoTD suite already works around it. Every RoTD mod ships empty
    `common|42/media/AnimSets|actiongroups` folders holding a `<Mod>-<tier>.keep` file that explains this
    exact bug ("four per mod, every reload ... The folder existing is the entire fix"). All 64 folders
    exist for Mosaic's 16 mods. The live server's third-party mods have no such folders.
  - Testing a fix does not need the live mod list: one loaded mod without those folders reproduces it
    (`testmod/RFTDCharon` has none; server-log-only test, since that mod blocks client joins). The full
    live list is optional, only as a last soak test.
  - After a Charon fix, the suite's `.keep` folders are no longer needed for this. Whether to retire them
    is Omen's call; leave them until then.

- **`EquipPacket.set get invalid arguments`** (probably an engine bug; Charon candidate).
  - Seen: 746 in the Dec 4 client log, 48 in today's Mosaic client console.
  - Read: `EquipPacket.setData` accepts only one `IsoPlayer` (EquipPacket.java:37-45). The game sends
    Equip with any character: server `updateHandEquips` -> `sendToRelative(Equip, x, y, this)`
    (IsoGameCharacter.java:8176-8186) and client `tryPerformDropHeldItem` -> `send(Equip, this)` when
    local (:13278-13286).
  - Guess, not read: a zombie (or animal) holding or dropping an item. Arsenal and Dirge give zombies
    items. Read which path fires and with which object before planning.

- **`Player.isConsistent: player is not found`** (owner unknown).
  - Seen: 284 (Dec 4) and 766 (Dec 5) in client logs.
  - Read: a packet's player field names an online ID this client does not have
    (network/fields/character/Player.java:63-72). The log does not say which packet type. Needs a trace
    first.

- **`ObjectModDataPacket.parse: object is null`** (owner unknown; maybe one of our mods).
  - Seen: 165 in today's Mosaic client console, 24 on Dec 4. Example payload:
    `{ "MovingObject": { "objectType" : 1, "objectId" : 1, ... } }`.
  - The server sends modData for an object the client does not have. Find the sender (could be a mod's
    `transmitModData`) before calling it engine or mod.

- **`Invalid SpriteConfig object!` for `MetalSmallWireFence` and `DirtFloor`** (Charon, Glazier follow-up).
  - Seen: 68 and 9 (Dec 4/5 client), plus `DoubleWireGate` and `GravelFloor` in Omen's earlier counts.
  - Same warning as Wooden_Windows (STEP3). Fences and gates may have open tiles like windows; floors are
    probably something else. STEP3 section 7.

- **Dirge `Sandbox_RQ_*` strings throw in the translator** (OUR bug, confirmed; main repo, not Charon).
  - Seen: `Translator.reportMissingArgumentsFromPastAbuse> ... UnknownFormatConversionException:
    Conversion = '.'` (or `')'`) for about 13 `Sandbox_RQ_*` keys, 8-9 times each per launch.
  - Read: `RFTDDirge/42/media/lua/shared/Translate/EN/Sandbox.json` has bare `%` signs, e.g. line 7
    "Default 10%." and line 25 "(%)". Java's formatter reads `%.` and `%)` as format codes and throws.
  - Fix: write each literal percent sign as `%%`. Belongs in the main repo under its rules; record it
    in the main repo's tracking when picked up.

## Not worth chasing (vanilla data, startup only)

Duplicate tile textures (`IsoSpriteManager.AddSprite`), missing build/item icons on the headless server
(`XuiSkin`), skeleton bone names (`ImportedSkeleton`, `SkinningBoneHierarchy`), missing fence thump
sounds (`BrokenFences`), `FluidContainerScript` name sanitizing, `WindowShape` property lookup in world
gen. Each prints a fixed number of lines once per launch and none repeats during play.
