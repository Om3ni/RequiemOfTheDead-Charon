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

## Build

Needs JDK 25. Run `build.bat`; it compiles against the pinned 42.22.2 game jar
(default `..\RequiemoftheDead\PZ_Jar_42.22.2-3d39148846\projectzomboid.jar`, override with `GAMEJAR`)
and writes `dist\Charon.jar`.

## Status

- Step 1 (agent attaches, registers a Lua function, headless server holds body mesh, skeleton and
  animations): passed on the Mosaic test server, 2026-12-06. Test steps in `STEP1.md`,
  test mod in `testmod/`.
- Next: the safety switch (build check, per-patch check, Core's availability question).
