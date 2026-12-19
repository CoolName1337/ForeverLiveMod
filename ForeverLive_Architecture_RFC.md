# ForeverLive Architecture RFC

**Статус:** Living RFC — architecture baseline implemented in part; next gameplay phase pending discussion  
**Дата аудита:** 19 декабря 2026  
**Репозиторий:** [CoolName1337/ForeverLiveMod](https://github.com/CoolName1337/ForeverLiveMod)  
**Актуальная рабочая ветка реализации:** `feature/settlement-domain-commands` (изменения развиваются поверх открытых PR #2 и #3; `main` не изменяется)

 > RFC обновлён по фактическому состоянию ветки `architecture/agent-ai-foundation` на commit `a87ebb07125793f6908831ad6e715aca4b628379`. Реализация находится в открытом PR #2 и ещё не влита в `main`. Исторический аудит `main` ниже следует читать как снимок до текущего этапа; актуальный статус реализации приведён в разделе 3.5. CI для последнего commit на момент обновления ещё выполнялся.

## 1. Резюме

ForeverLive следует развивать как симуляцию средневекового общества внутри Minecraft, а не просто как набор улучшенных мобов. NPC — индивидуальные агенты; домохозяйства и поселения — социально-экономические агрегаты; государства — политические субъекты; мир продолжает жить, когда игрок находится далеко или сервер временно не работает.

Главное архитектурное решение: **состояние цивилизации не должно зависеть от загруженных Minecraft Entity и чанков**. Minecraft отвечает за активное физическое воплощение и визуализацию, доменная симуляция — за людей, семьи, производство, рынки, поселения, законы, дипломатию и войны. Удалённые агенты и поселения переходят на агрегированную модель, сохраняя идентичность и историю.

Рекомендуется модульный монолит с чистым domain core и адаптерами Fabric/Minecraft. Не нужно переписывать весь мод на ECS или разбивать его на микросервисы. Текущий NPC-фундамент можно сохранить, постепенно отделив его от Entity.

Ключевые принципы:
1. Сервер — единственный владелец авторитетного состояния.
2. У каждого NPC, поселения, государства, семьи, армии и здания есть стабильный UUID.
3. Domain и simulation не импортируют Minecraft API.
4. Все изменения проходят через валидируемые команды и доменные события.
5. Игровое время отделено от системных часов.
6. Симуляция имеет уровни детализации и строгий бюджет вычислений.
7. LLM необязательна; без неё мир продолжает работать.
8. Ответ LLM никогда не исполняется напрямую: только schema → validator → server command.
9. Сохранения версионируются и мигрируются.
10. Любое важное решение должно быть объяснимым и диагностируемым.

## 2. Цели и нецели

### Цели

- NPC с потребностями, характером, навыками, памятью, отношениями, семьёй и биографией.
- Средневековые производственные цепочки: добыча руды, углежжение, плавка, кузнечное дело, инструменты, оружие, броня, земледелие, животноводство и строительство.
- Автономные поселения от деревень до городов и столиц.
- Профессии, труд, склады, рынки, цены, торговые маршруты и логистика.
- Правители, советы, налоги, законы, фракции, легитимность, наследование и внутренние конфликты.
- Дипломатия, союзы, вассалитет, претензии, эмбарго, армии, снабжение, осады и войны.
- Игровые стили правителя, ремесленника, торговца, фермера, наёмника или обычного жителя.
- Независимая симуляция мира без присутствия игрока.
- Опциональная LLM-интеграция с fallback на обычный AI.

### Нецели первой крупной версии

- Симуляция каждого жителя каждый Minecraft tick.
- LLM для каждого шага pathfinding, голода, торговли или боя.
- Полная историческая достоверность всех институтов.
- Глобальная симуляция каждого блока и каждого сундука.
- Распределённая многосерверная симуляция.
- Автоматическая перестройка любого ландшафта без ограничений.

## 3. Аудит репозитория

### 3.1 Проверенная конфигурация

| Параметр | Значение |
|---|---|
| Minecraft | `26.1.2` |
| Fabric Loader | `0.19.2` |
| Fabric Loom | `1.16-SNAPSHOT` |
| Fabric API | `0.146.0+26.1.2` |
| Java release/source/target | `25` |
| Mod ID | `forever_live` |
| Mod version | `1.0.0` |
| Default branch | `main` |

`build.gradle` использует `splitEnvironmentSourceSets()`, разделяет main/client source sets и подключает Minecraft, Loader и Fabric API. `fabric.mod.json` содержит main- и client-entrypoint, mixin-конфигурации и зависимости. CI в `.github/workflows/build.yml` выполняет `./gradlew build` на Java 25 при push и pull request.

Проверка конфигурации не равна выполнению сборки. В рамках аудита не запускались Gradle build, Minecraft, dedicated server и нагрузочные тесты.

### 3.2 Подтверждённые существующие подсистемы

| Подсистема | Файлы | Что подтверждено |
|---|---|---|
| NPC Entity | `entities/NpcEntity.java`, `ModEntities.java` | PathfinderMob, атрибуты, профиль, инвентарь, save/load |
| Потребности | `NpcNeed`, `NeedType`, `ModConfig` | Нужды, приоритеты, пороги и decay |
| Utility AI | `NpcBrain`, `MotivationSource` | Score, выбор цели, hysteresis |
| Поведения | `Behavior`, `BehaviorRegistry` | Lifecycle поведения и конкретные действия |
| Сенсоры | `NpcSensors` | Сканирование сущностей, POI и block entities |
| Память | `NpcMemory`, `MemoryEntry`, `MemoryTag` | L0/L1/L2-подобная структура |
| Социальная память | `SocialMemory`, `SocialEntry` | Ограниченный список отношений/opinion |
| Личность | `NpcPersonality`, `NpcTrait`, `AttrType`, `SkillType` | Traits, attributes, skills, mood |
| Сеть | `NpcStateData`, `BulkNpcStatePayload`, `NpcSyncManager` | Bulk clientbound sync |
| Строительные ресурсы | `building_modules/*.json`, NBT | Контентные модули стен, дверей, углов, опор и т. п. |
| Клиент | `NpcRenderer`, `NpcRenderState` | Отдельный рендер NPC |

Это достаточный фундамент для эволюции. Наличие NBT и JSON строительных модулей подтверждает контентный задел, но само по себе не доказывает наличие планировщика строительства или экономики материалов.

### 3.3 Замечания по конкретным классам

#### `Foreverlive.java`

Подтверждено: загружает `fl_ai.json`, регистрирует атрибуты NPC и payload, вызывает периодический `NpcSyncManager.flush`, помечает NEEDS dirty при начале tracking.

Проблемы/улучшения:
- `Files.newBufferedReader` следует закрывать через try-with-resources.
- Конфигурации нужна schema version, валидация диапазонов и миграции.
- `printStackTrace()` заменить структурированным логированием.
- Entry point не должен становиться местом инициализации всех будущих подсистем.
- INFO-лог на каждое начало tracking лучше понизить или ограничить.

#### `NpcEntity.java`

Подтверждено: сущность содержит `NpcBrain`, `NpcMemory`, `NpcSensors`, `NpcPersonality`, `NpcSyncTracker`, needs map и `SimpleContainer(27)`. Она сохраняет память, brain, personality, потребности, target position, имя и skin index. На серверном tick обновляет потребности, sync, сенсоры, brain и очистку памяти. В `aiStep()` выполняет подбор предметов.

Риски:
- Entity смешивает доменное состояние, Minecraft runtime и поведение.
- Инвентарь и будущие семейные/экономические данные не должны зависеть только от загруженной Entity.
- `pickUpItems()` проверяет предметы каждый `aiStep`; стоит ввести cadence/условия.
- Имена в `NAMES` выглядят тестовыми; нужен data-driven генератор имён.
- В `readAdditionalSaveData` для отсутствующих needs создаются значения, которые могут отличаться от текущего конфига.
- Нужна явная логика unload/materialize, чтобы не терять NPC при выгрузке чанка.

Решение: `NpcEntity` становится Minecraft-адаптером/представлением `AgentAggregate`, а не единственным хранилищем жизни NPC.

#### `NpcBrain.java`

Подтверждено: `EnumMap<NeedType, MotivationSource>`, score для голода/жажды/сна/безопасности, IDLE score 5, hysteresis 1.15. Сон учитывает игровое время. SAFETY использует ближайших монстров и последнего атакующего. Поведение извлекается из `BehaviorRegistry`.

Проблемы:
1. `tick()` вызывает `updateActiveBehavior()` до проверки `isClientSide()`. Авторитетное AI следует гарантированно исполнять только на сервере.
2. `reThink()` не имеет явной server-side проверки.
3. `setCurrentGoal()` меняет цель без lifecycle; для сетевого client projection это допустимо только как визуальное состояние, но не как управление серверным AI.
4. Utility scoring смешивает needs, угрозы и детали реализации поведения.
5. Нет формального планирования последовательности задач, приостановки и возобновления.

#### `BehaviorRegistry.java` и `Behavior.java`

`Behavior` задаёт `onStart`, `onUpdate`, `onStop`, `isFinished`. В `BehaviorRegistry` хранятся анонимные реализации, которые имеют mutable поля: `targetPos`, `targetItem`, `drinkTimer`, `isInspectingChest`, `targetBed`, `startSleepVal` и др.

**Критическая проблема:** статический реестр хранит один экземпляр поведения на `NeedType`. Если два NPC выполняют один тип поведения, они потенциально разделяют его изменяемое состояние. Это необходимо исправить до расширения AI.

Предложение:
```java
public interface BehaviorDefinition {
    GoalId id();
    BehaviorInstance create(AgentId agentId);
}
public interface BehaviorInstance {
    void start(AgentContext context);
    BehaviorStatus tick(AgentContext context);
    void stop(AgentContext context, StopReason reason);
    BehaviorSnapshot snapshot();
}
```
Definition immutable; instance принадлежит одному агенту.

#### `NpcSensors.java`

Подтверждено: сканирует сущности в AABB, при количестве больше 24 сортирует и оставляет ближайшие 20, помнит монстров/полезные предметы/NPC; ищет POI_HOME; перебирает block entities загруженных чанков через `getChunkNow`; запоминает сундуки.

Риски:
- повторный обход block entities локальных чанков дорог при большом числе NPC;
- INFO-лог для каждого сундука создаёт шум;
- факт о найденном предмете не означает, что он всё ещё существует;
- память должна учитывать источник, confidence, observedAt и актуальность;
- нужны индексы POI/контейнеров и события изменения блоков вместо полного сканирования.

#### `NpcMemory.java`

Подтверждено: L0 `nearestEntities` хранит ссылки на Entity; L1 — списки MemoryEntry с лимитом 50 на категорию; L2 — `persistentFacts`; `findEntry` проверяет L1 и L2; `getBest` проверяет только L1; `getAllByCategory` отдаёт внутренний mutable list; `hasThreats()` безусловно возвращает `true`. `rememberEntity` при обновлении записи обновляет позицию/время/expiry, но не обновляет tags/importance.

Проблемы:
- Entity references допустимы только в короткоживущем L0-кэше, не в долговременной памяти;
- `hasThreats()` — заглушка/ошибка;
- `getBest` должен учитывать L2 по явной политике запроса;
- наружу нужно отдавать immutable view/copy;
- нужны provenance, confidence, observedAt, expiry и правила забывания.

Разделить `PerceptionBuffer`, `WorkingMemory`, `EpisodicMemory`, `SemanticMemory` и `SocialGraph`.

#### `SocialMemory.java`

Подтверждено: до 20 отношений, opinion в диапазоне -100..100, при переполнении удаляется запись с самым старым `lastMet`. Используется `System.currentTimeMillis()`.

Игровые временные метки должны идти от `GameClock`, а не wall-clock. Одного opinion мало: нужны trust, fear, respect, kinship, debt, grievance и история важных событий. В проверенном классе не видно API save/load; полный путь сериализации нужно отдельно проверить тестом.

#### `NpcPersonality.java`

Подтверждено: mood 0..100, traits через EnumSet, attributes/skills через EnumMap. Traits сохраняются битовой маской через `ordinal()`, атрибуты и навыки — по индексам enum.

Риск: перестановка enum-констант меняет значения старых сохранений. Использовать stable string IDs и schema version. Добавить явную систему развития навыков и values.

#### `NpcSyncTracker` / `NpcSyncManager` / `NpcStateData`

Подтверждено: tracker использует `System.currentTimeMillis()` и интервал 1000 мс; есть dirty categories и last synced needs. Manager держит static HashMap player UUID → entity ID → state и flush-ит bulk payload. Payload передаёт needs, mood, goal.

Риски:
- wall-clock не должен определять игровые cooldown;
- enqueue/flush должны выполняться на server thread или через безопасную очередь;
- нужна очистка отключившихся игроков и лимит payload;
- Entity ID не является доменной идентичностью;
- клиенту следует отправлять projection, не внутреннюю модель.

### 3.4 Не найдено в проверенном дереве

Не обнаружены отдельные доменные модули Settlement/State, population/households, production recipes/workplaces, market/trade routes, governance/taxation/diplomacy, armies/wars, offline simulation scheduler, LLM provider/gateway и versioned world-level persistence. Это утверждение ограничено проверенным деревом `main`; оно не говорит о локальных незакоммиченных экспериментах.



### 3.5 Актуальный статус реализации (ветка architecture/agent-ai-foundation)

Этот раздел имеет приоритет над историческими замечаниями разделов 3.2–3.3, когда они описывают уже исправленные проблемы. Проверено по исходникам ветки на commit `a87ebb07125793f6908831ad6e715aca4b628379`.

**Уже реализовано:**
- Mutable behavior instances создаются отдельно для каждого NPC; общий registry хранит фабрики, а не разделяемые экземпляры поведения.
- Серверная авторитетность NPC AI защищена server-side checks; подбор предметов выполняется только на logical server.
- Исправлены ключевые ошибки памяти, ограничены её коллекции/чтение сохранений, добавлены проверки угроз и более безопасные read-only представления.
- SocialMemory/SocialEntry — ограниченная доменная модель отношений с trust/fear/respect/opinion и ActorId; сериализация пока остаётся адаптерной, реальные игровые события отношений ещё не подключены.
- Появился Minecraft-independent domain core: AgentState, ActorId, typed NeedId и GoalId, NeedState, AgentPersonality, traits/attributes/skills, AgentMemory/MemoryFact, SocialMemory, perception value objects и goal intent.
- Goal selection/scoring и hysteresis вынесены в чистые domain policies/scorers. Need identity и goal identity разделены; соответствие между ними задаётся явно на adapter-стороне.
- NpcSensors преобразует результаты Minecraft sensing в ограниченный PerceptionSnapshot с ObservedActor/WorldPosition и capability labels. Domain не выполняет world queries.
- Создан AgentStatePersistenceAdapter на Minecraft-стороне для сериализации domain identity, needs и personality через Minecraft save API; NpcEntity делегирует ему эти операции.
- Проверка Java-файлов в domain не выявила импортов net.minecraft или net.fabricmc.

**Граница ответственности сейчас:**
- Domain владеет идентичностью агента, состоянием needs/personality/social/memory/perception и intent выбора цели; чистые scoring policies оценивают кандидатов.
- Minecraft adapter поставляет наблюдения и игровые временные контексты, сохраняет/загружает доменные данные, а существующие behaviors исполняют решения через Minecraft Navigation, inventory, interactions, combat и physics.
- NpcEntity всё ещё является активным runtime adapter и содержит lifecycle/tick orchestration. Его не следует искусственно превращать в пустую оболочку; дальнейшее отделение должно происходить только при появлении конкретной необходимости.

**Что ещё не реализовано и не должно считаться завершённым:**
- Полный lifecycle/repository доменных агентов вне загруженных Entity: unload/materialize, world-level persistence, schema migrations и восстановление после выгрузки чанка.
- Полноценные command/event boundaries для изменений агрегатов и действий, а также отдельный scheduler/offline simulation.
- Тестовое покрытие domain policies, persistence round-trip и сценариев unload/reload; CI на commit a87ebb0 на момент обновления ещё выполнялся.
- Реальное накопление social facts из событий встреч, разговоров, помощи, конфликтов и отношений между разными видами субъектов.
- Производства, домохозяйства, профессии, поселения, экономика и политика.

**Важно:** в модели нет универсального ActorKind/LivingBeing. ActorId — только идентичность. Различия между NPC, игроками, животными, драконами и другими участниками должны выражаться через отдельные capability contracts, наблюдения и специализированные policies, а не через единый enum и switch по типам.

## 4. Архитектурные принципы и модули

Предлагаемая структура:
```text
foreverlive/
├── bootstrap/       # composition root, регистрация модулей
├── domain/
│   ├── agent/       # identity, needs, skills, memory, relations
│   ├── society/     # household, family, population
│   ├── settlement/ # territory, buildings, governance
│   ├── economy/     # resources, recipes, markets, logistics
│   ├── politics/    # states, laws, diplomacy, factions
│   ├── military/    # armies, wars, battles, supply
│   └── shared/      # IDs, time, value objects
├── simulation/
│   ├── agent/ settlement/ economy/ politics/ military/
│   ├── construction/ offline/ scheduler/
├── intelligence/   # behavior, planning, dialogue, llm, validation
├── infrastructure/ # persistence, events, threading, config, metrics
├── minecraft/      # entity/block/world/network adapters
├── client/         # rendering, screens, HUD
└── api/             # extension points
```

Зависимости направлены внутрь: Minecraft adapters вызывают simulation services; simulation использует domain; infrastructure реализует repository/clock/event interfaces; domain не импортирует Minecraft/Fabric и не зависит от LLM.

### Основные value objects
```java
record AgentId(UUID value) {}
record SettlementId(UUID value) {}
record StateId(UUID value) {}
record BuildingId(UUID value) {}
record WorldPosition(String dimension, int x, int y, int z) {}
record GameInstant(long tick) {}
```

`Entity#getId()` использовать только для runtime/network адресации. Доменная идентичность — UUID, который переживает unload и materialize.

## 5. Доменная модель

### Agent

`AgentAggregate` включает identity, возраст/жизненный статус, body, needs, personality, values, skills, inventory/equipment, household, employment, settlement/state allegiance, memory, social relations, goals и plans. Не сериализовать весь объект каждый tick: хранить snapshots компонентов и revision.

```java
record AgentSnapshot(
    AgentId id, Identity identity, NeedsSnapshot needs,
    PersonalitySnapshot personality, SkillsSnapshot skills,
    Employment employment, HouseholdId householdId,
    SettlementId settlementId, StateId stateId,
    AgentLifeState lifeState, long revision
) {}
```

### Household и population

Household — семья/домохозяйство с членами, родством, жильём, общими запасами, бюджетом и иждивенцами. Рождение, взросление, брак, смерть, миграция и наследование — доменные события.

Для удалённых поселений использовать cohorts (возрастные группы, профессии, рабочая сила, иждивенцы, здоровье), а не индивидуальный AI для каждого жителя. Важные личности сохраняют AgentId и биографию даже при агрегировании.

### Settlement

Settlement содержит население, домохозяйства, территорию, зоны землепользования, здания, склады, профессии, work orders, производство, потребление, рынок, общественные услуги, управление и безопасность. Типы: hamlet, village, town, city; capital — политическая роль, а не просто размер.

### Building и строительство

```java
record Building(
    BuildingId id, SettlementId settlementId, BuildingType type,
    WorldPosition anchor, Rotation rotation, BuildingStatus status,
    Map<ResourceId, Integer> requiredMaterials,
    Map<ResourceId, Integer> deliveredMaterials
) {}
```

Статусы: PLANNED, RESERVED, FOUNDATION, UNDER_CONSTRUCTION, COMPLETED, DAMAGED, ABANDONED. NBT-модуль материализует проект в мире, но доменная запись существует и без загруженного чанка. Строительство — work order с материалами, бригадой, сроками и этапами.

### Economy

Сущности: ResourceDefinition, InventoryAccount, ProductionRecipe, Workplace, WorkOrder, Market, TradeRoute, Contract, LedgerEntry. У каждого ресурса должен быть один канонический владелец. Нельзя считать и сундук Minecraft, и доменный склад независимыми источниками истины.

### State и military

State хранит территорию, население/подданство, правительство, правителя, столицу, законы, налоги, казну, легитимность, фракции, дипломатию, армию и вассалов. Military включает Army, Unit, Commander, SupplyLine, War, Battle, Siege, PeaceTreaty; важны численность, обучение, экипировка, мораль, снабжение, потери и последствия для экономики.

## 6. NPC AI и профессии

Разделить решения на три слоя:
1. Reactive: опасность, уклонение, срочная потребность.
2. Task: добыть еду, отработать смену, доставить товар, построить объект.
3. Strategic: сменить профессию, переехать, накопить капитал, поддержать фракцию.

Goal описывает желаемое состояние, Plan — шаги достижения. Пример: `HouseholdHasFoodFor(3 days)` → проверить запасы → произвести/купить → доставить → положить на склад. При недоступности ресурса план перестраивается.

Utility scoring должен учитывать urgency, дефицит, риск, доступность ресурсов, обязательства, стоимость переключения, текущий план и личные предпочтения. Вынести scorer/consideration из `NpcBrain`.

Профессия описывает навыки, workplace, допустимые work orders, инструменты, расписание, оплату и карьерное развитие. Примеры: farmer, shepherd, miner, charcoal burner, forester, carpenter, mason, blacksmith, armorer, cook, merchant, guard, soldier, courier, healer, administrator. Выбор профессии учитывает навыки, рабочие места, потребность поселения, возраст, семью и предпочтения.

## 7. Экономика и производство

Пример железной цепочки:
```text
ore deposit → mining work order → iron ore
→ charcoal + smelting → iron bloom/ingot
→ smithing → tools / weapon components
→ blacksmith/armorer → armor and weapons
→ household / market / army
```

Рецепт задаёт входы, выходы, побочные продукты, инструменты/износ, трудозатраты, skill requirement, workplace, сезонность и качество. Земледелие учитывает почву, биом, сезон, воду, семена, урожайность, труд, хранение и порчу. Удалённые поля моделируются агрегированно, без тика каждого crop block.

Рынок MVP: локальный запас, спрос, предложение, базовая стоимость, транспортные расходы, пошлина и риск маршрута. Каждая операция должна быть транзакционной и защищена idempotency key, чтобы повтор work order не удваивал ресурсы.

## 8. Поселения, политика и войны

### Settlement cycle

Один цикл поселения: обновить население/потребности → спрогнозировать запасы → сформировать work orders → распределить труд → выполнить производство → обновить склады/рынок → проверить стройку/ремонт → обновить удовлетворённость/безопасность/миграцию → передать события управлению и дипломатии.

Управление MVP: староста/совет и правила приоритета еды, ремонта, труда, защиты, налогов и общественных проектов. Позже — фракции, обещания, коррупция, конфликт интересов, смена лидеров.

### Дипломатия

Отношения между государствами хранят trust, opinion, threat perception, trade dependency, border tension, grievances и treaty status. Дипломатические действия — команды с предусловиями: ProposeAlliance, DeclareEmbargo, DemandTribute, RecognizeClaim, DeclareWar, OfferPeace.

Война должна иметь объяснимые причины: территориальная претензия, ресурс/маршрут, нарушение договора, независимость, защита союзника или внутренняя политическая выгода. Решение учитывает снабжение, стоимость, мораль, легитимность, поддержку элит и шанс успеха.

Вдали битвы агрегируются по силе, местности, снабжению, укреплениям, командованию, погоде, усталости, болезням и морали. Рядом с игроком армия может материализоваться в Minecraft NPC/отряды. Игрок использует те же доменные команды и проверки, что и AI.

## 9. Offline и multi-scale simulation

| Уровень | Контекст | Симуляция |
|---|---|---|
| L0 | NPC рядом с игроком | Полная Entity AI, навигация, block interaction |
| L1 | Активное поселение | Индивидуальные агенты, редкие тики, упрощённое перемещение |
| L2 | Удалённое поселение | Population cohorts, агрегированное производство/потребление |
| L3 | Удалённый регион/государство | Макроэкономика, миграция, политика, дипломатия, война |

Переходы должны сохранять UUID, историю, семью, профессию и важные отношения. Нельзя загружать чанки только ради удалённого AI или читать произвольные block states в unloaded chunks. Использовать последний известный snapshot местности/ресурсов и абстрактные модели.

Политика времени после остановки сервера: `PAUSE_WHEN_OFFLINE`, `CATCH_UP_LIMITED`, `CATCH_UP_FULL`. Рекомендуется `CATCH_UP_LIMITED` по умолчанию, с лимитом длительности и числа событий.

Примерные стартовые частоты (подлежат профилированию): движение активных NPC — tick; needs — 20 ticks; social — 100; work orders — 100–200; поселковое производство — 200–600; рынок — 1200; дипломатия — 2400 или по событию; стратегические решения — event-driven.

## 10. LLM Gateway

LLM полезна для диалога, интерпретации просьб, переговоров, долгосрочных планов, суммаризации памяти и хроник. Не использовать её для pathfinding, голода, каждого торгового обмена, физики, проверки законности или критических транзакций.

```java
public interface LlmProvider {
    CompletionStage<LlmResponse> generate(LlmRequest request);
}
public interface AgentDecisionService {
    CompletionStage<AgentDecision> decide(AgentContext context);
}
```

Инфраструктура: ProviderRegistry, ModelRouter, PromptTemplateRegistry, ContextBuilder, TokenBudgetManager, RequestQueue, RateLimiter, ResponseValidator, Cache и FallbackDecisionService.

LLM возвращает ограниченный JSON schema response (intent + parameters), не код. Валидация: схема корректна; intent в allowlist; субъект имеет право; цель/ресурсы существуют; параметры в пределах; команда допустима в актуальном состоянии. Только затем команда попадает на server thread.

Нельзя блокировать server thread. Worker получает immutable snapshot; результат попадает в completion queue; сервер повторно валидирует stateVersion и применяет команду. Таймаут/ошибка → deterministic fallback.

Безопасность: никаких произвольных команд, reflection, доступа к файловой системе или прямого изменения мира; API keys только в серверной конфигурации/секретах, не в world save и не в prompt/log/client packet; ограничить контекст и размер входа; защищаться от prompt injection в именах, книгах, табличках и пользовательском тексте; LLM не отменяет игровые правила.

## 11. Потоки и транзакции

Все операции с Minecraft World, Entity, BlockEntity, Navigation и server registries выполняются на server thread. Worker threads получают только immutable snapshots и выполняют чистые вычисления/LLM/макроэкономику.

```java
public interface SimulationCommand<R> {
    R apply(SimulationContext context);
}
```

Команды должны быть валидируемыми, идемпотентными или иметь request ID, атомарными на уровне агрегата, журналируемыми и безопасными к повтору. Игровое время — `GameClock`; wall-clock разрешён только для измерения реальной latency/performance.

## 12. Persistence и миграции

Долгоживущие данные хранятся в world-level saved data/repositories, не только в NBT Entity. Репозитории: Agent, Household, Settlement, Building, Economy, State, Military, Event. Конкретный persistence adapter следует реализовать по API Minecraft/Fabric 26.1.2 и проверить компиляцией.

Каждая запись имеет `schemaVersion`, `id`, `revision`, `createdAt`, `updatedAt`, payload. Enum ordinal запрещён в persisted schema; использовать stable string IDs. Миграции повторяемы и тестируются. Для событий хранить event ID, aggregate ID, stable event type, game tick, schema version и payload. Snapshots нужны для быстрого старта, event log — для значимой истории, а не каждого тика.

При unload сначала сохранять domain snapshot; при materialize восстанавливать Entity. Не сохранять Entity/BlockEntity references. Использовать atomic snapshot/backup strategy и изолировать повреждение одной записи от всего мира.

## 13. Клиентская синхронизация

Клиент получает только projections: имя/skin, публичную активность, визуальное настроение, экипировку, фракцию/поселение для UI и данные интерфейса по запросу. Не отправлять private memory, prompt, секреты и полную доменную модель.

Payload должны иметь версию, ограничение размера и tracking scope. UUID — доменная идентичность; entity ID допустим для текущей сетевой адресации. Большие bulk payload разбивать на ограниченные пакеты. Не отправлять каждое изменение needs всем игрокам без необходимости.

## 14. Производительность и наблюдаемость

Профилировать CPU per NPC/settlement, активных и удалённых агентов, sensor scans, block entity queries, memory size, save size, network traffic, LLM latency/timeouts. Приоритеты: исправить shared behavior; убрать частые полные scans; throttling item pickup; scheduler phases; spatial indexes; агрегирование удалённых поселений; snapshots; лимиты памяти и payload.

При превышении бюджета снижать частоту второстепенных социальных решений, переводить дальние поселения на агрегаты и откладывать стратегические задачи. Не блокировать server tick и не терять транзакции.

Диагностика должна показывать: goal и score NPC, причины выбора, состояние behavior instance, свежесть наблюдений, причины отказа, ресурсы поселения, bottlenecks, незакрытые work orders, налоги/казну, дипломатическое напряжение, армейское снабжение, LLM latency/timeout/validation errors. Ввести DecisionTrace, SettlementSimulationReport, EconomyLedgerReport и SchedulerMetrics. Не логировать каждый внутренний шаг на INFO.

## 15. Тестирование

Unit tests: utility scoring, hysteresis, behavior isolation, memory expiry/confidence, serialization, resource accounting, recipes, taxes, diplomacy, battle math, migrations.

Property tests: запасы не отрицательны; transfer не превышает баланс; повтор команды не дублирует эффект; L2→L0 сохраняет ID; migration не теряет поля; агенты не делят mutable behavior state.

Integration tests: dedicated server startup; NPC spawn/save/load; world reload; unload/materialize; tracking sync; LLM timeout не блокирует server thread; invalid LLM response не меняет мир; некорректный datapack выдаёт понятную ошибку.

Headless simulation scenarios: деревня переживает зиму; шахта снабжает кузницу; маршрут закрывается при угрозе; миграция меняет население; чрезмерный налог снижает удовлетворённость; война учитывает снабжение; после войны экономика восстанавливается.

CI: сохранить `./gradlew build`, добавить `test`, static analysis, format/lint, datapack validation, migration tests и dedicated-server smoke test при наличии инструментария.

## 16. Совместимость и расширения

Minecraft/Fabric-specific код держать в adapters; common code не должен ссылаться на client classes. Проверять dedicated server и конкретные mappings/API 26.1.2. Рецепты, ресурсы, профессии, здания и законы получают namespaced stable IDs, например `foreverlive:iron_smelting`, `foreverlive:blacksmith`, `foreverlive:village_hall`.

Публичные extension points: регистрация профессий, рецептов/ресурсов, строительных модулей, доменных событий и модификаторов симуляции. Не отдавать наружу внутренние mutable коллекции и агрегаты.

## 17. План реализации

### Phase 0 — стабилизация NPC AI (реализовано в PR #2)
- Изоляция mutable behavior instances на каждого NPC.
- Server-authoritative brain execution и server-only world mutations.
- Исправления memory lifecycle, bounded storage и social memory foundation.
- Отказ от wall-clock для игровых sync timing.

**Статус:** базовая реализация находится в `architecture/agent-ai-foundation`; PR #2 открыт. Не считать этап принятым до успешного CI и review.

### Phase 1 — domain agent foundation (основная часть реализована; lifecycle остаётся)
- Minecraft-independent AgentState, ActorId, NeedId/GoalId, needs, personality, social/memory/perception state.
- Pure goal scoring policies и hysteresis.
- Minecraft sensing → immutable domain perception snapshot.
- Minecraft persistence adapter для identity/needs/personality.

**Остаток перед закрытием фундамента:** проверить CI; добавить минимальные domain/persistence tests; уточнить save/load round-trip и identity invariants; зафиксировать точную границу unload/materialize как отдельную будущую инфраструктурную задачу, не блокируя переход к gameplay systems. Полноценное world-level repository/migrations не объявлять сделанными.

### Phase 2 — социальное взаимодействие и жизненный цикл NPC (следующий этап для обсуждения)
Сначала превратить текущую социальную память из пассивной структуры в работающую систему событий и решений:
- Ввести ограниченный набор доменных social events: встреча/знакомство, разговор, помощь/обмен, угроза/нападение, наблюдаемое сотрудничество.
- Определить, кто может быть участником взаимодействия, через небольшие capability contracts; не вводить ActorKind или универсальный LivingBeing.
- Разделить факты наблюдения, личное отношение и социальные связи; определить доверие, страх, уважение, симпатию/неприязнь и долговременные обязательства.
- Подключить события из Minecraft interaction/combat/trade adapters к domain social policies.
- Задать частоту, лимиты памяти, decay/forgetting и explainability причин изменения отношений.
- Сделать первый вертикальный сценарий: два NPC встречаются, узнают друг друга, взаимодействуют, сохраняют изменение отношения и используют его при выборе последующего поведения.

**Выход:** отношения меняются вследствие наблюдаемых игровых событий и влияют на поведение; без LLM и без симуляции всего поселения.

### Phase 3 — профессии и production loop
Ресурсы, рецепты, workplaces, work orders, навыки, склады, добыча, фермерство, ремесло и локальное снабжение.

**Выход:** небольшая группа NPC устойчиво производит нужные товары по цепочке и обеспечивает свои базовые потребности.

### Phase 4 — домохозяйства и поселения
Household, population, жильё, потребление, территория, здания, строительные проекты, поселковые роли, управление и coarse/offline settlement simulation.

**Выход:** деревня существует как самостоятельный доменный агрегат и продолжает жить без загруженных NPC Entity.

### Phase 5 — общество и демография
Родство, семьи, жизненный цикл, наследование имущества, миграция, репутация, локальные институты, группы и фракции.

### Phase 6 — государства, дипломатия и война
Государства, претензии, налоги, казна, договоры, дипломатия, вассалитет, армии, снабжение, войны, осады и мирные договоры.

### Phase 7 — LLM и масштабирование
Опциональные диалоги/переговоры через валидируемые команды; multi-scale scheduler, spatial indexes, population cohorts, profiling, debug UI и compatibility tests.

## 18. Вопросы, требующие решения

1. Какой темп времени: один Minecraft day — один экономический день или календарь ускорен?
2. Offline progress: пауза, ограниченный catch-up или полный catch-up?
3. Целевой масштаб: десятки, сотни или тысячи индивидуальных NPC на регион?
4. Поселения создаются из vanilla villages, генерируются модом или оба варианта?
5. Какие контейнеры являются экономическими складами — только зарегистрированные или произвольные сундуки?
6. Кому принадлежат земля, здания и ресурсы: NPC, household, поселению, государству или игроку?
7. Насколько историчной должна быть политика, религия, титулы и наследование?
8. Все ли битвы должны материализоваться в сущностях или удалённые остаются стратегическими?
9. Какие LLM providers поддерживать первыми? Нужен ли локальный провайдер?
10. Dedicated server — обязательная цель с первого релиза?
11. Какие сторонние моды/экосистемы являются приоритетными?
12. Насколько критично сохранение старых тестовых миров и NPC?

Рекомендуемые defaults MVP: dedicated server поддерживается сразу; `CATCH_UP_LIMITED`; 1–3 небольших поселения и десятки активных NPC; в экономике участвуют только зарегистрированные склады; LLM выключена по умолчанию; удалённые битвы агрегируются.

## 19. Риски

| Риск | Последствие | Снижение |
|---|---|---|
| Shared mutable behaviors | NPC влияют друг на друга | Instance per agent |
| Entity как единственное хранилище | Потеря состояния при unload | Domain persistence |
| Частые scans | TPS drops | Индексы, события, throttling |
| Симуляция каждого жителя | Неограниченный CPU | Multi-scale simulation |
| Сундук и склад — два источника истины | Дублирование ресурсов | Один owner + ledger |
| LLM на server thread | Зависание сервера | Async queue |
| Невалидный ответ LLM | Сломанное состояние/эксплойт | Schema + validator |
| Enum ordinal в save | Несовместимые сохранения | Stable IDs |
| Слишком широкий scope | Нет играбельного результата | Вертикальные срезы |
| Нет explainability | Невозможно балансировать AI | Decision traces |

## 20. Definition of Done архитектурного фундамента

| Критерий | Статус |
|---|---|
| Стабильная доменная идентичность отдельно от Minecraft Entity ID | Реализовано: ActorId |
| Mutable behaviors изолированы между NPC | Реализовано в ветке PR #2 |
| Авторитетное AI/world mutation выполняется на сервере | Базовые guards реализованы; требуется integration verification |
| Domain не импортирует Minecraft/Fabric API | Проверено по текущим domain Java files |
| Domain owns needs/personality/social/memory/perception/goal intent | Основная модель реализована |
| Goal scoring отделён от Minecraft behavior execution | Реализовано базовыми scorer policies и adapter mapping |
| Minecraft persistence вынесен в adapter | Реализовано для identity/needs/personality; полный aggregate save/load ещё не завершён |
| NPC переживает unload/materialize без потери полного domain state | Не реализовано |
| Versioned world-level repositories и migrations | Не реализовано |
| Тесты domain/persistence/migration/unload | Требуют добавления |
| Ограниченный scheduler/offline simulation | Следующий инфраструктурный этап, не часть текущего domain baseline |
| LLM отключаема без потери базовой функциональности | Архитектурное требование; LLM пока не реализована |

Фундамент считается достаточным для перехода к игровым системам после зелёного CI и базовых regression tests. Невыполненные пункты полного world persistence/offline scheduler остаются отдельными задачами и не должны снова расширять текущий рефакторинг без конкретной игровой потребности.

## 21. Итоговая рекомендация

**Не переписывать проект с нуля и не продолжать бесконечный domain refactor.** Текущая ветка уже создала основу: независимый AgentState, чистые domain policies, perception translation и persistence adapter. После успешной проверки PR #2 следующий этап следует выбрать как конкретный вертикальный gameplay slice. Рекомендуемый кандидат для обсуждения — реальные social interactions, которые оживят уже существующую SocialMemory; затем production loop и household/settlement simulation.

Рекомендуемый вертикальный путь: (1) два NPC независимо выполняют одинаковые задачи; (2) NPC переживает unload; (3) группа NPC выполняет производственную цепочку; (4) деревня самостоятельно живёт и строится; (5) поселения торгуют и конкурируют; (6) государства ведут дипломатию и войны; (7) LLM добавляет выразительность, но не становится обязательной частью симуляции.

## Приложение A. Проверенные файлы

- [gradle.properties](https://github.com/CoolName1337/ForeverLiveMod/blob/main/gradle.properties)
- [build.gradle](https://github.com/CoolName1337/ForeverLiveMod/blob/main/build.gradle)
- [fabric.mod.json](https://github.com/CoolName1337/ForeverLiveMod/blob/main/src/main/resources/fabric.mod.json)
- [Foreverlive.java](https://github.com/CoolName1337/ForeverLiveMod/blob/main/src/main/java/foreverlive/modid/Foreverlive.java)
- [NpcEntity.java](https://github.com/CoolName1337/ForeverLiveMod/blob/main/src/main/java/foreverlive/modid/entities/NpcEntity.java)
- [NpcBrain.java](https://github.com/CoolName1337/ForeverLiveMod/blob/main/src/main/java/foreverlive/modid/npc/components/proccessing/NpcBrain.java)
- [NpcSensors.java](https://github.com/CoolName1337/ForeverLiveMod/blob/main/src/main/java/foreverlive/modid/npc/components/proccessing/NpcSensors.java)
- [NpcMemory.java](https://github.com/CoolName1337/ForeverLiveMod/blob/main/src/main/java/foreverlive/modid/npc/components/memory/NpcMemory.java)
- [SocialMemory.java](https://github.com/CoolName1337/ForeverLiveMod/blob/main/src/main/java/foreverlive/modid/npc/components/memory/SocialMemory.java)
- [NpcPersonality.java](https://github.com/CoolName1337/ForeverLiveMod/blob/main/src/main/java/foreverlive/modid/npc/components/personality/NpcPersonality.java)
- [BehaviorRegistry.java](https://github.com/CoolName1337/ForeverLiveMod/blob/main/src/main/java/foreverlive/modid/npc/logic/BehaviorRegistry.java)
- [NpcSyncTracker.java](https://github.com/CoolName1337/ForeverLiveMod/blob/main/src/main/java/foreverlive/modid/npc/NpcSyncTracker.java)
- [NpcSyncManager.java](https://github.com/CoolName1337/ForeverLiveMod/blob/main/src/main/java/foreverlive/modid/S2C/NpcSyncManager.java)
- [NpcStateData.java](https://github.com/CoolName1337/ForeverLiveMod/blob/main/src/main/java/foreverlive/modid/S2C/NpcStateData.java)
- [ModConfig.java](https://github.com/CoolName1337/ForeverLiveMod/blob/main/src/main/java/foreverlive/modid/config/ModConfig.java)
- [build.yml](https://github.com/CoolName1337/ForeverLiveMod/blob/main/.github/workflows/build.yml)
- [building_modules](https://github.com/CoolName1337/ForeverLiveMod/tree/main/src/main/resources/data/foreverlive/building_modules)

## Приложение B. Ограничения аудита

Аудит выполнен по публичному содержимому ветки `main` и доступным файлам GitHub на момент проверки. Не выполнялись локальная сборка, запуск Minecraft, нагрузочный тест, heap/thread dump и dedicated-server compatibility test. Не проверялись незакоммиченные изменения, приватные ветки и локальные файлы разработчика. Все утверждения «не найдено» относятся только к проверенному дереву исходников. Исторический аудит `main` остаётся снимком на дату первоначальной проверки; актуальные факты о реализации сверяются с рабочими feature-ветками и открытыми PR. Roadmap после Phase 1 содержит предлагаемые направления, а не реализованный функционал.

## 22. Экономическое ядро: базовые контракты (Phase 1)

Экономическая симуляция строится вокруг возможностей и доступных ресурсов, а не вокруг жёстких сценариев профессий.

### 22.1 Идентичность и количество ресурсов

- `ResourceId` — стабильный namespaced ID экономического товара; домен не импортирует Minecraft registry API.
- `ResourceBundle` — immutable-набор целочисленных количеств товаров; нулевые и отрицательные количества запрещены.
- `ResourceSnapshot` — снимок доступных запасов с revision для обнаружения устаревшего плана.
- `ResourceStore` — порт к хранилищу. Реализация может обращаться к инвентарю активной Entity, складу домохозяйства или удалённому ledger.

### 22.2 Источник истины и транзакции

- Для активного мира Minecraft остаётся источником истины о физических ItemStack, блоках и ванильных рецептах.
- Домен не создаёт вторую копию Minecraft inventory/crafting. Он формирует требования и запрашивает атомарное списание/добавление через порт.
- `tryConsume` и `tryStore` имеют all-or-nothing semantics. Snapshot помогает планировать, но не гарантирует доступность к моменту исполнения.
- Абстрактные склады удалённых поселений могут использовать тот же контракт без Minecraft Entity и без загруженных чанков.
- ResourceId идентифицирует экономический товар, а не конкретный блок или способ добычи. Разные источники могут производить один и тот же товар.

### 22.3 Порядок реализации

1. Resource identity, immutable bundles, snapshots и storage port.
2. Minecraft inventory adapter с атомарным transfer и тестами round-trip.
3. World resource observation и gather/extract actions; физическое разрушение блоков остаётся за Minecraft.
4. Processing/crafting adapter поверх ванильных рецептов и отдельной модели доменных производственных операций.
5. Goal planning, которое связывает потребность с цепочкой действий, не проверяя профессию как разрешение.
6. Vertical scenario: агент добывает сырьё, производит требуемый предмет и применяет его; повторная симуляция использует тот же экономический контракт.

Профессия, навык и специализация влияют на приоритет, качество, скорость, стоимость и вероятность успеха, но не являются универсальным запретом на базовые действия. Доступность конкретного действия определяется его условиями, знаниями, инструментами, средой и подходящими capability contracts.

## 23. Инвентарь NPC как экономическое хранилище

- `InventoryResourceStore` — Minecraft-side adapter над существующим `SimpleContainer`; Domain не получает ссылку на Minecraft inventory.
- Физические `ItemStack` остаются единственным источником истины для активного NPC.
- `snapshot()` строит агрегированные количества по item registry ID; revision меняется при обнаруженном изменении содержимого или успешной операции адаптера.
- `tryConsume` сначала проверяет весь набор ресурсов и только затем списывает количество из слотов.
- `tryStore` сначала разрешает все item IDs и моделирует полное добавление в копию контейнера; реальный инвентарь меняется только после успешной проверки.
- Адаптер доступен только на logical server и должен вызываться с server thread.
- Текущая идентичность товара соответствует item registry ID. Различия компонентов ItemStack не используются для рецептурного сопоставления; компонентно-зависимые ингредиенты будут обрабатываться отдельным crafting adapter.
- Инвентарь NPC уже существовал, но его сохранение/загрузка в NBT — отдельная задача и не считается реализованной этим адаптером.



## 24. Производственный процесс древесины: первый вертикальный срез

### 24.1 Разделение ответственности

- Рубка древесины оформляется как отдельный WoodcuttingProcess, а не как универсальная добыча ресурсов и не как ветка NeedType/BehaviorRegistry.
- Процесс запускается явным work-order вызовом NpcEntity.startWoodcutting(); NPC не начинают массово вырубать лес просто потому, что у них есть свободный тик.
- WoodcuttingProcess — Minecraft adapter/runtime state machine. Он не переносит физику, навигацию или разрушение блоков в Domain.
- Навигация остаётся у PathNavigation; разрушение и расчёт loot выполняет ServerLevel.destroyBlock.

### 24.2 Состояния процесса

SEARCHING → APPROACHING → CHOPPING → SEARCHING

- Поиск использует фиксированный бюджет из 24 случайных проб раз в 40 тиков, с ограниченным радиусом и проверкой hasChunkAt; полный перебор объёма и принудительная загрузка чанков не выполняются.
- Кандидаты проверяются по BlockTags.LOGS; цель перепроверяется перед подходом и каждым этапом рубки.
- Подход выбирает свободную соседнюю позицию и отдаёт перемещение ванильной навигации.
- Рубка накапливает прогресс по hardness и скорости предмета в основной руке; процесс выполняет серверное разрушение только после завершения прогресса.
- Применяется износ инструмента; loot остаётся ответственностью Minecraft.

### 24.3 Ограничения текущего среза

- Процесс пока запускается программно и не имеет пользовательского UI/settlement work-order dispatcher.
- Выбор лесного участка, права собственности, запрет рубки построек, устойчивое управление лесными ресурсами и логистика до склада будут отдельными политиками/системами.
- Текущая рубка обрабатывает один доступный log block за раз; это намеренно, чтобы не вводить скрытое мгновенное падение целого дерева.
- Состояние задания пока не сохраняется между unload/reload; persistence work orders добавим вместе с их доменным владельцем.
- Проверка производительности сейчас обеспечивается фиксированным бюджетом поиска и редкой частотой обновления; нагрузочное профилирование остаётся обязательным перед масштабированием.



## 25. Индивидуальная автономия и коллективное действие

Это архитектурный инвариант симуляции, а не временное правило поведения.

- NPC не является исполнителем, чья автономия включается или выключается управляющей системой. У агента всегда есть собственные потребности, материальные интересы, личные цели, знания, возможности и социальные обязательства.
- Поселение не является «AI-командиром». Оно представляет устойчивый социальный агрегат, возникающий из совместной деятельности людей и созданных ими институтов.
- Governance формирует общественные приоритеты, бюджеты, правила и предложения. Оно не подменяет индивидуальный выбор агента.
- Трудовые отношения строятся через предложения работы, условия, вознаграждение, обязательства и договоры. NPC должен иметь возможность принять, отклонить или попытаться изменить предложение.
- Коллективные проекты могут достигаться через взаимную выгоду, сотрудничество, репутацию, родственные/общественные обязательства и, если это допускает модель общества, властное принуждение. Принуждение — отдельное отношение власти, а не скрытый режим поведения по умолчанию.
- Профессии и социальные роли не являются типами AI и не ограничивают базовые действия. Они влияют на доступные полномочия, знания, стимулы, специализацию и ответственность.

### 25.1 Три взаимодействующих уровня

1. **Individual:** потребности, мотивация, личные цели, навыки, знания, имущество, отношения и решения конкретного агента.
2. **Social / Economic:** владение, обмен, найм, контракты, домохозяйства, организации, конкуренция и сотрудничество.
3. **Collective / Governance:** общие ресурсы, общественные проекты, правила, бюджеты, институты и политическая власть.

Ни один уровень не должен поглощать остальные. Коллективные потребности влияют на среду стимулов и возможностей, а индивидуальные решения формируют фактическое состояние поселения.

### 25.2 Границы будущих доменов

- `settlement` — идентичность, территория/местоположение, состав сообщества и жизненный цикл поселения.
- `economy` — товары, запасы, стоимость, обмен и материальные потоки.
- `ownership` — права владения, пользования, доступа и распоряжения.
- `employment` — предложения работы, найм, условия и обязательства.
- `organization` — устойчивые объединения людей и общие активы.
- `governance` — коллективные решения, полномочия, общественные бюджеты и институты.
- `motivation` / `planning` — индивидуальная оценка возможностей и выбор действий.

Это границы ответственности, а не требование создать все подсистемы заранее. Новые контракты вводятся вместе с работающим сценарием, который их использует.

## 26. Settlement Domain: первый фундамент

### 26.1 Доменная модель

- `SettlementId` — устойчивый UUID поселения; имя не является идентификатором.
- `Settlement` — доменный агрегат с именем, dimension-qualified центром, радиусом и множеством участников `ActorId`.
- Членство изменяется иммутабельными операциями `withResident` / `withoutResident`; NPC остаётся самостоятельным `AgentState`, а не частью внутреннего списка команд поселения.
- `SettlementRepository` — порт хранения; доменная модель не зависит от SavedData, Minecraft Level или Entity.
- Первичная геометрия — центр и радиус. Это ориентир/граница области поселения, а не претензия на полноценный кадастр участков или систему собственности.

### 26.2 Minecraft persistence adapter

- `SettlementSavedData` реализует repository port поверх Minecraft SavedData и хранится в Overworld data storage, поэтому записи доступны независимо от текущего измерения.
- В записи сохраняются UUID, имя, измерение, центр, радиус и ActorId участников.
- Домен не хранит ссылку на ServerLevel, Chunk или Entity; выгрузка чанков не удаляет поселение.
- Текущая версия не материализует жителей автоматически и не восстанавливает отсутствующих NPC: lifecycle/reconciliation агентов будет отдельным этапом.

### 26.3 Команды первого среза

- `/fl npc spawn [count]` — создать от 1 до 32 NPC рядом с источником команды через штатный EntityType spawn pipeline.
- `/fl settlement create <name>` — создать доменную запись в текущем измерении и позиции источника команды; начальный радиус 32 блока.
- `/fl settlement list` — показать до 20 первых записей и общее число.
- `/fl settlement inspect <name>` — показать идентичность, измерение, центр, радиус и число участников.
- Команды требуют moderator permission. Они являются административными инструментами разработки, а не интерфейсом будущего управления обществом.

### 26.4 Что намеренно не реализовано

- Автоматическое присоединение NPC к поселению, поиск ближайшего поселения и переселение.
- Домохозяйства, здания как объекты владения, участки, права собственности и доступ.
- Governance, лидерство, должности, бюджеты и общественные решения.
- Work opportunities, employment, contracts, labor market и work orders.
- Генерация физической деревни из строительных NBT-фрагментов.

Эти системы не должны быть замаскированы под «назначение NPC в поселение». Следующий vertical slice должен связать участника с поселением через явное доменное отношение, а экономические действия — через стимулы и добровольно принимаемые обязательства.



## 27. Membership coordination: primary community relationship

- `SettlementMembershipService` coordinates the primary settlement membership invariant without becoming a settlement AI or command dispatcher.
- `SettlementRepository` exposes lookup by stable ID and by resident identity. The Minecraft adapter implements these lookups over its persisted aggregate collection.
- An agent may have at most one primary settlement membership in this first model. This is deliberately narrower than all social relationships: visitors, traders, guests, employees, household ties, citizenship and allegiance must not be conflated with residence.
- Joining the same settlement repeatedly is idempotent. Joining another settlement while a primary membership exists is rejected; relocation must be an explicit leave/move workflow rather than an accidental overwrite.
- Leaving is accepted only for the current settlement. No entity is spawned, despawned, teleported, assigned work or otherwise controlled by membership changes.
- The repository lookup currently scans the bounded settlement collection. This is an administrative/domain operation, not a per-tick hot path. If profiling shows the need, a resident-to-settlement index can be maintained by the persistence adapter without changing the domain contract.
- Tests cover idempotent join, duplicate-primary-membership rejection and guarded leave operations.


## 28. Primary membership index and repository invariant

- A primary resident membership is unique across all settlements, not merely within an individual `Settlement` set.
- `SettlementSavedData` maintains a reverse `ActorId -> SettlementId` index. Resident lookup is O(1), avoiding a full scan of every settlement when resolving an agent's primary community.
- Add/update validate every resident before mutating either the aggregate map or reverse index. Failed operations leave both structures unchanged.
- Loading older or malformed data with duplicate primary memberships keeps the first valid persisted assignment deterministically and skips conflicting later records. This is a defensive recovery policy, not a replacement for save validation.
- The index is rebuilt from persisted aggregates at load and is not separately serialized, so the aggregate records remain the source of truth.
- Unit tests exercise the repository contract for duplicate membership rejection in addition to service-level join/leave behavior.


## 29. Explicit Minecraft-to-domain membership workflow

- Added moderator commands `/fl settlement join <name> <npcUuid>` and `/fl settlement leave <name> <npcUuid>`.
- The command resolves a loaded NPC by its Minecraft entity UUID in the command source dimension, then passes only the NPC's stable domain `ActorId` to `SettlementMembershipService`.
- Minecraft UUID and domain ActorId are deliberately not conflated: the former locates a currently loaded runtime Entity; the latter identifies the persistent agent across runtime materialization.
- Membership operations are administrative relationship changes only. They do not teleport, spawn, despawn, change goals, assign work, or override the NPC's autonomous decision process.
- This first adapter workflow requires the NPC to be loaded in the current dimension. Cross-dimension/offline agent lookup and reconciliation are deferred until an agent directory/lifecycle port exists.
- This provides a real in-game vertical slice for settlement membership while keeping command parsing and Entity resolution outside the Domain.


## 30. Household Domain: primary domestic association

- `HouseholdId` is stable and independent of display names and Minecraft entities.
- `Household` records a named association of `ActorId` members. It does not encode kinship, ownership, shared inventory, employment, residence, or authority; these are distinct relationships.
- `HouseholdRepository` is the persistence port. `HouseholdMembershipService` coordinates at most one primary household per agent. Rejoining the same household is idempotent; a second membership is rejected until explicit leave.
- Household membership is independent of settlement residency. It does not teleport, spawn, despawn, assign work, or change agent goals.
- `HouseholdSavedData` persists records in Overworld SavedData and maintains a reverse `ActorId -> HouseholdId` index rebuilt from aggregate records on load.
- Moderator commands: `/fl household create <name>`, `list`, `inspect <name>`, `join <name> <npcUuid>`, `leave <name> <npcUuid>`. Entity UUID resolves a loaded NPC in the command dimension; only ActorId crosses into Domain.
- This is an administrative integration slice. Household needs, shared property, pooled resources, kinship, dependants, housing assignment, and household economic decisions are not implemented. No in-game verification is claimed.


## 31. Social need and first in-world interaction loop

- SOCIAL now decays over domain time and has a configurable default priority, threshold and rate. Survival and safety goals can preempt it through the shared decision engine.
- The Minecraft behavior adapter searches the bounded local perception list for a nearby NPC or player, approaches with vanilla navigation, looks toward the participant and gradually satisfies the social need while nearby.
- NPC-to-NPC encounters record small positive opinion, trust and respect deltas in each agent's bounded SocialMemory. This is an initial interaction signal, not a full conversation, friendship, family, faction or diplomacy model.
- Added /fl npc inspect <entityUuid> as an on-demand server query for needs, need scores, current behavior and goal motivation, social-memory size, household and settlement. It resolves only a currently loaded NPC in the command dimension and does not poll agents continuously.
- This is a lightweight first slice. It does not yet negotiate, exchange goods, create obligations or coordinate work. No in-game verification is claimed.


## 32. Work offers and voluntary employment: first domain contract

- A work offer is a proposal with an employer, an optional named candidate, an activity identity, compensation and a validity window. It is not an instruction and does not alter an agent's current goal.
- WorkActivityId is an extensible namespaced identity, not a closed profession enum. The same agent can accept different activities over time; activity does not define the agent's kind or permanently assigned role.
- An offer can be public or addressed to one agent. Acceptance is valid only within its time window, by an eligible agent other than the employer.
- EmploymentContract is created from an accepted offer and preserves the agreed activity and compensation. Completion and termination are explicit immutable lifecycle transitions; a closed agreement cannot be closed again.
- The initial employer identity is ActorId to provide a concrete individual-to-individual contract. Organization-backed employers, offices/authority and collective budgets are separate future relationships; they must not be encoded as NPC subclasses or a profession enum.
- Compensation uses the existing ResourceBundle vocabulary. This does not yet implement a currency, ownership transfer, escrow, payment settlement or a labor market.
- This commit adds pure domain contracts and unit tests only. Offers are not yet persisted, surfaced to NPC decision-making or executable in Minecraft. The next vertical slice must connect offer evaluation to individual motivation, allow acceptance/refusal without forced behavior, and then bind accepted activities to concrete work execution through Minecraft adapters.
- Settlement population remains neutral: populating Oakford does not assign employment or roles.


## 33. Individual economic motivation

- Each agent owns a WorkMotivation value with independent need-for-income and willingness dimensions. This is individual state, not a job, profession, social class or role assignment.
- WorkGoalScorer considers the work goal only when the decision context contains a non-zero utility for an actual opportunity. An agent with no available offer does not wander aimlessly in search of a hard-coded job.
- Opportunity utility is supplied by the simulation boundary; the pure domain scorer does not inspect Minecraft inventories, entities or world state.
- The initial default disposition is moderate. Future profile generation and persistence can vary it based on personal history, traits, household obligations, wealth and preferences.
- This commit adds the scoring seam and tests. It does not yet publish work offers to agents, calculate reward utility from a real offer board, persist the new disposition, or start an activity. Those are the next integration steps.


## 34. Work offer board and agreement lifecycle

- WorkOfferBoard is the first domain aggregate coordinating published offers and accepted contracts. It is independent of Minecraft entities, inventories and command APIs.
- Publishing is idempotent by offer identity. The board exposes a bounded immutable list of currently eligible offers; expired, addressed-to-someone-else and already accepted offers are not available.
- Acceptance is atomic on the authoritative simulation thread: an offer can be accepted once, and an agent can hold at most one active employment contract in this initial model.
- Completion and termination close the agreement and release the employee for another offer. Failed transitions do not mutate the board.
- The one-active-contract rule is an initial invariant, not a permanent limitation. Future contracts may support concurrent household work, gigs, obligations and offices through explicit workload/compatibility rules.
- This aggregate is currently in-memory domain state. Persistence and Minecraft integration are deliberately separate adapters to be added next; no command or NPC behavior should bypass the board to manufacture contracts directly.


## 35. Work opportunity query bounds and agent persistence

- WorkOfferBoard now has a hard maximum of 1,024 published offers and rejects additional publication rather than allowing unbounded growth.
- The per-agent query stops as soon as its requested result limit is reached; it no longer materializes an unbounded stream before applying the limit.
- AgentStatePersistenceAdapter saves and restores the two independent WorkMotivation values. Old NPC saves remain compatible: missing fields receive moderate defaults.
- The board itself is not yet persisted or automatically connected to active NPC goal selection. Those remain the next integration steps.


## 36. Accepted offers are no longer discoverable

- The bounded offer query excludes offers that have already produced an active or historical contract. An accepted opportunity is consumed and cannot continue appearing as an available job.
- Regression coverage verifies that acceptance removes the offer from discovery as well as preventing a second acceptance.
- This corrects a behavioral inconsistency found by CI before adding the board to the live NPC decision loop.
