package dev.musheck.relay.mod.mixin;

import dev.musheck.relay.mod.RelayMod;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundTabListPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Detects 2b2t behind proxies (e.g. ZenithProxy) from the tab list header 2b2t sends. */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
    // TAIL: only reached on the game thread (the network-thread call bails out early).
    @Inject(method = "handleTabListCustomisation", at = @At("TAIL"))
    private void relay2b2t$onTabList(ClientboundTabListPacket packet, CallbackInfo ci) {
        if (RelayMod.manager() != null) RelayMod.manager().onTabHeader(packet.header());
    }
}
