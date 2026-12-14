package su.nightexpress.excellentshop.shop.menu.context;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import org.bukkit.inventory.ItemStack;
import org.jspecify.annotations.Nullable;
import su.nightexpress.excellentshop.api.product.Product;

public final class SellContext {
    private final int maxSize;
    private final Map<Integer, SellItemContext> slots = new LinkedHashMap<>();
    private volatile Preview preview;
    private volatile boolean storageRendered;
    private static final boolean PROFILE = Boolean.getBoolean("excellentshop.profileSellGui");
    private long lookupTime, pricingTime, loreTime, packetTime;
    private int renders, windows;

    public void markStorageRendered() { this.storageRendered = true; }
    public boolean hasRenderedStorage() { return this.storageRendered; }

    public static long timestamp() { return PROFILE ? System.nanoTime() : 0; }

    public synchronized void recordRender(long start, long found, long priced, long end) {
        this.lookupTime += found - start;
        this.pricingTime += priced - found;
        this.loreTime += end - priced;
        this.renders++;
    }

    public synchronized void recordWindow(long start) {
        this.packetTime += System.nanoTime() - start;
        this.windows++;
    }

    public synchronized String profile() {
        return "SellGUI slots=" + this.renders + " lookup_us=" + this.lookupTime / 1000
            + " prices_us=" + this.pricingTime / 1000 + " lore_placeholders_us=" + this.loreTime / 1000
            + " windows=" + this.windows + " window_processing_inclusive_us=" + this.packetTime / 1000;
    }
    private boolean checkingOut;
    private boolean closed;
    private boolean opened;

    public SellContext(int maxSize) {
        this.maxSize = maxSize;
    }

    private record Preview(int tick, SellProductIndex index) {}

    public SellProductIndex preview(int tick, Supplier<Collection<? extends Product>> loader) {
        Preview snapshot = this.preview;
        if (snapshot == null || snapshot.tick() != tick) {
            snapshot = new Preview(tick, new SellProductIndex(loader.get()));
            this.preview = snapshot;
        }
        return snapshot.index();
    }

    public boolean markOpened() {
        if (this.opened) return false;
        this.opened = true;
        return true;
    }

    public boolean isEmpty() { return this.slots.isEmpty(); }
    public boolean isLocked() { return this.closed || this.checkingOut; }
    public boolean isClosed() { return this.closed; }
    public boolean beginCheckout() {
        if (this.isLocked() || this.isEmpty()) return false;
        this.checkingOut = true;
        return true;
    }

    public boolean close() {
        if (this.closed) return false;
        this.closed = true;
        this.preview = null;
        return !this.checkingOut;
    }

    public Collection<SellItemContext> getItems() { return List.copyOf(this.slots.values()); }
    public SellItemContext get(int index) { return this.slots.get(index); }
    public int units(Product product) {
        return this.slots.values().stream().filter(row -> row.getProduct() == product)
            .mapToInt(SellItemContext::getUnits).sum();
    }

    public record Change(Map<Integer, SellItemContext> slots, List<Integer> affected, int amount) {
        public List<byte[]> encoded() {
            return slots.values().stream().map(SellItemContext::encoded).toList();
        }
    }

    // Prepare everything (including serialization) before touching either inventory.
    public @Nullable Change add(Product product, ItemStack source, int units) {
        if (this.isLocked() || units <= 0 || product.getUnitSize() <= 0) return null;
        int limit = Math.min(product.getMaxUnitsInStack(), source.getMaxStackSize() / product.getUnitSize());
        int requested = Math.min(units, source.getAmount() / product.getUnitSize());
        if (limit <= 0 || requested <= 0) return null;
        var next = new LinkedHashMap<>(this.slots);
        List<Integer> changed = new ArrayList<>();
        int left = requested;
        for (var entry : this.slots.entrySet()) {
            SellItemContext row = entry.getValue();
            if (row.getProduct() != product || !row.hasOriginalUnitSize() || !row.similar(source)) continue;
            int take = Math.min(left, limit - row.getUnits());
            if (take <= 0) continue;
            next.put(entry.getKey(), new SellItemContext(product, row.getUnits() + take, source));
            changed.add(entry.getKey());
            left -= take;
            if (left == 0) break;
        }
        for (int i = 0; left > 0 && i < this.maxSize; i++) {
            if (next.containsKey(i)) continue;
            int take = Math.min(limit, left);
            next.put(i, new SellItemContext(product, take, source));
            changed.add(i);
            left -= take;
        }
        if (left == requested) return null;
        return new Change(next, changed, (requested - left) * product.getUnitSize());
    }

    public @Nullable Change remove(int index, ItemStack displayed) {
        SellItemContext row = this.slots.get(index);
        if (this.isLocked() || row == null || !row.matches(displayed)) return null;
        var next = new LinkedHashMap<>(this.slots);
        next.remove(index);
        return new Change(next, List.of(index), displayed.getAmount());
    }

    public void apply(Change change) {
        this.slots.clear();
        this.slots.putAll(change.slots());
    }
}
