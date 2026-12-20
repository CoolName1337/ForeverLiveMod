package foreverlive.modid.client;

import foreverlive.modid.S2C.ObservabilityPayload;
import foreverlive.modid.S2C.ObservabilityRequestPayload;
import foreverlive.modid.S2C.WorkMarketPayload;
import foreverlive.modid.S2C.WorkMarketAssignPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;

/** Read-only client dashboard for live agent state, decisions, resources and journal events. */
public final class ObservabilityDashboardScreen extends Screen {
    private static final Map<String, ObservabilityPayload.AgentData> AGENTS = new LinkedHashMap<>();
    private static final ArrayDeque<ObservabilityPayload.EventData> EVENTS = new ArrayDeque<>();
    private static long cursor;
    private static String selectedActor;
    private static WorkMarketPayload market = WorkMarketPayload.empty();
    private static String selectedOfferId;
    private boolean marketView;
    private int refreshTicks;
    private int agentScroll;

    public ObservabilityDashboardScreen() {
        super(Component.literal("ForeverLive — Simulation"));
    }

    public static void accept(ObservabilityPayload payload) {
        if (payload.fullSnapshot()) {
            AGENTS.clear();
            EVENTS.clear();
            selectedActor = null;
            cursor = payload.cursor();
        }
        for (ObservabilityPayload.AgentData agent : payload.agents()) {
            AGENTS.put(agent.actorId(), agent);
            if (selectedActor == null) selectedActor = agent.actorId();
        }
        for (ObservabilityPayload.EventData event : payload.events()) {
            if ("AGENT_REMOVED".equals(event.type()) || "AGENT_DIED".equals(event.type())) {
                AGENTS.remove(event.actorId());
                if (event.actorId().equals(selectedActor)) selectedActor = null;
            }
            EVENTS.addLast(event);
            while (EVENTS.size() > 80) EVENTS.removeFirst();
        }
        if (!payload.fullSnapshot()) cursor = Math.max(cursor, payload.cursor());
        if (selectedActor == null && !AGENTS.isEmpty()) selectedActor = AGENTS.keySet().iterator().next();
    }

    public static void acceptMarket(WorkMarketPayload payload) {
        market = payload;
    }

    @Override
    protected void init() {
        refreshTicks = 0;
        if (minecraft != null && minecraft.getConnection() != null) {
            ClientPlayNetworking.send(new ObservabilityRequestPayload(true, true, 0L));
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (++refreshTicks >= 20) {
            refreshTicks = 0;
            if (minecraft != null && minecraft.getConnection() != null) {
                ClientPlayNetworking.send(new ObservabilityRequestPayload(true, false, cursor));
            }
        }
    }

    @Override
    public void onClose() {
        if (minecraft != null && minecraft.getConnection() != null) {
            ClientPlayNetworking.send(new ObservabilityRequestPayload(false, false, cursor));
        }
        super.onClose();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        if (event.button() == 0 && mouseY >= 36 && mouseY < 55) {
            marketView = mouseX >= 92;
            return true;
        }
        if (marketView && event.button() == 0 && mouseY >= 58 && mouseY < 78) {
            if (selectedActor != null && selectedOfferId != null && minecraft != null
                    && minecraft.getConnection() != null) {
                ClientPlayNetworking.send(new WorkMarketAssignPayload(selectedOfferId, selectedActor));
            }
            return true;
        }
        if (marketView && event.button() == 0 && mouseY >= 118) {
            int index = (int) ((mouseY - 118) / 40);
            var available = market.offers().stream().filter(o -> o.remainingSlots() > 0).toList();
            if (index >= 0 && index < available.size()) selectedOfferId = available.get(index).id();
            return true;
        }
        if (event.button() == 0 && mouseX < width * 0.34 && mouseY >= 61 && mouseY < height - 24) {
            int index = agentScroll + (int) ((mouseY - 61) / 22);
            if (index >= 0 && index < AGENTS.size()) {
                selectedActor = AGENTS.keySet().stream().skip(index).findFirst().orElse(selectedActor);
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseX < width * 0.34 && mouseY >= 58 && mouseY < height - 12) {
            int maxScroll = Math.max(0, AGENTS.size() - visibleRows());
            agentScroll = Math.max(0, Math.min(maxScroll, agentScroll - (int) Math.signum(scrollY) * 3));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private int visibleRows() {
        return Math.max(1, (height - 100) / 22);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        agentScroll = Math.min(agentScroll, Math.max(0, AGENTS.size() - visibleRows()));
        graphics.fill(0, 0, width, height, 0xE910141B);
        graphics.fill(0, 0, width, 34, 0xFF202A36);
        drawText(graphics, "FOREVERLIVE  /  SIMULATION OBSERVABILITY", 12, 12, 0xFFE7EDF5);
        drawText(graphics, (marketView ? "AGENTS" : "[ AGENTS ]") + "     "
                + (marketView ? "[ WORK MARKET ]" : "WORK MARKET"), 12, 40, 0xFF9EADBD);
        if (marketView) {
            renderWorkMarket(graphics);
            drawText(graphics, "Market snapshot refreshes every second  •  ESC to close",
                    12, height - 10, 0xFF7F8D9B);
            super.extractRenderState(graphics, mouseX, mouseY, partialTick);
            return;
        }
        drawText(graphics, "Loaded agents: " + AGENTS.size() + "   Event cursor: " + cursor,
                220, 40, 0xFF9EADBD);

        int leftWidth = Math.max(130, width / 3);
        graphics.fill(8, 58, leftWidth, height - 12, 0x99232D39);
        drawText(graphics, "AGENTS", 16, 48, 0xFF8FB6D8);
        int row = 0;
        int agentIndex = 0;
        for (ObservabilityPayload.AgentData agent : AGENTS.values()) {
            if (agentIndex++ < agentScroll) continue;
            if (row >= visibleRows()) break;
            int y = 64 + row * 22;
            boolean selected = agent.actorId().equals(selectedActor);
            if (selected) graphics.fill(12, y - 3, leftWidth - 4, y + 16, 0xFF344A60);
            drawText(graphics, trim(agent.name(), 20), 18, y, selected ? 0xFFFFFFFF : 0xFFD0D8E2);
            drawText(graphics, trim(agent.activeGoal(), 17), 18, y + 10, 0xFF8FA1B4);
            row++;
        }

        ObservabilityPayload.AgentData selected = AGENTS.get(selectedActor);
        int right = leftWidth + 18;
        if (selected == null) {
            drawText(graphics, "Waiting for agent data…", right, 64, 0xFFFFFFFF);
        } else {
            drawText(graphics, selected.name() + "  [" + selected.actorId() + "]", right, 60, 0xFFFFFFFF);
            drawText(graphics, "ACTIVE GOAL  " + selected.activeGoal(), right, 78, 0xFF9FC6E8);
            drawText(graphics, "NEEDS", right, 101, 0xFF8FB6D8);
            int y = 114;
            for (ObservabilityPayload.NeedData need : selected.needs()) {
                drawText(graphics, need.id() + "  " + String.format("%.1f", need.value())
                        + "  priority " + String.format("%.1f", need.priority())
                        + "  threshold " + String.format("%.1f", need.threshold()), right, y, 0xFFD5DDE6);
                y += 12;
            }
            y += 8;
            drawText(graphics, "DECISION", right, y, 0xFF8FB6D8);
            y += 14;
            var decision = selected.decision();
            if (decision == null) {
                drawText(graphics, "No decision trace recorded yet.", right, y, 0xFFB7C2CE);
            } else {
                drawText(graphics, "Preferred: " + decision.preferred() + "  →  Active: "
                        + decision.activeAfter() + "  (" + decision.outcome() + ")", right, y, 0xFFD5DDE6);
                y += 13;
                drawText(graphics, trim(decision.explanation(), 110), right, y, 0xFFB7C2CE);
                y += 16;
                for (var candidate : decision.candidates()) {
                    if (y > height - 115) break;
                    drawText(graphics, (candidate.selected() ? "▶ " : "  ")
                            + candidate.goal() + "  " + String.format("%.2f", candidate.score())
                            + "  [" + trim(candidate.scorer(), 20) + "]", right, y, 0xFFC5D0DC);
                    y += 12;
                }
            }
            y = Math.min(height - 104, Math.max(y + 8, 160));
            drawText(graphics, "INVENTORY  (revision " + selected.resourceRevision() + ")", right, y, 0xFF8FB6D8);
            y += 13;
            for (var resource : selected.resources()) {
                if (y > height - 88) break;
                drawText(graphics, resource.id() + "  ×" + resource.amount(), right, y, 0xFFD5DDE6);
                y += 12;
            }
        }

        int eventTop = height - 86;
        graphics.fill(leftWidth + 10, eventTop - 8, width - 8, height - 8, 0x99232D39);
        drawText(graphics, "RECENT EVENTS", leftWidth + 18, eventTop - 1, 0xFF8FB6D8);
        int eventY = eventTop + 13;
        var iterator = EVENTS.descendingIterator();
        int shown = 0;
        while (iterator.hasNext() && shown < 4) {
            var event = iterator.next();
            drawText(graphics, "#" + event.sequence() + "  " + event.type() + "  "
                    + trim(event.summary(), Math.max(24, (width - leftWidth) / 6)),
                    leftWidth + 18, eventY, 0xFFB7C2CE);
            eventY += 12;
            shown++;
        }
        drawText(graphics, "Read-only dashboard  •  Updates while this screen is open  •  ESC to close",
                12, height - 10, 0xFF7F8D9B);
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }

    private void renderWorkMarket(GuiGraphicsExtractor graphics) {
        drawText(graphics, "CREATE: /flwork offer <issuer UUID> <woodcut|gather_berries> <output item> <units> <reward item> <reward units> <duration ticks> <title>",
                14, 62, 0xFFB7C2CE);
        graphics.fill(12, 74, Math.min(width - 12, 330), 91, 0xFF344A60);
        drawText(graphics, "[ ASK SELECTED NPC TO CONSIDER SELECTED OFFER ]", 18, 78, 0xFFFFFFFF);
        int y = 102;
        drawText(graphics, "OPEN OFFERS  (" + market.offers().stream().filter(o -> o.remainingSlots() > 0).count() + ")",
                14, y, 0xFF8FB6D8);
        y += 16;
        for (var offer : market.offers().stream().filter(o -> o.remainingSlots() > 0).limit(8).toList()) {
            boolean selected = offer.id().equals(selectedOfferId);
            if (selected) graphics.fill(12, y - 2, Math.min(width - 12, 650), y + 34, 0xFF344A60);
            drawText(graphics, trim(offer.title(), 48) + "  [" + offer.task() + "]"
                    + "  slots " + offer.remainingSlots(), 20, y, 0xFFD5DDE6);
            y += 12;
            drawText(graphics, "Issuer " + trim(offer.issuer(), 36) + "  reward " + trim(offer.reward(), 64),
                    28, y, 0xFF9EADBD);
            y += 12;
            drawText(graphics, "Needs " + trim(offer.materials(), 48) + "  output " + trim(offer.output(), 48),
                    28, y, 0xFF9EADBD);
            y += 16;
        }
        y += 4;
        drawText(graphics, "PROJECTS  (" + market.projects().size() + ")", 14, y, 0xFF8FB6D8);
        y += 14;
        for (var project : market.projects().stream().limit(4).toList()) {
            drawText(graphics, trim(project.title(), 42) + "  [" + project.status() + "]",
                    22, y, 0xFFD5DDE6);
            y += 12;
            drawText(graphics, "Owner " + trim(project.founder(), 36) + "  "
                    + trim(project.delivered(), 56) + " / " + trim(project.target(), 56),
                    30, y, 0xFF9EADBD);
            y += 14;
        }
        int contractY = Math.max(y + 4, height - 88);
        drawText(graphics, "CONTRACTS  (" + market.contracts().size() + ")", 14, contractY, 0xFF8FB6D8);
        contractY += 14;
        for (var contract : market.contracts().stream()
                .sorted((a, b) -> Long.compare(b.acceptedAt(), a.acceptedAt())).limit(4).toList()) {
            if (contractY > height - 18) break;
            drawText(graphics, trim(contract.title(), 44) + "  [" + contract.status() + "]",
                    22, contractY, 0xFFD5DDE6);
            contractY += 12;
            drawText(graphics, "worker " + trim(contract.worker(), 34)
                    + "  issuer " + trim(contract.issuer(), 34), 30, contractY, 0xFF9EADBD);
            contractY += 13;
        }
        drawText(graphics, "Selected NPC: " + (selectedActor == null ? "none — choose in AGENTS" : selectedActor)
                + "  |  Selected offer: " + (selectedOfferId == null ? "none" : selectedOfferId),
                14, height - 10, 0xFF7F8D9B);
    }

    private void drawText(GuiGraphicsExtractor graphics, String value, int x, int y, int color) {
        graphics.text(font, value, x, y, color, true);
    }

    private static String trim(String value, int max) {
        if (value == null) return "";
        return value.length() <= max ? value : value.substring(0, Math.max(0, max - 1)) + "…";
    }
}