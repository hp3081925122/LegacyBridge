package com.hp.legacybridge.runtime;

import com.hp.legacybridge.mixin.CommandAccessMixin;
import com.mojang.brigadier.ParseResults;
import net.minecraft.commands.*;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.CommandEvent;

/** 用原版命令管线保留权限检查、事件、错误反馈和结果回调。旧接口同步返回分支成功数或实际结果。 */
public final class LegacyCommands {
    private static final ThreadLocal<Result> CURRENT=new ThreadLocal<>();
    static {
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST,true,CommandEvent.class,event -> {
            var result=CURRENT.get();
            if (result!=null && result.input==event.getParseResults()) result.event=event;
        });
    }
    private LegacyCommands() {}
    public static class Failure extends RuntimeException {
        private final net.minecraft.network.chat.Component detail;
        public Failure(net.minecraft.network.chat.Component message) {
            super(message.getString(),null,com.mojang.brigadier.exceptions.CommandSyntaxException.ENABLE_COMMAND_STACK_TRACES,
                    com.mojang.brigadier.exceptions.CommandSyntaxException.ENABLE_COMMAND_STACK_TRACES);
            this.detail=message;
        }
        public net.minecraft.network.chat.Component getComponent() { return detail; }
    }
    private static final class Result implements CommandResultCallback {
        private ParseResults<CommandSourceStack> input;
        private CommandEvent event;
        private int successes,total;
        @Override public void onResult(boolean success,int result) {
            if (CURRENT.get()==this && success) {
                successes++;
                total+=result;
            }
        }
        int value(String command) {
            if (event!=null && event.isCanceled()) return event.getException()==null ? 1 : 0;
            var parsed=event==null ? input : event.getParseResults();
            for (var branch=parsed.getContext().build(command);branch!=null;branch=branch.getChild())
                if (branch.isForked()) return successes;
            return total;
        }
    }
    public static int performPrefixedCommand(Commands commands,CommandSourceStack source,String command) {
        var text=command.startsWith("/") ? command.substring(1) : command;
        return performCommand(commands,commands.getDispatcher().parse(text,source),text);
    }
    public static int performCommand(Commands commands,ParseResults<CommandSourceStack> parsed,String text) {
        var result=new Result();
        result.input=Commands.mapSource(parsed,s -> s.withCallback(result,CommandResultCallback::chain));
        // 已有命令正在执行时，新版会把第二条命令追加到稍后的队列。旧调用必须等这一条完成。
        var context=CommandAccessMixin.legacybridge$context();
        var outer=context.get();
        var previous=CURRENT.get();
        CURRENT.set(result);
        if (outer!=null) context.remove();
        try {
            commands.performCommand(result.input,text);
            return result.value(text);
        } finally {
            if (outer!=null) context.set(outer);
            if (previous==null) CURRENT.remove(); else CURRENT.set(previous);
        }
    }
}