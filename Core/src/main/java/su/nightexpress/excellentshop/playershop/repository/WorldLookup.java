package su.nightexpress.excellentshop.playershop.repository;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import su.nightexpress.excellentshop.playershop.impl.ChestShop;
import su.nightexpress.nightcore.util.geodata.Cuboid;
import su.nightexpress.nightcore.util.geodata.pos.BlockPos;
import su.nightexpress.nightcore.util.geodata.pos.ChunkPos;

import java.util.*;
import java.util.function.Consumer;
import java.util.stream.Collectors;

public class WorldLookup {

    private final Map<BlockPos, ChestShop>      byBlockPos;
    private final Map<ChunkPos, Set<ChestShop>> byChunkPos;

    public WorldLookup() {
        this.byBlockPos = new HashMap<>();
        this.byChunkPos = new HashMap<>();
    }

    public void clear() {
        this.byBlockPos.clear();
        this.byChunkPos.clear();
    }

    @NonNull
    public Set<ChestShop> getAll() {
        return new HashSet<>(this.byBlockPos.values());
    }

    @NonNull
    public Set<ChestShop> getAllIn(@NonNull Cuboid cuboid) {
        return this.byBlockPos.values().stream().filter(shop -> cuboid.contains(shop.getBlockPos())).collect(Collectors
            .toCollection(HashSet::new));
    }

    @Nullable
    public ChestShop getByBlockPos(@NonNull BlockPos blockPos) {
        return this.byBlockPos.get(blockPos);
    }

    @NonNull
    public Set<ChestShop> getByChunkPos(@NonNull ChunkPos chunkPos) {
        return this.byChunkPos.getOrDefault(chunkPos, Collections.emptySet());
    }

    public void forEachNearbyChunk(int blockX, int blockZ, double range, @NonNull Consumer<ChestShop> action) {
        int minX = (int) Math.floor((blockX - range) / 16);
        int maxX = (int) Math.floor((blockX + range) / 16);
        int minZ = (int) Math.floor((blockZ - range) / 16);
        int maxZ = (int) Math.floor((blockZ + range) / 16);

        // For sparse worlds or very large ranges, visit only occupied chunks.
        if ((long) (maxX - minX + 1) * (maxZ - minZ + 1) > this.byChunkPos.size()) {
            this.byChunkPos.forEach((pos, shops) -> {
                if (pos.getX() >= minX && pos.getX() <= maxX && pos.getZ() >= minZ && pos.getZ() <= maxZ) {
                    shops.forEach(action);
                }
            });
            return;
        }

        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                this.getByChunkPos(new ChunkPos(x, z)).forEach(action);
            }
        }
    }

    public void add(@NonNull ChestShop shop) {
        BlockPos blockPos = shop.getBlockPos();
        ChunkPos chunkPos = blockPos.toChunkPos();

        this.byBlockPos.put(blockPos, shop);
        this.byChunkPos.computeIfAbsent(chunkPos, k -> new HashSet<>()).add(shop);
    }

    public void remove(@NonNull ChestShop shop) {
        BlockPos blockPos = shop.getBlockPos();
        ChunkPos chunkPos = blockPos.toChunkPos();

        this.byBlockPos.remove(blockPos);
        ShopLookup.removeFrom(this.byChunkPos, chunkPos, shop);
    }
}
