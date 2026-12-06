-- Charon test mod (not part of the bundle). Prints what Charon decided this boot.
-- Charon_hello and Charon_report are globals that the Charon agent registers when the server
-- builds its Lua environment (rftd/charon/LuaBridge.java). No agent on the start line, or the
-- game build not approved = no globals.
-- If a Java body fails it returns nil (main repo CLAUDE.md section 2).

if not isServer() then return end

local function onServerStarted()
    if not Charon_hello then
        print("[Charon] not present in Lua: started without -javaagent:Charon.jar, or the game build is"
            .. " not approved (see the [Charon] OFF line in the console window)")
        return
    end
    local report = Charon_hello()
    if report == nil then
        print("[Charon] present, but the hello call failed; see the Java error above")
        return
    end
    print("[Charon] Lua side got: " .. report)
    print("[Charon] report: " .. (string.gsub(Charon_report() or "nil", "\n", "; ")))
    print("[Charon] Charon_has(lua-bridge) = " .. tostring(Charon_has("lua-bridge"))
        .. ", Charon_has(no-such-feature) = " .. tostring(Charon_has("no-such-feature")))
end

Events.OnServerStarted.Add(onServerStarted)
