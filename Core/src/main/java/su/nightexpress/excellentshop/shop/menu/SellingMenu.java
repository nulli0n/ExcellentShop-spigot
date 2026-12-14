package su.nightexpress.excellentshop.shop.menu;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MenuType;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import su.nightexpress.excellentshop.ShopPlaceholders;
import su.nightexpress.excellentshop.ShopPlugin;
import su.nightexpress.excellentshop.api.BalanceHolder;
import su.nightexpress.excellentshop.api.UnitUtils;
import su.nightexpress.excellentshop.api.menu.SellingMenuAdapter;
import su.nightexpress.excellentshop.api.menu.SellingMenuProvider;
import su.nightexpress.excellentshop.api.product.Product;
import su.nightexpress.excellentshop.api.product.TradeType;
import su.nightexpress.excellentshop.api.shop.Shop;
import su.nightexpress.excellentshop.core.Lang;
import su.nightexpress.excellentshop.product.AbstractProduct;
import su.nightexpress.excellentshop.shop.AbstractShopModule;
import su.nightexpress.excellentshop.shop.menu.context.SellContext;
import su.nightexpress.excellentshop.shop.menu.context.SellItemContext;
import su.nightexpress.excellentshop.shop.menu.context.SellMenuContext;
import su.nightexpress.excellentshop.util.PacketUtils;
import su.nightexpress.excellentshop.util.ShopUtils;
import su.nightexpress.nightcore.config.FileConfig;
import su.nightexpress.nightcore.configuration.ConfigTypes;
import su.nightexpress.nightcore.ui.inventory.MenuRegistry;
import su.nightexpress.nightcore.ui.inventory.action.ActionContext;
import su.nightexpress.nightcore.ui.inventory.display.DisplayModifiers;
import su.nightexpress.nightcore.ui.inventory.item.ItemState;
import su.nightexpress.nightcore.ui.inventory.item.MenuItem;
import su.nightexpress.nightcore.ui.inventory.menu.AbstractObjectMenu;
import su.nightexpress.nightcore.ui.inventory.viewer.MenuViewer;
import su.nightexpress.nightcore.ui.inventory.viewer.ViewerContext;
import su.nightexpress.nightcore.util.ItemUtil;
import su.nightexpress.nightcore.util.Lists;
import su.nightexpress.nightcore.util.Players;
import su.nightexpress.nightcore.util.bukkit.NightItem;
import su.nightexpress.nightcore.util.placeholder.CommonPlaceholders;
import su.nightexpress.nightcore.util.placeholder.PlaceholderContext;
import su.nightexpress.nightcore.util.text.night.wrapper.TagWrappers;

@NullMarked
public class SellingMenu extends AbstractObjectMenu<SellMenuContext> implements SellingMenuProvider {

    @Nullable
    private SellingMenuAdapter adapter;

    private final SellRecovery recovery;
    private final Set<UUID> checkingOut = ConcurrentHashMap.newKeySet();
    private int[]     productSlots;
    private String    worthText;
    private String    amountText;

    public SellingMenu(ShopPlugin plugin) {
        super(plugin, MenuType.GENERIC_9X6, "Selling", SellMenuContext.class);
        this.recovery = new SellRecovery(plugin);
        plugin.getPluginManager().registerEvents(this.recovery, plugin);
    }

    @Override
    public void load(FileConfig config) {
        super.load(config);

        PacketUtils.library().ifPresent(lib -> {
            this.adapter = lib.createSellingMenuAdapter(this.plugin, this);
            this.adapter.register();
        });
    }

    public void cleanUp() {
        this.close(); // Force close to return items.
        HandlerList.unregisterAll(this.recovery);

        if (this.adapter != null) {
            this.adapter.unregister();
            this.adapter = null;
        }
    }

    public boolean show(Player player, AbstractShopModule module, @Nullable Shop targetShop,
                        @Nullable Product targetProduct, int shopPage) {
        if (this.isViewer(player) || !this.checkingOut.add(player.getUniqueId())) return false;
        try {
            if (!this.recovery.recover(player)) return false;
            return this.show(player, new SellMenuContext(module, new SellContext(this.productSlots.length),
                targetShop, targetProduct, shopPage));
        }
        finally {
            this.checkingOut.remove(player.getUniqueId());
        }
    }

    @Override
    public void registerActions() {

    }

    @Override
    public void registerConditions() {

    }

    @Override
    public void defineDefaultLayout() {
        this.addBackgroundItem(Material.GRAY_STAINED_GLASS_PANE, IntStream.range(36, 45).toArray());
        this.addBackgroundItem(Material.BLACK_STAINED_GLASS_PANE, IntStream.range(45, 54).toArray());

        this.addDefaultButton("sellout", MenuItem.button()
            .defaultState(ItemState.builder()
                .icon(NightItem.fromType(Material.LIME_DYE)
                    .setDisplayName(TagWrappers.GREEN.and(TagWrappers.BOLD).wrap("Sell Out"))
                    .setLore(Lists.newList(
                        TagWrappers.GRAY.wrap("Total worth: " + TagWrappers.WHITE.wrap(ShopPlaceholders.GENERIC_PRICE)),
                        "",
                        TagWrappers.GREEN.wrap("→ " + TagWrappers.UNDERLINED.wrap("Click to sell"))
                    ))
                    .hideAllComponents()
                )
                .condition(context -> !this.getObject(context).sellContext().isEmpty())
                .displayModifier((context, item) -> item.replace(builder -> builder
                    .with(ShopPlaceholders.GENERIC_PRICE, () -> this.getObject(context).worth(context.getPlayer())
                        .format(Lang.OTHER_PRICE_DELIMITER.text()))
                ))
                .action(this::handleSellOut)
                .build()
            )
            .state("empty", ItemState.builder()
                .icon(NightItem.fromType(Material.GRAY_DYE)
                    .setDisplayName(TagWrappers.WHITE.and(TagWrappers.BOLD).wrap("Sell Out"))
                    .setLore(Lists.newList(
                        TagWrappers.GRAY.wrap("Nothing to sell.")
                    ))
                    .hideAllComponents()
                )
                .condition(context -> this.getObject(context).sellContext().isEmpty())
                .build()
            )
            .slots(53)
            .build()
        );

        this.addDefaultButton("cancel", MenuItem.button()
            .defaultState(ItemState.builder()
                .icon(NightItem.fromType(Material.RED_DYE)
                    .setDisplayName(TagWrappers.RED.and(TagWrappers.BOLD).wrap("Cancel"))
                    .setLore(Lists.newList(
                        TagWrappers.GRAY.wrap("Click to go back.")
                    ))
                    .hideAllComponents()
                )
                .action(this::handleCancel)
                .build()
            )
            .slots(45)
            .build()
        );
    }

    @Override
    protected void onLoad(FileConfig config) {
        this.productSlots = config.get(ConfigTypes.INT_ARRAY, "Item.Sell-Slots", IntStream.range(0, 36).toArray());
        this.productSlots = java.util.Arrays.stream(this.productSlots).filter(slot -> slot >= 0 && slot < 54).distinct().toArray();

        this.worthText = config.get(ConfigTypes.STRING, "Item.Info.Worth", TagWrappers.GREEN.wrap("Worth: " +
            ShopPlaceholders.GENERIC_WORTH));
        this.amountText = config.get(ConfigTypes.STRING, "Item.Info.Amount", TagWrappers.RED.wrap(
            "Min. amount to sell: " + ShopPlaceholders.GENERIC_AMOUNT));
    }

    @Override
    protected void onClick(ViewerContext context, InventoryClickEvent event) {
        SellContext session = this.getObject(context).sellContext();
        context.getViewer().setNextClickIn(0L);
        if (session.isLocked() || event.getClick() == ClickType.DOUBLE_CLICK) return;

        int raw = event.getRawSlot();
        if (raw >= event.getInventory().getSize()) {
            ItemStack item = event.getCurrentItem();
            if (item == null || item.getType().isAir()) {
                event.setCancelled(false);
                return;
            }
            Product product = this.findProduct(context, item, false);
            if (product == null) return;
            if (event.isShiftClick()) {
                this.deposit(context, event, product, item, false);
            }
            else if (product.canTrade(context.getPlayer())) {
                event.setCancelled(false);
            }
            return;
        }

        int index = this.productIndex(raw);
        if (index < 0 || (!event.isLeftClick() && !event.isRightClick())) return;
        ItemStack cursor = event.getCursor();
        if (!cursor.getType().isAir()) {
            Product product = this.findProduct(context, cursor, false);
            if (product != null) this.deposit(context, event, product, cursor, true);
            return;
        }

        ItemStack displayed = event.getCurrentItem();
        if (displayed == null || displayed.getType().isAir()) return;
        SellContext.Change change = session.remove(index, displayed);
        if (change == null) return;
        ItemStack original = session.get(index).copy();
        Player player = context.getPlayer();
        if (event.isShiftClick() && ShopUtils.countItemSpace(player.getInventory(), original) < original.getAmount()) return;

        this.recovery.store(player, change.encoded());
        session.apply(change);
        if (event.isShiftClick()) Players.addItem(player, original);
        else event.getView().setCursor(original);
        this.updateBasket(context, event.getInventory(), change, session.isEmpty());
    }

    private void deposit(ViewerContext context, InventoryClickEvent event, Product product, ItemStack source, boolean cursor) {
        SellContext session = this.getObject(context).sellContext();
        Player player = context.getPlayer();
        int units = UnitUtils.amountToUnits(product, source.getAmount());
        if (units <= 0) return;
        int inBasket = session.units(product);
        int limit;
        if (product instanceof AbstractProduct<?> builtIn) {
            limit = builtIn.getMaxSellableUnitsForSelection(player, inBasket + units);
        }
        else {
            // External products may implement their own inventory-dependent limits.
            Inventory inventory = this.plugin.getServer().createInventory(null, 54);
            ItemStack[] storage = player.getInventory().getStorageContents();
            for (int i = 0; i < storage.length; i++) {
                if (!cursor && i == event.getSlot()) continue;
                if (storage[i] != null) inventory.addItem(storage[i].clone());
            }
            session.getItems().forEach(row -> inventory.addItem(row.copy()));
            inventory.addItem(source.clone());
            limit = product.getMaxSellableUnitAmount(player, inventory);
        }
        if (limit >= 0) units = Math.min(units, limit - inBasket);
        boolean wasEmpty = session.isEmpty();
        SellContext.Change change = session.add(product, source, units);
        if (change == null) return;
        int left = source.getAmount() - change.amount();
        ItemStack remainder = left == 0 ? null : source.asQuantity(left);
        this.recovery.store(player, change.encoded());
        if (cursor) event.getView().setCursor(remainder);
        else event.setCurrentItem(remainder);
        session.apply(change);
        this.updateBasket(context, event.getInventory(), change, wasEmpty);
    }

    private int productIndex(int raw) {
        for (int i = 0; i < this.productSlots.length; i++) {
            if (this.productSlots[i] == raw) return i;
        }
        return -1;
    }

    private void updateBasket(ViewerContext context, Inventory inventory, SellContext.Change change, boolean stateChanged) {
        SellContext session = this.getObject(context).sellContext();
        MenuViewer viewer = context.getViewer();
        if (stateChanged) {
            // Resolve the empty/active button action again, keeping the open view and cursor.
            viewer.renderMenu(this);
            return;
        }
        for (int index : change.affected()) {
            SellItemContext row = session.get(index);
            inventory.setItem(this.productSlots[index], row == null ? null : row.copy());
        }
        MenuItem button = this.getItemsToDisplay().get("sellout");
        if (button == null) return;
        ItemState state = button.resolveState(context);
        if (!state.isVisible()) return;
        NightItem icon = state.getIcon();
        state.modifyDisplay(context, icon);
        if (this.isPlaceholderIntegrationEnabled()) DisplayModifiers.PAPI.modify(context, icon);
        ItemStack rendered = icon.getItemStack();
        for (int slot : button.getSlots()) {
            if (slot >= 0 && slot < inventory.getSize()) inventory.setItem(slot, rendered);
        }
    }

    @Override
    protected void onDrag(ViewerContext context, InventoryDragEvent event) {
        if (this.getObject(context).sellContext().isLocked()) return;
        if (event.getRawSlots().stream().allMatch(slot -> slot >= event.getInventory().getSize())) {
            event.setCancelled(false);
            context.getViewer().setNextClickIn(0L);
        }
    }

    @Override
    protected void onClose(ViewerContext context, InventoryCloseEvent event) {
        SellContext session = this.getObject(context).sellContext();
        if (SellContext.timestamp() != 0) this.plugin.getLogger().info(session.profile());
        if (session.close() && !session.isEmpty()) {
            this.recovery.finish(context.getPlayer(), session.getItems().stream().map(SellItemContext::copy).toList());
        }
    }

    @Override
    public void handleClose(Player player, InventoryCloseEvent event,
                            MenuRegistry menuRegistry) {
        super.handleClose(player, event, menuRegistry);
        this.triggerSlotUpdates(player); // A small workaround to not use #runTask in #onClose due to possible exception on server shutdown.
    }

    @Override
    public void onPrepare(ViewerContext context, InventoryView view, Inventory inventory,
                          List<MenuItem> items) {

    }

    @Override
    public void onReady(ViewerContext context, InventoryView view, Inventory inventory) {
        SellMenuContext menuContext = this.getObject(context);
        SellContext sellContext = menuContext.sellContext();

        for (int i = 0; i < this.productSlots.length; i++) {
            SellItemContext row = sellContext.get(i);
            if (row != null && this.productSlots[i] < inventory.getSize()) inventory.setItem(this.productSlots[i], row.copy());
        }
        if (sellContext.markOpened()) this.scheduleSlotUpdates(context);
    }

    @Override
    public void onRender(ViewerContext context, InventoryView view, Inventory inventory) {

    }

    @Override
    public boolean isImmuneSlot(Player player, int slot) {
        if (this.isProductSlot(slot)) return false;

        MenuViewer viewer = this.getViewer(player);
        if (viewer == null) return true;

        InventoryView view = viewer.getCurrentView();

        return view == null || slot < view.getTopInventory().getSize();
    }

    @Override
    public boolean isProductSlot(int slot) {
        return Lists.contains(this.productSlots, slot);
    }

    @Override
    public int playerStorageStart(Player player, int windowSize) {
        MenuViewer viewer = this.getViewer(player);
        InventoryView view = viewer == null ? null : viewer.getCurrentView();
        if (view == null) return windowSize;
        int top = view.getTopInventory().getSize();
        if (windowSize != top + 36) return windowSize;
        this.getObject(viewer.createContext()).sellContext().markStorageRendered();
        return top;
    }

    @Override
    public void recordWindow(Player player, long start) {
        MenuViewer viewer = this.getViewer(player);
        if (viewer != null) this.getObject(viewer.createContext()).sellContext().recordWindow(start);
    }

    private void scheduleSlotUpdates(ViewerContext context) {
        SellContext session = this.getObject(context).sellContext();
        if (this.adapter == null) return;

        Player player = context.getPlayer();
        this.plugin.runTask(player, () -> {
            if (session.hasRenderedStorage() || session.isLocked()) return;
            MenuViewer viewer = this.getViewer(player);
            if (viewer == null || this.getObject(viewer.createContext()).sellContext() != session) return;
            this.triggerSlotUpdates(player);
        });
    }

    private void triggerSlotUpdates(Player player) {
        if (this.adapter == null) return;

        ItemStack[] storage = player.getInventory().getStorageContents();
        for (int slot = 0; slot < storage.length; slot++) {
            ItemStack item = storage[slot];
            if (item != null && !item.getType().isAir()) {
                this.adapter.callPlayerInventoryPacket(player, slot, item);
            }
        }
    }

    @Nullable
    private Product findProduct(ViewerContext context, ItemStack itemStack, boolean preview) {
        Player player = context.getPlayer();
        SellMenuContext data = this.getObject(context);

        Product targetProduct = data.targetProduct();
        if (targetProduct != null) return targetProduct.getContent().isItemMatches(itemStack) ? targetProduct : null;

        Shop targetShop = data.targetShop();
        if (preview) {
            if (targetShop != null && !targetShop.isTradeAllowed(TradeType.SELL)) return null;
            var index = data.sellContext().preview(Bukkit.getCurrentTick(), () -> targetShop == null
                ? ShopUtils.collectValidProducts(data.module().getShops(player)) : targetShop.getValidProducts());
            return ShopUtils.selectBestProduct(itemStack, TradeType.SELL, index.candidates(itemStack.getType()));
        }
        if (targetShop != null) return targetShop.getBestProduct(itemStack, TradeType.SELL);
        return ShopUtils.findBestProduct(itemStack, TradeType.SELL, data.module().getShops(player));
    }

    private void handleSellOut(ActionContext context) {
        SellMenuContext data = this.getObject(context);
        SellContext session = data.sellContext();
        Player player = context.getPlayer();
        if (this.getViewer(player) != context.getViewer() || session.isLocked() || session.isEmpty()) return;
        if (!this.checkingOut.add(player.getUniqueId())) return;
        try {
            Inventory inventory = this.plugin.getServer().createInventory(null, 54);
            SellCheckout checkout = new SellCheckout(player, session, this.recovery);
            if (!session.beginCheckout()) return;
            try {
                checkout.run(data.module().getTransactionEngine(), inventory);
            }
            finally {
                if (!session.isClosed() && this.getViewer(player) == context.getViewer()) this.goBack(context);
            }
        }
        finally {
            this.checkingOut.remove(player.getUniqueId());
        }
    }

    private void handleCancel(ActionContext context) {
        this.goBack(context);
    }

    private void goBack(ViewerContext context) {
        Player player = context.getPlayer();
        SellMenuContext data = this.getObject(context);

        if (data.targetShop() != null) {
            data.targetShop().open(player, data.shopPage());
        }
        else if (data.targetProduct() != null) {
            data.targetProduct().getShop().open(player, data.shopPage());
        }
        else {
            context.getViewer().closeMenu();
        }
    }

    @Nullable
    public ItemStack onSlotRender(Player player, ItemStack itemStack) {
        MenuViewer viewer = this.getViewer(player);
        if (viewer == null) return itemStack;

        if (itemStack.getType().isAir()) return itemStack;

        ViewerContext context = viewer.createContext();

        long start = SellContext.timestamp();
        Product product = this.findProduct(context, itemStack, true);
        long found = SellContext.timestamp();
        if (product == null) {
            if (start != 0) this.getObject(context).sellContext().recordRender(start, found, found, found);
            return itemStack;
        }

        int amount = itemStack.getAmount();
        int units = UnitUtils.amountToUnits(product, amount);

        BalanceHolder worth = new BalanceHolder();
        if (units > 0) worth.store(product.getCurrency(), product.getFinalSellPrice(player, units));
        long priced = SellContext.timestamp();
        ItemStack modified = new ItemStack(itemStack);
        PlaceholderContext.Builder builder = PlaceholderContext.builder();
        List<String> lore = ItemUtil.getLoreSerialized(modified);

        if (this.isPlaceholderIntegrationEnabled()) {
            builder.andThen(CommonPlaceholders.forPlaceholderAPI(player));
        }

        if (units <= 0) {
            lore.add(this.amountText);
            builder.with(ShopPlaceholders.GENERIC_AMOUNT, () -> String.valueOf(product.getUnitSize()));
        }
        else {
            lore.add(this.worthText);
            builder.with(ShopPlaceholders.GENERIC_WORTH, () -> worth.format(Lang.OTHER_PRICE_DELIMITER.text()));
        }

        ItemUtil.setLore(modified, builder.build().apply(lore));
        if (start != 0) this.getObject(context).sellContext().recordRender(start, found, priced, SellContext.timestamp());
        return modified;
    }
}
