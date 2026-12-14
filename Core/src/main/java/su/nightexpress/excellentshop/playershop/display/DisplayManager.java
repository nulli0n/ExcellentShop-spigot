package su.nightexpress.excellentshop.playershop.display;


import java.util.HashMap;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.inventory.ItemStack;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import su.nightexpress.excellentshop.api.packet.display.DisplayAdapter;
import su.nightexpress.excellentshop.api.packet.display.DisplaySettings;
import su.nightexpress.excellentshop.api.packet.display.FakeDisplay;
import su.nightexpress.excellentshop.api.packet.display.FakeEntity;
import su.nightexpress.excellentshop.api.packet.display.FakeType;
import su.nightexpress.excellentshop.playershop.ChestShopModule;
import su.nightexpress.excellentshop.playershop.impl.ChestProduct;
import su.nightexpress.excellentshop.playershop.impl.ChestShop;
import su.nightexpress.excellentshop.playershop.impl.Showcase;
import su.nightexpress.excellentshop.shop.formatter.ProductFormatter;
import su.nightexpress.nightcore.util.LocationUtil;
import su.nightexpress.nightcore.util.placeholder.CommonPlaceholders;
import su.nightexpress.nightcore.util.placeholder.PlaceholderContext;
import su.nightexpress.nightcore.util.text.night.wrapper.TagWrappers;

public class DisplayManager {

    private final ChestShopModule                module;
    private final DisplayAdapter                 adapter;
    private final ProductFormatter<ChestProduct> formatter;

    private static final class ShopDisplay extends FakeDisplay {
        private final Map<UUID, String> texts = new HashMap<>();
        private ItemStack item;
        private ItemStack showcase;
    }

    private final Map<ChestShop, ShopDisplay> displayMap;

    private final double viewRange;
    private final int    itemChangeInterval;

    public DisplayManager(@NonNull ChestShopModule module,
                          @NonNull DisplayAdapter adapter,
                          @NonNull ProductFormatter<ChestProduct> formatter) {
        this.module = module;
        this.adapter = adapter;
        this.formatter = formatter;

        this.displayMap = new ConcurrentHashMap<>();

        this.viewRange = adapter.getSettings().getVisibleDistance();
        this.itemChangeInterval = adapter.getSettings().getItemChangeInterval();
    }

    public boolean isEnabled() {
        return this.viewRange > 0;
    }

    public boolean areHologramsEnabled() {
        return this.isEnabled() && this.adapter.getSettings().isHologramEnabled();
    }

    public void clear() {
        this.displayMap.values().forEach(this::destroy);
        this.displayMap.clear();
    }

    private void destroy(ShopDisplay display) {
        this.removeAbsent(display, Map.of());
    }

    private void removeAbsent(ShopDisplay display, Map<UUID, Player> viewers) {
        for (UUID id : display.getViewerIds()) {
            if (viewers.containsKey(id)) continue;
            Player player = Bukkit.getPlayer(id);
            if (player != null) this.adapter.sendDestroyPacket(player, display.getIDs());
            display.removeViewer(id);
            display.texts.remove(id);
        }
    }

    public void removeForViewer(@NonNull Player player) {
        this.displayMap.values().forEach(display -> this.removeForViewer(player, display));
    }

    public void removeForViewer(@NonNull Player player, @NonNull FakeDisplay display) {
        if (!display.isViewer(player)) return;

        display.removeViewer(player);
        if (display instanceof ShopDisplay shopDisplay) shopDisplay.texts.remove(player.getUniqueId());
        this.adapter.sendDestroyPacket(player, display.getIDs());
    }

    public void remove(@NonNull ChestShop shop) {
        ShopDisplay display = this.displayMap.remove(shop);
        if (display != null) this.destroy(display);
    }

    public void remake(@NonNull ChestShop shop) {
        this.remove(shop);
        this.render(shop);
    }

    private ShopDisplay createDisplay(ChestShop shop) {
        ShopDisplay display = new ShopDisplay();

        Block block = shop.getBlock();
        double height = block.getBoundingBox().getHeight();
        double heightGap = 1D - height;

        Location shopLocation = LocationUtil.setCenter2D(block.getLocation());
        Location itemLocation = shopLocation.clone().add(0, height, 0);
        Location showcaseLocation = shopLocation.clone().add(0, (-0.35D - heightGap) + 1.7, 0);

        if (this.areHologramsEnabled()) {
            double textHeight = shop.hasProducts() ? 1.5D : 1D;
            Location textLocation = shopLocation.clone().add(0, (textHeight - heightGap) + 0.3, 0);
            display.addFakeEntity(FakeType.TEXT, textLocation);
        }
        display.addFakeEntity(FakeType.ITEM, itemLocation);
        display.addFakeEntity(FakeType.SHOWCASE, showcaseLocation);

        return display;
    }

    public void renderNearby() {
        if (!this.isEnabled()) return;

        Map<ChestShop, Map<UUID, Player>> nearby = new HashMap<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            Location location = player.getLocation();
            this.module.lookup().worldLookup(player.getWorld()).ifPresent(world ->
                world.forEachNearbyChunk(location.getBlockX(), location.getBlockZ(), this.viewRange, shop -> {
                    if (shop.isAccessible() && this.inRange(shop, location)) {
                        nearby.computeIfAbsent(shop, key -> new HashMap<>()).put(player.getUniqueId(), player);
                    }
                }));
        }

        this.displayMap.keySet().removeIf(shop -> {
            if (nearby.containsKey(shop)) return false;
            this.destroy(this.displayMap.get(shop));
            return true;
        });
        nearby.forEach(this::render);
    }

    private boolean inRange(ChestShop shop, Location location) {
        var pos = shop.getBlockPos();
        double dx = location.getX() - pos.getX();
        double dy = location.getY() - pos.getY();
        double dz = location.getZ() - pos.getZ();
        return dx * dx + dy * dy + dz * dz <= this.viewRange * this.viewRange;
    }

    // Immediate updates on activation and edits can happen before the shop enters the index.
    public void render(@NonNull ChestShop shop) {
        if (!this.isEnabled() || !shop.isAccessible()) return;

        Map<UUID, Player> viewers = new HashMap<>();
        var world = shop.getBlock().getWorld();
        var candidates = this.viewRange <= 128
            ? world.getNearbyPlayers(shop.getBlock().getLocation(), this.viewRange + 1)
            : world.getPlayers();
        for (Player player : candidates) {
            if (this.inRange(shop, player.getLocation())) viewers.put(player.getUniqueId(), player);
        }
        this.render(shop, viewers);
    }

    private void render(ChestShop shop, Map<UUID, Player> viewers) {
        if (viewers.isEmpty() || !shop.isAccessible()) {
            this.remove(shop);
            return;
        }

        ShopDisplay display = this.displayMap.computeIfAbsent(shop, this::createDisplay);
        this.removeAbsent(display, viewers);

        List<ChestProduct> products = shop.getValidProducts();
        int index = display.getTickCount() % Math.max(1, this.itemChangeInterval) == 0
            ? display.nextProductIndex() : display.getProductIndex();
        if (index >= products.size()) index = display.resetProductIndex();

        ChestProduct product = products.isEmpty() ? null : products.get(index);
        Showcase showcase = product == null ? null : shop.getShowcase();
        ItemStack item = product == null ? null : product.getPreview();
        ItemStack frame = showcase == null ? null : showcase.getDisplayItem().getItemStack();
        boolean itemChanged = !Objects.equals(display.item, item);
        boolean frameChanged = !Objects.equals(display.showcase, frame);
        FakeEntity textEntity = display.getFakeEntity(FakeType.TEXT);
        FakeEntity itemEntity = display.getFakeEntity(FakeType.ITEM);
        FakeEntity frameEntity = display.getFakeEntity(FakeType.SHOWCASE);

        for (Player player : viewers.values()) {
            UUID id = player.getUniqueId();
            boolean spawn = !display.isViewer(player);
            if (textEntity != null && shop.isHologramEnabled()) {
                String text = this.getDisplayText(player, shop, product);
                String previous = display.texts.get(id);
                if (!text.equals(previous)) {
                    this.adapter.sendHologramPackets(player, textEntity, previous == null, text);
                    display.texts.put(id, text);
                }
            }
            else if (textEntity != null && display.texts.remove(id) != null) {
                this.adapter.sendDestroyPacket(player, Set.of(textEntity.getId()));
            }

            if (item != null && (spawn || itemChanged)) {
                this.adapter.sendItemPackets(player, itemEntity, spawn || display.item == null, item);
            }
            else if (!spawn && item == null && display.item != null) {
                this.adapter.sendDestroyPacket(player, Set.of(itemEntity.getId()));
            }
            if (frame != null && (spawn || frameChanged)) {
                this.adapter.sendShowcasePackets(player, frameEntity, spawn || display.showcase == null, frame);
            }
            else if (!spawn && frame == null && display.showcase != null) {
                this.adapter.sendDestroyPacket(player, Set.of(frameEntity.getId()));
            }
            display.addViewer(player);
        }

        if (itemChanged) display.item = item == null ? null : item.clone();
        if (frameChanged) display.showcase = frame == null ? null : frame.clone();
        display.tick();
    }

    @NonNull
    private String getDisplayText(@NonNull Player player, @NonNull ChestShop shop, @Nullable ChestProduct product) {
        List<String> text;
        DisplaySettings settings = this.adapter.getSettings();

        if (!shop.hasProducts()) {
            text = settings.getUnconfiguredShopHologram();
        }
        else if (shop.isRentable() && !shop.isRented()) {
            text = settings.getRentableShopHologram();
        }
        else {
            text = shop.isAdminShop() ? settings.getAdminShopHologram() : settings.getPlayerShopHologram();
        }

        PlaceholderContext.Builder builder = PlaceholderContext.builder()
            .with(shop.placeholders())
            .andThen(CommonPlaceholders.forPlaceholderAPI(player));

        if (product != null) {
            builder.with(product.placeholders());
            text = this.formatter.format(product, text, player);
        }

        return builder.build().apply(String.join(TagWrappers.BR, text));
    }
}
