package com.hp.legacybridge.runtime;

import java.io.*;
import java.util.function.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;

public final class Storage {
    private Storage() {}
    public static CompoundTag readCompressed(InputStream input) throws IOException { return NbtIo.readCompressed(input,NbtAccounter.unlimitedHeap()); }
    public static CompoundTag readCompressed(File file) throws IOException { return NbtIo.readCompressed(file.toPath(),NbtAccounter.unlimitedHeap()); }
    public static void writeCompressed(CompoundTag tag, File file) throws IOException { NbtIo.writeCompressed(tag,file.toPath()); }
    public static CompoundTag read(File file) throws IOException { return NbtIo.read(file.toPath()); }
    public static void write(CompoundTag tag,File file) throws IOException { NbtIo.write(tag,file.toPath()); }

    private static <T extends SavedData> SavedData.Factory<T> factory(Function<CompoundTag,T> reader, Supplier<T> create) {
        return new SavedData.Factory<>(create,(tag,registry) -> {
            HolderLookup.Provider previous = Lookups.enter(registry);
            try { return reader.apply(tag); }
            finally { Lookups.leave(previous); }
        });
    }
    public static <T extends SavedData> T computeIfAbsent(DimensionDataStorage storage,Function<CompoundTag,T> reader,
                                                           Supplier<T> create,String id) {
        return storage.computeIfAbsent(factory(reader,create),id);
    }
    public static <T extends SavedData> T get(DimensionDataStorage storage,Function<CompoundTag,T> reader,String id) {
        return storage.get(factory(reader,() -> { throw new IllegalStateException("Unexpected creation while reading " + id); }),id);
    }
}