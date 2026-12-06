# Charon step 1 check: does our own loader work on a dedicated server?

Result (2026-12-06, Mosaic): PASSED. Log showed "[Charon] Lua functions registered" and "Charon OK - game 42.22.2,
noOpenGL true, ... bones 35, animation clips 1868", and Lua received it. The first two lines print before the game
starts its log, so they only appear in the console window. The test mod causes four harmless NoSuchFileException
traces (no AnimSets/actiongroups folders).

Goal: prove Charon starts with the server, registers a Lua function, and that the headless
server has the body model, skeleton and animations in memory. Run on the Mosaic test server
(`C:\Mosaic\ProjectZomboidDedicatedServer`), not on live.

`dist\Charon.jar` was built in the cloud with JDK 25.0.1 against the pinned
`PZ_Jar_42.22.2-3d39148846\projectzomboid.jar`. Checked there: the patch applies to
`LuaManager.init` and the patched class loads. Not checked: a full server start.

## 1. Put the two pieces in place (server stopped)
1. Copy `dist\Charon.jar` to `C:\Mosaic\ProjectZomboidDedicatedServer\Charon.jar`.
2. Copy `testmod\RFTDCharon` into the server's mods folder (`<server Zomboid folder>\mods\RFTDCharon`)
   and add `RFTDCharon` to `Mods=` in the server's .ini.

## 2. Add Charon to the start line
In `StartServer64.bat`, add `-javaagent:Charon.jar` right after `java.exe"`:

    ".\jre64\bin\java.exe" -javaagent:Charon.jar -Djava.awt.headless=true ...rest unchanged...

(A Steam update or file verify can restore the original .bat; then add it again.)

## 3. Start the server and read its console / server log
Expected lines, in this order:
- `[Charon] agent started on Java 25...`            (very first lines)
- `[Charon] patched LuaManager.init`
- `[Charon] Lua functions registered`
- `[Charon] Charon OK - game 42.22.2..., noOpenGL true, male body mesh <path>, bones <N>, animation clips <N>`
- `[Charon] Lua side got: Charon OK - ...`          (after the server finishes starting)

Send back every `[Charon]` line.

## 4. Undo
Remove `-javaagent:Charon.jar` from the .bat, remove `RFTDCharon` from `Mods=`, delete the mod folder and
the jar. With the option removed, nothing of Charon runs.
