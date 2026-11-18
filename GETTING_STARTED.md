# Vowkeeper: getting started

Vowkeeper is Taskbound for **Minecraft Java 26.3 with Fabric**. Each step below says what you should see afterwards.

## The quick way: download it

1. Open the Vowkeeper repository on GitHub and click **Releases** (right side of the main page).
   **You should see** the newest release at the top, for example "Vowkeeper 1.7.0", with a file `vowkeeper-1.7.0.jar` under "Assets".
2. Download that jar, and **Fabric API 0.165.0+26.3** from https://modrinth.com/mod/fabric-api.
3. Put both jars into your Minecraft instance's `mods` folder (Prism Launcher: right-click the instance > Folder > Mods; replace an older `vowkeeper-*.jar`). Then continue with **Step 7** below.
   **You should see** Vowkeeper in the game's mod list after starting.

The steps 1 to 6 below are only needed if you want to build Vowkeeper yourself (for example to change the code). Building takes about 15 minutes the first time.

## Before you start

- **Super Productivity desktop app** (the Android app has no API).
- **Minecraft Java Edition 26.3**.
- **Java 25 (JDK)**, needed to build the mod. Step 1 installs it.

## Step 1 · Install Java 25

1. Open https://adoptium.net and download **Temurin 25 (JDK)** for your system. Run the installer and keep the defaults. On Windows, also tick "Set JAVA_HOME".
2. Open a new terminal (Windows: press Start, type `cmd`, press Enter) and type `java -version`.
   **You should see** a line starting with `openjdk version "25`.

## Step 2 · Unzip Vowkeeper

1. Unzip `vowkeeper-1.7.0-source.zip` to a short path, for example `C:\mods\vowkeeper`.
2. In the terminal, go to that folder: `cd C:\mods\vowkeeper`.
   **You should see** the folder's path in front of the cursor.

## Step 3 · Run the rule-engine tests

1. Windows: `gradlew.bat test`. Mac/Linux: `./gradlew test`.
2. The first run downloads Gradle and Minecraft, which takes 5–15 minutes.
   **You should see** `ALL PASSED` near the end, then `BUILD SUCCESSFUL`.
   If you see `FAILED` or red error text, copy everything from the first `error` line to the end and paste it to Claude.

## Step 4 · Build the mod

1. Windows: `gradlew.bat build`. Mac/Linux: `./gradlew build`.
   **You should see** `BUILD SUCCESSFUL`, and the file `build\libs\vowkeeper-1.7.0.jar` should now exist.
2. **This first build may fail with errors.** That's expected: the Minecraft parts were written without access to Minecraft 26.3, so a few names may be wrong. Copy the whole error output (from `> Task :compileJava FAILED`, or the first `error:`, to the end) and paste it to Claude. You'll get corrected files back. Repeat until the build succeeds.

## Step 5 · Quick test without installing anything

1. Windows: `gradlew.bat runClient`. Mac/Linux: `./gradlew runClient`.
   **You should see** Minecraft start with "Vowkeeper" in the mod list. Make a creative world to test.

## Step 6 · Install it in your real Minecraft

1. Download the Fabric installer from https://fabricmc.net/use. Choose Minecraft **26.3** and install the client.
2. Download **Fabric API 0.165.0+26.3** from https://modrinth.com/mod/fabric-api.
3. Open your `.minecraft\mods` folder (Windows: press Win+R, type `%appdata%\.minecraft\mods`). Put the Fabric API jar and `vowkeeper-1.7.0.jar` there.
4. In the Minecraft launcher, pick the **fabric-loader-26.3** profile and press Play.
   **You should see** the title screen. Mods > Vowkeeper should be listed.

## Without Super Productivity

Don't use Super Productivity? Skip Step 7. In the game, press **K**, open the **Setup** tab and choose **Vowkeeper's own list** under "Where your vows come from". Then make vows on the Vows tab ("Make a vow") and routines on the Habits tab ("Make a routine").

## Step 7 · Switch on Super Productivity's API

1. In Super Productivity, open **Settings > Misc** and switch on **Local REST API**. Leave SP open while you play.
2. Nothing else is needed. Vowkeeper finds the token by itself on this PC.

## Step 8 · First world

1. Create or open a world.
   **You should see** a toast saying "Your Vowbook and a Vow Altar are in your inventory", then, within a few seconds, "Connected: N tasks, M habits".
2. Press **K**. The Vowbook opens.
   If K is already taken, change it under Options > Controls > Key Binds > Vowkeeper.
3. If the status panel (top left) shows "SP: ... isn't reachable", check that SP is open and the API is on. If it says the token was refused, copy the token from SP's settings and click **Settings > Paste token from clipboard** in the Vowbook.

## Step 9 · Run the check (answers the open SP questions)

1. In SP, add a task called `Test #zzgrade 30m`.
2. In Minecraft, type `/vow check` in chat.
   **You should see** several lines in chat. They're also saved as `vowkeeper-check.txt` in your `.minecraft` folder. Share that file with Claude. It never contains task titles.

## Step 10 · Try a reward and a miss

1. **Preview:** type `/vow celebrate`. A sample "VOW KEPT" reveal plays, with coins, chips, a lucky find and a cache. It pays nothing.
2. **Reward:** in SP, tag a task `hard` and tick it done. Within a minute **you should see** a toast saying "Vow kept: ... reward waiting [K]" and hear a chime. Press K to watch the reveal, then pick a card from the Loot Cache.
3. **Miss (optional):** the default grace after a timed deadline is 120 minutes. To test quickly, open `config\vowkeeper-server.json`, set `"graceMinutes": 0`, and restart. In SP, give an `easy` task a deadline 2 minutes from now. Carry some iron ingots and wait.
   **You should see** "The Collector stirs..." first, then the miss: Debt, a red flash, and some ingots gone. Finish the task late in SP and the Collector returns them.

## Settings files

- `config\vowkeeper-tokens.json`: a token you pasted, one per computer name, so syncing the game folder between computers is safe.
- `config\vowkeeper-client.json`: SP address, volume, quick reveals, particles, screen effects, HUD position. Most of these can also be changed in the Vowbook under Settings.
- `config\vowkeeper-server.json`: the rules. Punishments, the Collector, vault hours, harsh mode, grace minutes, day-rollover hour, daily Favor cap, the Collector's Hound, your grade tag names, and the tag names that mark lists and notes (`noteTags`).
- `saves\<world>\vowkeeper\<your-uuid>.json`: your ledger. Back it up if you care about it.

## Troubleshooting

| You see | Do this |
| --- | --- |
| "This server doesn't have Vowkeeper installed" | Vowkeeper must be on the server too. In singleplayer, it always is. |
| Status panel: "SP isn't reachable" | Open the SP desktop app and switch on Settings > Misc > Local REST API. |
| "refused the token (401)" | Copy the token from SP, then Vowbook > Settings > Paste token from clipboard. |
| No toast after finishing a task | Wait up to 60 s, or type `/vow sync`. |
| The panel covers something | Vowbook > Settings > Status panel: Top left, Top right or Hidden. |
| A crash or a red "Something went wrong" | Send `logs\latest.log` from your `.minecraft` folder. |
