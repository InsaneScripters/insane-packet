package dev.insanepacket.client;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/** Small "REC" overlay while a session is running. */
public final class RecorderHud implements HudElement {

    private final Recorder recorder;

    public RecorderHud(Recorder recorder) {
        this.recorder = recorder;
    }

    @Override
    public void render(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !recorder.isRecording()) return;
        long secs = recorder.sessionMillis() / 1000L;
        String line = String.format("REC %d:%02d  ticks=%d  packets=%d  chunks=%d",
                secs / 60, secs % 60, recorder.tickIndex(), recorder.packets(), recorder.chunks());
        graphics.drawString(mc.font, line, 6, 6, 0xFFFF5555, true);
    }
}
