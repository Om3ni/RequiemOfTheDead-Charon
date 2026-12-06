package rftd.charon;

import java.lang.instrument.Instrumentation;

/**
 * Charon: the suite's server-side Java framework. Our own loader, no third-party framework.
 *
 * The dedicated server is started with -javaagent:Charon.jar, so the JVM calls premain
 * before zombie.network.GameServer.main. The JVM puts the agent jar on the system class
 * path, which is what lets game classes call into ours.
 *
 * premain does two things:
 *   1. The build check (BuildPin): is this a game build we have checked? If not, Charon
 *      installs nothing and the server runs as pure vanilla.
 *   2. On an approved build, installs the patches (Patches). Each patch checks its own
 *      target before changing it and stays off on its own if the target changed.
 */
public final class Agent {
    private Agent() {}

    public static void premain(String args, Instrumentation instrumentation) {
        say("agent started on Java " + Runtime.version());
        BuildPin.Result build;
        try {
            build = BuildPin.check();
        } catch (Throwable failure) {
            build = new BuildPin.Result(false, null, null, null, "build check failed: " + failure);
        }
        if (build.approved()) {
            say("game build approved: " + build.label());
        } else {
            say("OFF - " + build.reason() + ". No patches; the server runs as vanilla."
                    + (build.sha256() == null ? "" : " Game jar SHA-256 " + build.sha256()
                    + " (" + build.gameJar() + ")"));
        }
        try {
            Patches.install(instrumentation, build);
        } catch (Throwable failure) {
            // Never let Charon stop the server from starting.
            say("could not install patches: " + failure);
        }
    }

    /*
     * Step 1 premain, replaced in the safety-switch step (2026-12-06): it installed
     * LuaInitPatch directly on any game build. Now the build check runs first and Patches
     * installs every patch, so nothing is patched on a build we haven't checked.
     *
     * public static void premain(String args, Instrumentation instrumentation) {
     *     instrumentation.addTransformer(new LuaInitPatch());
     *     System.out.println("[Charon] agent started on Java " + Runtime.version());
     * }
     */

    /** Every Charon log line starts with [Charon], so one search finds them all. */
    static void say(String line) {
        System.out.println("[Charon] " + line);
    }
}
