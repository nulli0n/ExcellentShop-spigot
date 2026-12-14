package su.nightexpress.excellentshop.playershop;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import su.nightexpress.excellentshop.api.packet.display.DisplayAdapter;
import su.nightexpress.excellentshop.api.packet.display.DisplaySettings;
import su.nightexpress.excellentshop.playershop.display.DisplayManager;
import su.nightexpress.excellentshop.playershop.impl.ChestShop;
import su.nightexpress.excellentshop.shop.formatter.ProductFormatter;

class DisplayAccessTest {
    private final ChestShopModule module = mock(ChestShopModule.class, CALLS_REAL_METHODS);
    private final ChestShop shop = mock(ChestShop.class);
    private final Player player = mock(Player.class);

    @BeforeEach void linkShop() {
        when(shop.getModule()).thenReturn(module);
        when(shop.canManageDisplay(player)).thenCallRealMethod();
    }

    private void configure(double distance, boolean holograms) throws Exception {
        DisplaySettings settings = mock(DisplaySettings.class);
        when(settings.getVisibleDistance()).thenReturn(distance);
        when(settings.isHologramEnabled()).thenReturn(holograms);
        DisplayAdapter adapter = mock(DisplayAdapter.class);
        when(adapter.getSettings()).thenReturn(settings);
        var field = ChestShopModule.class.getDeclaredField("displayManager");
        field.setAccessible(true);
        field.set(module, new DisplayManager(module, adapter, new ProductFormatter<>()));
    }

    private void checkBlocked() {
        assertFalse(module.areDisplaysEnabled());
        assertFalse(module.areHologramsEnabled());
        assertFalse(shop.canManageDisplay(player));
        module.openShowcaseMenu(player, shop);
        module.remakeDisplay(shop);
        verify(shop, never()).canManage(player);
        verify(shop, never()).markDirty();
    }

    @Test void noPacketLibrary() {
        checkBlocked();
    }

    @Test void zeroAndNegativeRangeDisableDisplayMenu() throws Exception {
        configure(0, true);
        checkBlocked();
        configure(-1, true);
        checkBlocked();
    }

    @Test void separateHologramSwitchKeepsShowcasesAvailable() throws Exception {
        configure(10, false);
        assertTrue(module.areDisplaysEnabled());
        assertFalse(module.areHologramsEnabled());
        configure(10, true);
        assertTrue(module.areDisplaysEnabled());
        assertTrue(module.areHologramsEnabled());
        assertFalse(shop.canManageDisplay(player));
        verify(shop).canManage(player);
    }
}
