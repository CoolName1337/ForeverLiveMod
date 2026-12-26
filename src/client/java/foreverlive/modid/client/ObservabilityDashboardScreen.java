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

import java.util.LinkedHashMap;
import java.util.Map;

/** Developer Job Board console. NPC and project inspection are contextual views over shared domain data. */
public final class ObservabilityDashboardScreen extends Screen {
    private enum View { BOARD, NPC, PROJECT, CREATE, EVENTS }
    private static final Map<String, ObservabilityPayload.AgentData> AGENTS = new LinkedHashMap<>();
    private static final Map<Long, ObservabilityPayload.EventData> EVENTS = new LinkedHashMap<>();
    private static WorkMarketPayload market = WorkMarketPayload.empty();
    private static long cursor;
    private static String selectedActor;
    private static String selectedProjectId;
    private static String selectedOfferId;
    private View view = View.BOARD;
    private int refreshTicks;
    private int agentScroll;
    private int projectScroll;
    private int offerScroll;
    private int eventScroll;
    private int createTemplate;
    private int createAmountIndex = 1;
    private int createRewardIndex = 0;
    private int createRewardAmountIndex = 1;
    private static final long[] PROJECT_AMOUNTS = {16L, 32L, 64L, 128L};
    private static final String[] REWARD_ITEMS = {"minecraft:emerald", "minecraft:bread", "minecraft:apple", "minecraft:oak_log"};
    private static final long[] REWARD_AMOUNTS = {1L, 2L, 4L};

    public ObservabilityDashboardScreen() {
        this(null);
    }

    /** Opens directly on an NPC profile when invoked by interacting with an NPC in-world. */
    public ObservabilityDashboardScreen(String initialActorId) {
        super(Component.literal("ForeverLive — Job Board"));
        if (initialActorId != null) {
            selectedActor = initialActorId;
            view = View.NPC;
        } else {
            view = View.BOARD;
        }
    }

    public static void accept(ObservabilityPayload payload) {
        if (payload.fullSnapshot()) {
            AGENTS.clear();
            EVENTS.clear();
            cursor = payload.cursor();
        }
        for (ObservabilityPayload.AgentData agent : payload.agents()) AGENTS.put(agent.actorId(), agent);
        for (ObservabilityPayload.EventData event : payload.events()) {
            EVENTS.putIfAbsent(event.sequence(), event);
            while (EVENTS.size() > 128) EVENTS.remove(EVENTS.keySet().iterator().next());
            if ("AGENT_REMOVED".equals(event.type()) || "AGENT_DIED".equals(event.type())) {
                AGENTS.remove(event.actorId());
                if (event.actorId().equals(selectedActor)) {
                    selectedActor = null;
                }
            }
        }
        if (!payload.fullSnapshot()) cursor = Math.max(cursor, payload.cursor());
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
        if (event.button() != 0) return super.mouseClicked(event, doubleClick);
        int x = (int) event.x();
        int y = (int) event.y();
        if (y >= 36 && y < 56) {
            if (x < 90) view = View.BOARD;
            else if (x < 180) view = View.NPC;
            else if (x < 270) view = View.PROJECT;
            else view = View.EVENTS;
            return true;
        }
        if (y >= height - 24 && x < 90) {
            view = View.BOARD;
            return true;
        }

        if (view == View.BOARD) {
            int left = Math.max(150, width / 3);
            if (x >= left && y >= height - 62 && y < height - 28) {
                if (selectedActor == null && !AGENTS.isEmpty()) selectedActor = AGENTS.keySet().iterator().next();
                view = View.CREATE;
                return true;
            }
            if (x < left && y >= 66 && y < height - 30) {
                int index = agentScroll + (y - 66) / 26;
                if (index >= 0 && index < AGENTS.size()) {
                    selectedActor = AGENTS.keySet().stream().skip(index).findFirst().orElse(null);
                    view = View.NPC;
                    return true;
                }
            }
            if (x >= left && y >= 66 && y < height - 30) {
                int projectStart = 70;
                int projectRows = Math.max(1, (height - 190) / 30);
                int projectEnd = projectStart + projectRows * 30;
                if (y < projectEnd) {
                    int index = projectScroll + Math.max(0, (y - projectStart) / 30);
                    if (index < market.projects().size()) {
                        selectedProjectId = market.projects().get(index).id();
                        view = View.PROJECT;
                        return true;
                    }
                }
                int offerStart = projectEnd + 18;
                int index = offerScroll + Math.max(0, (y - offerStart) / 38);
                var offers = market.offers().stream().filter(o -> o.remainingSlots() > 0).toList();
                if (y >= offerStart && index < offers.size()) {
                    selectedOfferId = offers.get(index).id();
                    return true;
                }
            }
            if (y >= height - 42 && y < height - 18 && selectedActor != null && selectedOfferId != null) {
                askSelectedNpc();
                return true;
            }
        } else if (view == View.NPC) {
            if (y >= 64 && y < 84 && x < 100) {
                view = View.BOARD;
                return true;
            }
            if (y >= 100 && selectedActor != null) {
                int left = Math.max(150, width / 3);
                if (x < left) {
                    int index = agentScroll + (y - 100) / 24;
                    if (index >= 0 && index < AGENTS.size()) {
                        selectedActor = AGENTS.keySet().stream().skip(index).findFirst().orElse(selectedActor);
                        return true;
                    }
                }
            }
        } else if (view == View.CREATE) {
            if (y >= 64 && y < 84) { view = View.BOARD; return true; }
            if (y >= 142 && y < 168 && !AGENTS.isEmpty()) {
                var ids = AGENTS.keySet().stream().toList();
                int current = Math.max(0, ids.indexOf(selectedActor));
                selectedActor = ids.get((current + 1) % ids.size());
                return true;
            }
            if (y >= 190 && y < 234) { createTemplate = (createTemplate + 1) % 2; return true; }
            if (y >= 254 && y < 282) { createAmountIndex = (createAmountIndex + 1) % PROJECT_AMOUNTS.length; return true; }
            if (y >= 300 && y < 330) { createRewardIndex = (createRewardIndex + 1) % REWARD_ITEMS.length; return true; }
            if (y >= 330 && y < 374) { createRewardAmountIndex = (createRewardAmountIndex + 1) % REWARD_AMOUNTS.length; return true; }
            if (y >= height - 62 && y < height - 28) { createProject(); return true; }
        } else if (view == View.PROJECT) {
            if (y >= 64 && y < 84) {
                view = View.BOARD;
                return true;
            }
            int actionY = height - 54;
            if (y >= actionY && selectedActor != null && selectedOfferId != null) {
                askSelectedNpc();
                return true;
            }
            if (y >= 110) {
                int index = (y - 110) / 34;
                var linked = market.offers().stream()
                        .filter(o -> selectedProjectId != null && selectedProjectId.equals(o.projectId())
                                && o.remainingSlots() > 0).toList();
                if (index >= 0 && index < linked.size()) selectedOfferId = linked.get(index).id();
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    private void createProject() {
        if (minecraft == null || minecraft.getConnection() == null || selectedActor == null) return;
        String reward = REWARD_ITEMS[createRewardIndex];
        long rewardAmount = REWARD_AMOUNTS[createRewardAmountIndex];
        ClientPlayNetworking.send(new foreverlive.modid.S2C.WorkProjectCreatePayload(
                selectedActor, createTemplate, PROJECT_AMOUNTS[createAmountIndex], reward, rewardAmount));
        view = View.BOARD;
    }

    private void askSelectedNpc() {
        if (minecraft != null && minecraft.getConnection() != null
                && selectedActor != null && selectedOfferId != null) {
            ClientPlayNetworking.send(new WorkMarketAssignPayload(selectedOfferId, selectedActor));
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int delta = (int) Math.signum(scrollY) * 3;
        if (view == View.EVENTS) {
            eventScroll = clamp(eventScroll - delta, 0, Math.max(0, EVENTS.size() - Math.max(1, (height - 130) / 42)));
            return true;
        }
        if (view == View.BOARD && mouseX < width / 3.0) {
            agentScroll = clamp(agentScroll - delta, 0, Math.max(0, AGENTS.size() - visibleAgentRows()));
            return true;
        }
        if (view == View.BOARD && mouseX >= width / 3.0) {
            projectScroll = clamp(projectScroll - delta, 0, Math.max(0, market.projects().size() - 1));
            offerScroll = clamp(offerScroll - delta, 0,
                    Math.max(0, (int) market.offers().stream().filter(o -> o.remainingSlots() > 0).count() - 1));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private int visibleAgentRows() { return Math.max(1, (height - 110) / 26); }
    private static int clamp(int value, int min, int max) { return Math.max(min, Math.min(max, value)); }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0xE910141B);
        g.fill(0, 0, width, 34, 0xFF202A36);
        draw(g, "FOREVERLIVE  /  JOB BOARD & DEVELOPER CONSOLE", 12, 12, 0xFFE7EDF5);
        draw(g, (view == View.BOARD ? "[ JOB BOARD ]" : "JOB BOARD") + "     "
                + (view == View.NPC ? "[ NPC PROFILE ]" : "NPCs") + "     "
                + (view == View.PROJECT ? "[ PROJECT INSPECTOR ]" : "PROJECTS") + "     "
                + (view == View.EVENTS ? "[ EVENT JOURNAL ]" : "EVENTS"), 12, 42, 0xFF9EADBD);
        switch (view) {
            case BOARD -> renderBoard(g);
            case NPC -> renderNpc(g);
            case PROJECT -> renderProject(g);
            case CREATE -> renderCreate(g);
            case EVENTS -> renderEvents(g);
        }
        draw(g, "Developer tools only • NPCs retain autonomous decisions • Updates every second • ESC closes",
                12, height - 10, 0xFF7F8D9B);
        super.extractRenderState(g, mouseX, mouseY, partialTick);
    }

    private void renderBoard(GuiGraphicsExtractor g) {
        int left = Math.max(150, width / 3);
        g.fill(8, 62, left, height - 28, 0x99232D39);
        draw(g, "ALL LOADED NPCs  (" + AGENTS.size() + ")", 16, 68, 0xFF8FB6D8);
        int row = 0, index = 0;
        for (var agent : AGENTS.values()) {
            if (index++ < agentScroll) continue;
            if (row >= visibleAgentRows()) break;
            int y = 88 + row * 26;
            draw(g, trim(agent.name(), 24), 18, y, 0xFFD5DDE6);
            draw(g, "Goal: " + trim(agent.activeGoal(), 14) + "  I:" + agent.planning().activeIntents()
                    + " P:" + agent.planning().activePlans(), 18, y + 11, 0xFF91A4B8);
            row++;
        }
        int right = left + 18;
        draw(g, "WORK PROJECTS  (" + market.projects().size() + ")", right, 68, 0xFF8FB6D8);
        int projectRows = Math.max(1, (height - 190) / 30);
        int shown = 0;
        for (int i = projectScroll; i < market.projects().size() && shown < projectRows; i++, shown++) {
            var p = market.projects().get(i);
            int y = 88 + shown * 30;
            draw(g, trim(p.title(), 48) + "  [" + p.status() + "]", right + 6, y, 0xFFD5DDE6);
            draw(g, "Founder " + trim(p.founder(), 30) + "  " + trim(p.delivered(), 40)
                    + " / " + trim(p.target(), 40), right + 14, y + 12, 0xFF9EADBD);
        }
        int offerY = 100 + projectRows * 30;
        draw(g, "OPEN WORK OFFERS  (" + market.offers().stream().filter(o -> o.remainingSlots() > 0).count() + ")",
                right, offerY, 0xFF8FB6D8);
        offerY += 16;
        var offers = market.offers().stream().filter(o -> o.remainingSlots() > 0).toList();
        for (int i = offerScroll, n = 0; i < offers.size() && n < 4; i++, n++) {
            var offer = offers.get(i);
            if (offer.id().equals(selectedOfferId)) g.fill(right, offerY - 2, width - 12, offerY + 32, 0xFF344A60);
            draw(g, trim(offer.title(), 48) + "  [" + offer.task() + "] slots " + offer.remainingSlots(),
                    right + 6, offerY, 0xFFD5DDE6);
            draw(g, "Reward " + trim(offer.reward(), 64) + "  •  Project " + trim(offer.projectId(), 30),
                    right + 14, offerY + 13, 0xFF9EADBD);
            offerY += 38;
        }
        draw(g, "Selected NPC: " + (selectedActor == null ? "none" : selectedActor)
                + "   Selected offer: " + (selectedOfferId == null ? "none" : selectedOfferId)
                + "   [click bottom bar to ask NPC to consider]", 12, height - 28, 0xFFB7C2CE);
        g.fill(right, height - 62, width - 12, height - 28, 0xFF344A60);
        draw(g, "+ CREATE PROJECT — OPEN GUIDED WIZARD", right + 8, height - 49, 0xFFFFFFFF);
    }

    private void renderNpc(GuiGraphicsExtractor g) {
        draw(g, "< BACK TO JOB BOARD", 14, 68, 0xFF8FB6D8);
        var a = AGENTS.get(selectedActor);
        if (a == null) {
            draw(g, "NPC data unavailable. Select a loaded NPC from the Job Board.", 18, 104, 0xFFFFFFFF);
            return;
        }
        int left = Math.max(190, width / 3);
        g.fill(10, 92, left, height - 28, 0x99232D39);
        draw(g, a.name() + "  /  " + a.actorId(), 18, 98, 0xFFFFFFFF);
        draw(g, "CURRENT GOAL: " + a.activeGoal(), 18, 120, 0xFF9FC6E8);
        draw(g, "OBSERVED AT TICK " + a.observedAt(), 18, 138, 0xFF9EADBD);
        var planning = a.planning();
        draw(g, "PLANNING", 18, 158, 0xFF8FB6D8);
        draw(g, "Intents " + planning.activeIntents() + "  Objectives " + planning.activeObjectives(),
                22, 174, 0xFFD5DDE6);
        draw(g, "Plans " + planning.activePlans() + "  Ready steps " + planning.readySteps()
                + "  Running " + planning.inProgressSteps(), 22, 188, 0xFFD5DDE6);
        draw(g, "Evaluated " + planning.evaluatedPlans() + "  Feasible " + planning.feasiblePlans(),
                22, 202, 0xFF9EADBD);
        draw(g, "NEEDS", 18, 226, 0xFF8FB6D8);
        int y = 242;
        for (var n : a.needs()) {
            draw(g, n.id() + "  value " + fmt(n.value()) + "  priority " + fmt(n.priority())
                    + "  threshold " + fmt(n.threshold()), 22, y, 0xFFD5DDE6);
            y += 14;
        }
        int right = left + 18;
        draw(g, "DECISION TRACE", right, 98, 0xFF8FB6D8);
        y = 114;
        var d = a.decision();
        if (d == null) draw(g, "No decision trace recorded yet.", right, y, 0xFFB7C2CE);
        else {
            draw(g, "Incumbent " + d.incumbent() + " → preferred " + d.preferred()
                    + " → active " + d.activeAfter() + " [" + d.outcome() + "]", right, y, 0xFFD5DDE6);
            y += 14;
            draw(g, trim(d.explanation(), Math.max(30, (width - right) / 6)), right, y, 0xFFB7C2CE);
            y += 20;
            for (var candidate : d.candidates()) {
                if (y > height - 116) break;
                draw(g, (candidate.selected() ? "▶ " : "  ") + candidate.goal() + "  "
                        + fmt(candidate.score()) + " [" + candidate.scorer() + "]", right, y, 0xFFC5D0DC);
                y += 13;
            }
        }
        y = Math.max(y + 12, height / 2);
        draw(g, "INVENTORY  (revision " + a.resourceRevision() + ")", right, y, 0xFF8FB6D8);
        y += 16;
        for (var resource : a.resources()) {
            if (y > height - 42) break;
            draw(g, resource.id() + "  ×" + resource.amount(), right, y, 0xFFD5DDE6);
            y += 13;
        }
        draw(g, "Select another NPC from the NPCs tab above.", 18, height - 28, 0xFF8FA1B4);
    }

    private void renderEvents(GuiGraphicsExtractor g) {
        draw(g, "< BACK TO JOB BOARD", 14, 68, 0xFF8FB6D8);
        draw(g, "SIMULATION EVENT JOURNAL  (" + EVENTS.size() + " retained events)", 18, 98, 0xFFFFFFFF);
        draw(g, "Events are server-authored, ordered by sequence, and bounded to the latest 128 entries on this client.",
                18, 116, 0xFF9EADBD);
        int rows = Math.max(1, (height - 150) / 42);
        var events = EVENTS.values().stream()
                .sorted((a, b) -> Long.compare(b.sequence(), a.sequence()))
                .toList();
        int shown = 0;
        for (int i = eventScroll; i < events.size() && shown < rows; i++, shown++) {
            var event = events.get(i);
            int y = 144 + shown * 42;
            if (shown % 2 == 0) g.fill(12, y - 4, width - 12, y + 34, 0x66232D39);
            draw(g, "#" + event.sequence() + "  tick " + event.gameTime() + "  "
                    + event.type() + "  actor " + trim(event.actorId(), 30),
                    20, y, 0xFF9FC6E8);
            draw(g, trim(event.subject() + " — " + event.summary(), Math.max(36, (width - 48) / 6)),
                    28, y + 16, 0xFFD5DDE6);
        }
        if (events.isEmpty()) {
            draw(g, "No simulation events have been received yet.", 24, 154, 0xFFB7C2CE);
        }
        draw(g, "Scroll to inspect older events. The client retains at most 128 entries.",
                18, height - 28, 0xFF8FA1B4);
    }

    private void renderCreate(GuiGraphicsExtractor g) {
        draw(g, "< НАЗАД К ДОСКЕ РАБОТ", 14, 68, 0xFF8FB6D8);
        draw(g, "СОЗДАНИЕ ПРОЕКТА ОБЩИНЫ", 18, 98, 0xFFFFFFFF);
        draw(g, "Проект — общая цель. NPC сами решают, брать ли опубликованную работу.", 18, 116, 0xFFB7C2CE);
        draw(g, "ОСНОВАТЕЛЬ / ЗАКАЗЧИК  (нажми, чтобы сменить)", 18, 146, 0xFF8FB6D8);
        var founder = AGENTS.get(selectedActor);
        draw(g, founder == null ? "Нет загруженных NPC" : founder.name() + "  •  " + founder.actorId(),
                30, 162, 0xFFD5DDE6);
        draw(g, "ШАБЛОН ПРОЕКТА  (нажми, чтобы сменить)", 18, 194, 0xFF8FB6D8);
        if (createTemplate == 0) {
            draw(g, "ЗАПАС ДРЕВЕСИНЫ — собрать дубовые брёвна для будущего строительства.", 30, 210, 0xFFD5DDE6);
            draw(g, "Работа NPC: рубка деревьев. Результат: minecraft:oak_log.", 30, 226, 0xFF9EADBD);
        } else {
            draw(g, "ЗАПАС ЕДЫ — собрать сладкие ягоды для общих продовольственных запасов.", 30, 210, 0xFFD5DDE6);
            draw(g, "Работа NPC: сбор ягод. Результат: minecraft:sweet_berries.", 30, 226, 0xFF9EADBD);
        }
        draw(g, "ЦЕЛЕВОЕ КОЛИЧЕСТВО  (нажми, чтобы сменить)", 18, 258, 0xFF8FB6D8);
        draw(g, PROJECT_AMOUNTS[createAmountIndex] + " шт.", 30, 274, 0xFFD5DDE6);
        draw(g, "ОПЛАТА РАБОТНИКУ  (нажми, чтобы сменить предмет)", 18, 306, 0xFF8FB6D8);
        draw(g, REWARD_ITEMS[createRewardIndex], 30, 322, 0xFFD5DDE6);
        draw(g, "РАЗМЕР ОПЛАТЫ ЗА КОНТРАКТ  (нажми, чтобы сменить)", 18, 340, 0xFF8FB6D8);
        draw(g, REWARD_AMOUNTS[createRewardAmountIndex] + " шт.", 30, 356, 0xFFD5DDE6);
        draw(g, "Основатель должен иметь выбранную оплату в инвентаре. Если средств не хватит,",
                18, 386, 0xFF9EADBD);
        draw(g, "проект всё равно создастся, но предложение работы не появится. NPC решают сами.",
                18, 400, 0xFF9EADBD);
        g.fill(18, height - 62, width - 18, height - 28, 0xFF2E604C);
        draw(g, "СОЗДАТЬ ПРОЕКТ И ОПУБЛИКОВАТЬ ОПЛАЧЕННУЮ РАБОТУ", 30, height - 49, 0xFFFFFFFF);
    }

    private void renderProject(GuiGraphicsExtractor g) {
        draw(g, "< BACK TO JOB BOARD", 14, 68, 0xFF8FB6D8);
        var p = market.projects().stream().filter(project -> project.id().equals(selectedProjectId))
                .findFirst().orElse(null);
        if (p == null) {
            draw(g, "Project data unavailable. Select a project from the Job Board.", 18, 104, 0xFFFFFFFF);
            return;
        }
        draw(g, p.title() + "  [" + p.status() + "]", 18, 98, 0xFFFFFFFF);
        draw(g, "ID " + p.id() + "   Founder " + p.founder() + "   Created " + p.createdAt()
                + "   Finished " + p.finishedAt(), 18, 116, 0xFF9EADBD);
        draw(g, p.description(), 18, 134, 0xFFB7C2CE);
        draw(g, "TARGET: " + p.target(), 18, 158, 0xFF8FB6D8);
        draw(g, "DELIVERED: " + p.delivered(), 18, 174, 0xFF8FB6D8);
        int y = 202;
        draw(g, "PARTICIPANTS / CONTRIBUTIONS", 18, y, 0xFF8FB6D8);
        y += 16;
        if (p.contributors().isEmpty()) draw(g, "No verified contributions yet.", 24, y, 0xFFB7C2CE);
        for (var contribution : p.contributors()) {
            if (y > height - 100) break;
            draw(g, contribution.actorId() + "  →  " + contribution.goods(), 24, y, 0xFFD5DDE6);
            y += 14;
        }
        int right = width / 2;
        draw(g, "LINKED OFFERS", right, 98, 0xFF8FB6D8);
        y = 116;
        var linked = market.offers().stream().filter(o -> p.id().equals(o.projectId())).toList();
        for (var offer : linked) {
            if (y > height - 100) break;
            if (offer.id().equals(selectedOfferId)) g.fill(right - 4, y - 2, width - 12, y + 28, 0xFF344A60);
            draw(g, trim(offer.title(), 42) + "  slots " + offer.remainingSlots(), right, y, 0xFFD5DDE6);
            y += 13;
            draw(g, "Materials " + trim(offer.materials(), 48) + "  reward " + trim(offer.reward(), 48),
                    right + 8, y, 0xFF9EADBD);
            y += 20;
        }
        y += 8;
        draw(g, "CONTRACTS", right, y, 0xFF8FB6D8);
        y += 16;
        for (var contract : market.contracts()) {
            boolean belongs = linked.stream().anyMatch(o -> o.id().equals(contract.offerId()));
            if (!belongs || y > height - 72) continue;
            draw(g, contract.title() + "  [" + contract.status() + "]", right, y, 0xFFD5DDE6);
            y += 13;
            draw(g, "worker " + contract.worker() + "  issuer " + contract.issuer()
                    + "  " + trim(contract.outcome(), 40), right + 8, y, 0xFF9EADBD);
            y += 18;
        }
        draw(g, "Selected NPC: " + (selectedActor == null ? "none" : selectedActor)
                + "  |  Selected offer: " + (selectedOfferId == null ? "none" : selectedOfferId)
                + "  [ ASK NPC TO CONSIDER ]", 18, height - 42, 0xFFB7C2CE);
    }

    private void draw(GuiGraphicsExtractor g, String text, int x, int y, int color) {
        g.text(font, text, x, y, color, true);
    }
    private static String fmt(float value) { return String.format(java.util.Locale.ROOT, "%.2f", value); }
    private static String trim(String value, int max) {
        if (value == null) return "";
        return value.length() <= max ? value : value.substring(0, Math.max(0, max - 1)) + "…";
    }
}
