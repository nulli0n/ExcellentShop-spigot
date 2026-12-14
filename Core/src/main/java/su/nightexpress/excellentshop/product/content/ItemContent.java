package su.nightexpress.excellentshop.product.content;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import su.nightexpress.excellentshop.api.UnitUtils;
import su.nightexpress.excellentshop.api.product.ContentType;
import su.nightexpress.excellentshop.api.product.ProductContent;
import su.nightexpress.excellentshop.exception.ProductLoadException;
import su.nightexpress.excellentshop.util.ShopUtils;
import su.nightexpress.nightcore.config.FileConfig;
import su.nightexpress.nightcore.integration.item.AdaptedItem;
import su.nightexpress.nightcore.integration.item.ItemBridge;
import su.nightexpress.nightcore.integration.item.bukkit.BukkitItemProvider;
import su.nightexpress.nightcore.integration.item.bukkit.VanillaItemDefinitionProvider;
import su.nightexpress.nightcore.integration.item.codec.AdaptedItemCodec;

public class ItemContent extends ProductContent {

    private final AdaptedItem adaptedItem;
    // Private comparison template only. Never hand this mutable stack to a menu or inventory.
    private volatile @Nullable ItemStack vanillaTemplate;

    private boolean compareNbt;

    public ItemContent(@NonNull AdaptedItem adaptedItem, boolean compareNbt) {
        super(ContentType.ITEM);
        this.adaptedItem = adaptedItem;
        this.compareNbt = compareNbt;
    }

    @Nullable
    public static ItemContent read(@NonNull FileConfig config, @NonNull String path) throws ProductLoadException {
        //updateVanillaConfig(config, path);

        AdaptedItem adaptedItem = config.get(path + ".Item", AdaptedItemCodec.INSTANCE);
        boolean compareNbt = config.getBoolean(path + ".Item.CompareNBT");

        if (adaptedItem == null) {
            throw new ProductLoadException("Failed to load adapted item from config at path: " + path);
        }

        return new ItemContent(adaptedItem, compareNbt);
    }

    /* private static void updateVanillaConfig(@NonNull FileConfig config, @NonNull String path) {
        if (config.contains(path + ".Content.Item")) {
            String tagString = String.valueOf(config.getString(path + ".Content.Item"));
    
            ItemTag tag = new ItemTag(tagString, -1);
            ItemStack itemStack = tag.getItemStack();
            if (itemStack == null) {
                ErrorHandler.configError("Could not update itemstack '" + tagString + "'!", config, path);
            }
    
            config.remove(path + ".Content.Item");
            config.set(path + ".ItemTag", new ItemTag(tagString, Version.getCurrent().getDataVersion()));
        }
    
        if (config.contains(path + ".ItemTag")) {
            ItemTag tag = ItemTag.read(config, path + ".ItemTag");
            boolean respectMeta = config.getBoolean(path + ".Item_Meta_Enabled");
    
            config.remove(path + ".ItemTag");
            config.remove(path + ".Item_Meta_Enabled");
    
            BukkitItem vanillaStack = new BukkitItem(tag);
            config.set(path + ".Item", vanillaStack);
            config.set(path + ".Item.CompareNBT", respectMeta);
        }
    } */

    @Override
    public void write(@NonNull FileConfig config, @NonNull String path) {
        config.set(path + ".Item", this.adaptedItem);
        config.set(path + ".Item.CompareNBT", this.compareNbt);
    }

    @NonNull
    public ItemStack getPreview() {
        return this.getItem();
    }

    @Override
    public void delivery(@NonNull Inventory inventory, int count) {
        var result = ShopUtils.addItem(inventory, this.getItem(), UnitUtils.unitsToAmount(this.getUnitAmount(), count));
        if (result.isEmpty()) return;

        Location location = inventory.getLocation();
        World world = location == null ? null : location.getWorld();
        if (location != null && world != null) {
            result.values().forEach(itemStack -> world.dropItemNaturally(location, itemStack));
        }
    }

    @Override
    public void take(@NonNull Inventory inventory, int count) {
        ShopUtils.takeItem(inventory, this::isItemMatches, UnitUtils.unitsToAmount(this.getUnitAmount(), count));
    }

    @Override
    public int count(@NonNull Inventory inventory) {
        return ShopUtils.countItem(inventory, this::isItemMatches);
    }

    @Override
    public boolean hasSpace(@NonNull Inventory inventory) {
        return this.countSpace(inventory) >= this.getUnitAmount();
    }

    @Override
    public int countSpace(@NonNull Inventory inventory) {
        return ShopUtils.countItemSpace(inventory, this::isItemMatches, this.getItem().getMaxStackSize());
    }

    @Override
    public int getUnitAmount() {
        return this.adaptedItem.getAmount();
    }

    @Override
    public int getMaxStackSize() {
        ItemStack template = this.vanillaTemplate;
        if (template != null) return template.getMaxStackSize();
        return this.adaptedItem.createOptional().map(ItemStack::getMaxStackSize).orElse(1);
    }

    @Override
    public int getMaxUnitsInStack() {
        return this.getMaxStackSize() / this.getUnitAmount();
    }

    // Only fixed native templates can be indexed. Other providers may match multiple materials.
    public org.bukkit.@Nullable Material getIndexedMaterial() {
        ItemStack template = this.vanillaTemplate;
        return template != null && ItemBridge.get().isNative(this.adaptedItem.getProvider()) ? template.getType() : null;
    }

    public boolean hasDifferentVanillaMaterial(@NonNull ItemStack other) {
        ItemStack template = this.vanillaTemplate;
        return template != null && template.getType() != other.getType()
            && ItemBridge.get().isNative(this.adaptedItem.getProvider());
    }

    @Override
    public boolean isItemMatches(@NonNull ItemStack other) {
        if (!this.isValid()) return false;

        if (ItemBridge.get().isNative(this.adaptedItem.getProvider())) {
            ItemStack itemStack = this.vanillaTemplate;
            if (itemStack == null) itemStack = this.getItem();
            if (itemStack.getType() != other.getType()) return false;
            return !this.compareNbt || itemStack.isSimilar(other);
        }

        return this.adaptedItem.isChildren(other);
    }

    @NonNull
    public ItemStack getItem() {
        ItemStack itemStack = this.adaptedItem.createItem();
        if (itemStack == null)
            throw new IllegalStateException(
                "Could not produce ItemStack from the AdaptedItem. Check #isValid before calling this method.");

        return itemStack;
    }

    @Override
    @NonNull
    public String getName() {
        return this.adaptedItem.getProviderId();
    }

    @Override
    public boolean isValid() {
        if (this.vanillaTemplate != null) return true;
        var provider = this.adaptedItem.getProvider();
        if (provider == BukkitItemProvider.INSTANCE || provider == VanillaItemDefinitionProvider.INSTANCE) {
            ItemStack template = this.adaptedItem.createItem();
            this.vanillaTemplate = template;
            return template != null;
        }
        return this.adaptedItem.isValid();
    }

    @Override
    public boolean isPhysical() {
        return true;
    }

    @NonNull
    public AdaptedItem getAdaptedItem() {
        return this.adaptedItem;
    }

    public boolean isCompareNbt() {
        return compareNbt;
    }

    public void setCompareNbt(boolean compareNbt) {
        this.compareNbt = compareNbt;
    }
}
