package su.nightexpress.excellentshop.shop.menu;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.Test;

import su.nightexpress.excellentshop.product.content.ItemContent;
import su.nightexpress.excellentshop.shop.formatter.SellPricePreview;
import su.nightexpress.excellentshop.virtualshop.product.VirtualProduct;
import su.nightexpress.nightcore.ui.inventory.item.ItemState;
import su.nightexpress.nightcore.ui.inventory.viewer.MenuViewer;
import su.nightexpress.nightcore.ui.inventory.viewer.ViewerContext;
import su.nightexpress.nightcore.util.bukkit.NightItem;

class MenuResponseTest {
    @Test void quantityClicksRunOnceEachAndRespectPendingCheckout() {
        Player player = mock(Player.class);
        BuyingMenu menu = mock(BuyingMenu.class);
        MenuViewer viewer = mock(MenuViewer.class);
        ItemState state;
        // NightCore constructs its invisible state with a Bukkit icon during class initialization.
        try (var icons = mockConstruction(NightItem.class)) {
            state = mock(ItemState.class);
        }
        InventoryClickEvent event = mock(InventoryClickEvent.class);
        InventoryView view = mock(InventoryView.class);
        Inventory inventory = mock(Inventory.class);
        BuyingMenu.QuantityAction quantity = mock(BuyingMenu.QuantityAction.class);
        when(menu.getViewer(player)).thenReturn(viewer);
        when(viewer.getCurrentMenu()).thenReturn(menu);
        when(viewer.getCurrentView()).thenReturn(view);
        when(view.getTopInventory()).thenReturn(inventory);
        when(event.getInventory()).thenReturn(inventory);
        when(viewer.createContext()).thenReturn(new ViewerContext(viewer, new Object()));
        when(viewer.getResolvedItemState(0)).thenReturn(state);
        when(state.hasAction()).thenReturn(true);
        when(state.getAction()).thenReturn(quantity);
        when(state.isVisibleFor(any())).thenReturn(true);
        when(viewer.canClickAgain()).thenReturn(true, true, false);
        doCallRealMethod().when(menu).handleClick(player, event);

        menu.handleClick(player, event);
        verify(quantity).execute(any());
        menu.handleClick(player, event);
        menu.handleClick(player, event);
        verify(quantity, times(2)).execute(any());
        verify(viewer, never()).clearClickCooldown();
        verify(event, times(3)).setCancelled(true);
    }

    @Test void pageCountsOnlyMatchingStacksOnceAndHonorsLimits() {
        var player = mock(Player.class);
        var inventory = mock(PlayerInventory.class);
        when(player.getInventory()).thenReturn(inventory);
        var product = mock(VirtualProduct.class);
        var content = mock(ItemContent.class);
        when(product.getContent()).thenReturn(content);
        when(content.getIndexedMaterial()).thenReturn(Material.STONE);
        ItemStack normal = stack(Material.STONE, 12);
        ItemStack custom = stack(Material.STONE, 32);
        ItemStack dirt = stack(Material.DIRT, 64);
        when(inventory.getContents()).thenReturn(new ItemStack[]{normal, custom, dirt, null}, new ItemStack[0]);
        when(content.isItemMatches(normal)).thenReturn(true);
        when(product.countUnits(12)).thenReturn(6);
        when(product.getMaxSellableUnitsForSelection(player, 6)).thenReturn(3);
        when(product.getFinalSellPrice(player)).thenReturn(2.5);

        var page = new SellPricePreview();
        assertEquals(7.5, page.price(product, player));
        assertEquals(7.5, page.price(product, player));
        verify(inventory).getContents();
        verify(content, never()).isItemMatches(dirt);
        assertEquals(0, new SellPricePreview().price(product, player));
        verify(inventory, times(2)).getContents();
    }

    @Test void customProvidersKeepTheirOriginalPriceCalculation() {
        var product = mock(VirtualProduct.class);
        var player = mock(Player.class);
        var content = mock(ItemContent.class);
        when(product.getContent()).thenReturn(content);
        when(product.getFinalSellAllPrice(player)).thenReturn(12.5);
        assertEquals(12.5, new SellPricePreview().price(product, player));
        verify(player, never()).getInventory();
    }

    private static ItemStack stack(Material material, int amount) {
        ItemStack stack = mock(ItemStack.class);
        when(stack.getType()).thenReturn(material);
        when(stack.getAmount()).thenReturn(amount);
        return stack;
    }
}
