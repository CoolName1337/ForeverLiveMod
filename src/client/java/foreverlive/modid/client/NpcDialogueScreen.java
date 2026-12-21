package foreverlive.modid.client;

import foreverlive.modid.entities.NpcEntity;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import foreverlive.modid.S2C.NpcDialogueRequestPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import java.util.UUID;

/** Lightweight player-facing conversation window for an NPC. */
public final class NpcDialogueScreen extends Screen {
    private final NpcEntity npc;
    private String reply = "Привет. О чём поговорим?";
    private int choiceTop;
    private String input = "";
    private String status = "Введите сообщение и нажмите Enter";
    private final String conversationId = UUID.randomUUID().toString();
    private static NpcDialogueScreen active;

    public NpcDialogueScreen(NpcEntity npc) {
        super(Component.literal("Разговор с " + npc.getNpcName()));
        this.npc = npc;
        active = this;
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
        g.text(font, status, left + 14, top + 94, 0xFFB5C4D4, false);
        g.fill(left + 12, top + 116, left + panelWidth - 12, top + 139, 0xFF111820);
        g.text(font, input.isEmpty() ? "Скажи что-нибудь..." : input, left + 18, top + 124, 0xFFFFFFFF, false);
        g.text(font, "Как ты себя чувствуешь?", left + 14, top + 105, 0xFF8FB6D8, true);
        g.text(font, "Голод: " + Math.round(npc.getNeedValue(foreverlive.modid.npc.components.proccessing.NeedType.HUNGER))
                + "  Жажда: " + Math.round(npc.getNeedValue(foreverlive.modid.npc.components.proccessing.NeedType.THIRST)),
                left + 14, top + 122, 0xFFD5DDE6, true);
        choiceTop = top + 145;
        button(g, left + 12, choiceTop, panelWidth - 24, "Отправить сообщение (Enter)");
        button(g, left + 12, choiceTop + 23, panelWidth - 24, "Расскажи о себе");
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
            sendMessage();
            return true;
        }
        if (y >= choiceTop + 23 && y < choiceTop + 43) {
            input = "Расскажи о себе";
            sendMessage();
            return true;
        }
        if (y >= choiceTop + 46 && y < choiceTop + 66) {
            onClose();
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    private void sendMessage() {
        if (input.isBlank()) return;
        status = "Отправляю...";
        ClientPlayNetworking.send(new NpcDialogueRequestPayload(npc.getId(), input, conversationId));
        input = "";
    }

    public static void accept(foreverlive.modid.S2C.NpcDialogueResponsePayload payload) {
        if (active == null || active.npc.getId() != payload.entityId()) return;
        active.reply = payload.speech();
        active.status = payload.success() ? "Ответ NPC" : "Ошибка соединения";
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == 257 || keyCode == 335) { sendMessage(); return true; }
        if (keyCode == 259 && !input.isEmpty()) { input = input.substring(0, input.length() - 1); return true; }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (!Character.isISOControl(codePoint) && input.length() < 1800) {
            input += codePoint;
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public void onClose() {
        if (active == this) active = null;
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
