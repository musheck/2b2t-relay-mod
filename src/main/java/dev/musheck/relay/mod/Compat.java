package dev.musheck.relay.mod;

import java.util.UUID;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;

/** Small differences between Minecraft versions. */
final class Compat {
    private Compat() {}

    /** The tab list entry for a name (case-insensitive), or null. */
    static PlayerInfo playerInfo(ClientPacketListener conn, String name) {
        if (conn == null) return null;
        for (PlayerInfo info : conn.getOnlinePlayers()) {
            if (name(info).equalsIgnoreCase(name)) return info;
        }
        return null;
    }

    static String name(PlayerInfo info) {
        //? if >=1.21.9 {
        return info.getProfile().name();
        //?} else
        /*return info.getProfile().getName();*/
    }

    static UUID id(PlayerInfo info) {
        //? if >=1.21.9 {
        return info.getProfile().id();
        //?} else
        /*return info.getProfile().getId();*/
    }
}
