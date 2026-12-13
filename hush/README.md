# Hush

A modern companion for **CoreGovernor** (`com.aistudio.coregovernor.mt6789`) on the
MT6789 platform. Hush puts background apps to sleep, CoreGovernor owns CPU/GPU
frequencies — two layers, no overlap.

Hush is a ground-up Compose rewrite inspired by [Brevent](https://github.com/liangyuteng00/Brevent)
2.4.11. Brevent's code is WTFPL/MIT and asks that modified builds be renamed and
re-packaged; Hush is therefore its own app with its own package
(`com.margycode.hush`) and its own protocol — see [NOTICE](NOTICE).

## What it does

- **Hibernate tracked apps** with `am set-inactive` (App Standby) or `am force-stop`,
  the same public commands Brevent relies on.
- **Idle rules** — background timeout, standby-then-stop escalation, aggressive
  mode, screen-off acceleration, media playback protection.
- **Apps screen** — search, filters (running / hibernated / tracked / protected),
  sorting by name, last used or foreground time, multi-select actions, per-app
  detail sheet with AppOps read/write.
- **Protection list** — apps that must never be touched (music, launchers, the
  governor itself).
- **Companion awareness** — reads CoreGovernor's config, shows whether it is
  running and which mode is active, and opens it in one tap.
- **Keep-alive** foreground monitor that revives the engine after a reboot or a
  crash, plus optional activity notifications.

## Architecture

```
Hush UI (Compose)
   │  one JSON line per request, token-authenticated
   ▼
127.0.0.1:47653
   ▲
   │
hush_server  ← launched by `app_process` as root or as the ADB shell user
   │
   └── am set-inactive / am force-stop / cmd appops / dumpsys / ps
```

The daemon lives **outside** the app process, so hibernation keeps working while
the UI is dead. It is the same APK: `app_process` loads
`com.margycode.hush.server.HushServer` from the installed base APK. That is why
`app/proguard-rules.pro` keeps the whole `com.margycode.hush.server` package by
name even in the shrunken 2.0L build.

### Protocol (v1)

One request per connection, UTF-8 JSON, newline-terminated:

```json
{"v":1,"token":"<24-byte hex>","cmd":"status","payload":{}}
```

Commands: `ping`, `status`, `sync`, `set_config`, `set_list`, `brevent`,
`restore`, `force_stop`, `brevent_all`, `restore_all`, `app_ops`, `app_config`,
`governor`, `shutdown`.

Responses are `{"ok":true,…}` or `{"ok":false,"error":"…"}`. The token is
generated per install (24 random bytes, hex) and handed to the daemon on the
command line, so another local app cannot drive it.

### Daemon state

| Path | Purpose |
| --- | --- |
| `/data/local/tmp/hush/state.json` | config, lists, records, counters, events |
| `/data/local/tmp/hush/server.log` | rotating log (512 KB cap) |

### Per-app settings (2.0)

Every tracked app can have its own override of the global hibernation config,
set from the app's detail sheet:

- **Method** — standby, standby-then-stop, or force-stop only for just this app
- **Idle before standby** — per-app background timeout
- **Idle before force-stop** — per-app escalation timeout
- **Aggressive mode / hibernate on screen off / spare media apps** — per-app toggles
- **Disable hibernation** — opt this specific app out entirely (`enabled: false`)

Per-app overrides are merged on top of the global config: a null field means "use
the global value." The override lives in the phone's prefs and is pushed to the
daemon over `app_config`, so it survives UI restarts.

### 2.0L: smaller install, quieter daemon

**Smaller APK.** Release builds are shrunk by R8 (`isMinifyEnabled` +
`isShrinkResources`), so unused Compose/Material code and icon classes are
removed. English-only resources are kept (the UI is English), PNG crunching is off, the
dependency metadata block is excluded, and `packaging` drops `META-INF` noise. The shrink rules keep the daemon package intact, so the
out-of-process engine keeps working exactly as before.

**Less CPU.** The engine no longer runs `ps` on every tick — hibernation only
needs foreground, screen and media state, and the process table is fetched on
demand for status reports (cached 3 s). The monitor also backs off to 10 s with
the screen off and 15 s when nothing is tracked, `dumpsys activity` is throttled
(2 s awake / 15 s with the screen off), media is probed every 5–10 s instead of
every tick, the governor probe is cached for 30 s, and the UI refreshes every
5 s (10 s while the engine is offline) instead of every 4 s.

None of this changes the hibernation rules: timeouts, per-app overrides and
screen-off acceleration behave the same, only sampled less often.



State lives outside app-private storage so it survives force-stops of the UI and
is available before the app is opened after a reboot.

## Running the engine

**Root (recommended).** CoreGovernor is already rooted; Hush shares that.
Press *Start with root* in the setup sheet. Your root manager may prompt once.

**ADB (no root).** Enable Developer options → USB debugging, then run the script
Hush writes to its external files directory:

```
adb shell sh /storage/emulated/0/Android/data/com.margycode.hush/files/start-hush.sh
```

(The folder carries the `.debug` suffix in debug builds.) Re-run after each
reboot, or keep *Start on boot* enabled (it needs root).

## Building

Requirements: JDK 17+ and an Android SDK with platform 36. Gradle 9.3.1 comes
from the wrapper; AGP 9.1.1 and Kotlin 2.4.21 are pinned in
`gradle/libs.versions.toml`.

```sh
./gradlew :app:assembleDebug
# or: shrunk, optimised 2.0L release APK
./gradlew :app:assembleRelease
```

Release builds are signed with `hush-release.jks` in the project root when that
file exists (passwords from `HUSH_STORE_PASSWORD`, `HUSH_KEY_ALIAS`,
`HUSH_KEY_PASSWORD`; path override `HUSH_KEYSTORE`). Without it the release APK
is signed with the debug key, so it still installs.

If a device ever refuses to start the daemon after shrinking, rebuild with R8
off — no source change needed:

```sh
./gradlew :app:assembleRelease -PnoR8=true
```

> Status: the Gradle build has not been run yet — this device has no Android SDK.
> The shared model, the whole `server/` package and `core/` (Prefs, ServerClient,
> ServerController, Repository) were type-checked with `kotlinc` against minimal
> Android stubs, and all Kotlin files pass a syntax pass. Expect only resource or
> dependency tweaks on the first real build.

## Layout

```
app/src/main/java/com/margycode/hush/
  core/      wire models, protocol, prefs, repository, server client + controller
  server/    the out-of-process engine (Shell, Probes, EngineState, Engine, HushServer)
  service/   monitor service, notifications, boot and package receivers
  ui/        Compose screens (Home, Apps, Settings, Diagnostics), theme, components
```

## License

Code: WTFPL v2, derived in part from Brevent (WTFPL/MIT). See [LICENSE](LICENSE)
and [NOTICE](NOTICE).
