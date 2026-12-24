package com.hp.legacybridge.mixin;

import net.minecraft.commands.*;
import net.minecraft.commands.execution.ExecutionContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value=Commands.class,remap=false)
public interface CommandAccessMixin {
    @Accessor("CURRENT_EXECUTION_CONTEXT")
    static ThreadLocal<ExecutionContext<CommandSourceStack>> legacybridge$context() {
        throw new AssertionError("Command context accessor was not transformed");
    }
}