package su.nightexpress.excellentshop.virtualshop.shop.menu;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.MenuType;
import org.jspecify.annotations.NonNull;

import su.nightexpress.excellentshop.ShopPlugin;
import su.nightexpress.excellentshop.virtualshop.VirtualShopModule;
import su.nightexpress.excellentshop.virtualshop.core.VirtualConfig;
import su.nightexpress.nightcore.bridge.currency.Currency;
import su.nightexpress.nightcore.config.FileConfig;
import su.nightexpress.nightcore.ui.menu.MenuViewer;
import su.nightexpress.nightcore.ui.menu.click.ClickResult;
import su.nightexpress.nightcore.ui.menu.data.ConfigBased;
import su.nightexpress.nightcore.ui.menu.data.MenuLoader;
import su.nightexpress.nightcore.ui.menu.item.ItemHandler;
import su.nightexpress.nightcore.ui.menu.item.ItemOptions;
import su.nightexpress.nightcore.ui.menu.item.MenuItem;
import su.nightexpress.nightcore.ui.menu.type.NormalMenu;
import su.nightexpress.nightcore.util.Lists;
import su.nightexpress.nightcore.util.NumberUtil;
import su.nightexpress.nightcore.util.bukkit.NightItem;

import java.util.stream.IntStream;

import static su.nightexpress.excellentshop.ShopPlaceholders.GENERIC_BALANCE;
import static su.nightexpress.excellentshop.ShopPlaceholders.GENERIC_SELL_MULTIPLIER;
import static su.nightexpress.nightcore.util.text.tag.Tags.*;

public class CentralMenu extends NormalMenu<ShopPlugin> implements ConfigBased {

    public static final String  FILE_NAME   = "main.menu.yml";
    private static final String TITLE_COLOR = "#3E3E3E";

    private final VirtualShopModule module;
    private final Currency          currency;

    public CentralMenu(@NonNull ShopPlugin plugin, @NonNull VirtualShopModule module) {
        super(plugin, MenuType.GENERIC_9X5, HEX_COLOR.wrap("Shop → Main", TITLE_COLOR));
        this.module = module;
        this.currency = module.getDefaultCurrency();
        this.setApplyPlaceholderAPI(true);

        this.load(FileConfig.loadOrExtract(plugin, module.getLocalPath(), FILE_NAME));
    }

    @Override
    public void onClick(@NonNull MenuViewer viewer, @NonNull ClickResult click, @NonNull InventoryClickEvent event) {
        MenuItem item = click.isInventory() ? null : this.getItem(viewer, click.getSlot());
        if (item == null || item.getHandler() == null) {
            event.setCancelled(true);
            return;
        }
        super.onClick(viewer, click, event);
    }

    @Override
    protected void onItemPrepare(@NonNull MenuViewer viewer, @NonNull MenuItem menuItem, @NonNull NightItem item) {
        super.onItemPrepare(viewer, menuItem, item);

        // Do not apply on shop buttons.
        if (viewer.hasItem(menuItem)) return;

        item.replacement(replacer -> replacer
            .replace(GENERIC_BALANCE, () -> currency.format(currency.queryBalance(viewer.getPlayer())))
            .replace(GENERIC_SELL_MULTIPLIER, () -> NumberUtil.format(VirtualShopModule.getSellMultiplier(viewer
                .getPlayer()))));
    }

    @Override
    protected void onPrepare(@NonNull MenuViewer viewer, @NonNull InventoryView view) {
        this.module.getShops().forEach(shop -> {
            if (!shop.hasMenuSlots()) return;

            this.addItem(viewer, shop.getIcon()
                .setDisplayName(VirtualConfig.SHOP_FORMAT_NAME.get())
                .setLore(VirtualConfig.SHOP_FORMAT_LORE.get())
                .hideAllComponents()
                .replace(replacer -> replacer.with(shop.placeholders()))
                .toMenuItem()
                .setSlots(shop.getMenuSlots().stream().mapToInt(i -> i).toArray())
                .setPriority(Integer.MAX_VALUE)
                .setHandler(ItemHandler.forClick((viewer1, event) -> {
                    this.runNextTick(() -> shop.open(viewer1.getPlayer()));
                }, ItemOptions.builder().setVisibilityPolicy(viewer1 -> {
                    return !VirtualConfig.MAIN_MENU_HIDE_NO_PERM_SHOPS.get() || shop.canAccess(viewer1.getPlayer(),
                        false);
                }).build()))
            );
        });
    }

    @Override
    protected void onReady(@NonNull MenuViewer viewer, @NonNull Inventory inventory) {

    }

    @Override
    public void loadConfiguration(@NonNull FileConfig config, @NonNull MenuLoader loader) {
        loader.addDefaultItem(NightItem.fromType(Material.GRAY_STAINED_GLASS_PANE).setHideTooltip(true).toMenuItem()
            .setSlots(IntStream.range(0, 54).toArray()));

        loader.addDefaultItem(NightItem.asCustomHead("3324a7d61ccd44b031744b517f911a5c461614b953b17f648282e147b29d10e")
            .setDisplayName(HEX_COLOR.wrap(BOLD.wrap("BALANCE"), "#7cf1de"))
            .setLore(Lists.newList(
                LIGHT_GRAY.wrap("Here's displayed how much"),
                LIGHT_GRAY.wrap("money you have."),
                "",
                HEX_COLOR.wrap("➥", "#7cf1de") + " " + WHITE.wrap(GENERIC_BALANCE))
            )
            .toMenuItem().setSlots(37).setPriority(10)
        );

        loader.addDefaultItem(NightItem.asCustomHead("9fd108383dfa5b02e86635609541520e4e158952d68c1c8f8f200ec7e88642d")
            .setDisplayName(HEX_COLOR.wrap(BOLD.wrap("SELL ALL"), "#ebd12a"))
            .setLore(Lists.newList(
                LIGHT_GRAY.wrap("Sells everything from your"),
                LIGHT_GRAY.wrap("inventory to all available shops."),
                "",
                LIGHT_GRAY.wrap(HEX_COLOR.wrap("➥", "#ebd12a") + " Sell Multiplier: " + HEX_COLOR.wrap("x" +
                    GENERIC_SELL_MULTIPLIER, "#ebd12a")),
                "",
                HEX_COLOR.wrap("→ " + BOLD.wrap(UNDERLINED.wrap("CLICK")) + " to sell", "#ebd12a")
            ))
            .toMenuItem().setSlots(43).setPriority(10).setHandler(new ItemHandler("sell_all", (viewer, event) -> {
                Player player = viewer.getPlayer();
                this.module.sellAll(player, completed -> {
                });
            }))
        );
    }
}
