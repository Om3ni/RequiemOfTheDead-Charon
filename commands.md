# Charon commands

Every command used to work on Charon, ready to paste. Written for **PowerShell**, the VS Code
terminal on this machine. Run them from the repo folder unless a step says otherwise:

```powershell
cd C:\VSCodeProjects\RequiemOfTheDead-Charon
```

| Path | What it is |
| --- | --- |
| `C:\VSCodeProjects\RequiemOfTheDead-Charon` | this repo |
| `C:\VSCodeProjects\RequiemoftheDead` | main mod repo (game jars, decompiles, Core, gate) |
| `C:\Mosaic\ProjectZomboidDedicatedServer` | Mosaic test server (start script, `Charon.jar` goes here) |
| `C:\Mosaic\pzdata` | Mosaic's Zomboid folder (console log, `mods\`, `Server\MDS.ini`) |

---

## 1. One-time setup

The scripts need JDK 25 and find it through the `JDK25` variable. Zulu 25 is installed at
`%LOCALAPPDATA%\Programs\Zulu\zulu25.38.201-ca-jdk25.0.5.1-win_x64` and `JDK25` already points to it.

```powershell
# Show the saved setting
[Environment]::GetEnvironmentVariable('JDK25','User')

# Confirm it works (expect: openjdk version "25.0.5.1")
& "$env:JDK25\bin\java" -version

# Set it again (after moving or updating the JDK), then fully restart VS Code
setx JDK25 "$env:LOCALAPPDATA\Programs\Zulu\zulu25.38.201-ca-jdk25.0.5.1-win_x64"
```

## 2. Test and build

```powershell
# Offline checks against the pinned 42.22.2 jar. Expect "ALL PASS", exit 0.
.\test.bat

# Build dist\Charon.jar. Expect "Built ...\dist\Charon.jar".
.\build.bat

# Exit code of the last script (0 = success)
$LASTEXITCODE
```

`build\` and `dist\` are build output and are never committed.

## 3. Reading the engine

```powershell
$jar = 'C:\VSCodeProjects\RequiemoftheDead\PZ_Jar_42.22.2-3d39148846\projectzomboid.jar'

# List a class's methods and their signatures (the real ones, from bytecode)
& "$env:JDK25\bin\javap" -p -classpath $jar zombie.Lua.LuaManager

# Full bytecode of a class: what a patch must match. Read this before writing or changing a patch.
& "$env:JDK25\bin\javap" -c -p -classpath $jar zombie.Lua.LuaManager

# Search the decompile (a guide only; the bytecode above is the truth). Prints file:line: text
Get-ChildItem 'C:\VSCodeProjects\RequiemoftheDead\PZ_Engine_Decompiled_42.22.2-3d39148846' -Recurse -Filter *.java | Select-String 'public static void init'

# Same search, one file only (faster)
Get-ChildItem 'C:\VSCodeProjects\RequiemoftheDead\PZ_Engine_Decompiled_42.22.2-3d39148846' -Recurse -Filter LuaManager.java | Select-String 'public static void init'
```

Swap `zombie.Lua.LuaManager` for any class's full name.

## 4. Approving a new game build

Only when you are approving that build. Never add a hash just to make Charon start.

```powershell
# 1. Point the scripts at the new jar for this terminal only
$env:GAMEJAR = 'C:\VSCodeProjects\RequiemoftheDead\PZ_Jar_42.23.0-RC2-a394c913e1\projectzomboid.jar'

# 2. Re-read every patch target in the new decompile AND its bytecode (section 3, with $jar set to the new jar)

# 3. Run the checks. Every patch check must pass. "pinned game jar is approved" fails until step 5.
.\test.bat

# 4. Get the new jar's SHA-256
(Get-FileHash $env:GAMEJAR -Algorithm SHA256).Hash.ToLower()

# 5. Add a line "<sha256> <build label>" to the approved list
code .\resources\approved-builds.txt

# 6. Check again (now ALL PASS), rebuild, then stop pointing at the new jar
.\test.bat
.\build.bat
Remove-Item Env:GAMEJAR
```

## 5. Running on Mosaic

### Core on Mosaic (the testing Workshop item)

Mosaic loads the mods from the unlisted testing item **3848924691** (`WorkshopItems=` in
`C:\Mosaic\pzdata\Server\MDS.ini`, which never needs changing). A test deploy updates that item;
Mosaic picks it up on its next start. A live deploy parks the testing folder in
`%USERPROFILE%\Zomboid\Workshop-parked` instead of deleting it, so the item id survives.
Run these from the main repo:

```powershell
cd C:\VSCodeProjects\RequiemoftheDead

# Rehearse a test deploy: builds into a temp folder, changes nothing, says what it would do
python "tools\Deploy Tools\deploy-workshop-testing.py" --dry-run

# Test deploy: stage RoTD-Testing and push it to the testing item (asks before pushing)
python "tools\Deploy Tools\deploy-workshop-testing.py"

# Live deploy (the public item 3772176444); same --dry-run rehearsal works here
python "tools\Deploy Tools\deploy-workshop.py"

# Which testing item is on record (staged, or parked after a live deploy)
Select-String -Path "$env:USERPROFILE\Zomboid\Workshop\RoTD-Testing\workshop.txt","$env:USERPROFILE\Zomboid\Workshop-parked\RoTD-Testing\workshop.txt" -Pattern '^id=' -ErrorAction SilentlyContinue
```

Only if no folder records an id (first run after this change, or the folders were deleted by
hand), adopt the existing item once instead of creating a new one:

```powershell
python "tools\Deploy Tools\deploy-workshop-testing.py" --item-id 3848924691
```

### Charon on Mosaic

Stop the server first. Every step here changes the test server, never live.

```powershell
# Copy the built jar to the server
Copy-Item .\dist\Charon.jar C:\Mosaic\ProjectZomboidDedicatedServer\Charon.jar

# OPTIONAL, server-log checks only: the test mod RFTDCharon (STEP1/STEP2 Lua checks).
# It exists only on the server, so while it is in the mod list NO CLIENT CAN JOIN
# ("Mod ... is not installed [ModID: RFTDCharon]", seen 2026-12-07). Leave it out of any
# test where you play; Core's [RFTDCore] Charon: line already reports every feature's state.
Copy-Item .\testmod\RFTDCharon C:\Mosaic\pzdata\mods\ -Recurse -Force

# Add the test mod: in Mosaic's Mods tab, add RFTDCharon to the mod list.
# Remove it there again before anyone joins.
# Mosaic rewrites Mods= in C:\Mosaic\pzdata\Server\MDS.ini every time it starts the server,
# so a hand edit to that line is lost (seen 2026-12-06).

# Turn Charon on: add -javaagent:Charon.jar right after ".\jre64\bin\java.exe"
#   ".\jre64\bin\java.exe" -javaagent:Charon.jar -Djava.awt.headless=true ...rest unchanged...
# A Steam update or file verify can restore the original file; check it after one.
code C:\Mosaic\ProjectZomboidDedicatedServer\StartServer64.bat
```

Start the server from Mosaic. Charon's first lines (`agent started`, `game build approved`,
`on: lua-bridge`) print before the game starts copying output into its log
(`GameServer.java:461-468`), and Mosaic does not show the raw console, so they are not visible
there. The log still proves them: `agents=1` on the `version=` line means the agent loaded, and
the `report:` and `[RFTDCore] Charon:` lines show the build check and each feature's state.

```powershell
# Follow the log live (Ctrl+C to stop)
Get-Content C:\Mosaic\pzdata\server-console.txt -Wait -Tail 50

# Only Charon's lines and Core's Charon line, live
Get-Content C:\Mosaic\pzdata\server-console.txt -Wait | Select-String '[Charon]','[RFTDCore] Charon' -SimpleMatch

# Same lines from the last run, after the fact
Select-String -Path C:\Mosaic\pzdata\server-console.txt -Pattern '[Charon]','[RFTDCore] Charon' -SimpleMatch
```

Lines Charon prints after that point do reach the log: Glazier's `[Charon] on: glazier` and
`[Charon] glazier: <tile> + ...` lines appear there (STEP3.md, seen 2026-12-07).

The lines each step expects are in `STEP1.md`, `STEP2.md` and `STEP3.md`.

### Turning Charon off again

Stop the server first.

```powershell
# Remove -javaagent:Charon.jar from the start line
code C:\Mosaic\ProjectZomboidDedicatedServer\StartServer64.bat

# Remove RFTDCharon from the mod list in Mosaic's Mods tab

# Delete the test mod and the jar
Remove-Item C:\Mosaic\pzdata\mods\RFTDCharon -Recurse -Force
Remove-Item C:\Mosaic\ProjectZomboidDedicatedServer\Charon.jar
```

Without `-javaagent:Charon.jar`, nothing of Charon runs.

## 6. Core's Lua gate (main repo)

Run this after any change to `RDCharon.lua` or its callers. Expect "GATE PASS", exit 0.

```powershell
C:\VSCodeProjects\RequiemoftheDead\tools\gate.bat
```

## 7. Git

The remote is `origin` (`github.com/Om3ni/RequiemOfTheDead-Charon`). Work happens on `main`.

### See what changed

```powershell
git status                      # changed, new and staged files
git diff                        # changes not yet staged
git diff --cached               # changes staged for the next commit
git diff -- .\test.bat          # changes in one file
git log --oneline -10           # last 10 commits
git show HEAD                   # the last commit in full
git show HEAD --stat            # files the last commit touched
```

### Commit

```powershell
git add .\test.bat .\build.bat .\TODO.md   # stage named files (preferred)
git add -A                                 # stage everything (check git status first)
git diff --cached --name-only              # read every filename before committing:
                                           #   no game code, decompiles, jars, logs, player data
git commit -m "Short message"              # commit what is staged
```

### Sync with GitHub

```powershell
git fetch                       # see what's on GitHub without changing anything
git status                      # then shows "ahead"/"behind"
git pull                        # bring GitHub's main into yours
git push                        # send your commits to GitHub
```

### Undo

```powershell
git restore --staged .\test.bat # unstage a file (keeps your edits)
git restore .\test.bat          # throw away uncommitted edits to a file (cannot be undone)
git commit --amend -m "Better message"   # reword the last commit; only before it is pushed
git revert HEAD                 # new commit that undoes the last one (safe after pushing)
```

### Is a file ignored?

```powershell
git check-ignore -v .\dist\Charon.jar   # prints the .gitignore rule that ignores it
git status --ignored                    # list ignored files too
```
