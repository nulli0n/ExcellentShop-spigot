package su.nightexpress.excellentshop.shop.menu.context;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.bukkit.Material;
import su.nightexpress.excellentshop.api.product.Product;
import su.nightexpress.excellentshop.product.content.ItemContent;

public final class SellProductIndex {
    private record Entry(int order, Product product) {}
    private final Map<Material, List<Entry>> byType = new EnumMap<>(Material.class);
    private final List<Entry> dynamic = new ArrayList<>();
    private final Map<Material, List<Product>> candidates = new EnumMap<>(Material.class);

    public SellProductIndex(Collection<? extends Product> products) {
        int order = 0;
        for (Product product : products) {
            Material type = product.getContent() instanceof ItemContent item ? item.getIndexedMaterial() : null;
            List<Entry> bucket = type == null ? this.dynamic : this.byType.computeIfAbsent(type, ignored -> new ArrayList<>());
            bucket.add(new Entry(order++, product));
        }
    }

    public synchronized List<Product> candidates(Material type) {
        return this.candidates.computeIfAbsent(type, material -> {
            // Keep the original iteration order for equal prices and overlapping providers.
            List<Entry> fixed = this.byType.getOrDefault(material, List.of());
            List<Product> result = new ArrayList<>(fixed.size() + this.dynamic.size());
            int i = 0;
            for (Entry entry : fixed) {
                while (i < this.dynamic.size() && this.dynamic.get(i).order() < entry.order()) {
                    result.add(this.dynamic.get(i++).product());
                }
                result.add(entry.product());
            }
            while (i < this.dynamic.size()) result.add(this.dynamic.get(i++).product());
            return List.copyOf(result);
        });
    }
}
