# Vowkeeper 1.12.0: Taskbound for Minecraft Java 26.3 (Fabric)

Your Super Productivity tasks and habits are your **vows**. Keep them and you earn Favor, Loot Caches and Boons. Break a graded one and the **Collector** takes a share of the ores and ingots you carry. Vowkeeper only ever *reads* from Super Productivity.

Sister mods: **Taskbound** (Vintage Story) and **Oathbound** (Luanti / Mineclonia). The rules, numbers and ledger field names are the same in all three.

## Download

Ready-made jars are on the repository's **Releases** page (on GitHub: the repository's main page, "Releases" on the right). Each release says which Minecraft, Fabric Loader and Fabric API versions it needs. You only need to build it yourself if you want to change the code (see GETTING_STARTED.md).

Every push to `main` is built and tested by GitHub Actions (`.github/workflows/build.yml`). When `mod_version` in `gradle.properties` changes, a release `vX.Y.Z` is published automatically with the jar, using that version's "What's new" section below as its notes.

## What's new in 1.12.1

- The timers (habit timer, play time, Kwezt) are part of the status panel now, so they move with it when you place it (Setup: "Place it anywhere"). With the panel hidden they still show above the hotbar.

## What's new in 1.12.0

- **Kwezt link.** If you also use the Kwezt app (the stand-alone task and habit app), boons you buy in Kwezt's shop under "In your games" now arrive in Minecraft: 5 diamonds, 16 iron ingots, 16 bread, 32 torches, a golden apple, 16 bottles o' enchanting, or full health and food. They come within a few seconds in a single-player world, with a toast, a chime and a chat line, and each boon is given exactly once.
- **Kwezt status line.** While Kwezt's helper runs on the same computer, a line above the hotbar shows your Kwezt Favor, Debt, level, buffs (combo, Momentum, Double, Bounty) and next quest, and says when Kwezt has locked games. Setup tab: "Show Kwezt status".
- Kwezt stays in charge of its own numbers: nothing you do in Minecraft earns Kwezt Favor, and Vowkeeper's own Favor, Debt and Altar are unchanged. The files live in the `kwezt` folder next to your `mods` folder. Set-up steps: KWEZT.md.

## What's new in 1.11.0

- **One Potato Timer for everything.** Right click: the Potato Timer (focus sessions), or stop a habit being timed. Left click: the Task Flow. The Flow Glass is retired: an old one turns into a Potato Timer when you use it, and it's no longer crafted or given.
- **Timed habits.** Put "proportional" and the usual length in a habit's bracket in Super Productivity, e.g. `Read (hard, 2/week, proportional 1h10m)` (also `45m`, `1:30`, `2h`). On the own list: edit a routine and set "Timed".
  - Start timing on the Potato Timer's new "Time a habit" page, or with the small timer on the habit's row. In singleplayer the game pauses; resuming (Done or Esc) stops the timer. Otherwise, or with "Pause while timing a habit" off, the game keeps running and a right click on the Potato Timer stops it.
  - The reward follows the time: half the usual length pays half, longer pays more, up to double. Under a quarter doesn't count. Timed long enough, the habit counts as done for the day even if Super Productivity doesn't say so. Timing again the same day adds to it.
- **How Vowkeeper opens** (Setup tab): Relaxed (any way), Slightly immersive (only the Vowbook, the Vow Altar and the Potato Timer; K and `/vow` don't), Fully immersive (each item opens only its own part: book = vows, habits, rating, progress, ledger, settings; altar = shop and Loot Caches; Potato Timer = timers). `/vow access relaxed` always switches back. A server can set it for everyone with `accessMode` in `vowkeeper-server.json`.
- **"How long do you want to play?"** (Setup: "Ask how long I'll play", off by default). Asked when you join; the status line counts down, with a chime 5 minutes before the end and when time is up. Leaving on time (at least half played, at most 5 minutes over) pays +6 Favor, once a day.
- **Tokens are encrypted, per device.** Each computer gets its own random id and key, kept in your user folder outside the game folder (Windows `%LOCALAPPDATA%\Vowkeeper`, Linux `~/.local/share/vowkeeper`, macOS `~/Library/Application Support/Vowkeeper`). `config/vowkeeper-tokens.json` holds only encrypted tokens per device, so a synced game folder can't leak them to another computer. Old plain tokens are encrypted by each computer the next time it starts.

## What's new in 1.10.0

- **Tasks with subtasks: you choose how they count.** For each task with subtasks the Vowbook asks once ("How does this task count?"):
  - **Only the main task**: the subtasks are just steps. They're never rated, paid, punished or asked about; they show indented under the main task, which shows "(2/5 steps)". The main task is rated, can have a deadline, and pays when it's finished.
  - **Each subtask on its own**: every subtask is rated and pays (and can have its own deadline); the main task is just the heading.
  - **Both**: the subtasks pay, and the main task pays too.
  - Asked as soon as the task appears (not only when it's finished). Until you answer, its subtasks wait: nothing about them is paid or punished.
  - Click the main task's name to change the answer (own list: "How it counts" when you edit the vow), as long as nothing of it has been paid. Setup tab, "Tasks with subtasks": Ask / Only the main task / Each subtask / Both, for all tasks at once. Old answers carry over ("yes, reward it too" = Both, "just the heading" = Each subtask).
- **Break reminders run on their own clocks.** The eye, get-up and long-break reminders each have their own clock now, and nothing one does moves another.
  - The clocks count only time you're really at the screen (game window in front, mouse or keys used in the last 90 seconds). Before, a singleplayer pause of 5+ minutes (the Esc menu, but also reading the Vowbook) counted as a get-up break and reset that clock, which is why it hardly ever came.
  - Being away counts as a break only when it's long enough for that kind: 2 minutes for the eyes, 4 for moving, 20 for a long break.
  - Two reminders due at once come one after the other, the bigger first. During a Potato Timer run none come; the clocks keep counting and a due one comes afterwards.
  - The Setup tab shows each clock: "On (next in 12 min)".
  - **Bigger rewards:** eyes 3 Favor (was 2), get-up 8 (was 4), long break 15 (was 10). Changed values in `vowkeeper-server.json` are kept.

## What's new in 1.9.0

- **Habit calls.** Now and then while you play (about every 45 minutes, at most 4 a day), one habit that's still open today is called: a toast, a chime, a line in the status panel with the time left, and a green "called" tag on the Habits tab.
  - Do it within **60 minutes** and its reward is raised by **50 %** (shown as a "Habit call" chip in the reveal).
  - If the time runs out, the call simply ends: nothing is lost beyond the bonus, and nothing is punished.
  - The pick is random but weighted: harder habits (epic counts 4x easy), neglected habits (days since last done, or behind on a weekly/monthly goal) and habits due often (daily over monthly) are called more often. The habit called last time is less likely to be called again.
  - No call in the first 10 minutes of a session or while a timer session runs. Un-logging a habit the same day opens its call again while the window lasts.
  - Setup tab: "Habit calls" on/off. Numbers in `vowkeeper-server.json`: `habitCallEveryMin`, `habitCallWindowMin`, `habitCallBonusPct`, `habitCallsPerDay`. New deed: *On Call* (answer 15 calls).
  - Works with Super Productivity's habits and with the own list's routines.

## What's new in 1.8.0

- **Vowkeeper's own list: no Super Productivity needed.** Setup tab, "Where your vows come from": **Super Productivity** (as before) or **Vowkeeper's own list**. The Vowbook also offers the switch while Super Productivity can't be reached.
  - **Vows** (Vows tab, "Make a vow"): a name, how hard it is, the time it takes (optional), a **deadline** or none, or "it's a list or a note", and an optional **reminder** at a time of day. Making one is a small ritual: its words are shown, and you hold the button to swear it. Subtasks: click a vow's name, then "Add a subtask" (3 levels deep).
  - **Routines** (Habits tab, "Make a routine"): daily on chosen weekdays, N times per week or month, or every few days (every 14 days = once every two weeks).
  - Tick vows and routines off with the box in front of them; click a name to change, pause or delete. Every rule works exactly as with Super Productivity: rewards, the Collector, habit goals, the Potato Timer, Task Flow, reminders.
  - **Fair play**, since the list is in your own hands: a new vow can be ticked off only after 10 minutes (`vowSettleMinutes` in `vowkeeper-server.json`, 0 = no wait); in the last day before its deadline a vow can't be deleted, made a note, or have its deadline moved later or removed.
  - Each list keeps its own vows: switching doesn't move or delete anything. The own list is stored with your ledger in the world.
  - For other mods: `net.vowkeeper.OwnListApi` (`usesOwnList`, `makeVow`) lets The Veiled's "Make a vow" rite create vows in the own list.

## What's new in 1.7.1

- **A pasted token per computer.** A token pasted in the Vowbook (Setup > Paste token) or with `/vow token` is now kept in `config/vowkeeper-tokens.json`, one entry per computer name. A game folder synced between computers (Syncthing and the like) keeps each computer's own token; nothing has to be excluded. A token pasted with an older version moves there on first start, for the computer it starts on.
- Where Vowkeeper looks for the token, in this order: the token pasted for this computer; the environment variable `SP_LOCAL_REST_TOKEN`; Super Productivity's own token file (Windows `%APPDATA%\superProductivity\local-rest-api-token`, Linux `~/.config/superProductivity/`, macOS `~/Library/Application Support/superProductivity/`, Flatpak and Snap folders). That last one lies outside the game folder, so it is never synced with it.

## What's new in 1.7.0

- **German (Deutsch).** Setup tab, "Language": **Auto** follows the game's language (Options > Language), or choose **English** or **Deutsch** directly.
  - Everything Vowkeeper shows is translated: the Vowbook, the Guide, the status panel, toasts, reveals, the lock, break and reminder screens, and Vowkeeper's chat lines (the server sends them in each player's language).
  - Item names in "at stake", the vault and the Collector's reveals use the game's own item names. Item names, tooltips and key bindings follow the game's language (vanilla language files).
  - Dates read "Mo. 16. Nov.", days "3T 4h".
  - Stays as you wrote it: task and habit titles, SP tags, and the words in habit brackets (`easy`, `hard`, `3/week`), so SP and all Vowkeeper mods keep understanding them. The `/vow check` report stays English.
  - How it works: the code keeps writing English; `core/L10n.java` turns finished text into German using `resources/vowkeeper/lang/de.json` (1,109 lines). Anything without a translation stays English. `tools/l10n/README.md` explains how to update it or add another language.

## What's new in 1.6.0

- **Task Flow.** On the Timer tab, next to the Potato Timer: line up several open tasks and do them in a row.
  - New item: the **Flow Glass** (an hourglass). Recipe: sticks in the four corners, glass top and bottom, sand in the middle (4 sticks, 2 glass, 1 sand). One is given free. Using it opens the Task Flow.
  - Every task needs an estimate: the one from Super Productivity, or your own for tasks that have none (set in the Vowbook, kept there, never written to SP).
  - Estimates are rounded up to 5 minutes and fitted into sessions; the page shows which sessions each task falls into and how long the whole flow takes with breaks.
  - While the flow runs, tick tasks off in SP. The flow moves on by itself and compares the focus time a task took with its estimate: **spot on** (within a fifth) +5 Favor, **close** (within 40 %) +3, anything else nothing. A wrong estimate never costs anything.
  - A flow session pays +10 instead of +8. Finishing every task pays +4 per task and the used part of the running session; a flow with 90 minutes of focus or more ends with a Loot Cache.
  - Tasks left when the planned sessions are used up: the flow adds sessions (16 at most). The lock choice and "Stop" work as for the Potato Timer.
  - Deeds: *In the Flow* (10 flows), *Oracle* (15 estimates spot on).
- **Reminders for scheduled tasks.** A task with a time of day in SP gets a heads-up card 10 minutes before and another when it's time.
  - **When it's time, a singleplayer game pauses** with a short "It's time" notice ("Got it" or "Again in 5 minutes"). On a server, where pausing is impossible, there is only the card.
  - During a locked timer session or a break screen the notice appears on that screen. The task a Task Flow is working on isn't announced. Timers keep running while the notice is up.
  - Setup tab, "Scheduled tasks": reminders on/off, the heads-up time, and the pause on/off.
- **Finish times.** The Potato Timer and the Task Flow show when you'll be done ("finished at about 16:45"): on the setup page before you start, and on the Timer tab and the lock screen while they run.
- The plain Potato Timer now calls its series of sessions a "run", so "flow" always means a Task Flow.

## What's new in 1.5.0

- **Subtasks are rated on their own.** A subtask no longer takes its main task's difficulty: tag it in SP, click its stars, or answer "how hard was it?" when it's finished, exactly like a main task.
- **Subtasks can have deadlines.**
  - A deadline set on the subtask in Super Productivity counts, as for any task.
  - A subtask without one gets the "does it need a deadline?" question. If its main task has a real deadline, one answer is **"Yes: same deadline as its main task"**. From then on it is due when the main task is due (and follows it if that date moves).
  - A subtask never gets its main task's deadline by itself. Only your "yes" does that.
  - If the main task and a confirmed subtask are both missed, each is a miss of its own.
- **Lists and notes by tag.** Give a task the tag `note` or `list` (also `notes`, `lists`) in Super Productivity and it goes to "Lists & notes" without any question: never paid, never punished, never asked about. Its subtasks are covered too.
  - The tag names are `noteTags` in `config/vowkeeper-server.json`.
  - A task marked by tag shows "by tag" in the Vowbook; remove the tag in SP to make it a task again. Marking single tasks with "Decide" still works.

## What's new in 1.4.0

- **Subtasks pay.** Every subtask is a task of its own, also subtasks of subtasks: it pays when you finish it.
  - (Changed in 1.5.0: each subtask is rated on its own.)
  - When a main task with subtasks is finished, the Vowbook asks: was it work of its own (then it pays too), or just the heading?
  - Setup tab, "Tasks with subtasks": **Ask** (default), **Always** reward the main task too, or **Never**.
  - The items of a list or note are never paid. (Changed in 1.5.0: subtasks can have deadlines.)
  - Subtasks finished before this update count as history, so updating doesn't pay them out all at once.
- **Habits pay at once.** Each time you do a habit it pays as soon as Super Productivity shows it, not the next day. A weekly or monthly goal pays its bonus the moment you reach it, not at the end of the period.
  - Un-logging a habit in SP the same day takes that day's Favor back.
  - Misses are still judged after the day or the period ends.

## What's new in 1.3.0

**Break reminders while you play** (digital wellbeing), each with its own switch on the Setup tab:

| Kind | When | What | Pays |
| --- | --- | --- | --- |
| Eye break | every 20 minutes of play | look at something far away for 20 seconds | 2 Favor |
| Get-up break | every 45 minutes | stand up, stretch, walk around for 2 minutes | 4 Favor |
| Long break | every 2 hours | step away for 10 minutes | 10 Favor |

- A reminder is a small card at the top of the screen with a soft chime. It never takes over the mouse or keyboard.
- Press **B** to take the break when it suits you, **N** for "not now" (asks again after a third of the usual time), or let the card fade after 5 minutes. Ignoring one never costs anything. Both keys can be changed under Controls.
- Taking it opens a break screen that pauses a singleplayer world, counts down, and then lets you claim the Favor. "Back to the game" leaves at any time without the reward.
- A bigger break also counts as the smaller ones. If the game stood still for a while (paused, or you were away), that counts as a break too.
- No reminders while a Potato Timer flow runs, since it has its own breaks.
- All times and rewards are in `config/vowkeeper-server.json` (`eyeEveryMin`, `eyeSeconds`, `eyeReward`, and the same for `move` and `rest`; `breakOfferMin`).
- New deed: *Fresh Air* (take 20 breaks).

## What's new in 1.2.0

- **Planning and deadlines are separate.** A task can only be missed when it has a real deadline:
  - one set in Super Productivity's own deadline field, or
  - a planned date (due day, scheduled time) that you confirmed in the Vowbook.
  A planned date alone is just a plan: nothing happens when it passes. (1.1.0 treated every due day as a deadline, including the day SP uses to put a task on its Today list.)
- **"Does this task need a deadline?"** For a task you haven't decided about for 7 days (or any time via "Decide" on the Vows tab), the Vowbook asks:
  - *Yes*: its planned date becomes the deadline, or you promise to set one in SP within a day, 3 days or a week.
  - *No deadline needed*: it can't be missed, still pays when done, and you're not asked again.
  - *It's a list or a note*: kept, never paid, never punished, never asked about.
  - *Ask again in 2 weeks* or *Ask me later*.
- **Vows tab sections:** Deadline passed / today / this week / later, then **No deadline**, then **Lists & notes**, then Done.
- **Grading only asks about difficulty:** for finished tasks, and for real deadlines that are close or passed. No text about time estimates when SP has none.
- **Your own Altar wares, also modded items.** In a singleplayer or LAN world: select the item in your hotbar, open the Altar tab, set an amount and a price, click Add. Saved in `config/vowkeeper-wares.json`. On a dedicated server, list who may do this under `wareEditors` in `vowkeeper-server.json`.
- **Place the status panel anywhere:** Setup tab, "Place it anywhere", then click to pick the panel up and click again to drop it.
- **Potato Timer** (a pomodoro timer): new item (potato + redstone + stick, one is given free) and a **Timer** tab.
  - Set session, short break, long break and the number of sessions; a long break follows every 4th session.
  - Every finished session pays Favor when its break starts (8 for 25 minutes, scaled by length, up to 12 paid sessions a day). Finishing a flow of 4 or more adds a Loot Cache.
  - Optional lock, chosen only at the start: during sessions a lock screen covers the game and singleplayer pauses.
  - "Stop the flow" is always available (asks twice).
- Server settings added: `pomoReward`, `pomoDailyCap`, `wareEditors`.

## What's new in 1.1.0

The rules from Oathbound 1.1.0–1.2.0 (design addendum 10):

- **You always set the difficulty.** A task without a difficulty (no SP tag, no stars) is never paid or punished until you rate it. The Vowbook asks when you open it:
  - for a **finished** task. There's no "Skip" any more, and no automatic small reward after 7 days.
  - for a task whose **deadline is less than a day away**, so you know what it pays and what a miss would cost.
  - for a task whose **deadline passed**. The miss is held until you answer, then settled at your grade (Debt and the Collector's share). The Collector judges what you carried when the deadline passed, so moving valuables into a chest in the meantime turns into extra Debt.
  - Finished late before you rated it: the miss and the late-finish refund are settled together, without the Collector.
- **Untagged counts as easy for misses too.** Only tasks with no due date and no deadline can never be missed. Your old `vowkeeper-server.json` is upgraded automatically: the Collector's share for untagged becomes the easy share.
- **Habits that aren't daily.** Brackets at the end of a habit's name set how often it's due:
  - Forms understood: `Gym (hard, 3/week)`, `Call mom (2/month)`, `Water plants (every 2 days)`, `(every other day)`, `(weekly)`, `(monthly)`, `3x week`, `3 times a week`.
  - Every done day pays right away. At the end of the period, reaching the goal pays a bonus, half the goal is safe, and less costs Debt for each missing time.
  - A first period that starts partway gets a smaller goal.
  - The Habits tab has a new *Weekly & monthly goals* section.
- **Drifting tasks.** A task with no date for 7 days is *drifting*. The panel says "A task needs a date?", and the Vowbook asks (up to 3 per opening) whether it needs one:
  - *Yes, within a day / 3 days / a week* makes a promise: date it in SP in time for +5 Favor, otherwise 3 Debt and you're asked again 3 days later.
  - The other answers are *Ask again in 2 weeks*, *It's a someday task* and *Ask me later*.
  - Promises show on the Vows tab and in the panel as the next deadline.
- New deeds: *Nothing Forgotten* (keep 10 date promises) and *In Rhythm* (reach 4 weekly or monthly goals).
- The setting "Ask how hard it was" is gone (it always asks).
- New server settings: `drift`, `driftDays`, `planReward`, `planPenalty`, `driftAsks`.

## What's in it

- **The Vowbook** opens with K, the Vowbook item or a Vow Altar. Nothing ever opens by itself. Tabs:
  - **Vows:** grouped by due time, with in-game grading stars, countdowns, reward and penalty, and what's at stake.
  - **Habits:** a 7-day dot strip per habit.
  - **Loot:** caches, boons, tokens, Patron.
  - **Progress:** Diligence level, weekly trials, 16 deeds, stats.
  - **Altar:** the shop.
  - **Ledger:** Debt, the Collector's vault with ransom, rest days and vacation, history.
  - **Settings & Guide.**
- **Reveals ("juice"):** rewards are credited right away but revealed in the Vowbook, so you're there to see them.
  - The banner drops in, then Favor counts up with 8 rising coin ticks.
  - One chip pops in per bonus, then LUCKY FIND x2 with confetti, then a Loot Cache light column in its rarity colour.
  - The reveal holds until you click Collect. You can click to skip, use "Collect all", or turn on quick reveals.
  - Misses get a dark version: drone, the colour drains, red edges, items crumble.
  - Loot Caches are face-down cards that flip one by one. Rerolls re-deal them.
  - A "How hard was it?" prompt pays out ungraded finished tasks.
- **Status panel** (top left by default, configurable). Favor climbs during the reveal, so it never jumps ahead of what you've seen. It also shows Debt with its tier colour, streak, level, "rewards waiting [K]", the next deadline with a countdown, and what's at stake. Toasts slide in on the right. You get a golden flash on rewards and a red vignette on misses. The world turns grey while you're Unsettled or Haunted.
- **Gamification** carried over from Oathbound with the same numbers:
  - Diligence levels: a cache every level, rare every 5th, 4 cards per cache from level 10.
  - Weekly trials and 16 deeds.
  - Streaks, combos, perfect habit days, early bird, daily Bounty, Fortune's day, Momentum.
  - Patrons and Boons. Prospector's Eye, Treasure Sense, Forager's Luck, Swift Foot, Spring Step, Mending and Well-Fed work as in Oathbound. Steady Hands (Haste), Night Eyes (Night Vision) and Fortune's Favour (Luck) are new in Minecraft.
  - Streak Shields, Wards and Rerolls.
- **The Collector:** takes from item tags (`c:ores`, `c:raw_materials`, `c:ingots`, `c:nuggets`, `c:gems`, `c:dusts`), plus coal, lapis, emerald, diamond, redstone, quartz, amethyst, netherite scrap and the storage blocks of those.
  - Never tools, weapons, armor, food or seeds. Only the main inventory.
  - At most 40 % of one item type per day.
  - Anti-dodge: items hidden after the warning turn into Debt.
  - A Ward blocks one visit.
- **Haunted nights:** once a night the Collector takes 5 % of carried valuables. One zombie, the Collector's Hound, may hunt you, but only when you're at 50 % health or more.
- **Multiplayer:** every player has their own ledger and their own Super Productivity. Each client reads its own SP and sends a compact snapshot to the server. The SP token never leaves your PC, and SP is read with no proxy.

## How it's built

| Folder | What | Minecraft imports |
| --- | --- | --- |
| `src/main/java/net/vowkeeper/core` | The pure rule engine: `Grading`, `Days`, `SpData`, `Snapshot`, `Loot`, `Engine`, `Ledger`, `Moment`, `Shop`, `View`. A line-for-line port of Oathbound's Lua. | none |
| `src/test/java/.../EngineChecks.java` | 221 checks: Oathbound 1.2.0's cases (adapted to the deadline rule above), the Potato Timer, plus anti-dodge, Ward, Reckoning cap, grade lock, rest day, Streak Shield, levels, loot, JSON, title escaping, weekday parsing and rollover | none |
| `src/main/java/net/vowkeeper` | Server half: items and blocks, network, ledgers, Collector, effects, actions, night raids | yes |
| `src/client/java/net/vowkeeper/client` | Client half: SP reader, HUD, Vowbook, reveals, cards | yes |

All version-sensitive Minecraft calls sit in four files, so an API change after an update touches only these:

- **`McCompat.java`:** server-side calls.
- **`Gfx.java`:** every drawing call.
- **`Sfx.java`:** sounds. Vanilla sounds only, so there are no sound files.
- **`Net.java`:** the packet formats.

## Likely spots to adjust after the first build

The Minecraft parts were written against Fabric's official 26.2 reference code and the 26.1 to 26.3 change notes, without compiling against 26.3. If the build complains, these are the usual suspects:

- `McCompat.sendHome`: respawn position API (`getRespawnConfig` / `getRespawnData`), and the `teleportTo` arguments.
- `McCompat.isNight`: `isDarkOutside()`. Also `dayCount`: `getGameTime()`.
- `Gfx`: `g.item(...)` and `g.pose()`, which is `pushMatrix`/`popMatrix`.
- `VowbookScreen`: `MouseButtonEvent` / `KeyEvent` packages, and `InputConstants.MOUSE_BUTTON_RIGHT`.
- `Collector.isValuable`: the `DataComponents` names (`WEAPON`, `EQUIPPABLE`, `TOOL`, `FOOD`, `MAX_DAMAGE`).
- `ModContent`: the `appendHoverText` signature, `Block.box`, and the `useWithoutItem` / `getShape` signatures.
- `Sfx`: any renamed `SoundEvents` constant.
- `VowkeeperClient`: `KeyMapping.Category.register`, `mc.gui.setScreen`, `keyboardHandler.getClipboard()`.

## Commands (client)

- `/vow`: open the Vowbook.
- `/vow sync`: read SP now.
- `/vow token <token>`: paste a token. It's stored only in `config/vowkeeper-client.json`.
- `/vow check`: writes `vowkeeper-check.txt`.
- `/vow celebrate`: preview a reveal.
- `/vow status`: print your numbers.

See **GETTING_STARTED.md** for the step-by-step guide.
