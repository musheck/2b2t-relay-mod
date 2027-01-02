# 2B2T Relay (Fabric mod)

End-to-end encrypted 2b2t whispers through a [2B2T Relay](https://github.com/musheck/2b2t-relay),
for when in-game whispers are blocked. Client-side only.

- Only active on 2b2t (by server address, a server you add, or 2b2t's tab list header when you
  play through a proxy such as ZenithProxy). Other servers and singleplayer are untouched.
- `/w`, `/msg`, `/tell`, `/whisper`, `/r` and `/l` (`/last`) keep working as usual. If the player
  is in the tab list and connected to the relay, the message goes through the relay, encrypted on
  your PC for their devices only. Otherwise it is sent in-game as normal.
- Relay messages look exactly like 2b2t whispers, with a ✉ in front (hover it for details).
- Messages are for players who are around. If the other player is not connected, a message waits
  for up to 15 minutes (at most 10 per sender) and is discarded after that. Anything that arrives
  more than 15 minutes after it was sent is not shown.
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
| `/relay devices [player]` | list devices: Mojang-verified or not, used or not |
| `/relay verify <player>` | safety number to compare with that player outside the relay |
| `/relay trust <player> <device>` | use one device that is not Mojang-verified |
| `/relay untrust <player>` | take that back |

## Who your messages are encrypted to

A device is only used automatically if its key is signed with that player's Mojang profile key.
The relay does not have that key, so it cannot add a device of its own to anyone's account.

Some installs cannot get a Mojang signature and show up as **NOT verified** in `/relay devices`.
Messages to and from such a device are blocked until you trust that exact device with
`/relay trust <player> <device>`. Before you do, compare `/relay verify <player>` with the other
player outside the relay (voice chat, in person): if the numbers differ, do not trust it. A
message that was blocked is not kept, so ask them to send it again afterwards.

Versions before 0.2.0 trusted an unverified device the first time they saw a player, which let a
dishonest relay operator read messages. Update, and do not use older versions. After updating,
unverified devices you used before have to be trusted again by hand.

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
