package foreverlive.modid.domain.economy.work;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** World/domain registry for active and historical shared work projects. */
public final class WorkProjectBoard {
    private final Map<WorkProjectId, WorkProject> projects = new LinkedHashMap<>();

    public void post(WorkProject project) {
        Objects.requireNonNull(project, "project");
        if (projects.putIfAbsent(project.id(), project) != null) {
            throw new IllegalArgumentException("Project id has already been used");
        }
    }

    public void restoreSnapshot(Collection<WorkProject> restoredProjects) {
        Objects.requireNonNull(restoredProjects, "restoredProjects");
        Map<WorkProjectId, WorkProject> restored = new LinkedHashMap<>();
        for (WorkProject project : restoredProjects) {
            if (restored.putIfAbsent(project.id(), project) != null) {
                throw new IllegalArgumentException("Duplicate persisted project id");
            }
        }
        projects.clear();
        projects.putAll(restored);
    }

    public Optional<WorkProject> find(WorkProjectId id) {
        return Optional.ofNullable(projects.get(Objects.requireNonNull(id, "id")));
    }

    public List<WorkProject> openProjects() {
        return projects.values().stream()
                .filter(project -> project.status() == WorkProject.Status.OPEN)
                .toList();
    }

    public Collection<WorkProject> allProjects() {
        return List.copyOf(projects.values());
    }
}
