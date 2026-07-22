# Developing

## Building

Requires **JDK 11 or newer**. RuneLite will not build on Java 8.

```
./gradlew build          # compile + run tests
./gradlew runClient      # launch a RuneLite client with the plugin loaded
```

`runClient` registers the plugin through `ExternalPluginManager.loadBuiltin`, so it needs neither
developer mode nor sideloading.

### "does not provide the required capabilities: [JAVA_COMPILER]"

Gradle picked up a JRE rather than a JDK — a JRE has no compiler. Either set `JAVA_HOME` to a JDK, or
create a gitignored `gradle.properties` next to `build.gradle` (forward slashes; `\` escapes in
`.properties` files):

```properties
org.gradle.java.home=C:/Program Files/Eclipse Adoptium/jdk-21.0.11.10-hotspot
```

### Cloud-synced checkouts

OneDrive and Dropbox hold handles open on files they are syncing, which makes Gradle's clean-up of
`build/` fail intermittently. Point the build directory somewhere local, in the same
`gradle.properties`:

```properties
groupEnforcerBuildDir=C:/Users/you/AppData/Local/gradle-builds/group-enforcer
```

## Logging in with a Jagex account

The dev client starts without a Jagex Launcher session, so you need a credentials file:

1. Start menu → **RuneLite (configure)** → add `--insecure-write-credentials` to **Client arguments** → Save.
2. Launch RuneLite once through the Jagex Launcher. This writes `~/.runelite/credentials.properties`.
3. **Remove the argument again**, so it is not rewritten on every launch.
4. `./gradlew runClient` picks up those credentials.

> `credentials.properties` logs into your account **bypassing your password**. Never share or commit it,
> and delete it when you are done. To invalidate it, use "End sessions" on runescape.com.

## Why there is no sideloaded-jar workflow

The client hard-disables developer mode whenever it is started by the RuneLite launcher:

```java
// RuneLite.java
final boolean developerMode = options.has("developer-mode")
    && RuneLiteProperties.getLauncherVersion() == null;
```

and `PluginManager.loadSideLoadPlugins()` returns immediately without it. Passing `--developer-mode`
through launcher settings is accepted and then silently ignored, and no `config.json` edit helps because
the launcher rewrites `vmArgs` on every launch. A maintainer
[declined](https://github.com/runelite/runelite/discussions/16492) a request to change this. So
`./gradlew runClient` is the development path, and the Plugin Hub is the distribution path.

## Plugin Hub constraints this code is written against

Worth knowing before changing things, since these fail CI rather than review:

- **Never construct `Gson`, `GsonBuilder`, `OkHttpClient`, or `OkHttpClient.Builder`.** Inject them. This
  is why `GroupKey` uses a separator-delimited payload rather than JSON.
- **No reflection, JNI, subprocesses, or runtime code loading.**
- **No `WidgetInfo` / `WidgetID`** — use `net.runelite.api.gameval.InterfaceID`. No `Client.getVar(int)` —
  use `getVarbitValue`.
- **File I/O stays inside `RuneLite.RUNELITE_DIR`.**
- **Third-party dependencies are expensive.** Anything outside `runelite-client`'s transitive set needs a
  hash added to the hub's verification metadata and slows review considerably. This is why the tests use
  no mocking framework — `HeldItemScanner.countItems` takes an `Item[]` so tests can build real ones.
- `build=standard` in `runelite-plugin.properties` means **the hub replaces `build.gradle` and
  `settings.gradle` with its own** at build time. Anything added here is for local development only and
  will not exist in CI. To check a change still compiles the way CI will, build the `src/main` tree
  against the hub's
  [standard-build.gradle](https://github.com/runelite/plugin-hub-tooling/blob/master/package/src/main/resources/net/runelite/pluginhub/packager/standard-build.gradle).

## Submitting an update

Push to this repo, then open a PR against `runelite/plugin-hub` changing only the `commit=` line in
`plugins/group-enforcer` to the new 40-character SHA. Because `version=` is empty in
`runelite-plugin.properties`, the version derives from the commit hash automatically and needs no bump.
