# Group Enforcer

A RuneLite plugin for Group Ironman groups. It maintains a **shared list of items that belong in group
storage**, and warns you loudly when you try to log out still carrying one.

Any member can mark or unmark an item; the change is pushed to a private GitHub repo and picked up by
everyone else within a poll cycle.

## What it does

- **Shift + right-click** any item in your inventory, bank, or worn equipment → *Mark for storage*.
- A sidebar panel lists everything the group has marked, colour-coded by whether *you* are holding it.
- Marked items are **outlined in red** wherever they appear — bank, inventory, worn equipment.
- The marked list is mirrored into a **bank tag**, so searching your bank for `tag:gim` filters it to
  exactly the items that need to go back. (Uses the built-in Bank Tags plugin; tag name is configurable,
  and your own tags on those items are preserved.)
- Opening the **group storage chest** shows a deposit checklist that ticks items off as you put them in.
- Clicking **Logout** or the world switcher while still holding a marked item fires a chat message, a
  desktop notification, and a banner naming the items. The banner only appears at that moment — it is not
  a permanent HUD element.

### Click-to-confirm logout (optional, off by default)

**Clicks to confirm** (Logout warning section, 0–5, default 0) intercepts that many logout clicks before
letting one through, so a reflex logout can't slip past the warning. Each intercepted click tells you how
many more are needed. You always get out by clicking again, the count resets the moment you have nothing
owed, and at the default of 0 nothing is ever intercepted.

This is the one feature here that touches your click rather than just reacting to it, so it is off unless
you turn it on. It is modelled on the Plugin Hub's `anti-oops`, which does the same click-to-confirm for
accidental PvP teleports — that is the precedent for treating a bounded confirmation as acceptable where
an outright block is not. It is still the feature most likely to draw scrutiny if this is ever submitted
to the Hub; leaving it at 0 sidesteps the question entirely.

## What it deliberately does not do

**It does not withdraw or deposit anything for you.** There is no "move everything to storage" button and
there will not be one. A plugin issuing bank actions the player did not click is automation: Jagex's
guidelines prohibit menu entries that cause actions to be sent to the server, RuneLite forbids injecting
input or generating outgoing actions, and it is the kind of thing that gets accounts banned rather than
merely rejected. Everything above is designed to make the manual action fast and impossible to forget —
highlight, filter, checklist — without ever taking it for you.

**It never prevents you from logging out.** Indefinitely suppressing a player-initiated action is
prohibited both by
[Jagex's Third-Party Client Guidelines](https://oldschool.runescape.wiki/w/Update:Third_Party_Client_Guidelines)
(which forbid interfering with the actions a player sends to the server) and by RuneLite's own ban on
["conditional menu entry removing"](https://github.com/runelite/runelite/wiki/Rejected-or-Rolled-Back-Features).
The optional click-to-confirm above is bounded on purpose — it adds friction to a maximum of five clicks
and can never stop you leaving. There is no setting that makes logout impossible, and there should never
be one.

**It does not check group storage to decide whether you are compliant.** The group storage container
(`InventoryID.INV_GROUP_TEMP`) is a *temporary* client-side copy: the server only populates it while the
chest interface is open, only one member can hold it at a time, and another member's save changes it with
no notification to your client. So the check is "is this item on *me*?" — inventory, equipment, and
personal bank — which is always readable and never stale. Group storage contents are shown in the panel
for reference only, labelled with how long ago they were seen.

Your personal bank is only readable after you have opened it at least once in a session. Until then the
panel says so rather than implying you are clear.

## Settings

Everything except the marked list itself is **personal** — it lives in your own RuneLite config and
affects only your client. Each member picks their own strictness. The settings panel is grouped into:

| Section | What's in it |
| --- | --- |
| **Logout warning** | Master toggle, on-screen banner and its duration, chat message, desktop notification |
| **What counts** | Independent toggles for inventory, worn equipment, and personal bank |
| **Highlighting** | Master toggle, style (box / filled box / underline / tint), colour, and per-panel toggles for bank, inventory, and equipment |
| **Helpers** | Deposit checklist, bank tag on/off and its name |
| **Group sync** | Enable, group key, repo fields, token, poll interval |

"What counts" is the one worth thinking about. Turning off **Personal bank**, for example, means a marked
item sitting in your bank is not read at all — not merely unreported. That is deliberate: if you have
decided bank storage is fine, the plugin should be silent about it rather than nagging.

## Setup

### 1. Create the shared list repo

1. Create a **private** GitHub repo, e.g. `yourname/gim-list`.
2. Add a file `list.json` containing `{"schema":1,"items":[]}`.
3. Create a **fine-grained personal access token** scoped to only that repo, with
   **Contents: Read and write**. Everyone in the group uses the same token.

### 2. Configure the plugin (one person)

In the Group Enforcer settings, open **Group sync** and set:

| Setting | Value |
| --- | --- |
| Enable group sync | on |
| Repo owner | your GitHub username |
| Repo name | `gim-list` |
| File path | `list.json` |
| Access token | the PAT |

### 3. Share one key with everyone else

Open the Group Enforcer sidebar and click **Copy key**. You get a single string like
`GE1-eyJvIjoi...-a3f9c1`. Send it to your group.

Everyone else only has to turn on **Enable group sync** and paste that into **Group key** — no repo
fields, no token, one thing to get right. The key overrides the individual fields, so it does not matter
what they had typed before.

> **The key contains the access token.** It is encoded, not encrypted — anyone holding it can recover the
> token and write to the list repo. Share it the same way you would share the token itself. If it leaks,
> revoke the PAT on GitHub, make a new one, and hand out a fresh key.
>
> Keys carry a checksum, so a half-copied or mistyped paste is rejected with a clear message instead of
> silently failing on the next sync.
>
> Fine-grained PATs **expire** (a year at most). When yours does, sync stops working until you generate a
> new token and re-share the key.

> **Note on the token.** It is stored unencrypted in your RuneLite config, and if you have RuneLite
> profile sync enabled it is uploaded to RuneLite's servers. That is why the token must be fine-grained
> and scoped to this one repo — worst case, it can be rotated and nothing else is exposed.

With sync off the plugin still works, but the list stays local to your client.

### Conflicts

Pushes go through the GitHub Contents API with the blob SHA, so a write that races another member's write
comes back `409`. The plugin re-reads the list, replays your change against it, and retries — so two
people marking different items at the same time both succeed.

## Building

Requires **JDK 11 or newer** (RuneLite will not build on Java 8).

```
./gradlew build          # compile + run tests
./gradlew runClient      # launch a RuneLite client with the plugin loaded
```

If Gradle picks up a JRE instead of a JDK, you get
`Toolchain installation ... does not provide the required capabilities: [JAVA_COMPILER]`. A JRE has no
compiler. Either set `JAVA_HOME` to a JDK, or create a **gitignored** `gradle.properties` next to
`build.gradle` pointing at one (forward slashes, since `\` escapes in `.properties` files):

```properties
org.gradle.java.home=C:/Program Files/Eclipse Adoptium/jdk-21.0.11.10-hotspot
```

`runClient` registers the plugin through `ExternalPluginManager.loadBuiltin`, so it needs neither
developer mode nor sideloading.

### Logging in with a Jagex account

The dev client starts without a Jagex Launcher session, so you need a credentials file:

1. Start menu → **RuneLite (configure)** → add `--insecure-write-credentials` to **Client arguments** → Save.
2. Launch RuneLite once through the Jagex Launcher. This writes `~/.runelite/credentials.properties`.
3. **Remove the argument again** in RuneLite (configure), so it is not rewritten on every launch.
4. `./gradlew runClient` — it picks up those credentials.

> `credentials.properties` logs into your account **bypassing your password**. Never share it, and delete
> it when you are done testing. To invalidate it, use "End sessions" on runescape.com.

## Distribution

**Sideloading does not work under the Jagex Launcher.** The client hard-disables developer mode whenever
it is started by the RuneLite launcher:

```java
// RuneLite.java
final boolean developerMode = options.has("developer-mode")
    && RuneLiteProperties.getLauncherVersion() == null;
```

and `PluginManager.loadSideLoadPlugins()` returns immediately without it. Passing `--developer-mode`
through launcher settings is accepted and then silently ignored; a maintainer
[declined](https://github.com/runelite/runelite/discussions/16492) a request to change this. No
`config.json` edit helps either — the launcher rewrites `vmArgs` on every launch.

So the distribution path is the [RuneLite Plugin Hub](https://github.com/runelite/plugin-hub), which loads
fine under the Jagex Launcher because it uses the signed manifest rather than developer mode. Submission
needs this repo to be public with a `LICENSE`, and the sync feature off by default with the
third-party-network disclosure — both already the case here.
