package rftd.charon;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.instruction.InvokeInstruction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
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
