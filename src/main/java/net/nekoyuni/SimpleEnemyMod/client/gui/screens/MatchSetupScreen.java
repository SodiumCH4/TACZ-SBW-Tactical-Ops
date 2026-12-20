package net.nekoyuni.SimpleEnemyMod.client.gui.screens;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.nekoyuni.SimpleEnemyMod.client.system.ClientMatchState;

public final class MatchSetupScreen extends Screen {
    private EditBox objectiveLabel;

    public MatchSetupScreen() {
        super(Component.literal("Match Setup"));
    }

    @Override
    protected void init() {
        int left = width / 2 - 150;
        int top = height / 2 - 105;
        addRenderableWidget(action("TDM", left, top, "df mode tdm"));
        addRenderableWidget(action("Objective", left + 102, top, "df mode objective"));
        addRenderableWidget(action("Search & Destroy", left + 204, top, "df mode snd"));
        addRenderableWidget(action("Breakthrough", left, top + 22, "df mode breakthrough"));
        addRenderableWidget(action("BT setup status", left + 102, top + 22, "df breakthrough status"));

        addRenderableWidget(action("Lobby spawn", left, top + 44, "df setspawn lobby"));
        addRenderableWidget(action("Attacker spawn", left + 102, top + 44, "df setspawn attacker"));
        addRenderableWidget(action("Defender spawn", left + 204, top + 44, "df setspawn defender"));

        addRenderableWidget(action("Objective pos1", left, top + 66, "df setobjective pos1"));
        addRenderableWidget(action("Objective pos2", left + 102, top + 66, "df setobjective pos2"));
        addRenderableWidget(action("Site A", left + 204, top + 66, "df snd setsite A"));
        addRenderableWidget(action("Site B", left, top + 88, "df snd setsite B"));

        objectiveLabel = new EditBox(font, left + 102, top + 90, 100, 20,
                Component.literal("Objective label"));
        objectiveLabel.setMaxLength(32);
        objectiveLabel.setValue("A");
        addRenderableWidget(objectiveLabel);
        addRenderableWidget(Button.builder(Component.literal("Save objective"), button ->
                sendCommand("df setobjective create " + safeLabel())).bounds(left + 204, top + 88, 100, 20).build());

        addRenderableWidget(action("BT heli spawn", left, top + 110, "df breakthrough setheli"));
        addRenderableWidget(action("BT AA area", left + 102, top + 110, "df breakthrough setaa"));
        addRenderableWidget(action("BT defenders", left + 204, top + 110, "df breakthrough setdefenders"));
        addRenderableWidget(action("BT bomb site", left, top + 132, "df breakthrough setobjective"));
        addRenderableWidget(action("BT jet spawn", left + 102, top + 132, "df breakthrough jetpath setspawn"));

        addRenderableWidget(action("Join attackers", left, top + 154, "df join attacker"));
        addRenderableWidget(action("Join defenders", left + 102, top + 154, "df join defender"));
        addRenderableWidget(action("Deploy", left + 204, top + 154, "df deploy"));
        addRenderableWidget(action("Start match", left, top + 176, "df match start"));
        addRenderableWidget(action("Stop match", left + 102, top + 176, "df match stop"));
        addRenderableWidget(Button.builder(Component.literal("Close"), button -> onClose())
                .bounds(left + 204, top + 176, 100, 20).build());
    }

    private Button action(String title, int x, int y, String command) {
        return Button.builder(Component.literal(title), button -> sendCommand(command))
                .bounds(x, y, 100, 20).build();
    }

    private String safeLabel() {
        String label = objectiveLabel.getValue().trim().replaceAll("[^A-Za-z0-9_-]", "");
        return label.isEmpty() ? "A" : label;
    }

    private void sendCommand(String command) {
        if (minecraft != null && minecraft.player != null) {
            minecraft.player.connection.sendCommand(command);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        graphics.drawCenteredString(font, title, width / 2, height / 2 - 125, 0xFFFFFF);
        graphics.drawCenteredString(font, "Match state: " + ClientMatchState.modeName(),
                width / 2, height / 2 + 105, 0xB0B0B0);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
