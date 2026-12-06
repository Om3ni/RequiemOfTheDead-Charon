package rftd.charon;

import zombie.Lua.LuaManager;

/**
 * Called from the patched LuaManager.init() (see LuaInitPatch). Registers CharonApi's
 * @LuaMethod(global = true) methods as Lua globals, the same way the game registers its own
 * (Exposer.exposeAll -> exposeGlobalFunctions(new GlobalObject()), LuaManager.java:2678).
 */
public final class LuaBridge {
    private LuaBridge() {}

    public static void onLuaInit() {
        try {
            LuaManager.exposer.exposeGlobalFunctions(new CharonApi());
            System.out.println("[Charon] Lua functions registered");
        } catch (Throwable failure) {
            // Never let our hook break the game's own Lua start-up.
            System.out.println("[Charon] could not register Lua functions: " + failure);
        }
    }
}
