package su.nightexpress.excellentshop.shop.menu;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;

import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import su.nightexpress.excellentshop.api.transaction.ECompletedTransaction;
import su.nightexpress.excellentshop.api.transaction.EPreparedTransaction;
import su.nightexpress.excellentshop.api.transaction.ETransactionResult;
import su.nightexpress.excellentshop.api.product.TradeType;
import su.nightexpress.excellentshop.shop.menu.context.SellContext;
import su.nightexpress.excellentshop.shop.menu.context.SellItemContext;
import su.nightexpress.excellentshop.shop.transaction.TransactionEngine;

final class SellCheckout {
    private final Player player;
    private final SellContext session;
    private final SellRecovery recovery;
    private final List<ItemStack> originals;
    private List<ItemStack> expectedRemainder;
    private boolean paymentStarted;
    private boolean completed;

    SellCheckout(Player player, SellContext session, SellRecovery recovery) {
        this.player = player;
        this.session = session;
        this.recovery = recovery;
        this.originals = session.getItems().stream().map(SellItemContext::copy).toList();
    }

    void run(TransactionEngine engine, Inventory inventory) {
        try {
            var builder = EPreparedTransaction.builder(this.player, TradeType.SELL)
                .setStrict(false).setUserInventory(inventory);
            int i = 0;
            for (SellItemContext row : this.session.getItems()) {
                var product = row.getProduct();
                if (product.getShop().getProductById(product.getId()) != product || !product.isValid()
                    || !row.hasOriginalUnitSize() || product.currency().isEmpty()) return;
                inventory.setItem(i++, row.copy());
                builder.addProduct(product, row.getUnits());
            }

            // The engine is synchronous. Cancelled events can return without invoking the callback.
            engine.processTransaction(builder.build(), result -> {
                this.completed = result.result() == ETransactionResult.SUCCESS;
            }, this::beforeCommit);
        }
        finally {
            if (!this.paymentStarted) {
                this.recovery.finish(this.player, this.originals);
            }
            else if (this.completed) {
                List<ItemStack> actual = Arrays.stream(inventory.getContents())
                    .filter(item -> item != null && item.getAmount() > 0 && !item.getType().isAir()).toList();
                if (!sameStacks(this.expectedRemainder, actual)) {
                    throw new IllegalStateException("Sell inventory changed during payment for " + this.player.getUniqueId());
                }
                this.recovery.finish(this.player, actual);
            }
            // An exception during payment leaves the durable marker for manual reconciliation.
        }
    }

    private boolean beforeCommit(ECompletedTransaction sale) {
        if (this.session.isClosed() || !this.player.isOnline() || sale.items().isEmpty()) return false;
        ItemStack[] contents = sale.userInventory().getContents();
        if (contents.length < this.originals.size()) return false;
        for (int i = 0; i < contents.length; i++) {
            if (i < this.originals.size()) {
                ItemStack original = this.originals.get(i);
                if (contents[i] == null || original.getAmount() != contents[i].getAmount()
                    || !original.isSimilar(contents[i])) return false;
            }
            else if (contents[i] != null && !contents[i].getType().isAir()) return false;
        }

        // Reserve in the same order as takeItem. Two overlapping rules cannot spend the same stack.
        List<ItemStack> available = new ArrayList<>();
        this.originals.forEach(stack -> available.add(stack.clone()));
        for (var item : sale.items()) {
            var product = item.product();
            if (item.units() <= 0 || item.units() > this.session.units(product) || product.currency().isEmpty()) return false;
            if (item.price().getBalanceMap().values().stream().anyMatch(price -> !Double.isFinite(price) || price < 0)) return false;
            int amount = Math.multiplyExact(item.units(), product.getUnitSize());
            if (!reserve(available, product.getContent()::isItemMatches, amount)) return false;
        }
        if (this.session.isClosed() || !this.player.isOnline()) return false;
        this.expectedRemainder = available.stream().filter(stack -> stack.getAmount() > 0).toList();
        this.recovery.beforePayment(this.player, sale);
        this.paymentStarted = true;
        return true;
    }

    private static boolean sameStacks(List<ItemStack> expected, List<ItemStack> actual) {
        if (expected.size() != actual.size()) return false;
        for (int i = 0; i < expected.size(); i++) {
            ItemStack left = expected.get(i), right = actual.get(i);
            if (left.getAmount() != right.getAmount() || !left.isSimilar(right)) return false;
        }
        return true;
    }

    static boolean reserve(List<ItemStack> available, Predicate<ItemStack> matches, int amount) {
        if (amount <= 0) return false;
        for (ItemStack stack : available) {
            if (stack.getAmount() <= 0 || !matches.test(stack)) continue;
            int taken = Math.min(stack.getAmount(), amount);
            stack.setAmount(stack.getAmount() - taken);
            amount -= taken;
            if (amount == 0) return true;
        }
        return false;
    }
}
