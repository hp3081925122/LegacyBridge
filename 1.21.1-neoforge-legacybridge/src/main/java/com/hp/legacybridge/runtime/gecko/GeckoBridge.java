package com.hp.legacybridge.runtime.gecko;

import com.google.gson.JsonElement;
import com.hp.legacybridge.runtime.net.Targets;
import java.util.function.DoubleSupplier;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.loading.math.*;
import software.bernie.geckolib.loading.math.value.Variable;
import software.bernie.geckolib.network.packet.MultiloaderPacket;

/** 仅由已经引用原生 GeckoLib 的插件使用。动画实例、骨骼和数据票据始终交给原生库管理。 */
public final class GeckoBridge {
    private GeckoBridge() {}
    public static void initialize() {
        // 新版模组入口已负责网络和资源注册。重复注册会产生重复的载荷标识。
        if (!net.neoforged.fml.ModList.get().isLoaded("geckolib"))
            throw new IllegalStateException("Legacy animations require GeckoLib for NeoForge 1.21.1");
    }

    public static String packetName(String name) { return name == null ? "" : name; }
    public static void send(Object packet, Targets.PacketTarget target) {
        if (!(packet instanceof MultiloaderPacket payload))
            throw new IllegalArgumentException("Unknown GeckoLib payload: " + packet.getClass().getName());
        target.send(new ClientboundCustomPayloadPacket(payload));
    }

    // 旧接口顺序为红绿蓝透明度。按原生库的四舍五入规则打包，不在每个骨骼上分配颜色对象。
    public static int pack(float red,float green,float blue,float alpha) {
        return (channel(alpha)<<24) | (channel(red)<<16) | (channel(green)<<8) | channel(blue);
    }
    private static int channel(float value) { return (int)(value*255f+0.5f) & 255; }
    public static float red(int argb) { return (argb>>>16 & 255)/255f; }
    public static float green(int argb) { return (argb>>>8 & 255)/255f; }
    public static float blue(int argb) { return (argb & 255)/255f; }
    public static float alpha(int argb) { return (argb>>>24)/255f; }

    public static final class Client {
        public static float partialTick() { return net.minecraft.client.Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true); }
    }
    public interface Queries {
        void applyMolangQueries(GeoAnimatable value,double time);
    }
    private static final ThreadLocal<AnimationState<?>> CURRENT = new ThreadLocal<>();
    public static void dispatch(Queries model,AnimationState<?> state,double time) {
        var previous = CURRENT.get();
        CURRENT.set(state);
        try { model.applyMolangQueries(state.getAnimatable(),time); }
        finally { if (previous == null) CURRENT.remove(); else CURRENT.set(previous); }
    }
    public static AnimationState<?> state(GeoAnimatable value,double time) {
        var current = CURRENT.get();
        if (current != null && current.getAnimatable() == value) return current;
        var result = new AnimationState<>(value,0,0,0,false);
        result.animationTick = time;
        return result;
    }
    public static final class Parser {
        public static final Parser INSTANCE = new Parser();
        public void setValue(String key,DoubleSupplier value) { MathParser.setVariable(key,value); }
        public Variable getVariable(String key) { return MathParser.getVariableFor(key); }
        public void setMemoizedValue(String key,DoubleSupplier value) {
            setValue(key,new DoubleSupplier() {
                private boolean ready;
                private double result;
                public double getAsDouble() {
                    if (!ready) {
                        result = value.getAsDouble();
                        ready = true;
                    }
                    return result;
                }
            });
        }
        public static Expression parseJson(JsonElement element) throws ParseError {
            try { return new Expression(MathParser.parseJson(element)); }
            catch (RuntimeException ex) { throw new ParseError(ex); }
        }
    }
    public static class Expression implements MathValue {
        protected final MathValue value;
        private final boolean returns;
        public Expression(MathValue value) { this(value,false); }
        public Expression(MathValue value,boolean returns) { this.value=value; this.returns=returns; }
        public double get() { return value.get(); }
        public boolean isMutable() { return value.isMutable(); }
        public boolean isReturnValue() { return returns; }
        public boolean isConstant() { return !isMutable(); }
        public MathValue getValueHolder() { return value; }
        @Override public String toString() { return value.toString(); }
    }
    public static final class Assignment extends Expression {
        public final Variable variable;
        public Assignment(Variable variable,MathValue value) { super(value); this.variable=variable; }
        @Override public double get() {
            double result = super.get();
            variable.set(result);
            return result;
        }
    }
    public static final class ParseError extends Exception {
        public ParseError(Throwable cause) { super(cause); }
    }
    public static final class ResourceError extends RuntimeException {
        public ResourceError(ResourceLocation id,String message) { super(id + ": " + message); }
        public ResourceError(ResourceLocation id,String message,Throwable cause) { super(id + ": " + message,cause); }
    }
}
