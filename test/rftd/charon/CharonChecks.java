package rftd.charon;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.Instruction;
import java.lang.classfile.MethodModel;
import java.lang.classfile.Opcode;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.LoadInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;

/**
 * Offline checks for the safety switch, run against the pinned game jar (no server needed).
 *
 *   javac -cp <game jar> -d build/test src/rftd/charon/*.java test/rftd/charon/*.java
 *   java  -cp build/test;<game jar>;resources rftd.charon.CharonChecks <game jar>
 *
 * Prints PASS/FAIL per check and exits 1 if any failed.
 */
public final class CharonChecks {
    private static int failed;

    public static void main(String[] args) throws Exception {
        Path gameJar = Path.of(args[0]);

        // 1. The approved list parser keeps hashes, lower-cases them, ignores comments and junk.
        Map<String, String> parsed = BuildPin.readApproved(new ByteArrayInputStream((
                "# comment\n"
                + "ABCDEF0123456789abcdef0123456789ABCDEF0123456789abcdef0123456789 42.99.0 # trailing\n"
                + "not-a-hash 1.0\n\n").getBytes(StandardCharsets.UTF_8)));
        check("approved list parser", parsed.size() == 1
                && "42.99.0".equals(parsed.get("abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789")));
        check("approved list missing = empty", BuildPin.readApproved(null).isEmpty());

        // 2. The shipped list approves the pinned 42.22.2 jar.
        String sha = BuildPin.sha256(gameJar);
        Map<String, String> shipped;
        try (InputStream in = CharonChecks.class.getClassLoader().getResourceAsStream(BuildPin.APPROVED_RESOURCE)) {
            shipped = BuildPin.readApproved(in);
        }
        check("pinned game jar is approved (" + sha.substring(0, 12) + "...)", shipped.containsKey(sha));

        // 3. lua-bridge applies to the real LuaManager and adds exactly the bridge call(s).
        byte[] luaManager = classBytes(gameJar, "zombie/Lua/LuaManager.class");
        byte[] patched = new LuaInitPatch().apply(luaManager);
        check("lua-bridge applies to LuaManager.init", bridgeCalls(patched) >= 1 && bridgeCalls(luaManager) == 0);

        // 4. The per-patch check refuses a class without the target method.
        byte[] core = classBytes(gameJar, "zombie/core/Core.class");
        boolean refused;
        try {
            new LuaInitPatch().apply(core);
            refused = false;
        } catch (IllegalStateException expected) {
            refused = expected.getMessage().contains("found 0 time(s)");
        }
        check("per-patch check refuses a missing target", refused);

        // 5. glazier applies to the real FaceInfo: one Glazier call, right after the put's pop.
        byte[] faceInfo = classBytes(gameJar, FACE_INFO + ".class");
        byte[] glazed = new GlazierPatch().apply(faceInfo);
        check("glazier applies to FaceInfo.CreateTile", glazierCalls(faceInfo) == 0 && glazierCalls(glazed) == 1
                && hookFollowsPop(glazed));

        // 6. The patched class passes the JVM's own verifier (stack maps, slot types).
        check("glazier: patched FaceInfo passes the verifier", passesVerifier(glazed, FACE_INFO.replace('/', '.')));

        // 7-10. glazier refuses every other shape.
        check("glazier refuses a class without CreateTile", refuses(new GlazierPatch(), core, "found 0 time(s)"));
        check("glazier refuses a CreateTile with two map puts",
                refuses(new GlazierPatch(), fakeFaceInfo(2, 6), "more than one map put"));
        check("glazier refuses a put from a slot other than 6",
                refuses(new GlazierPatch(), fakeFaceInfo(1, 7), "is not `this.sprites.put"));
        check("glazier refuses a CreateTile without a map put",
                refuses(new GlazierPatch(), fakeFaceInfo(0, 6), "no map put"));

        System.out.println(failed == 0 ? "ALL PASS" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }

    private static int bridgeCalls(byte[] classBytes) {
        ClassModel model = ClassFile.of().parse(classBytes);
        int calls = 0;
        for (MethodModel method : model.methods()) {
            if (!method.methodName().equalsString("init") || !method.methodType().equalsString("()V")) {
                continue;
            }
            var code = method.code().orElseThrow();
            for (var element : code) {
                if (element instanceof InvokeInstruction call
                        && call.owner().asInternalName().equals("rftd/charon/LuaBridge")
                        && call.name().equalsString("onLuaInit")) {
                    calls++;
                }
            }
        }
        return calls;
    }

    private static final String FACE_INFO = "zombie/entity/components/spriteconfig/SpriteConfigManager$FaceInfo";
    private static final String CREATE_TILE_TYPE =
            "(Ljava/lang/String;IIIZ)Lzombie/entity/components/spriteconfig/SpriteConfigManager$TileInfo;";

    private static MethodModel createTile(byte[] classBytes) {
        for (MethodModel method : ClassFile.of().parse(classBytes).methods()) {
            if (method.methodName().equalsString("CreateTile") && method.methodType().equalsString(CREATE_TILE_TYPE)) {
                return method;
            }
        }
        throw new IllegalStateException("no CreateTile");
    }

    private static boolean isGlazierCall(Object element) {
        return element instanceof InvokeInstruction call
                && call.owner().asInternalName().equals("rftd/charon/Glazier")
                && call.name().equalsString("addVariants");
    }

    private static int glazierCalls(byte[] classBytes) {
        int calls = 0;
        for (var element : createTile(classBytes).code().orElseThrow()) {
            if (isGlazierCall(element)) {
                calls++;
            }
        }
        return calls;
    }

    /** The instructions just before the Glazier call are: put, pop, aload_0, getfield, aload_1, aload 6. */
    private static boolean hookFollowsPop(byte[] classBytes) {
        List<Instruction> instructions = new ArrayList<>();
        for (var element : createTile(classBytes).code().orElseThrow()) {
            if (element instanceof Instruction instruction) {
                instructions.add(instruction);
            }
        }
        for (int i = 0; i < instructions.size(); i++) {
            if (isGlazierCall(instructions.get(i))) {
                return i >= 6
                        && instructions.get(i - 6) instanceof InvokeInstruction put && put.name().equalsString("put")
                        && instructions.get(i - 5).opcode() == Opcode.POP
                        && instructions.get(i - 4) instanceof LoadInstruction a && a.slot() == 0
                        && instructions.get(i - 3) instanceof FieldInstruction f && f.name().equalsString("sprites")
                        && instructions.get(i - 2) instanceof LoadInstruction b && b.slot() == 1
                        && instructions.get(i - 1) instanceof LoadInstruction c && c.slot() == 6;
            }
        }
        return false;
    }

    /** Defines the class in a throwaway loader and links it, which runs the JVM verifier. */
    private static boolean passesVerifier(byte[] classBytes, String binaryName) {
        ClassLoader loader = new ClassLoader(CharonChecks.class.getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (!name.equals(binaryName)) {
                    return super.loadClass(name, resolve);
                }
                synchronized (getClassLoadingLock(name)) {
                    Class<?> loaded = findLoadedClass(name);
                    return loaded != null ? loaded : defineClass(name, classBytes, 0, classBytes.length);
                }
            }
        };
        try {
            Class.forName(binaryName, true, loader);
            return true;
        } catch (LinkageError | ClassNotFoundException failure) {
            // Linking throws VerifyError (a LinkageError) for bad bytecode. Report it, count a FAIL.
            System.out.println("     verifier: " + failure);
            return false;
        }
    }

    private static boolean refuses(Patch patch, byte[] classBytes, String reason) {
        try {
            patch.apply(classBytes);
            return false;
        } catch (IllegalStateException expected) {
            return expected.getMessage().contains(reason);
        }
    }

    /**
     * A stand-in FaceInfo whose CreateTile does `puts` times `this.sprites.put(param1, local slot)`
     * + pop, then returns null. Real FaceInfo is (1, 6).
     */
    private static byte[] fakeFaceInfo(int puts, int slot) {
        ClassDesc hashMap = ClassDesc.of("java.util.HashMap");
        ClassDesc self = ClassDesc.ofInternalName(FACE_INFO);
        MethodTypeDesc put = MethodTypeDesc.ofDescriptor("(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;");
        return ClassFile.of().build(self, cls -> cls
                .withField("sprites", hashMap, ClassFile.ACC_PRIVATE)
                .withMethodBody("CreateTile", MethodTypeDesc.ofDescriptor(CREATE_TILE_TYPE), ClassFile.ACC_PRIVATE,
                        code -> {
                            code.aconst_null().astore(slot);
                            for (int i = 0; i < puts; i++) {
                                code.aload(0).getfield(self, "sprites", hashMap).aload(1).aload(slot)
                                        .invokevirtual(hashMap, "put", put).pop();
                            }
                            code.aconst_null().areturn();
                        }));
    }

    private static byte[] classBytes(Path jar, String entry) throws Exception {
        try (ZipFile zip = new ZipFile(jar.toFile()); InputStream in = zip.getInputStream(zip.getEntry(entry))) {
            return in.readAllBytes();
        }
    }

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (!ok) {
            failed++;
        }
    }
}
