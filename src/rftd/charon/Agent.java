package rftd.charon;

import java.lang.instrument.Instrumentation;

/**
 * Charon: the suite's server-side Java bridge. Our own loader, no third-party framework.
 *
 * The dedicated server is started with -javaagent:Charon.jar, so the JVM calls premain
 * before zombie.network.GameServer.main. The JVM puts the agent jar on the system class
 * path, which is what lets game classes call into ours.
 *
 * It does one thing here: install LuaInitPatch, so Charon's Lua functions are registered
 * each time the game builds its Lua environment.
 */
public final class Agent {
    private Agent() {}

    public static void premain(String args, Instrumentation instrumentation) {
        instrumentation.addTransformer(new LuaInitPatch());
        System.out.println("[Charon] agent started on Java " + Runtime.version());
    }
}
