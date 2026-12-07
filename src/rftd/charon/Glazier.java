package rftd.charon;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import zombie.core.math.PZMath;
import zombie.core.properties.IsoPropertyType;
import zombie.core.properties.PropertyContainer;
import zombie.iso.SpriteDetails.IsoFlagType;
import zombie.iso.sprite.IsoSprite;
import zombie.iso.sprite.IsoSpriteManager;

/**
 * The "glazier" hook (see GlazierPatch, STEP3.md). One job: when a scripted window tile enters
 * a face's sprite map, add the window's open, smashed and glass-removed tiles to the same map,
 * pointing at the same TileInfo. Then an open or smashed window finds its face and tile on
 * load and on sync, the way a closed one does.
 *
 * The variants are computed exactly as the game computes them:
 *   - IsoWindow takes them as the closed tile + the closed tile's OpenTileOffset,
 *     SmashedTileOffset and GlassRemovedOffset, via IsoSprite.getSprite(manager, sprite, offset)
 *     (IsoWindow.java:99-123, IsoSprite.java:206-213).
 *   - The game's own window-sprite pass reads only window-flagged tiles, parses the offset with
 *     PZMath.tryParseInt(value, 0) and skips an offset of 0 (IsoWorld.java:1514-1522). Same here.
 * These are precondition checks: tile data that fails them is skipped, never thrown and caught.
 *
 * Runs on the main thread at startup, once per scripted tile, before any chunk loads
 * (IsoWorld.java:1865-1887 -> ScriptManager.java:369). No per-frame or per-packet cost.
 *
 * What changes once an open/smashed window's SpriteConfig is valid (read 2026-12-07):
 *   - getMasterObject() still returns nil for it: getMultiSquareMaster checks the object's
 *     current sprite against the closed tile name through TileInfo.verifyObject, for 1x1 objects
 *     too (SpriteConfig.java:144-147, SpriteConfigManager.java:576-579). It returned nil before
 *     (config invalid), so that is unchanged.
 *   - getAllMultiSquareObjects now returns the window itself instead of an empty list, so
 *     isObjectNoContainerOrEmpty (IsoObject.java:6243-6256) and the content dump
 *     (IsoObjectUtils.java:186-198) see the window's own components. Correct behaviour.
 *   - getObjectInfoFromSprite (SpriteConfigManager.java:86-92) resolves the variant tiles to the
 *     window's object. Its two callers (ISWorldObjectContextMenu.lua:3083 barricades,
 *     MORainCollectorBarrel.lua:57 barrels) never pass a window tile.
 *
 * Known limits:
 *   - "Put only if absent" covers one face's map. A script parsed later that uses one of these
 *     variants as its own tile (another face of the same script, or a mod's script) is not seen
 *     here: scripts and faces are built one by one (SpriteConfigManager.java:126-135, 168-191),
 *     and getFaceForSprite / getObjectInfoFromSprite would then match whichever comes first.
 *     Vanilla has no such case; the startup line names every variant so a clash shows.
 *   - Lua that changes the offset properties in OnLoadedTileDefinitions runs after this table is
 *     built (IsoWorld.java:1887-1889) and is not seen.
 *   - IsoWindow reloads its open/smashed/glass-removed sprites from the save by sprite ID
 *     (IsoWindow.java:497-508), not by offset; a window saved under other tile definitions can
 *     still miss and warn.
 *
 * Failure: this runs inside the game's CreateTile, so it is a Throwable boundary (CLAUDE.md
 * section 2, case 3). A failure logs, turns the feature off through Patches.markOff, and returns
 * normally; CreateTile then finishes as vanilla. Variants already added for earlier tiles stay:
 * they were computed the way IsoWindow computes its own sprites, so they are correct (Omen,
 * 2026-12-07). After a failure every later call returns at the isOn check.
 *
 * The call site itself is outside this boundary (STEP3.md section 5, TODO.md): this class must
 * link and initialize without failing, so it has no static initializer and touches game classes
 * only inside the guarded method bodies.
 * That same IsoWorld.java:1510-1522 pass already builds the game's own maps from variant tile back 
 * to closed tile: CellLoader.smashedWindowSpriteMap and glassRemovedWindowSpriteMap. It has no open 
 * map. So the engine already treats these tiles as the same window, and Glazier just teaches 
 * SpriteConfig the same thing, now including the open tile.
 */
public final class Glazier {
    /** Tiles that gained at least one variant this run. Main thread only (see above). */
    private static int tilesTaught;

    private Glazier() {}

    /**
     * Called from the patched FaceInfo.CreateTile right after `this.sprites.put(tile, tileInfo)`.
     *
     * @param sprites  the face's sprite map, HashMap<String, TileInfo> in the game
     * @param tile     the tile name just put
     * @param tileInfo the TileInfo just put, passed as Object (private game type)
     */
    public static void addVariants(HashMap<String, Object> sprites, String tile, Object tileInfo) {
        if (!Patches.isOn(GlazierPatch.FEATURE)) {
            return;
        }
        try {
            List<String> added = teach(sprites, tile, tileInfo);
            if (!added.isEmpty()) {
                tilesTaught++;
                Agent.say(GlazierPatch.FEATURE + ": " + tile + " + " + String.join(", ", added));
            }
        } catch (Throwable failure) {
            // Anything thrown here would escape into the game's script load. Off, and vanilla
            // finishes CreateTile.
            Patches.markOff(GlazierPatch.FEATURE,
                    "failed on " + tile + " after " + tilesTaught + " tile(s) taught: " + failure);
        }
    }

    /** Adds the tile's window-state variants to the map. Returns the names added, in order. */
    private static List<String> teach(HashMap<String, Object> sprites, String tile, Object tileInfo) {
        IsoSpriteManager manager = IsoSpriteManager.instance;
        // namedMap, not getSprite(String): getSprite creates a sprite for an unknown name
        // (IsoSpriteManager.java:53-57).
        IsoSprite sprite = manager.namedMap.get(tile);
        if (sprite == null) {
            // parseSpriteConfigScript calls CreateTile only after this same lookup succeeded
            // (SpriteConfigManager.java:183-187). Null means that caller changed: fail loudly.
            throw new IllegalStateException("tile " + tile + " is not a loaded sprite");
        }
        PropertyContainer properties = sprite.getProperties();
        int[] offsets = {
                offset(properties, IsoPropertyType.OPEN_TILE_OFFSET),
                offset(properties, IsoPropertyType.SMASHED_TILE_OFFSET),
                offset(properties, IsoPropertyType.GLASS_REMOVED_OFFSET),
        };
        List<String> added = new ArrayList<>(offsets.length);
        if (offsets[0] == 0 && offsets[1] == 0 && offsets[2] == 0) {
            return added; // not a window tile: most of the table
        }
        if (!properties.has(IsoFlagType.windowW) && !properties.has(IsoFlagType.windowN)) {
            // The filter IsoWorld.java:1514 uses. Said out loud because STEP3 could not prove
            // offline that scripted window tiles carry the flag at this point; if they don't,
            // this line is why the feature does nothing.
            Agent.say(GlazierPatch.FEATURE + ": " + tile + " has window offsets but no window flag; skipped");
            return added;
        }
        for (int offset : offsets) {
            if (offset == 0) {
                continue;
            }
            IsoSprite variant = IsoSprite.getSprite(manager, sprite, offset);
            if (variant == null || variant == sprite || variant.getName() == null) {
                continue;
            }
            if (sprites.putIfAbsent(variant.getName(), tileInfo) == null) {
                added.add(variant.getName());
            }
        }
        return added;
    }

    /** The property's offset, or 0 when it is absent or not a number (IsoWorld.java:1517-1522). */
    private static int offset(PropertyContainer properties, IsoPropertyType key) {
        String value = properties.get(key);
        return value == null ? 0 : PZMath.tryParseInt(value, 0);
    }
}
