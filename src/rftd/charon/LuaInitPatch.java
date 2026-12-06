package rftd.charon;

import java.lang.classfile.CodeTransform;
import java.lang.classfile.instruction.ReturnInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;

/**
 * Feature "lua-bridge": adds one call at the end of zombie.Lua.LuaManager.init():
 * LuaBridge.onLuaInit(), which registers Charon's Lua functions.
 *
 * Why there: init() is where the game creates the Lua environment and its Exposer and
 * registers its own globals (LuaManager.java:1091-1133, 42.22.2). Hooking its exit means
 * our globals exist before any mod Lua file is loaded (GameServer.java:1391 then :1438-1440),
 * and on the same thread, so there is no race with Lua loading.
 *
 * When this feature is off, Charon has no Lua functions at all, so Lua sees Charon as absent
 * (Core's RDCharon.has answers false for everything).
 *
 * Uses the JDK's own java.lang.classfile API (standard since Java 24; the game ships
 * Java 25), so no bytecode library is bundled.
 */
final class LuaInitPatch extends Patch {
    private static final ClassDesc BRIDGE = ClassDesc.of("rftd.charon.LuaBridge");
    private static final MethodTypeDesc NO_ARGS_VOID = MethodTypeDesc.ofDescriptor("()V");

    @Override
    String feature() {
        return "lua-bridge";
    }

    @Override
    String targetClass() {
        return "zombie/Lua/LuaManager";
    }

    @Override
    String targetMethod() {
        return "init";
    }

    @Override
    String targetDescriptor() {
        return "()V";
    }

    @Override
    String purpose() {
        return "registers Charon's Lua functions when the game builds its Lua environment";
    }

    @Override
    CodeTransform code() {
        return (builder, element) -> {
            if (element instanceof ReturnInstruction) {
                builder.invokestatic(BRIDGE, "onLuaInit", NO_ARGS_VOID);
            }
            builder.with(element);
        };
    }

    /*
     * Step 1 version, replaced in the safety-switch step (2026-12-06). It was its own
     * ClassFileTransformer and did its own "method not found" check. Both moved into the
     * shared Patch/Patches classes so every future patch gets the same check, the same
     * on/off state and the same log lines; this class now only says what it patches and how.
     * The step-1 check also passed when init()V appeared more than once; Patch.apply now
     * requires exactly one match.
     *
     * @Override
     * public byte[] transform(ClassLoader loader, String className, Class<?> classBeingRedefined,
     *                         ProtectionDomain protectionDomain, byte[] classfileBuffer) {
     *     if (!TARGET_CLASS.equals(className)) {
     *         return null; // null = leave this class untouched
     *     }
     *     try {
     *         byte[] patched = patch(classfileBuffer);
     *         System.out.println("[Charon] patched LuaManager.init");
     *         return patched;
     *     } catch (Throwable failure) {
     *         System.out.println("[Charon] could not patch LuaManager.init: " + failure);
     *         return null;
     *     }
     * }
     *
     * static byte[] patch(byte[] original) {
     *     ClassFile classFile = ClassFile.of();
     *     ClassModel model = classFile.parse(original);
     *     boolean[] found = {false};
     *     CodeTransform callBridgeBeforeReturn = (builder, element) -> {
     *         if (element instanceof ReturnInstruction) {
     *             builder.invokestatic(BRIDGE, "onLuaInit", NO_ARGS_VOID);
     *         }
     *         builder.with(element);
     *     };
     *     ClassTransform transform = ClassTransform.transformingMethodBodies(
     *             (MethodModel method) -> {
     *                 boolean isTarget = method.methodName().equalsString(TARGET_METHOD)
     *                         && method.methodType().equalsString(TARGET_DESCRIPTOR);
     *                 found[0] |= isTarget;
     *                 return isTarget;
     *             },
     *             callBridgeBeforeReturn);
     *     byte[] patched = classFile.transformClass(model, transform);
     *     if (!found[0]) {
     *         throw new IllegalStateException("LuaManager.init()V not found; game build changed?");
     *     }
     *     return patched;
     * }
     */
}
