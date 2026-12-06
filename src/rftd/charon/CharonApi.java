package rftd.charon;

import se.krka.kahlua.integration.annotations.LuaMethod;
import zombie.core.Core;
import zombie.core.skinnedmodel.ModelManager;
import zombie.core.skinnedmodel.model.Model;
import zombie.core.skinnedmodel.model.SkinningData;

/**
 * The Lua-callable surface of Charon. Step 1 holds only the hello check.
 *
 * An exposed Java method that throws returns nil to Lua instead of raising
 * (CLAUDE.md section 2, MethodCaller.java:33-56), so Lua reads nil as "failed".
 */
public final class CharonApi {

    /**
     * Step 1 check. Besides "Charon is alive", it reports what Effigy will depend on:
     * that the headless server really has the body mesh, skeleton and animation clips
     * in memory (GameServer.java:1425-1427 -> ModelManager.create, noOpenGL = true).
     */
    @LuaMethod(name = "Charon_hello", global = true)
    public String hello() {
        String report = "Charon OK - game " + Core.getInstance().getGameAndBuildVersion()
                + ", " + describeModels();
        System.out.println("[Charon] " + report);
        return report;
    }

    private static String describeModels() {
        ModelManager models = ModelManager.instance;
        if (!models.isCreated()) {
            return "model manager not created yet";
        }
        Model body = models.getLoadedModel("skinned/malebody");
        if (body == null || body.mesh == null) {
            return "male body model not loaded";
        }
        SkinningData skeleton = body.mesh.skinningData;
        return "noOpenGL " + ModelManager.noOpenGL
                + ", male body mesh " + body.mesh.fullPath
                + ", bones " + (skeleton == null ? "none" : String.valueOf(skeleton.numBones()))
                + ", animation clips " + models.getAllAnimationClips().size();
    }
}
