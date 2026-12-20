package foreverlive.modid.npc.economy;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.economy.resource.ResourceId;
import foreverlive.modid.domain.economy.work.WorkProject;
import foreverlive.modid.domain.economy.work.WorkProjectBoard;
import foreverlive.modid.domain.economy.work.WorkProjectId;
import foreverlive.modid.domain.shared.ActorId;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Versioned world persistence for shared work outcomes and verified contributions. */
public final class WorkProjectSavedData extends SavedData {
    private static final int SCHEMA_VERSION = 1;

    private record ResourceEntry(String id, long amount) {
        private static final Codec<ResourceEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.fieldOf("id").forGetter(ResourceEntry::id),
                Codec.LONG.fieldOf("amount").forGetter(ResourceEntry::amount)
        ).apply(instance, ResourceEntry::new));
    }

    private static final Codec<ResourceBundle> BUNDLE_CODEC = ResourceEntry.CODEC.listOf().xmap(
            entries -> {
                Map<ResourceId, Long> amounts = new LinkedHashMap<>();
                entries.forEach(entry -> amounts.merge(new ResourceId(entry.id()), entry.amount(), Math::addExact));
                return amounts.isEmpty() ? ResourceBundle.empty() : ResourceBundle.of(amounts);
            },
            bundle -> bundle.amounts().entrySet().stream()
                    .map(entry -> new ResourceEntry(entry.getKey().value(), entry.getValue())).toList()
    );

    private record ContributionEntry(String actor, ResourceBundle goods) {
        private static final Codec<ContributionEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.fieldOf("actor").forGetter(ContributionEntry::actor),
                BUNDLE_CODEC.fieldOf("goods").forGetter(ContributionEntry::goods)
        ).apply(instance, ContributionEntry::new));
    }

    private record ProjectEntry(
            String id, String founder, String title, String description, ResourceBundle target,
            long createdAt, ResourceBundle delivered, List<ContributionEntry> contributions,
            String status, long finishedAt
    ) {
        private static final Codec<ProjectEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.fieldOf("id").forGetter(ProjectEntry::id),
                Codec.STRING.fieldOf("founder").forGetter(ProjectEntry::founder),
                Codec.STRING.fieldOf("title").forGetter(ProjectEntry::title),
                Codec.STRING.fieldOf("description").forGetter(ProjectEntry::description),
                BUNDLE_CODEC.fieldOf("target").forGetter(ProjectEntry::target),
                Codec.LONG.fieldOf("created_at").forGetter(ProjectEntry::createdAt),
                BUNDLE_CODEC.fieldOf("delivered").forGetter(ProjectEntry::delivered),
                ContributionEntry.CODEC.listOf().fieldOf("contributions").forGetter(ProjectEntry::contributions),
                Codec.STRING.fieldOf("status").forGetter(ProjectEntry::status),
                Codec.LONG.fieldOf("finished_at").forGetter(ProjectEntry::finishedAt)
        ).apply(instance, ProjectEntry::new));

        static ProjectEntry from(WorkProject project) {
            return new ProjectEntry(project.id().value().toString(), project.founderId().toString(),
                    project.title(), project.description(), project.target(), project.createdAt(),
                    project.deliveredBundle(), project.contributions().entrySet().stream()
                    .map(entry -> new ContributionEntry(entry.getKey().toString(), entry.getValue())).toList(),
                    project.status().name(), project.finishedAt());
        }

        WorkProject toDomain() {
            Map<ActorId, ResourceBundle> byActor = new LinkedHashMap<>();
            for (ContributionEntry contribution : contributions) {
                if (byActor.putIfAbsent(ActorId.parse(contribution.actor()), contribution.goods()) != null) {
                    throw new IllegalArgumentException("Duplicate project contributor");
                }
            }
            return WorkProject.restore(new WorkProjectId(UUID.fromString(id)), ActorId.parse(founder),
                    title, description, target, createdAt, delivered, byActor,
                    WorkProject.Status.valueOf(status), finishedAt);
        }
    }

    private record StoredProjects(int schemaVersion, List<ProjectEntry> projects) {
        private static final Codec<StoredProjects> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.INT.fieldOf("schema_version").forGetter(StoredProjects::schemaVersion),
                ProjectEntry.CODEC.listOf().fieldOf("projects").forGetter(StoredProjects::projects)
        ).apply(instance, StoredProjects::new));
    }

    private static final Codec<WorkProjectSavedData> CODEC = StoredProjects.CODEC.xmap(
            WorkProjectSavedData::new,
            data -> new StoredProjects(SCHEMA_VERSION,
                    data.board.allProjects().stream().map(ProjectEntry::from).toList())
    );

    private static final SavedDataType<WorkProjectSavedData> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath("forever_live", "work_projects"),
            WorkProjectSavedData::new,
            CODEC,
            null
    );

    private final WorkProjectBoard board = new WorkProjectBoard();

    public WorkProjectSavedData() { }

    private WorkProjectSavedData(StoredProjects stored) {
        if (stored.schemaVersion() != SCHEMA_VERSION) {
            throw new IllegalArgumentException("Unsupported work project schema: " + stored.schemaVersion());
        }
        board.restoreSnapshot(stored.projects().stream().map(ProjectEntry::toDomain).toList());
    }

    public static WorkProjectSavedData get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    public WorkProjectBoard board() { return board; }
    public void markChanged() { setDirty(); }
}
