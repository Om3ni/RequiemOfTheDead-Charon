package rftd.charon;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every Charon patch, and the state of each feature.
 *
 * A feature is "waiting" until its target class loads, then "on" or "off: <reason>". When the
 * game build is not approved, nothing is installed and every feature reads "off: <reason>".
 * Lua reads these states through Charon_has and Charon_report (CharonApi).
 */
final class Patches implements ClassFileTransformer {
    private static final String WAITING = "waiting";
    private static final String ON = "on";

    private static final Map<String, String> STATES = Collections.synchronizedMap(new LinkedHashMap<>());
    private static volatile BuildPin.Result build;

    private final List<Patch> patches;

    private Patches(List<Patch> patches) {
        this.patches = patches;
    }

    /** All patches Charon knows. A new patch is added here and nowhere else. */
    static List<Patch> all() {
        List<Patch> list = new ArrayList<>();
        list.add(new LuaInitPatch());
        list.add(new GlazierPatch());
        return list;
    }

    /** Called once from premain. Installs the patches only on an approved build. */
    static void install(Instrumentation instrumentation, BuildPin.Result result) {
        build = result;
        List<Patch> patches = all();
        if (!result.approved()) {
            for (Patch patch : patches) {
                STATES.put(patch.feature(), "off: " + result.reason());
            }
            return;
        }
        for (Patch patch : patches) {
            STATES.put(patch.feature(), WAITING);
        }
        instrumentation.addTransformer(new Patches(patches));
    }

    @Override
    public byte[] transform(ClassLoader loader, String className, Class<?> classBeingRedefined,
                            ProtectionDomain protectionDomain, byte[] classfileBuffer) {
        byte[] current = null;
        for (Patch patch : patches) {
            if (!patch.targetClass().equals(className)) {
                continue;
            }
            try {
                byte[] patched = patch.apply(current != null ? current : classfileBuffer);
                current = patched;
                STATES.put(patch.feature(), ON);
                Agent.say("on: " + patch.feature() + " - " + patch.purpose());
            } catch (Throwable failure) {
                // A transformer must never take the server down. Off means the game's own code runs.
                STATES.put(patch.feature(), "off: " + failure.getMessage());
                Agent.say("off: " + patch.feature() + " - " + failure);
            }
        }
        return current; // null = class left untouched
    }

    /**
     * Turns an applied feature off at run time, from its hook's catch (CLAUDE.md section 2, case 3),
     * and says so. Never throws: it is called from inside game code. Hooks check isOn first, so
     * after this the feature's hook does nothing.
     */
    static void markOff(String feature, String reason) {
        STATES.put(feature, "off: " + reason);
        Agent.say("off: " + feature + " - " + reason);
    }

    /** True only when the feature's patch is applied. */
    static boolean isOn(String feature) {
        return ON.equals(STATES.get(feature));
    }

    /** One line per feature, plus the build, for Charon_report() and the log. */
    static String report() {
        StringBuilder text = new StringBuilder();
        BuildPin.Result result = build;
        if (result == null) {
            text.append("build: not checked");
        } else if (result.approved()) {
            text.append("build: approved (").append(result.label()).append(")");
        } else {
            text.append("build: OFF - ").append(result.reason());
        }
        synchronized (STATES) {
            for (Map.Entry<String, String> entry : STATES.entrySet()) {
                text.append("\n").append(entry.getKey()).append(": ").append(entry.getValue());
            }
        }
        return text.toString();
    }
}
