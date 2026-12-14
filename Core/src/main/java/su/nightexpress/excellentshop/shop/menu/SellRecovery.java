package su.nightexpress.excellentshop.shop.menu;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import su.nightexpress.excellentshop.ShopPlugin;
import su.nightexpress.excellentshop.api.transaction.ECompletedTransaction;

// The basket and storage slots are saved together in the same player data snapshot.
final class SellRecovery implements Listener {
    private final ShopPlugin plugin;
    private final NamespacedKey basket;
    private final NamespacedKey payment;
    private final NamespacedKey details;

    SellRecovery(ShopPlugin plugin) {
        this.plugin = plugin;
        this.basket = new NamespacedKey(plugin, "sell_basket");
        this.payment = new NamespacedKey(plugin, "sell_payment");
        this.details = new NamespacedKey(plugin, "sell_details");
    }

    void store(Player player, List<byte[]> stacks) {
        var data = player.getPersistentDataContainer();
        if (stacks.isEmpty()) data.remove(this.basket);
        else data.set(this.basket, PersistentDataType.LIST.byteArrays(), stacks);
    }

    void beforePayment(Player player, ECompletedTransaction sale) {
        // A crash across an external economy call has an unknown outcome. Never replay that sale.
        var data = player.getPersistentDataContainer();
        StringBuilder lines = new StringBuilder("Payment attempt ").append(java.time.Instant.now());
        for (var item : sale.items()) {
            lines.append('\n').append(item.product().getShop().getId()).append('/')
                .append(item.product().getId()).append(" units=").append(item.units())
                .append(" expected=").append(item.price().getBalanceMap());
        }
        data.set(this.details, PersistentDataType.STRING, lines.toString());
        data.set(this.payment, PersistentDataType.STRING, UUID.randomUUID().toString());
        player.saveData();
    }

    void finish(Player player, List<ItemStack> remaining) {
        this.refund(player, remaining);
    }

    private boolean refund(Player player, List<ItemStack> stacks) {
        // A full inventory must not turn a recovery into an untracked drop.
        var data = player.getPersistentDataContainer();
        if (!stacks.isEmpty()) {
            // If inventory insertion throws part way through, replaying the full basket could duplicate items.
            data.set(this.details, PersistentDataType.STRING, "Refund attempt " + java.time.Instant.now());
            data.set(this.payment, PersistentDataType.STRING, UUID.randomUUID().toString());
            this.store(player, stacks.stream().map(ItemStack::serializeAsBytes).toList());
        }
        List<byte[]> overflow = new ArrayList<>();
        for (ItemStack stack : stacks) {
            for (ItemStack rest : player.getInventory().addItem(stack.clone()).values()) {
                overflow.add(rest.serializeAsBytes());
            }
        }
        this.store(player, overflow);
        data.remove(this.payment);
        data.remove(this.details);
        if (!overflow.isEmpty()) {
            player.sendMessage("ExcellentShop: Free inventory space and reopen the sell menu to recover remaining items.");
        }
        return overflow.isEmpty();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        this.recover(event.getPlayer());
    }

    boolean recover(Player player) {
        var data = player.getPersistentDataContainer();
        List<byte[]> stacks = data.get(this.basket, PersistentDataType.LIST.byteArrays());
        if (stacks == null) return !data.has(this.payment);
        String id = data.get(this.payment, PersistentDataType.STRING);
        if (id == null) {
            List<ItemStack> items = stacks.stream().map(ItemStack::deserializeBytes).toList();
            return this.refund(player, items);
        }

        // Preserve the evidence for manual reconciliation. Never pay or give back an uncertain transaction.
        Path folder = this.plugin.getDataFolder().toPath().resolve("sell-recovery");
        Path report = folder.resolve(player.getUniqueId() + "-" + UUID.fromString(id) + ".txt");
        try {
            Files.createDirectories(folder);
            String details = data.get(this.details, PersistentDataType.STRING);
            if (details != null) Files.writeString(folder.resolve(report.getFileName() + ".info"), details);
            Files.write(report, stacks.stream().map(Base64.getEncoder()::encodeToString).toList());
        }
        catch (IOException failure) {
            this.plugin.getLogger().log(java.util.logging.Level.SEVERE, "Could not preserve interrupted sale " + id, failure);
            return false;
        }
        this.plugin.getLogger().warning("Check economy history before restoring interrupted sale: " + report);
        player.sendMessage("ExcellentShop: An interrupted sale or refund needs an administrator to check the inventory and payment. ID " + id);
        data.remove(this.basket);
        data.remove(this.payment);
        data.remove(this.details);
        return true;
    }
}
