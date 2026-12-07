# Requiem of the Dead: Charon

Server-side Java framework for the Requiem of the Dead mod suite (Project Zomboid, Build 42).

Charon is a Java agent loaded by the dedicated server's start script (`-javaagent:Charon.jar`).
It is not part of the Workshop item, and players install nothing.

## Job

Charon does on the server what Lua can't, and nothing else:

1. Fix engine bugs at the source.
2. Open narrow, named doors for our Lua mods (engine features Lua can't reach).
3. Carry heavy work off the game thread.

It does not change how the game plays. Gameplay stays in Lua.

## Rules

- **Shuts itself off on an unapproved game build.** No patches, one log line, vanilla server.
- **Every patch checks its target first.** If the game code changed, that patch stays off; the rest run.
- **No mod may need Charon to load.** Mods ask Core whether a Charon feature is available and
  switch that feature off when it isn't.
- **Each Lua door is narrow and named.** For example "list files in this folder", never "run anything".

A client half (opt-in, for players who want first person through Viewpoint under our rules)
is planned as a separate jar built from the same core. It will carry none of the server's fixes or doors.

## Build and check

Needs JDK 25. Both scripts use the pinned 42.22.2 game jar
(default `..\RequiemoftheDead\PZ_Jar_42.22.2-3d39148846\projectzomboid.jar`, override with `GAMEJAR`).

- `test.bat` runs the offline checks (`test/rftd/charon/CharonChecks.java`): the approved list,
  the build hash, and that each patch applies to the real game class and refuses a wrong one.
- `build.bat` writes `dist\Charon.jar`.

## Approving a game build

`resources/approved-builds.txt` lists the SHA-256 of every `projectzomboid.jar` Charon has been
checked against. On any other jar Charon patches nothing and its console line prints the new
jar's hash. To approve: re-check every patch against the new game code, run `test.bat` with
`GAMEJAR` pointing at the new jar, add the hash line, rebuild, and release.

## For our Lua mods

Lua never calls Charon's globals directly. Core's `RDCharon.has("<feature>")` (main repo,
`RFTDCore/.../server/RDCharon.lua`) answers true only when Charon is loaded and that feature is
on; `RDCharon.report()` returns Charon's report or nil. Current features:

| Feature | What it does |
| --- | --- |
| `lua-bridge` | Registers Charon's Lua functions (`Charon_has`, `Charon_report`, `Charon_hello`). |

## Status

- Step 1 (agent attaches, registers a Lua function, headless server holds body mesh, skeleton and
  animations): passed on the Mosaic test server, 2026-12-06. Test steps in `STEP1.md`,
  test mod in `testmod/`.
- Step 2, the safety switch (build check, per-patch check, `Charon_has`/`Charon_report`, Core's
  `RDCharon`): passed on the Mosaic test server, 2026-12-06, with and without the agent.
  Console lines recorded in `STEP2.md`.
