package rftd.charon;

import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.ClassTransform;
import java.lang.classfile.CodeTransform;
import java.lang.classfile.MethodModel;
import java.lang.classfile.instruction.ReturnInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;

/**
 * Adds one call at the end of zombie.Lua.LuaManager.init(): LuaBridge.onLuaInit().
 *
 * Why there: init() is where the game creates the Lua environment and its Exposer and
 * registers its own globals (LuaManager.java:1091-1133, 42.22.2). Hooking its exit means
 * our globals exist before any mod Lua file is loaded (GameServer.java:1391 then :1438-1440),
 * and on the same thread, so there is no race with Lua loading.
 *
 * Uses the JDK's own java.lang.classfile API (standard since Java 24; the game ships
 * Java 25), so no bytecode library is bundled.
 */
final class LuaInitPatch implements ClassFileTransformer {
    private static final String TARGET_CLASS = "zombie/Lua/LuaManager";
    private static final String TARGET_METHOD = "init";
    private static final String TARGET_DESCRIPTOR = "()V";
    private static final ClassDesc BRIDGE = ClassDesc.of("rftd.charon.LuaBridge");
    private static final MethodTypeDesc NO_ARGS_VOID = MethodTypeDesc.ofDescriptor("()V");

    @Override
    public byte[] transform(ClassLoader loader, String className, Class<?> classBeingRedefined,
                            ProtectionDomain protectionDomain, byte[] classfileBuffer) {
        if (!TARGET_CLASS.equals(className)) {
            return null; // null = leave this class untouched
        }
        try {
            byte[] patched = patch(classfileBuffer);
            System.out.println("[Charon] patched LuaManager.init");
            return patched;
        } catch (Throwable failure) {
            // A transformer must never take the server down; unpatched means "Charon absent".
            System.out.println("[Charon] could not patch LuaManager.init: " + failure);
            return null;
        }
    }

    static byte[] patch(byte[] original) {
        ClassFile classFile = ClassFile.of();
        ClassModel model = classFile.parse(original);
        boolean[] found = {false};
        CodeTransform callBridgeBeforeReturn = (builder, element) -> {
            if (element instanceof ReturnInstruction) {
                builder.invokestatic(BRIDGE, "onLuaInit", NO_ARGS_VOID);
            }
            builder.with(element);
        };
        ClassTransform transform = ClassTransform.transformingMethodBodies(
                (MethodModel method) -> {
                    boolean isTarget = method.methodName().equalsString(TARGET_METHOD)
                            && method.methodType().equalsString(TARGET_DESCRIPTOR);
                    found[0] |= isTarget;
                    return isTarget;
                },
                callBridgeBeforeReturn);
        byte[] patched = classFile.transformClass(model, transform);
        if (!found[0]) {
            throw new IllegalStateException("LuaManager.init()V not found; game build changed?");
        }
        return patched;
    }
}
