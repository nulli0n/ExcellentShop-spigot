package su.nightexpress.excellentshop.shop.menu;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.io.TempDir;
import su.nightexpress.excellentshop.ShopPlugin;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;

import su.nightexpress.excellentshop.api.product.Product;
import su.nightexpress.excellentshop.api.shop.Shop;
import su.nightexpress.excellentshop.api.transaction.*;
import su.nightexpress.excellentshop.api.product.TradeType;
import su.nightexpress.excellentshop.product.content.ItemContent;
import su.nightexpress.excellentshop.shop.menu.context.*;
import su.nightexpress.excellentshop.shop.transaction.TransactionEngine;
import su.nightexpress.excellentshop.shop.transaction.TransactionCallback;
import su.nightexpress.nightcore.bridge.currency.Currency;

class SellSafetyTest {
    private static ItemStack stack(int initial, int variant) {
        ItemStack stack = mock(ItemStack.class);
        AtomicInteger amount = new AtomicInteger(initial);
        when(stack.getAmount()).thenAnswer(call -> amount.get());
        doAnswer(call -> { amount.set(call.getArgument(0)); return null; }).when(stack).setAmount(anyInt());
        when(stack.getMaxStackSize()).thenReturn(64);
        when(stack.clone()).thenAnswer(call -> stack(amount.get(), variant));
        when(stack.serializeAsBytes()).thenAnswer(call -> new byte[]{(byte) amount.get(), (byte) variant});
        when(stack.isSimilar(any())).thenAnswer(call -> call.<ItemStack>getArgument(0).serializeAsBytes()[1] == variant);
        return stack;
    }

    private static Product product(int unitSize) {
        Product p = mock(Product.class);
        when(p.getUnitSize()).thenReturn(unitSize);
        when(p.getMaxUnitsInStack()).thenReturn(64 / unitSize);
        return p;
    }

    @Test void limitedSpacePreservesRemaindersAndMetadata() {
        var p = product(4);
        var basket = new SellContext(1);
        var first = basket.add(p, stack(61, 1), 15);
        assertEquals(60, first.amount());
        assertTrue(basket.isEmpty());
        basket.apply(first);
        assertNull(basket.add(p, stack(8, 2), 2));
        var incoming = stack(17, 1);
        var partial = basket.add(p, incoming, 4);
        assertEquals(4, partial.amount());
        assertEquals(17, incoming.getAmount());
        basket.apply(partial);
        assertEquals(16, basket.units(p));
        assertEquals(64, basket.get(0).copy().getAmount());
        assertNull(basket.add(p, incoming, 4));
        assertNull(basket.remove(0, stack(64, 2)));
        assertTrue(basket.beginCheckout());
        assertFalse(basket.beginCheckout());
        assertFalse(basket.close());
        assertFalse(basket.close());
        assertNull(basket.add(p, incoming, 1));
    }

    @Test void slotKeepsItsProductAndCannotBeWithdrawnTwice() {
        var p = product(1);
        var basket = new SellContext(2);
        basket.apply(basket.add(p, stack(5, 1), 5));
        basket.apply(basket.add(p, stack(5, 2), 5));
        assertSame(p, basket.get(0).getProduct());
        ItemStack displayed = stack(5, 1);
        basket.apply(basket.remove(0, displayed));
        assertNull(basket.remove(0, displayed));
        assertEquals(5, basket.units(p));
        assertTrue(basket.close());
        assertFalse(basket.close());
    }

    @Test void overlappingRulesCannotReserveTheSameItemsTwice() {
        var items = List.of(stack(6, 1), stack(4, 2));
        assertTrue(SellCheckout.reserve(items, any -> true, 7));
        assertFalse(SellCheckout.reserve(items, any -> true, 4));
    }

    @Test void materialIndexKeepsDynamicRulesAndOriginalTieOrder() {
        Product stone = product(1), custom = product(1), dirt = product(1);
        var a = mock(ItemContent.class);
        var b = mock(ItemContent.class);
        when(a.getIndexedMaterial()).thenReturn(Material.STONE);
        when(b.getIndexedMaterial()).thenReturn(Material.DIRT);
        when(stone.getContent()).thenReturn(a);
        when(dirt.getContent()).thenReturn(b);
        var basket = new SellContext(36);
        var index = basket.preview(1, () -> List.of(stone, custom, dirt));
        assertEquals(List.of(stone, custom), index.candidates(Material.STONE));
        assertEquals(List.of(custom, dirt), index.candidates(Material.DIRT));
        assertEquals(List.of(custom), index.candidates(Material.GRAVEL));
        assertSame(index, basket.preview(1, () -> fail("duplicate load")));
        assertNotSame(index, basket.preview(2, List::of));
        assertNotSame(index, new SellContext(1).preview(1, List::of));
    }

    private static class CheckoutFixture {
        final Player player = mock(Player.class);
        final Product product = product(1);
        final Inventory inventory = mock(Inventory.class);
        final SellRecovery recovery = mock(SellRecovery.class);
        final TransactionEngine engine = mock(TransactionEngine.class);
        final SellContext session = new SellContext(36);
        final SellCheckout checkout;

        CheckoutFixture() {
            Shop shop = mock(Shop.class);
            Currency currency = mock(Currency.class);
            when(currency.getInternalId()).thenReturn("test");
            when(product.getCurrency()).thenReturn(currency);
            when(product.currency()).thenReturn(java.util.Optional.of(currency));
            when(product.getShop()).thenReturn(shop);
            when(product.getId()).thenReturn("p");
            when(product.isValid()).thenReturn(true);
            when(shop.getProductById("p")).thenReturn(product);
            when(player.isOnline()).thenReturn(true);
            var content = mock(ItemContent.class);
            when(product.getContent()).thenReturn(content);
            when(content.isItemMatches(any())).thenReturn(true);
            session.apply(session.add(product, stack(7, 1), 7));
            assertTrue(session.beginCheckout());
            checkout = new SellCheckout(player, session, recovery);
        }

        void payment(boolean exception) {
            doAnswer(call -> {
                EPreparedTransaction tx = call.getArgument(0);
                TransactionCallback callback = call.getArgument(1);
                Predicate<ECompletedTransaction> guard = call.getArgument(2);
                ECompletedTransaction completed = new ECompletedTransaction(player, TradeType.SELL,
                    tx.getItemsList(), List.of(), inventory, tx.calculateWorth(), ETransactionResult.SUCCESS, false);
                if (guard.test(completed)) {
                    if (exception) throw new IllegalStateException("unknown economy outcome");
                    callback.accept(completed);
                }
                return null;
            }).when(engine).processTransaction(any(EPreparedTransaction.class), any(), any());
        }
    }

    @Test void cancelledTransactionReturnsOriginalsOnceEvenWhenViewClosed() {
        var f = new CheckoutFixture();
        assertFalse(f.session.close());
        f.checkout.run(f.engine, f.inventory);
        verify(f.engine).processTransaction(any(EPreparedTransaction.class), any(), any());
        verify(f.recovery).finish(eq(f.player), argThat(items -> items.size() == 1 && items.getFirst().getAmount() == 7));
        verify(f.recovery, never()).beforePayment(any(), any());
    }

    @Test void changedUnitSizeOrMissingCurrencyStopsBeforePayout() {
        for (boolean changeSize : List.of(true, false)) {
            var f = new CheckoutFixture();
            if (changeSize) when(f.product.getUnitSize()).thenReturn(2);
            else when(f.product.currency()).thenReturn(java.util.Optional.empty());
            f.checkout.run(f.engine, f.inventory);
            verifyNoInteractions(f.engine);
            verify(f.recovery).finish(eq(f.player), argThat(items -> items.getFirst().getAmount() == 7));
        }
    }

    @Test void largeCatalogOnlyChecksMatchingMaterialsAndDynamicProviders() {
        var fixed = mock(ItemContent.class);
        when(fixed.getIndexedMaterial()).thenReturn(Material.DIRT);
        var dirt = product(1);
        when(dirt.getContent()).thenReturn(fixed);
        var other = mock(ItemContent.class);
        when(other.getIndexedMaterial()).thenReturn(Material.STONE);
        var stone = product(1);
        when(stone.getContent()).thenReturn(other);
        var catalog = new java.util.ArrayList<>(java.util.Collections.nCopies(1998, dirt));
        catalog.add(stone);
        catalog.add(product(1));
        var index = new SellProductIndex(catalog);
        for (int i = 0; i < 36; i++) {
            assertEquals(2, index.candidates(Material.STONE).size());
        }
    }

    @Test void exceptionDuringPaymentNeverAutomaticallyRefunds() {
        var f = new CheckoutFixture();
        var original = stack(7, 1);
        when(f.inventory.getContents()).thenReturn(new ItemStack[]{original});
        f.payment(true);
        assertThrows(IllegalStateException.class, () -> f.checkout.run(f.engine, f.inventory));
        verify(f.recovery).beforePayment(eq(f.player), any());
        verify(f.recovery, never()).finish(any(), any());
    }

    @Test void completedPaymentOnlyReturnsRemainingItems() {
        var f = new CheckoutFixture();
        var original = stack(7, 1);
        when(f.inventory.getContents()).thenReturn(new ItemStack[]{original}, new ItemStack[0]);
        f.payment(false);
        f.checkout.run(f.engine, f.inventory);
        verify(f.recovery).beforePayment(eq(f.player), any());
        verify(f.recovery).finish(f.player, List.of());
    }

    @Test void modifiedInventoryAfterPaymentIsNotRefunded() {
        var f = new CheckoutFixture();
        var original = stack(7, 1);
        Material type = mock(Material.class);
        when(original.getType()).thenReturn(type);
        when(f.inventory.getContents()).thenReturn(new ItemStack[]{original});
        f.payment(false);
        assertThrows(IllegalStateException.class, () -> f.checkout.run(f.engine, f.inventory));
        verify(f.recovery).beforePayment(eq(f.player), any());
        verify(f.recovery, never()).finish(any(), any());
    }

    private static class RecoveryFixture {
        final ShopPlugin plugin = mock(ShopPlugin.class);
        final Player player = mock(Player.class);
        final PlayerInventory inventory = mock(PlayerInventory.class);
        final Map<NamespacedKey, Object> values = new HashMap<>();
        final SellRecovery recovery;

        RecoveryFixture() {
            when(plugin.namespace()).thenReturn("excellentshop");
            when(plugin.getLogger()).thenReturn(Logger.getAnonymousLogger());
            when(player.getUniqueId()).thenReturn(UUID.randomUUID());
            when(player.getInventory()).thenReturn(inventory);
            PersistentDataContainer data = mock(PersistentDataContainer.class);
            when(player.getPersistentDataContainer()).thenReturn(data);
            doAnswer(call -> { values.put(call.getArgument(0), call.getArgument(2)); return null; })
                .when(data).set(any(), any(), any());
            when(data.get(any(), any())).thenAnswer(call -> values.get(call.getArgument(0)));
            when(data.has(any())).thenAnswer(call -> values.containsKey(call.getArgument(0)));
            doAnswer(call -> { values.remove(call.getArgument(0)); return null; }).when(data).remove(any());
            recovery = new SellRecovery(plugin);
        }
    }

    @Test void recoveryOnlyRetriesOverflowAndCannotPayTwice() {
        var f = new RecoveryFixture();
        var original = stack(12, 1);
        var overflow = stack(3, 1);
        f.recovery.store(f.player, List.of(original.serializeAsBytes()));
        when(f.inventory.addItem(any(ItemStack[].class))).thenReturn(
            new HashMap<>(Map.of(0, overflow)), new HashMap<>());
        try (var items = mockStatic(ItemStack.class)) {
            items.when(() -> ItemStack.deserializeBytes(any())).thenAnswer(call ->
                call.<byte[]>getArgument(0)[0] == 12 ? original : overflow);
            assertFalse(f.recovery.recover(f.player));
            assertTrue(f.recovery.recover(f.player));
            assertTrue(f.recovery.recover(f.player));
            assertTrue(f.values.isEmpty());
            verify(f.inventory, times(2)).addItem(any(ItemStack[].class));
            verify(overflow).clone();
        }
    }

    @Test void interruptedPaymentOnlyProducesReviewFile(@TempDir Path temp) throws Exception {
        var f = new RecoveryFixture();
        when(f.plugin.getDataFolder()).thenReturn(temp.toFile());
        f.recovery.store(f.player, List.of(new byte[]{1, 2, 3}));
        f.recovery.beforePayment(f.player, mock(ECompletedTransaction.class));
        verify(f.player).saveData();
        assertTrue(f.recovery.recover(f.player));
        assertTrue(f.recovery.recover(f.player));
        verifyNoInteractions(f.inventory);
        try (var files = java.nio.file.Files.list(temp.resolve("sell-recovery"))) {
            var reports = files.filter(path -> path.toString().endsWith(".txt")).toList();
            assertEquals(1, reports.size());
            assertEquals(List.of("AQID"), java.nio.file.Files.readAllLines(reports.getFirst()));
        }
    }
}
