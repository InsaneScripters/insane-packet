package dev.insanepacket.client;

import dev.insanepacket.core.Config;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Settings and recording controls for InsanePacket. */
public final class InsanePacketScreen extends Screen {

    private final Recorder recorder;
    private final boolean inGame;

    public InsanePacketScreen(Recorder recorder, boolean inGame) {
        super(Component.literal("InsanePacket"));
        this.recorder = recorder;
        this.inGame = inGame;
    }

    @Override
    protected void init() {
        int cx = this.width / 2;
        int y = this.height / 2 - 20;
        this.addRenderableWidget(Button.builder(
                Component.literal("Auto packet logger: " + (Config.isAutoRecord() ? "ON" : "OFF")),
                b -> {
                    Config.setAutoRecord(!Config.isAutoRecord());
                    refresh();
                }).bounds(cx - 100, y, 200, 20).build());
        if (this.inGame) {
            this.addRenderableWidget(Button.builder(
                    Component.literal("Recording: " + (this.recorder.isRecording()
                            ? "ON (click to stop)" : "OFF (click to start)")),
                    b -> {
                        if (this.recorder.isRecording()) {
                            this.recorder.stop(this.minecraft, "menu");
                        } else {
                            this.recorder.start(this.minecraft);
                        }
                        refresh();
                    }).bounds(cx - 100, y + 26, 200, 20).build());
        }
        this.addRenderableWidget(Button.builder(Component.literal("Done"), b -> this.onClose())
                .bounds(cx - 100, y + (this.inGame ? 60 : 26), 200, 20).build());
    }

    private void refresh() {
        Minecraft mc = this.minecraft;
        if (mc != null) {
            this.clearWidgets();
            this.init();
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, this.width, this.height, 0x90000000);
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, this.height / 2 - 70, 0xFFFFFF);
        String status;
        if (this.inGame) {
            status = this.recorder.isRecording()
                    ? String.format("Recording ON  %s", this.recorder.currentSessionId())
                    : "Recording OFF";
        } else {
            status = "Auto packet logger is " + (Config.isAutoRecord() ? "ON" : "OFF");
        }
        graphics.drawCenteredString(this.font, status, this.width / 2, this.height / 2 - 52, 0xFFAA00);
        if (this.inGame) {
            String stats = String.format("ticks %d  packets %d  chunks %d  blocks %d  events %d",
                    this.recorder.tickIndex(), this.recorder.packets(), this.recorder.chunks(),
                    this.recorder.blocksRecorded(), this.recorder.events());
            graphics.drawCenteredString(this.font, stats, this.width / 2, this.height / 2 + 92, 0xAAAAAA);
        }
        graphics.drawCenteredString(this.font,
                "Files: .minecraft/insane-packet/   (JSONL, gzipped)",
                this.width / 2, this.height / 2 + (this.inGame ? 106 : 60), 0x888888);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) this.minecraft.setScreen(null);
    }
}
