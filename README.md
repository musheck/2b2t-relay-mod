# 2B2T Relay (Fabric mod)

End-to-end encrypted 2b2t whispers through a [2B2T Relay](https://github.com/musheck/2b2t-relay),
for when in-game whispers are blocked. Client-side only.

- Only active on 2b2t (by server address, a server you add, or 2b2t's tab list header when you
  play through a proxy such as ZenithProxy). Other servers and singleplayer are untouched.
- `/w`, `/msg`, `/tell`, `/whisper`, `/r` and `/l` (`/last`) keep working as usual. If the player
  is in the tab list and connected to the relay, the message goes through the relay, encrypted on
  your PC for their devices only. Otherwise it is sent in-game as normal.
- Relay messages look exactly like 2b2t whispers, with a ✉ in front (hover it for details).
- Your login is checked with Mojang the same way a server checks it. Your access token is only
  given to the game's own Mojang login library, never to the relay.

## Commands

| Command | |
|---|---|
| `/relay` or `/relay status` | connection state |
| `/relay prefer relay\|ingame` | relay first (default), or in-game first with the relay as fallback when 2b2t does not deliver |
| `/relay server <wss://...>` | use your own relay (default `wss://relay.musheck.dev/ws`) |
| `/relay addserver <address>` / `removeserver` | treat a server address (e.g. your ZenithProxy) as 2b2t |
| `/relay refresh` | reconnect to the relay |
| `/relay ignore <player>` / `unignore` / `ignorelist` | hide a player's whispers (relay and in-game) |
| `/relay trust <player>` | accept a player's new devices after checking with them |
| `/relay verify <player>` | safety number to compare with that player |
| `/relay devices [player]` | list devices and how far they are trusted |

Settings live in `config/2b2t-relay.json`; keys and pins in `config/2b2t-relay/<your uuid>/`
(keep that folder private).

## Building

```sh
./gradlew buildAndCollect      # jars in build/libs/<version>/
./gradlew :core:test           # protocol tests, incl. vectors from the Rust reference
```

`core/` is the version-independent relay client (protocol, encryption, key pinning), also used
by the ZenithProxy plugin. Minecraft versions are handled with Stonecutter: one jar per version from 1.21.4 to 26.4.1
(see `settings.gradle.kts` and `stonecutter.properties.toml`). Version differences are marked
with `//? if` comments in the source.

## License

GPL-3.0
