package foreverlive.modid.npc.social;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import foreverlive.modid.domain.economy.resource.ResourceId;
import foreverlive.modid.domain.shared.ActorId;
import foreverlive.modid.domain.social.SocialRequest;
import foreverlive.modid.domain.social.SocialRequestBoard;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.List;

/** Persistence adapter for social requests. Requests are stored globally but delivered only in-person. */
public final class SocialRequestSavedData extends SavedData {
    private record Entry(String id, String author, String kind, String resource, long amount,
                         long createdAt, long expiresAt, String status, String responder, long resolvedAt) {
        private static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.fieldOf("id").forGetter(Entry::id),
                Codec.STRING.fieldOf("author").forGetter(Entry::author),
                Codec.STRING.fieldOf("kind").forGetter(Entry::kind),
                Codec.STRING.fieldOf("resource").forGetter(Entry::resource),
                Codec.LONG.fieldOf("amount").forGetter(Entry::amount),
                Codec.LONG.fieldOf("created_at").forGetter(Entry::createdAt),
                Codec.LONG.fieldOf("expires_at").forGetter(Entry::expiresAt),
                Codec.STRING.fieldOf("status").forGetter(Entry::status),
                Codec.STRING.fieldOf("responder").forGetter(Entry::responder),
                Codec.LONG.fieldOf("resolved_at").forGetter(Entry::resolvedAt)
        ).apply(instance, Entry::new));

        static Entry from(SocialRequest request) {
            return new Entry(request.id(), request.authorId().toString(), request.kind().name(),
                    request.resourceId().value(), request.amount(), request.createdAt(), request.expiresAt(),
                    request.status().name(), request.responderId() == null ? "" : request.responderId().toString(),
                    request.resolvedAt());
        }

        SocialRequest toDomain() {
            return new SocialRequest(id, ActorId.parse(author), SocialRequest.Kind.valueOf(kind),
                    new ResourceId(resource), amount, createdAt, expiresAt, SocialRequest.Status.valueOf(status),
                    responder.isBlank() ? null : ActorId.parse(responder), resolvedAt);
        }
    }

    private record Stored(List<Entry> requests) {
        private static final Codec<Stored> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Entry.CODEC.listOf().fieldOf("requests").forGetter(Stored::requests)
        ).apply(instance, Stored::new));
    }

    private static final Codec<SocialRequestSavedData> CODEC = Stored.CODEC.xmap(
            SocialRequestSavedData::new,
            data -> new Stored(data.board.all().stream().map(Entry::from).toList()));

    private static final SavedDataType<SocialRequestSavedData> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath("forever_live", "social_requests"),
            SocialRequestSavedData::new, CODEC, null);

    private final SocialRequestBoard board = new SocialRequestBoard();

    public SocialRequestSavedData() { }

    private SocialRequestSavedData(Stored stored) {
        board.restore(stored.requests().stream().limit(2_048).map(entry -> {
            try { return entry.toDomain(); }
            catch (RuntimeException invalid) { return null; }
        }).filter(java.util.Objects::nonNull).toList());
    }

    public static SocialRequestSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    public SocialRequestBoard board() { return board; }
    public void markChanged() { setDirty(); }
}
