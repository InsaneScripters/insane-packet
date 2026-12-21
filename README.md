<p align="center">
  <img src="src/main/resources/assets/insanepacket/icon.png" width="160" alt="InsanePacket logo">
</p>
<h1 align="center"><u><b>InsanePacket</b></u></h1>
<p align="center">
  Client-side packet recorder for Minecraft (Fabric).
</p>

InsanePacket records the network traffic between your client and a server, along with per-tick player state and loaded chunk data. Each session is written to a compressed JSON Lines file that can be inspected, diffed, or processed with standard tools.

Recording can start automatically when you join a server, or be controlled manually from an in-game menu. Both modes are part of the same mod; there is no separate build for each.

## <u><b>Features</b></u>

- Records every incoming (S2C) and outgoing (C2S) packet with sequence number, timestamp, tick index, and decoded fields
- Captures full block data for every loaded chunk
- Logs per-tick player state: position, look direction, velocity, inputs, held item, and digging state
- Records gameplay events such as block breaking, item/block use, slot changes, teleports, and dimension changes
- Includes deep item data (enchantments, damage, custom names) for inventory and equipment packets, plus entity attributes and teleport details
- Auto-recording on server join, toggleable from the title screen
- Manual start/stop from an in-game menu at any time
- Output is gzipped JSON Lines, readable by any JSON parser after decompression

## <u><b>Supported versions</b></u>

InsanePacket is released for Minecraft 1.16.x through 26.x on Fabric. Each release jar covers one version group below - download the jar that matches your Minecraft version. A jar built for one group will not load on another.

| Minecraft | Loader | Java |
|---|---|---|
| 1.16 - 1.16.5 | Fabric | 8 |
| 1.17 - 1.17.1 | Fabric | 16 |
| 1.18 - 1.18.2 | Fabric | 17 |
| 1.19 - 1.19.2 | Fabric | 17 |
| 1.19.3 - 1.19.4 | Fabric | 17 |
| 1.20 - 1.20.1 | Fabric | 17 |
| 1.20.2 - 1.20.4 | Fabric | 17 |
| 1.20.5 - 1.20.6 | Fabric | 21 |
| 1.21 - 1.21.1 | Fabric | 21 |
| 1.21.2 - 1.21.3 | Fabric | 21 |
| 1.21.4 | Fabric | 21 |
| 1.21.5 - 1.21.8 | Fabric | 21 |
| 1.21.9 - 1.21.10 | Fabric | 21 |
| 1.21.11 | Fabric | 21 |
| 26.1 - 26.1.2 | Fabric | 25 |
| 26.2 | Fabric | 25 |
| 26.3 | Fabric | 25 |
| 26.4 - 26.4.1 | Fabric | 25 |

Every build also requires Fabric API for the same Minecraft version. InsanePacket is a client-side mod; it does not need to be installed on the server.

## <u><b>Installation</b></u>

1. Install Fabric Loader for your Minecraft version.
2. Download Fabric API for the same version and place it in your `.minecraft/mods/` folder.
3. Download the InsanePacket jar for your Minecraft version from Modrinth or the GitHub releases page, and place it in the same folder.
4. Launch the game. On the title screen, click InsanePacket (top-right) to open the settings and choose whether auto-recording is on or off.

## <u><b>Usage</b></u>

| Where | Action |
|---|---|
| Title screen | Click InsanePacket (top-right) to open settings |
| Title screen settings | Toggle Auto packet logger, then click Done |
| In-game | Press I to open the menu |
| In-game menu | Toggle Auto packet logger or Recording, then click Done |

## <u><b>Recording modes</b></u>

- Auto packet logger ON - recording starts automatically when you join a server and stops when you disconnect.
- Auto packet logger OFF - nothing is recorded until you turn Recording on from the in-game menu.
- The recording toggle always shows its current state: `Recording: ON (click to stop)` or `Recording: OFF (click to start)`.

## <u><b>Output format</b></u>

Each session is saved as a gzipped JSON Lines file (`.jsonl.gz`), one JSON object per line:

| Record type | Contents |
|---|---|
| `chunk` | Full block data of a loaded chunk |
| `tick` | Per-tick player state: position, look, velocity, inputs, held item, digging |
| `c2s` | Outgoing packet: sequence, timestamp, tick index, decoded fields |
| `s2c` | Incoming packet: sequence, timestamp, tick index, decoded fields |
| `event` | Break start/stop/abort, block removed, use item/block, slot change, teleport, dimension change |
| `footer` | Session duration and totals |

## <u><b>File locations</b></u>

| File | Path |
|---|---|
| Session recording | `.minecraft/insane-packet/<server>_<date-time>.jsonl.gz` |
| Session index | `.minecraft/insane-packet/index.json` |
| Configuration | `.minecraft/config/insanepacket.json` |

While a recording is in progress, the session file carries a `.part` suffix (`.jsonl.gz.part`). The suffix is removed when the session ends cleanly.

## <u><b>Privacy</b></u>

Recordings contain detailed information about the servers you play on, including chunk data, entity data, and packet contents. Review a recording before sharing it publicly, and do not share recordings from servers whose rules prohibit this kind of capture.

## <u><b>Building from source</b></u>

Requires the JDK matching the target Minecraft version (see the table above). The active version is set in `stonecutter.gradle.kts`.

```bash
git clone https://github.com/InsaneScripters/insane-packet.git
cd insane-packet
./gradlew build
```

The built jar is written to the `build/libs/` directory of the active version project.

## <u><b>License</b></u>

InsanePacket is released under the MIT License.
