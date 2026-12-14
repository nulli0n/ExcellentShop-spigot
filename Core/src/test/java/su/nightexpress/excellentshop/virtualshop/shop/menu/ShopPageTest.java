package su.nightexpress.excellentshop.virtualshop.shop.menu;

import static org.mockito.Mockito.*;

import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import su.nightexpress.excellentshop.virtualshop.VirtualShopModule;
import su.nightexpress.excellentshop.virtualshop.shop.VirtualShop;
import su.nightexpress.nightcore.ui.inventory.action.ActionContext;
import su.nightexpress.nightcore.ui.inventory.viewer.MenuViewer;

class ShopPageTest {
    @Test void navigationUnlocksOnlyAfterSuccessfulOpenAndRejectsStaleClicks() throws Exception {
        ShopMenu menu = mock(ShopMenu.class);
        VirtualShopModule module = mock(VirtualShopModule.class);
        var field = ShopMenu.class.getDeclaredField("module");
        field.setAccessible(true);
        field.set(menu, module);
        var navigate = ShopMenu.class.getDeclaredMethod("handlePage", ActionContext.class, int.class);
        navigate.setAccessible(true);
        Player player = mock(Player.class);
        VirtualShop shop = mock(VirtualShop.class);
        ActionContext context = mock(ActionContext.class);
        MenuViewer viewer = mock(MenuViewer.class);
        when(context.getPlayer()).thenReturn(player);
        when(context.getViewer()).thenReturn(viewer);
        when(menu.getViewer(player)).thenReturn(viewer);
        when(viewer.getCurrentMenu()).thenReturn(menu);
        when(menu.getObject(context)).thenReturn(new ShopMenu.Data(shop, ViewMode.NORMAL, null));
        when(shop.getPages()).thenReturn(3);
        when(module.openShop(player, shop, 2, false, ViewMode.NORMAL, null)).thenReturn(false, true);

        navigate.invoke(menu, context, 2);
        verify(viewer, never()).clearClickCooldown();
        verify(viewer, never()).flushView();
        navigate.invoke(menu, context, 2);
        verify(viewer).clearClickCooldown();
        navigate.invoke(menu, context, 4);
        when(menu.getViewer(player)).thenReturn(null);
        navigate.invoke(menu, context, 2);
        verify(module, times(2)).openShop(player, shop, 2, false, ViewMode.NORMAL, null);
        verifyNoMoreInteractions(module);
    }
}
