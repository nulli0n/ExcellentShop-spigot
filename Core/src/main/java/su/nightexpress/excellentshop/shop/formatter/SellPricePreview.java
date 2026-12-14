package su.nightexpress.excellentshop.shop.formatter;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import su.nightexpress.excellentshop.product.AbstractProduct;
import su.nightexpress.excellentshop.product.content.ItemContent;

/** One lazy inventory snapshot for the duration of a single shop page render. */
public final class SellPricePreview {
    private Map<Material, List<ItemStack>> byMaterial;

    public double price(AbstractProduct<?> product, Player player) {
        if (!(product.getContent() instanceof ItemContent content)) return product.getFinalSellAllPrice(player);
        Material type = content.getIndexedMaterial();
        if (type == null) return product.getFinalSellAllPrice(player);

        if (this.byMaterial == null) {
            this.byMaterial = new EnumMap<>(Material.class);
            // Match countUnits(Inventory), including equipped slots.
            for (ItemStack stack : player.getInventory().getContents()) {
                if (stack == null || stack.getAmount() <= 0) continue;
                this.byMaterial.computeIfAbsent(stack.getType(), ignored -> new ArrayList<>()).add(stack);
            }
        }

        int amount = 0;
        for (ItemStack stack : this.byMaterial.getOrDefault(type, List.of())) {
            if (content.isItemMatches(stack)) amount += stack.getAmount();
        }
        int units = product.countUnits(amount);
        if (units <= 0) return 0D;
        int sellable = product.getMaxSellableUnitsForSelection(player, units);
        return sellable <= 0 ? 0D : sellable * product.getFinalSellPrice(player);
    }

    public <P extends AbstractProduct<?>> ProductFormatter<P> forPage(ProductFormatter<P> formatter) {
        return formatter.withVariable("sell_all_price",
            (product, player) -> product.getCurrency().format(this.price(product, player)));
    }
}
