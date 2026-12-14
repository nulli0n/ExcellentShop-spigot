package su.nightexpress.excellentshop.integration.packetevents.adapter;

import java.util.List;
import java.util.Optional;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetPlayerInventory;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetSlot;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerWindowItems;

import io.github.retrooper.packetevents.util.SpigotConversionUtil;
import su.nightexpress.excellentshop.api.menu.SellingMenuAdapter;
import su.nightexpress.excellentshop.api.menu.SellingMenuProvider;
import su.nightexpress.excellentshop.integration.packetevents.PacketEventsPacketReceiver;

public class PacketEventsSellingMenuAdapter extends PacketEventsPacketReceiver implements SellingMenuAdapter {

    private final SellingMenuProvider provider;

    public PacketEventsSellingMenuAdapter(@NonNull SellingMenuProvider provider) {
        this.provider = provider;
    }

    @Override
    public void callPlayerInventoryPacket(@NonNull Player player, int slot, @NonNull ItemStack itemStack) {
        WrapperPlayServerSetPlayerInventory setPlayerInventory = new WrapperPlayServerSetPlayerInventory(slot, this
            .fromBukkit(itemStack));
        PacketEvents.getAPI().getPlayerManager().sendPacket(player, setPlayerInventory);
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        PacketTypeCommon type = event.getPacketType();
        if (type != PacketType.Play.Server.SET_SLOT && type != PacketType.Play.Server.WINDOW_ITEMS
            && type != PacketType.Play.Server.SET_PLAYER_INVENTORY) return;

        Player player = event.getPlayer();
        if (player == null || !this.provider.isViewer(player) || player.getGameMode() == GameMode.CREATIVE) return;

        switch (type) {
            case PacketType.Play.Server.SET_SLOT -> {
                WrapperPlayServerSetSlot setSlot = new WrapperPlayServerSetSlot(event);

                if (this.provider.isImmuneSlot(player, setSlot.getSlot()) || isEmpty(setSlot.getItem())) return;
                var original = setSlot.getItem();
                var rendered = this.render(player, original);
                if (rendered == original) return;
                setSlot.setItem(rendered);
            }
            case PacketType.Play.Server.WINDOW_ITEMS -> {
                long start = SellingMenuProvider.PROFILE ? System.nanoTime() : 0;
                WrapperPlayServerWindowItems windowItems = new WrapperPlayServerWindowItems(event);

                List<com.github.retrooper.packetevents.protocol.item.ItemStack> items = windowItems.getItems();
                int storageStart = this.provider.playerStorageStart(player, items.size());
                boolean changed = false;
                for (int index = 0; index < items.size(); index++) {
                    if (index < storageStart && !this.provider.isProductSlot(index)) continue;
                    if (isEmpty(items.get(index))) continue;

                    var original = items.get(index);
                    var rendered = this.render(player, original);
                    if (rendered == original) continue;
                    items.set(index, rendered);
                    changed = true;
                }
                if (SellingMenuProvider.PROFILE) this.provider.recordWindow(player, start);
                if (!changed) return;
            }
            case PacketType.Play.Server.SET_PLAYER_INVENTORY -> {
                WrapperPlayServerSetPlayerInventory setPlayerInventory = new WrapperPlayServerSetPlayerInventory(event);

                if (isEmpty(setPlayerInventory.getStack())) return;
                var original = setPlayerInventory.getStack();
                var rendered = this.render(player, original);
                if (rendered == original) return;
                setPlayerInventory.setStack(rendered);
            }
            // This packet causes visual glitch when dragging items onto the same slot.
            /* case PacketType.Play.Server.SET_CURSOR_ITEM -> {
                WrapperPlayServerSetCursorItem setCursorItem = new WrapperPlayServerSetCursorItem(event);
            
                setCursorItem.setStack(this.render(player, setCursorItem.getStack()));
            } */
            default -> {
                return;
            }
        }

        event.markForReEncode(true);
    }

    private static boolean isEmpty(com.github.retrooper.packetevents.protocol.item.@Nullable ItemStack stack) {
        return stack == null || stack.isEmpty();
    }

    private com.github.retrooper.packetevents.protocol.item.@NonNull ItemStack render(@NonNull Player player,
                                                                                      com.github.retrooper.packetevents.protocol.item.ItemStack stack) {
        return this.asBukkit(stack).map(itemStack -> {
            ItemStack result = this.provider.onSlotRender(player, itemStack);
            if (result == itemStack) return stack;
            return this.fromBukkit(result == null ? new ItemStack(Material.AIR) : result);
        }).orElse(stack);
    }

    @NonNull
    private Optional<ItemStack> asBukkit(com.github.retrooper.packetevents.protocol.item.@Nullable ItemStack pooperStack) {
        return Optional.ofNullable(pooperStack).map(SpigotConversionUtil::toBukkitItemStack);
    }

    private com.github.retrooper.packetevents.protocol.item.@NonNull ItemStack fromBukkit(@NonNull ItemStack itemStack) {
        return SpigotConversionUtil.fromBukkitItemStack(itemStack);
    }
}
