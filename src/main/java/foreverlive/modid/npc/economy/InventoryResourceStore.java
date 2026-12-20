package foreverlive.modid.npc.economy;

import foreverlive.modid.domain.economy.resource.ResourceBundle;
import foreverlive.modid.domain.economy.resource.ResourceId;
import foreverlive.modid.domain.economy.resource.ResourceSnapshot;
import foreverlive.modid.domain.economy.resource.ResourceStore;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.BooleanSupplier;

/**
 * Minecraft adapter exposing an NPC's physical inventory as economic goods.
 *
 * <p>The inventory remains the source of truth. No shadow inventory is retained:
 * snapshots are rebuilt from the current ItemStacks and mutations are applied
 * directly to the SimpleContainer.</p>
 *
 * <p>All methods are server-authoritative and must be called on the logical
 * server thread. Resource identity currently represents an item registry ID;
 * component-sensitive recipe matching belongs to the later crafting adapter.</p>
 */
public final class InventoryResourceStore implements ResourceStore {
    private final SimpleContainer inventory;
    private final BooleanSupplier serverSide;
    private final Consumer<ResourceSnapshot> snapshotListener;

    private long revision;
    private ResourceBundle lastObservedContents;

    public InventoryResourceStore(SimpleContainer inventory, BooleanSupplier serverSide) {
        this(inventory, serverSide, ignored -> {});
    }

    public InventoryResourceStore(
            SimpleContainer inventory,
            BooleanSupplier serverSide,
            Consumer<ResourceSnapshot> snapshotListener
    ) {
        this.inventory = Objects.requireNonNull(inventory, "inventory");
        this.serverSide = Objects.requireNonNull(serverSide, "serverSide");
        this.snapshotListener = Objects.requireNonNull(snapshotListener, "snapshotListener");
    }

    @Override
    public ResourceSnapshot snapshot() {
        ensureServerSide();
        ResourceBundle contents = readContents();
        boolean changed = lastObservedContents == null
                ? !contents.isEmpty()
                : !lastObservedContents.equals(contents);
        if (changed) revision++;
        lastObservedContents = contents;
        ResourceSnapshot snapshot = new ResourceSnapshot(revision, contents);
        if (changed) snapshotListener.accept(snapshot);
        return snapshot;
    }

    @Override
    public boolean tryConsume(ResourceBundle cost) {
        ensureServerSide();
        Objects.requireNonNull(cost, "cost");
        if (cost.isEmpty()) return true;

        // Validate the complete request before touching any slot.
        ResourceBundle available = readContents();
        if (!new ResourceSnapshot(revision, available).contains(cost)) {
            return false;
        }

        for (Map.Entry<ResourceId, Long> requested : cost.amounts().entrySet()) {
            long remaining = requested.getValue();
            for (int slot = 0; slot < inventory.getContainerSize() && remaining > 0L; slot++) {
                ItemStack stack = inventory.getItem(slot);
                if (stack.isEmpty() || !resourceIdOf(stack).equals(requested.getKey())) {
                    continue;
                }

                int removed = (int) Math.min(remaining, stack.getCount());
                stack.shrink(removed);
                remaining -= removed;
            }

            // The preflight guarantees this cannot happen on the single server thread.
            if (remaining != 0L) {
                throw new IllegalStateException("Inventory changed during atomic resource consumption");
            }
        }

        inventory.setChanged();
        markMutated();
        return true;
    }

    @Override
    public boolean tryStore(ResourceBundle goods) {
        ensureServerSide();
        Objects.requireNonNull(goods, "goods");
        if (goods.isEmpty()) return true;

        // Preserve the original state for defensive rollback if the final commit unexpectedly fails.
        SimpleContainer original = copyInventory();
        // Resolve every item and simulate the complete insertion in a private copy.
        Map<ResourceId, Item> resolvedItems = new LinkedHashMap<>();
        SimpleContainer staged = copyInventory();

        for (Map.Entry<ResourceId, Long> entry : goods.amounts().entrySet()) {
            long amount = entry.getValue();
            if (amount > Integer.MAX_VALUE) return false;

            Item item = resolveItem(entry.getKey());
            if (item == null || item == Items.AIR) return false;
            resolvedItems.put(entry.getKey(), item);

            ItemStack remainder = staged.addItem(new ItemStack(item, Math.toIntExact(amount)));
            if (!remainder.isEmpty()) return false;
        }

        // No inventory mutation has occurred before this point.
        for (Map.Entry<ResourceId, Item> entry : resolvedItems.entrySet()) {
            long amount = goods.amountOf(entry.getKey());
            ItemStack remainder = inventory.addItem(new ItemStack(entry.getValue(), (int) amount));
            if (!remainder.isEmpty()) {
                // Defensive rollback; normal single-threaded execution cannot reach this path.
                restoreInventory(original);
                throw new IllegalStateException("Inventory changed during atomic resource storage");
            }
        }

        inventory.setChanged();
        markMutated();
        return true;
    }

    private SimpleContainer copyInventory() {
        SimpleContainer copy = new SimpleContainer(inventory.getContainerSize());
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            copy.setItem(slot, inventory.getItem(slot).copy());
        }
        return copy;
    }

    private void restoreInventory(SimpleContainer snapshot) {
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            inventory.setItem(slot, snapshot.getItem(slot).copy());
        }
        inventory.setChanged();
    }

    private ResourceBundle readContents() {
        Map<ResourceId, Long> amounts = new LinkedHashMap<>();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (!stack.isEmpty()) {
                amounts.merge(resourceIdOf(stack), (long) stack.getCount(), Math::addExact);
            }
        }
        return amounts.isEmpty() ? ResourceBundle.empty() : ResourceBundle.of(amounts);
    }

    private static ResourceId resourceIdOf(ItemStack stack) {
        return new ResourceId(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
    }

    private static Item resolveItem(ResourceId id) {
        Identifier location;
        try {
            location = Identifier.parse(id.value());
        } catch (IllegalArgumentException exception) {
            return null;
        }
        return BuiltInRegistries.ITEM.getOptional(location).orElse(null);
    }

    private void markMutated() {
        revision++;
        lastObservedContents = readContents();
        snapshotListener.accept(new ResourceSnapshot(revision, lastObservedContents));
    }

    private void ensureServerSide() {
        if (!serverSide.getAsBoolean()) {
            throw new IllegalStateException("NPC resource inventory is only accessible on the logical server");
        }
    }
}
