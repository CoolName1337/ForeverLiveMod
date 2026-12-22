package foreverlive.modid.client;

import foreverlive.modid.entities.NpcEntity;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Lightweight player-facing conversation window for an NPC. */
public final class NpcDialogueScreen extends Screen {
    private final NpcEntity npc;
    private String reply = "Привет. О чём поговорим?";
    private int choiceTop;

    public NpcDialogueScreen(NpcEntity npc) {
        super(Component.literal("Разговор с " + npc.getNpcName()));
        this.npc = npc;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0x99000000);
        int panelWidth = Math.min(390, width - 32);
        int left = (width - panelWidth) / 2;
        int top = Math.max(42, height / 2 - 105);
        g.fill(left, top, left + panelWidth, top + 210, 0xFF202A36);
        g.fill(left, top, left + panelWidth, top + 30, 0xFF344A60);
        g.text(font, "РАЗГОВОР", left + 12, top + 11, 0xFFFFFFFF, true);
        g.text(font, npc.getNpcName(), left + 14, top + 48, 0xFF9FC6E8, true);
        g.text(font, reply, left + 14, top + 72, 0xFFE7EDF5, true);
        g.text(font, "Как ты себя чувствуешь?", left + 14, top + 105, 0xFF8FB6D8, true);
        g.text(font, "Голод: " + Math.round(npc.getNeedValue(foreverlive.modid.npc.components.proccessing.NeedType.HUNGER))
                + "  Жажда: " + Math.round(npc.getNeedValue(foreverlive.modid.npc.components.proccessing.NeedType.THIRST)),
                left + 14, top + 122, 0xFFD5DDE6, true);
        choiceTop = top + 145;
        button(g, left + 12, choiceTop, panelWidth - 24, "Расскажи о себе");
        button(g, left + 12, choiceTop + 23, panelWidth - 24, "Есть ли у тебя просьба?");
        button(g, left + 12, choiceTop + 46, panelWidth - 24, "До встречи");
        super.extractRenderState(g, mouseX, mouseY, partialTick);
    }

    private void button(GuiGraphicsExtractor g, int x, int y, int w, String text) {
        g.fill(x, y, x + w, y + 20, 0xFF344A60);
        g.text(font, text, x + 8, y + 6, 0xFFFFFFFF, true);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        if (event.button() != 0) return super.mouseClicked(event, doubleClick);
        int panelWidth = Math.min(390, width - 32);
        int left = (width - panelWidth) / 2;
        int x = (int) event.x();
        int y = (int) event.y();
        if (x < left + 12 || x > left + panelWidth - 12) return super.mouseClicked(event, doubleClick);
        if (y >= choiceTop && y < choiceTop + 20) {
            reply = npc.getNpcName() + ": Я живу здесь и стараюсь справляться со своими делами.";
            return true;
        }
        if (y >= choiceTop + 23 && y < choiceTop + 43) {
            reply = npc.getNpcName() + ": Если мне понадобится еда или вода, я постараюсь попросить помощи.";
            return true;
        }
        if (y >= choiceTop + 46 && y < choiceTop + 66) {
            onClose();
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
