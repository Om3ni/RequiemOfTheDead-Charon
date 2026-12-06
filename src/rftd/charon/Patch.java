package rftd.charon;

import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.ClassTransform;
import java.lang.classfile.CodeTransform;
import java.lang.classfile.MethodModel;

/**
 * One Charon patch: a change to one method of one game class.
 *
 * The per-patch check lives here, so every patch gets it without writing it. Before changing
 * anything, the patch confirms its target method exists exactly once with the exact
 * signature it was written against. If not, the game code has changed under us: the patch
 * throws, Patches marks it off with the reason, and the game's own code runs unchanged.
 * Other patches are not affected.
 *
 * Subclasses supply the target and the change to its body ({@link #code()}). The feature
 * name is what Lua asks about through Charon_has(name) and Core's RDCharon.has(name).
 */
abstract class Patch {
    /** Feature name, lower-case with dashes, e.g. "lua-bridge". */
    abstract String feature();

    /** Internal class name, e.g. "zombie/Lua/LuaManager". */
    abstract String targetClass();

    abstract String targetMethod();

    /** JVM descriptor, e.g. "()V". */
    abstract String targetDescriptor();

    /** The change applied to the target method's body. */
    abstract CodeTransform code();

    /** One line for the log and for Charon_report(), saying what the patch is for. */
    abstract String purpose();

    final byte[] apply(byte[] original) {
        ClassFile classFile = ClassFile.of();
        ClassModel model = classFile.parse(original);
        int matches = 0;
        for (MethodModel method : model.methods()) {
            if (isTarget(method)) {
                matches++;
            }
        }
        if (matches != 1) {
            throw new IllegalStateException(targetClass().replace('/', '.') + "." + targetMethod()
                    + targetDescriptor() + " found " + matches + " time(s), expected 1; game code changed?");
        }
        ClassTransform transform = ClassTransform.transformingMethodBodies(this::isTarget, code());
        return classFile.transformClass(model, transform);
    }

    private boolean isTarget(MethodModel method) {
        return method.methodName().equalsString(targetMethod())
                && method.methodType().equalsString(targetDescriptor());
    }
}
