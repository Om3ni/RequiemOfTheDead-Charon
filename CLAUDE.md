# Requiem of the Dead: Charon — working rules

Charon is the server-side Java agent for the Requiem of the Dead mod suite
(Project Zomboid Build 42, dedicated server, currently game build **42.22.2**).
`README.md` says what Charon is for and how to build it. **This file says how we
write it.** Read both before touching code.

Charon runs inside a live game server with players connected. A mistake here does
not throw a Lua error into a log. It can stop the server from starting, corrupt a
save, or hang the game thread. Write it like production server software, because
it is.

---

## Working is not good

Working means we hacked it into shape. **Good is the mark of success.** We are
planners, not iterators. Every change either pays debt down or is written so it
never becomes debt. A second copy of a helper, a silent fallback standing in for a
decision, a TODO holding a place where a contract belongs: none of those ship.

**We fix debt. We do not accumulate it.** Debt you CREATE is forbidden outright.
Debt you ENCOUNTER that is outside the current change gets written down in
`TODO.md` in this repo before the change closes (one line: what, where, who found
it). Do not fix it in the middle of an unrelated change, and do not leave it in a
comment or a chat message where nobody will look. Paid items are struck through
(`~~like this~~`), never deleted.

A bug fix corrects the underlying defect. A guard that hides the symptom is not a fix.

---

## Where the evidence lives

This repo is cloned beside the main mod repo, so these paths are relative to it.
All of them are read-only evidence and are never committed here (see `.gitignore`).

| What | 42.22.2 (current, live server) | 42.23.0-RC2 (next, not approved) |
| --- | --- | --- |
| Engine Java decompile | [PZ_Engine_Decompiled_42.22.2-3d39148846](../RequiemoftheDead/PZ_Engine_Decompiled_42.22.2-3d39148846/) | [PZ_Engine_Decompiled_42.23.0-RC2-a394c913e1](../RequiemoftheDead/PZ_Engine_Decompiled_42.23.0-RC2-a394c913e1/) |
| Game jar (what we patch) | [PZ_Jar_42.22.2-3d39148846](../RequiemoftheDead/PZ_Jar_42.22.2-3d39148846/) | [PZ_Jar_42.23.0-RC2-a394c913e1](../RequiemoftheDead/PZ_Jar_42.23.0-RC2-a394c913e1/) |
| Vanilla Lua | [PZ_Vanilla_Lua_42.22.2-3d39148846](../RequiemoftheDead/PZ_Vanilla_Lua_42.22.2-3d39148846/) | [PZ_Vanilla_Lua_42.23.0-RC2-a394c913e1](../RequiemoftheDead/PZ_Vanilla_Lua_42.23.0-RC2-a394c913e1/) |
| Natives decompile | [PZ_Natives_Decompiled_42.22.2-3d39148846](../RequiemoftheDead/PZ_Natives_Decompiled_42.22.2-3d39148846/) | not made yet |

Absolute root: `C:\VSCodeProjects\RequiemoftheDead\`. Before trusting this table,
list that folder: if a newer `PZ_Engine_Decompiled_*` exists, the table is stale.
Fix the table and say so.

The main mod repo's rules are in
[../RequiemoftheDead/CLAUDE.md](../RequiemoftheDead/CLAUDE.md) and
[../RequiemoftheDead/AGENTS.md](../RequiemoftheDead/AGENTS.md). They govern every
Lua file Charon's features touch (Core's `RDCharon.lua` and its callers). This file
does not repeat their Lua rules. It adds the Java ones.

The Mosaic test server is at `C:\Mosaic\ProjectZomboidDedicatedServer`
(console log: `C:\Mosaic\pzdata\server-console.txt`; `C:\Mosaic\pzdata` is Mosaic's Zomboid folder).

---

## 1. Never guess the engine

- **Open the method body and read it.** A grep hit on a symbol is not a reading. Read
  the callers and the threads they run on too.
- **The decompile is a guide. The jar is the truth.** CFR output can reorder code,
  invent locals and drop line mapping. Before writing or changing a patch, check the
  target's real bytecode: `javap -c -p -classpath <game jar> <class>`. The patch is
  applied to bytecode, so the shape it assumes must be read from bytecode.
- Cite what you read as `Class.java:line` in a comment beside the code that depends
  on it, for example `LuaManager.java:1091-1133`. Comments say what the engine
  guarantees and what breaks if that changes, not just that it was checked.
- A patch written for 42.22.2 is checked against 42.23 only when that build is being
  approved (see section 4). Do not write code for an engine build that is not approved yet.

## 2. Guards: try/catch policy

This is the Java form of the main repo's pcall policy. Its spirit is the same:
**a loud failure beats a silent one. When unsure, let it throw.**

- **A `catch` is only for a real failure we cannot prevent:** the disk, the OS, the
  network, a foreign mod's code, malformed input from outside. Or it isolates **one
  member of an independent batch**, so one bad item does not cost its peers. Those are
  the only two shapes.
- **Never catch to hide uncertainty about our own code.** If our code can be wrong,
  fix our code, check the precondition, or validate the input.
- **No catch without a named failure mode.** Write in the comment what throws, where
  (cite it), and what this caller does to recover. "Just in case" is not a failure mode.
- **Never swallow.** Every catch logs with the `[Charon]` prefix and enough to act on:
  the feature, what it was doing, the exception. An empty catch block fails review.
- **Catch the narrowest type that the failure throws.** `catch (Throwable)` is allowed
  only at the boundaries where Charon meets the game, listed below, and each one says why.
- **Keep the guarded region as small as possible.** Never wrap a whole method when one
  call is the risk.

The legitimate `Throwable` boundaries are where a Charon failure must turn into "this
feature is off" instead of a server that won't start:

1. `Agent.premain`: Charon failing to start must leave a vanilla server running.
2. `Patches.transform`: one patch failing must turn that feature off, not the rest
   (batch isolation).
3. Code Charon injects into game methods (hooks): an exception escaping a hook runs
   inside the game's own code path. A hook catches, logs, marks its feature off, and
   returns the way the game expects.

Anything that needs a new `Throwable` boundary is an architecture decision. Ask first.

Remember the Lua side: an exposed Java method cannot throw into Lua. `MethodCaller`
catches everything and returns `nil` (`MethodCaller.java:33-56`). So a Lua door must
return a clear value for "failed" (nil plus a logged reason). It must never rely on Lua
seeing the exception.

## 3. Helpers: no duplicates

- **Do not write a second copy of a helper.** Before adding one, search this repo for
  the same *behavior*, not just the same name. A renamed copy is still a copy.
- A helper becomes shared when a real second user exists. Do not build shared
  infrastructure for an imagined future user.
- A helper centralizes a mechanism or one stable rule. It must not erase real
  differences between callers: policy stays at the call site.
- Shared pieces Charon already has use them; don't reinvent them:
  - console output goes through `Agent.say` (prefix `[Charon]`)
  - patches extend `Patch` and register in `Patches.all()`
  - feature state is `Patches.isOn` / `Patches.report`
  - the build check is `BuildPin`

## 4. No god files

- **One file, one cohesive responsibility, one main reason to change.** One class per
  file. A patch is its own class. A Lua door is its own class.
- Split a file when it holds independent behaviors, unrelated lifecycles, or more than
  one public responsibility. Split it before it grows, not after.
- Small private helpers may stay beside the code they serve. Don't turn every private
  method into its own class either: fragmentation is a cost too.
- **No `Utils`, `Helpers`, `Common` or `Manager` grab-bags.** Name the class after the
  concept it owns (`BuildPin`, not `HashUtils`).
- Names should have character and still tell the truth about the job (`Charon`,
  `BuildPin`, `Witness`). Naming is settled during planning, never left as a
  placeholder to fix later.

---

## 5. Charon's own rules

These come from the design Omen approved. Breaking one is a design change and needs
Omen's approval first.

- **Charon does only what Lua can't.** Fix an engine bug, open a narrow named door
  for Lua, or move heavy work off the game thread. Gameplay stays in Lua.
- **Off on an unapproved build.** `BuildPin` compares the SHA-256 of
  `projectzomboid.jar` with `resources/approved-builds.txt`. Any other jar: no
  patches, one log line, a vanilla server.
- **Every patch checks its target.** The target method must exist exactly once with
  the expected descriptor, or that feature stays off and the rest run.
- **No mod may need Charon to load.** Mods ask Core `RDCharon.has("<feature>")` and
  switch that feature off when the answer is false. Lua never calls `Charon_*` globals
  directly; only `RDCharon.lua` does.
- **Each Lua door is narrow and named.** "List files in this folder" is a door; "run
  anything", "read any path" or "call any method" is not, and never will be.
- **Server only.** Nothing in the server jar runs on a client. The planned client half
  is a separate jar from the same core and carries none of the server's fixes or doors.
- **Approving a new game build** means: re-read every patch target in the new
  decompile *and* bytecode, run `test.bat` with `GAMEJAR` pointing at the new jar, add
  the hash line, rebuild. Never add a hash just to make Charon start.

## 6. Threads

The game is single-threaded where it matters. Most crashes and hangs from agents
come from getting this wrong.

- **Game objects are touched on the game thread only.** That includes `IsoObject`,
  inventories, `LuaManager`, the Kahlua state and anything Lua can reach. Kahlua is
  not thread-safe.
- **Off-thread work follows one shape:** take a snapshot on the game thread (copy the
  plain data you need), do the heavy work on a background thread, and hand the result
  back through a queue that the game thread drains. Background code never holds a
  reference to a live game object.
- **Never block the game thread** waiting on I/O, a lock or another thread. A hook
  that may be slow moves its work off-thread.
- Background threads are named (`Charon-<feature>`), are daemon threads, have a
  bounded queue, and log when they drop work. No unbounded queues, no thread per task.
- Shutdown is defined: say what happens to queued work when the server stops.

## 7. Java practice

- Java 25 (the server runs Zulu 25.0.5). Patches use `java.lang.classfile`. No
  third-party bytecode libraries and no new dependencies without Omen's approval.
- Prefer immutable data (`record`, `final` fields, unmodifiable collections). Keep
  state in one place with one owner.
- No reflection into game internals when a patch or a public method does the job. When
  reflection is the only way, cite the field or method and say what breaks if it moves.
- Validate everything that crosses a boundary: Lua arguments, file contents, anything
  from a client. Reject bad input loudly at the door.
- No `System.exit`, no `Thread.stop`, no changes to the game's class loading beyond
  our transformer.
- Hot paths (per tick, per packet, per square) must stay cheap. Measure before and
  after, and say what you measured.
- Files Charon writes follow the main repo's rules: allowed extensions only, inside
  the Zomboid folder's `Lua\RFTD\` tree, bounded in size, and never player data beyond
  what the feature needs.

## 8. Every feature is observable

- Each feature says in the console whether it is on, what it did, and why it refused
  or failed. "Entered method" is not enough.
- Each feature appears in `Charon_report`.
- Debug or probe output defaults off and is cheap when off. Temporary instrumentation
  says how and when it gets removed.

## 9. Tests and checks

- `test.bat` runs offline checks against the real game jar. Every patch gets a check
  that it applies to the real class *and* refuses a wrong one.
- Pure logic (parsers, data shaping) gets a unit check in `CharonChecks` or its own
  test class.
- An offline check is not a runtime test. Anything that hooks a game method is not done
  until it has run on Mosaic and the expected console lines are recorded in a `STEPn.md`.
- Core's Lua side is gated in the main repo with `tools\gate.bat`.
- Never describe a check you skipped or couldn't run as passing.

## 10. How we work

- **Plan before writing.** For any non-trivial change: the goal, the files involved,
  the engine evidence needed, what could break, and how it will be verified. Planning
  is often done in the Requiem project's chat thread; the plan comes here as a
  `STEPn.md` or a README section.
- A scoped request authorizes that scope only. No adjacent cleanup or architecture
  changes on the side.
- If a proposal is unsound, say so and name the failure mode. Don't quietly reshape it
  and call it agreement.
- Ask before changing behavior, architecture, a Lua door's contract, a feature name,
  or dependencies. Don't ask about choices with only one correct answer: make them and
  explain afterwards.
- Old code that is replaced is commented out with a short reason it changed, not
  silently deleted, until Omen clears it.
- After a change, report what changed, the decisions made, the evidence read (with
  citations), and the checks run.
- Sole-maintainer repo: no branch, commit or push unless Omen asks. Commit messages
  stay short; reasoning lives in code and docs.
- Never commit game code, decompiles, third-party jars (Viewpoint included), server
  logs, player data, Steam IDs or IPs. `.gitignore` is a floor, not a guarantee.
  Check filenames by hand.
- Viewpoint's code may be studied but never copied or translated into Charon (its
  license forbids it).

## 11. Review priorities

1. A server that won't start, save or data loss, an authority bypass.
2. Wrong engine assumptions, thread mistakes, a patch that doesn't match the bytecode.
3. Swallowed failures, over-broad catches, unbounded work on a hot path, missing visibility.
4. Duplicated helpers, god files, doors wider than their name.
5. Missing tests, misleading comments, documentation drift.

Don't spend review time on cosmetic preferences. A review that finds nothing should
say so and name what still hasn't been tested.
