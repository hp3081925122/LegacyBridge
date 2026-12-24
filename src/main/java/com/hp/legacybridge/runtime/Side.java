package com.hp.legacybridge.runtime;

import java.io.Serializable;
import java.util.concurrent.Callable;
import java.util.function.Supplier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

/** 对方物理端的工厂也不能提前求值，否则专服会加载客户端类。 */
public final class Side {
    private Side() {}
    public interface SafeReferent {}
    public interface SafeRunnable extends SafeReferent, Runnable, Serializable {}
    public interface SafeCallable<T> extends SafeReferent, Callable<T>, Serializable {}
    public interface SafeSupplier<T> extends SafeReferent, Supplier<T>, Serializable {}
    public static <T> T callWhenOn(Dist side, Supplier<? extends Callable<T>> task) {
        if (FMLEnvironment.dist != side) return null;
        try { return task.get().call(); } catch (Exception e) { throw new RuntimeException(e); }
    }
    public static <T> T unsafeCallWhenOn(Dist side, Supplier<Callable<T>> task) { return callWhenOn(side,task); }
    public static <T> T safeCallWhenOn(Dist side, Supplier<SafeCallable<T>> task) { return callWhenOn(side,task); }
    public static void runWhenOn(Dist side, Supplier<? extends Runnable> task) {
        if (FMLEnvironment.dist == side) task.get().run();
    }
    public static void safeRunWhenOn(Dist side, Supplier<SafeRunnable> action) { runWhenOn(side,action); }
    public static void unsafeRunWhenOn(Dist side, Supplier<Runnable> action) { runWhenOn(side,action); }
    public static <T> T runForDist(Supplier<? extends Supplier<T>> client, Supplier<? extends Supplier<T>> server) {
        return (FMLEnvironment.dist.isClient() ? client : server).get().get();
    }
    public static <T> T unsafeRunForDist(Supplier<Supplier<T>> client, Supplier<Supplier<T>> server) { return runForDist(client,server); }
    public static <T> T safeRunForDist(Supplier<SafeSupplier<T>> client, Supplier<SafeSupplier<T>> server) { return runForDist(client,server); }
}