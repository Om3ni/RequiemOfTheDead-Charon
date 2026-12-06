# Charon step 2 check: the safety switch, on a real server

Goal: prove on Mosaic that Charon recognises the game build, turns its one patch on,
and that Lua (both the test mod and Core's RDCharon) can ask about features.
Run on the Mosaic test server (`C:\Mosaic\ProjectZomboidDedicatedServer`), not on live.

The unapproved-build path (Charon off, server vanilla) was checked offline against the
same jar with an empty approved list; Mosaic's jar is the approved 42.22.2 jar (same
SHA-256), so it can't show that path without a fake build.

## 0. Before
- `test.bat` should print `ALL PASS`.
- `build.bat` builds `dist\Charon.jar`.
- Core must have `RFTDCore\42\media\lua\server\RDCharon.lua` (new file, from the thread) and
  `tools\gate.bat` must pass with it.

## 1. Put the pieces in place (server stopped)
Same as step 1: `dist\Charon.jar` to `C:\Mosaic\ProjectZomboidDedicatedServer\Charon.jar`,
`testmod\RFTDCharon` into the server's mods folder, `RFTDCharon` on `Mods=`, and
`-javaagent:Charon.jar` right after `java.exe"` in `StartServer64.bat`.

## 2. Expected lines
Console window, first lines (these print before the game's log starts):
- `[Charon] agent started on Java 25...`
- `[Charon] game build approved: 42.22.2-3d39148846`

Server log (`server-console.txt`):
- `[Charon] on: lua-bridge - registers Charon's Lua functions when the game builds its Lua environment`
- `[Charon] Lua functions registered`
- `[Charon] Lua side got: Charon OK - game 42.22.2, ...`
- `[Charon] report: build: approved (42.22.2-3d39148846); lua-bridge: on`
- `[Charon] Charon_has(lua-bridge) = true, Charon_has(no-such-feature) = false`
- `[RFTDCore] Charon: build: approved (42.22.2-3d39148846); lua-bridge: on`

Then once more WITHOUT `-javaagent:Charon.jar` (Core's RDCharon still loaded):
- `[RFTDCore] Charon: absent (no Charon features this boot)`, and the server starts normally.

## 3. Undo
Remove `-javaagent:Charon.jar` from the .bat, remove `RFTDCharon` from `Mods=`, delete the
test mod folder and the jar. RDCharon.lua stays in Core: with Charon absent it only prints
the "absent" line.
