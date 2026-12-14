package su.nightexpress.excellentshop.shop.menu.context;

import org.bukkit.inventory.ItemStack;
import su.nightexpress.excellentshop.api.product.Product;

// The original stack, product and units always move together, even if the shop price changes.
public final class SellItemContext {
    private final Product product;
    private final int units;
    private final ItemStack stack;
    private final byte[] encoded;

    public SellItemContext(Product product, int units, ItemStack source) {
        this.product = product;
        this.units = units;
        this.stack = source.clone();
        this.stack.setAmount(Math.multiplyExact(units, product.getUnitSize()));
        this.encoded = this.stack.serializeAsBytes();
    }

    public Product getProduct() { return this.product; }
    public int getUnits() { return this.units; }
    public boolean hasOriginalUnitSize() {
        return (long) this.units * this.product.getUnitSize() == this.stack.getAmount();
    }
    public ItemStack copy() { return this.stack.clone(); }
    public boolean matches(ItemStack other) { return this.stack.getAmount() == other.getAmount() && this.similar(other); }
    public boolean similar(ItemStack other) { return this.stack.isSimilar(other); }
    public byte[] encoded() { return this.encoded; }
}
