-- Charon step 1 check (test mod, not part of the bundle).
-- Charon_hello is a global that the Charon agent registers when the server builds its Lua
-- environment (rftd/charon/LuaBridge.java). No agent on the start line = no global.
-- If the Java body fails it returns nil (CLAUDE.md section 2).

if not isServer() then return end

local function onServerStarted()
    if not Charon_hello then
        print("[Charon] not present: the server was started without -javaagent:Charon.jar")
        return
    end
    local report = Charon_hello()
    if report == nil then
        print("[Charon] present, but the hello call failed; see the Java error above")
        return
    end
    print("[Charon] Lua side got: " .. report)
end

Events.OnServerStarted.Add(onServerStarted)
