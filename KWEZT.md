# Vowkeeper and Kwezt

Kwezt is the stand-alone task and habit app (https://github.com/TripleStandart/kwezt). From Vowkeeper 1.12.0 the
two work together on one computer:

* **Boons from Kwezt's shop** arrive in your single-player Minecraft world.
* **A Kwezt line above the hotbar** shows Kwezt's Favor, Debt, level, buffs and next quest.

Kwezt stays the source of truth for its own numbers. Vowkeeper never writes to Kwezt, nothing you do in Minecraft
earns Kwezt Favor, and Vowkeeper's own Favor, Debt, Altar and Collector work exactly as before.

## Set up (once)

1. Install Vowkeeper 1.12.0 or newer as usual (jar plus Fabric API in the `mods` folder).
2. Start Minecraft once and open any world, then quit. Vowkeeper makes a folder called `kwezt` next to your
   `mods` folder (usual launcher on Linux: `~/.minecraft/kwezt`).
3. Install Kwezt 0.22.0 or newer, then in a terminal run:
   `kwezt-games bridge add minecraft`
   You should see `Added Minecraft (7 boons)`.
   With Prism Launcher or another launcher, give the folder yourself, for example
   `kwezt-games bridge add minecraft ~/.local/share/PrismLauncher/instances/<instance>/minecraft/kwezt`
4. Run `kwezt-games start` if it isn't running yet.

## Test

1. Make sure you have at least 15 Favor in Kwezt (finish a task).
2. Start Minecraft and open a single-player world. Within about a minute a line above the hotbar reads
   `Kwezt: <your Favor> Favor ...`.
3. In the Kwezt app, open the Shop, "In your games", and buy **16 bread (Minecraft)**.
4. Within a few seconds Minecraft shows a toast and the chat line `Kwezt boon: 16 bread`, and the bread is in your
   inventory. In Kwezt the boon shows as claimed.

## The boons

| Id | Gives | Cost in Kwezt |
| --- | --- | --- |
| `diamonds` | 5 diamonds | 40 Favor |
| `iron` | 16 iron ingots | 30 Favor |
| `food` | 16 bread | 15 Favor |
| `torches` | 32 torches | 10 Favor |
| `golden_apple` | 1 golden apple | 25 Favor |
| `xp` | 16 bottles o' enchanting | 20 Favor |
| `heal` | full health and food | 15 Favor |

Add a boon: add a line to `BOONS` in `src/main/java/net/vowkeeper/KweztLink.java` and the same id, name and cost
to `core/packs/bridge/minecraft.json` in the Kwezt repository.

## How it works

Both programs use three small files in the `kwezt` folder (the same "mod bridge" files every Kwezt game mod uses):

| File | Written by | What's in it |
| --- | --- | --- |
| `kwezt_boons.json` | Kwezt | boons bought and not given yet |
| `kwezt_claims.txt` | Vowkeeper | one line per boon given, so Kwezt marks it claimed |
| `kwezt_state.json` | Kwezt | Favor, Debt, level, buffs and today's quests, for the status line |

Vowkeeper also keeps `vowkeeper_given.txt` there, the list of boons already given, so a boon is never given twice.
Boons only arrive in single-player (and LAN-opened) worlds, never on a dedicated server. The status line hides
when Kwezt hasn't updated the state file for 3 minutes (Kwezt isn't running).

## Troubleshooting

| You see | Do this |
| --- | --- |
| No Kwezt line | Check `kwezt-games start` is running and Setup tab, "Show Kwezt status", is On. Run `kwezt-games bridge check`: it should say `Minecraft: ready`. |
| A bought boon doesn't arrive | Be in a single-player world, alive. Check the folder from `kwezt-games bridge list` is the `kwezt` folder of the Minecraft you play. |
| `the folder ... does not exist` when adding | Start Minecraft with Vowkeeper 1.12.0 once (step 2), or give the folder path yourself. |
