package com.hp.legacybridge.boot;

import java.io.IOException;
import java.nio.file.Path;
import java.util.zip.ZipFile;
import org.objectweb.asm.ClassReader;
import static org.objectweb.asm.Opcodes.*;

/** 只映射核验过的旧接口，保留新版自己的命名空间。 */
final class BookshelfCalls {
    static final String ROOT = "net/darkhax/bookshelf/";
    private static final String COMMON = ROOT + "common/api/";
    private static final String BRIDGE = Api.LIB + "bookshelf/";
    private BookshelfCalls() {}

    static String map(String name) {
        String key = name.substring(ROOT.length());
        return switch (key) {
            case "Constants" -> ROOT + "common/impl/Constants";
            case "api/util/IPlatformHelper", "api/function/CachedSupplier", "api/util/MathsHelper" -> ROOT + "common/" + key;
            case "api/block/InventoryBlock", "api/block/entity/InventoryBlockEntity", "api/block/entity/WorldlyInventoryBlockEntity" ->
                    BRIDGE + key.substring(key.lastIndexOf('/') + 1);
            case "api/inventory/IInventoryAccess" -> BRIDGE + "InventoryAccess";
            case "api/inventory/ContainerInventoryAccess" -> BRIDGE + "InventoryAccess$Direct";
            case "api/util/IInventoryHelper" -> BRIDGE + "Helpers$InventoryHelper";
            case "api/util/IConstructHelper" -> BRIDGE + "Helpers$ConstructHelper";
            case "api/util/WorldHelper" -> BRIDGE + "Helpers";
            case "api/block/IBindRenderLayer" -> BRIDGE + "BindRenderLayer";
            case "api/data/recipes/RecipeBaseData" -> BRIDGE + "RecipeBaseData";
            case "api/registry/RecipeTypeEntries" -> BRIDGE + "Services$RecipeTypeEntries";
            case "api/registry/RegistryObject" -> BRIDGE + "Services$RegistryObject";
            case "api/serialization/SerializerEnum" -> BRIDGE + "SerializerEnum";
            case "api/client/RenderHelper" -> BRIDGE + "FluidRenderer";
            case "api/data/sound/Sound" -> BRIDGE + "Sound";
            case "api/Services" -> BRIDGE + "Services";
            case "api/ClientServices", "api/util/RenderHelper" -> BRIDGE + "ClientServices";
            case "api/util/IClientHelper" -> BRIDGE + "ClientServices$IClientHelper";
            case "api/data/ITagHelper", "api/event/IEventHelper", "api/event/item/IItemTooltipEvent",
                 "api/commands/ICommandBuilder", "api/registry/IContentLoader", "api/registry/IOwnedRegistryEntries",
                 "api/registry/IRegistryObject", "api/registry/RegistryDataProvider" ->
                    BRIDGE + "Services$" + key.substring(key.lastIndexOf('/') + 1);
            case "api/serialization/ISerializer", "api/serialization/Serializers" ->
                    BRIDGE + key.substring(key.lastIndexOf('/') + 1);
            default -> name;
        };
    }

    static void verifyProvider(ZipFile old, Path path) throws IOException {
        if (old.getEntry(ROOT + "BookshelfForge.class") == null || old.stream().anyMatch(e -> e.getName().endsWith(".jar")))
            throw new IOException("Unrecognized embedded Bookshelf");
        try (var zip = new ZipFile(path.toFile())) {
            String helper = COMMON + "util/IPlatformHelper", cache = COMMON + "function/CachedSupplier";
            check(zip, COMMON + "service/Services", "PLATFORM:L" + helper + ";", ACC_STATIC);
            check(zip, COMMON + "service/Services", "load(Ljava/lang/Class;)Ljava/lang/Object;", ACC_STATIC);
            check(zip, helper, "getConfigPath()Ljava/nio/file/Path;", 0);
            check(zip, helper, "isPhysicalClient()Z", 0);
            check(zip, helper, "isModLoaded(Ljava/lang/String;)Z", 0);
            check(zip, cache, "cache(Ljava/util/function/Supplier;)L" + cache + ";", ACC_STATIC);
            check(zip, cache, "get()Ljava/lang/Object;", 0);
            check(zip, COMMON + "util/MathsHelper", "nextInt(Ljava/util/Random;II)I", ACC_STATIC);
            check(zip, ROOT + "common/impl/Constants", "LOG:Lorg/slf4j/Logger;", ACC_STATIC);
        }
    }

    private static void check(ZipFile zip, String name, String member, int kind) throws IOException {
        var entry = zip.getEntry(name + ".class");
        if (entry != null) {
            var reader = new ClassReader(Archive.bytes(zip, entry));
            int flags = Api.describe(reader, false).entries().getOrDefault(member, 0);
            if (reader.getClassName().equals(name) && (flags & (ACC_PUBLIC | ACC_STATIC)) == (ACC_PUBLIC | kind)) return;
        }
        throw new IOException("Incompatible Bookshelf provider: " + name + "." + member);
    }
}
