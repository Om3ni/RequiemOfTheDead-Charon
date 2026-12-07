# Charon step 2 check: the safety switch, on a real server

Result (2026-12-06, Mosaic): PASSED. Core with RDCharon.lua came from the unlisted testing item
3848924691. Every expected server-log line appeared; the console-window lines could not be
read because Mosaic shows only `server-console.txt`, and the same facts are in the log (below).

With Charon (server pid 76248, `-javaagent:Charon.jar` on its command line):

    version=42.22.2 3d39148846 agents=1
    loading RFTDCharon
    [Charon] Lua functions registered
    *** SERVER STARTED ****
    [RFTDCore] Charon: build: approved (42.22.2-3d39148846); lua-bridge: on
    [Charon] Charon OK - game 42.22.2, noOpenGL true, male body mesh ...\MaleBody.x, bones 35, animation clips 1868
    [Charon] Lua side got: Charon OK - game 42.22.2, noOpenGL true, ... bones 35, animation clips 1868
    [Charon] report: build: approved (42.22.2-3d39148846); lua-bridge: on
    [Charon] Charon_has(lua-bridge) = true, Charon_has(no-such-feature) = false

Without Charon (the same Core, no agent on the start line): `*** SERVER STARTED ****`, then
`[RFTDCore] Charon: absent (no Charon features this boot)`.

No `rftd.charon` frame in any stack trace. The test mod causes the same four harmless
NoSuchFileException traces as in step 1 (no AnimSets/actiongroups folders).

Learned on the way:
- `agents=1` is the game's own integrity report: it lists every `-javaagent:` start argument
  (`IntegrityReport.java:223-227`) and appends the count to `Core.getVersion()`
  (`Core.java:2414-2416`). That string feeds logs, the statistics command and status/metrics
  only; no client/server version check uses it, so it cannot block a connection. The jar on
  disk is untouched, so the game's jar check stays "original".
- `[Charon] on: lua-bridge` is a console-window line, not a log line as section 2 first said:
  the patch applies when `LuaManager` loads, before `GameServer.main` starts copying output
  into `server-console.txt` (`GameServer.java:461-468`). Step 1 saw the same with its
  `patched LuaManager.init` line. `lua-bridge: on` in the report lines proves the state.
- Mosaic rewrites `Mods=` in `MDS.ini` on every start from its Mods tab; the test mod has to be
  added there, not by editing the file. It stores it as `\RFTDCharon\`, which loads: the
  server strips every backslash from `Mods=` (`GameServer.java:686`).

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
`testmod\RFTDCharon` into the server's mods folder (`C:\Mosaic\pzdata\mods`), `RFTDCharon`
added in Mosaic's Mods tab (Mosaic rewrites `Mods=` on every start), and
`-javaagent:Charon.jar` right after `java.exe"` in `StartServer64.bat`.

## 2. Expected lines
Console window, first lines (these print before the game's log starts; Mosaic does not show them):
- `[Charon] agent started on Java 25...`
- `[Charon] game build approved: 42.22.2-3d39148846`
- `[Charon] on: lua-bridge - registers Charon's Lua functions when the game builds its Lua environment`
  (corrected 2026-12-06: first listed under the server log, but it prints before the log starts)

Server log (`server-console.txt`):
- `[Charon] Lua functions registered`
- `[Charon] Lua side got: Charon OK - game 42.22.2, ...`
- `[Charon] report: build: approved (42.22.2-3d39148846); lua-bridge: on`
- `[Charon] Charon_has(lua-bridge) = true, Charon_has(no-such-feature) = false`
- `[RFTDCore] Charon: build: approved (42.22.2-3d39148846); lua-bridge: on`

Then once more WITHOUT `-javaagent:Charon.jar` (Core's RDCharon still loaded):
- `[RFTDCore] Charon: absent (no Charon features this boot)`, and the server starts normally.

## 3. Undo
Remove `-javaagent:Charon.jar` from the .bat, remove `RFTDCharon` in Mosaic's Mods tab, delete the
test mod folder and the jar. RDCharon.lua stays in Core: with Charon absent it only prints
the "absent" line.
