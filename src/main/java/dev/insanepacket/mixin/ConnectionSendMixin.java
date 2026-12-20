package dev.insanepacket.mixin;

import dev.insanepacket.client.PacketTap;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Taps every packet the client sends to the server (C2S).
 * Target: the 4-arg send(Packet, ChannelFutureListener, boolean) funnel —
 * both send(Packet) and send(Packet, listener) delegate into it
 * (intermediary: method_52906). This catches every send path exactly once.
 */
@Mixin(net.minecraft.network.Connection.class)
public abstract class ConnectionSendMixin {

    @Inject(method = "method_52906(Lnet/minecraft/class_2596;Lio/netty/channel/ChannelFutureListener;Z)V",
            at = @At("HEAD"))
    private void insanepacket$onSend(Packet<?> packet, io.netty.channel.ChannelFutureListener listener, boolean flush, CallbackInfo ci) {
        PacketTap.onSend(packet);
    }
}
