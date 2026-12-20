package dev.insanepacket.mixin;

import dev.insanepacket.client.PacketReceiveTap;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Taps every packet the client receives from the server (S2C).
 * Target: Connection#channelRead0(ChannelHandlerContext, Packet) — the single
 * funnel all inbound packets pass through (intermediary: method_10770).
 * Named-string targets do not remap at runtime in production; the intermediary
 * name is what the runtime class actually carries.
 */
@Mixin(net.minecraft.network.Connection.class)
public abstract class ConnectionReceiveMixin {

    @Inject(method = "method_10770(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/class_2596;)V",
            at = @At("HEAD"))
    private void insanepacket$onReceive(ChannelHandlerContext context, Packet<?> packet, CallbackInfo ci) {
        PacketReceiveTap.onReceive(packet);
    }
}
