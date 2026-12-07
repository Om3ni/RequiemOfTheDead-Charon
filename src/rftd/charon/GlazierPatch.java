package rftd.charon;

import java.lang.classfile.CodeBuilder;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeTransform;
import java.lang.classfile.Instruction;
import java.lang.classfile.Opcode;
import java.lang.classfile.TypeKind;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.LoadInstruction;
import java.lang.classfile.instruction.StackInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Feature "glazier": windows that carry a sprite-config entity keep its info when they are open,
 * smashed or have their glass removed. Plan and evidence: STEP3.md.
 *
 * Which windows: ordinary MAP windows on the tiles a script names. Script load flags those tiles
 * as entity tiles (SpriteConfigManager.java:139-142), and the map loader attaches the entity to
 * every window it builds on them (CellLoader.java:173-181 -> GameEntityFactory.java:86-104). In
 * vanilla that is Wooden_Windows on fixtures_windows_01_0/_1. Crafted windows carry no entity:
 * the recipe replaces the built object with a plain IsoWindow (buildRecipeCode.lua:542-551).
 *
 * The defect: SpriteConfig.initObjectInfo finds an object's face and tile by its CURRENT sprite
 * name (SpriteConfig.java:55-74). The sprite-config table only knows a window's closed tile, so
 * an open or smashed window misses, logs "Invalid SpriteConfig object!", and loses its info.
 *
 * The fix: FaceInfo.CreateTile is the only place a tile enters a face's sprite map
 * (SpriteConfigManager.java:470, `this.sprites.put(sprite, tileInfo)`). Right after that put,
 * this patch adds one call: Glazier.addVariants(this.sprites, sprite, tileInfo), which teaches
 * the map the window's other tiles. CreateTile runs once per scripted tile at startup
 * (IsoWorld.java:1887 -> ScriptManager.java:369 -> SpriteConfigManager.java:187).
 *
 * Bytecode read in 42.22.2 with javap -c -p -l (2026-12-07):
 *   123 aload_0; 124 getfield sprites:HashMap; 127 aload_1; 128 aload 6;
 *   130 invokevirtual HashMap.put; 133 pop; 134 aload 6; 136 areturn
 * Slot 6 is the TileInfo local on both branches (astore 6 at 67 and 108). The transform does
 * not trust that reading on a later build: it requires that exact sequence, once, and throws
 * otherwise, so a build that moves the local turns this feature off instead of passing the
 * wrong value. The TileInfo goes out as Object, so Charon never names the private nested type.
 */
final class GlazierPatch extends Patch {
    /** Also read by Glazier. A compile-time constant, so reading it never loads this class. */
    static final String FEATURE = "glazier";

    private static final String FACE_INFO = "zombie/entity/components/spriteconfig/SpriteConfigManager$FaceInfo";
    private static final ClassDesc FACE_INFO_DESC = ClassDesc.ofInternalName(FACE_INFO);
    private static final ClassDesc HASH_MAP = ClassDesc.of("java.util.HashMap");
    private static final ClassDesc GLAZIER = ClassDesc.of("rftd.charon.Glazier");
    private static final MethodTypeDesc ADD_VARIANTS =
            MethodTypeDesc.ofDescriptor("(Ljava/util/HashMap;Ljava/lang/String;Ljava/lang/Object;)V");
    private static final String SPRITES_FIELD = "sprites";
    private static final String SPRITES_TYPE = "Ljava/util/HashMap;";
    private static final String PUT_TYPE = "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;";
    /** CreateTile's String parameter (the tile name). */
    private static final int TILE_NAME_SLOT = 1;
    /** CreateTile's TileInfo local, see the javap reading above. */
    private static final int TILE_INFO_SLOT = 6;

    @Override
    String feature() {
        return FEATURE;
    }

    @Override
    String targetClass() {
        return FACE_INFO;
    }

    @Override
    String targetMethod() {
        return "CreateTile";
    }

    @Override
    String targetDescriptor() {
        return "(Ljava/lang/String;IIIZ)Lzombie/entity/components/spriteconfig/SpriteConfigManager$TileInfo;";
    }

    @Override
    String purpose() {
        return "open, smashed and glass-removed windows keep their sprite-config info";
    }

    @Override
    CodeTransform code() {
        return CodeTransform.ofStateful(PutThenHook::new);
    }

    /**
     * Passes CreateTile through unchanged, except that after the one sprite-map put and its pop
     * it emits the Glazier call. Throws (feature off) when the method holds no map put, more
     * than one, or one whose arguments are not `this.sprites, tile name, slot 6`.
     */
    private static final class PutThenHook implements CodeTransform {
        /** The last instructions before the current one, newest first; labels and line numbers skipped. */
        private final Deque<Instruction> recent = new ArrayDeque<>();
        private int puts;
        private boolean awaitingPop;
        private boolean hooked;

        @Override
        public void accept(CodeBuilder builder, CodeElement element) {
            if (!(element instanceof Instruction instruction)) {
                builder.with(element);
                return;
            }
            if (awaitingPop) {
                awaitingPop = false;
                if (!(instruction instanceof StackInstruction stack && stack.opcode() == Opcode.POP)) {
                    throw refused("the sprite-map put's result is not popped right away");
                }
                builder.with(element);
                builder.aload(0)
                        .getfield(FACE_INFO_DESC, SPRITES_FIELD, HASH_MAP)
                        .aload(TILE_NAME_SLOT)
                        .aload(TILE_INFO_SLOT)
                        .invokestatic(GLAZIER, "addVariants", ADD_VARIANTS);
                hooked = true;
                remember(instruction);
                return;
            }
            if (instruction instanceof InvokeInstruction call && isMapPut(call)) {
                puts++;
                if (puts > 1) {
                    throw refused("more than one map put");
                }
                if (!putArgumentsMatch()) {
                    throw refused("the map put is not `this.sprites.put(<param 1>, <local "
                            + TILE_INFO_SLOT + ">)`");
                }
                awaitingPop = true;
            }
            remember(instruction);
            builder.with(element);
        }

        @Override
        public void atEnd(CodeBuilder builder) {
            if (!hooked) {
                throw refused(puts == 0 ? "no map put" : "the map put is not followed by its pop");
            }
        }

        private void remember(Instruction instruction) {
            recent.addFirst(instruction);
            if (recent.size() > 4) {
                recent.removeLast();
            }
        }

        /** Newest first: aload 6, aload_1, getfield sprites, aload_0. */
        private boolean putArgumentsMatch() {
            if (recent.size() < 4) {
                return false;
            }
            Instruction[] last = recent.toArray(new Instruction[0]);
            return isReferenceLoad(last[0], TILE_INFO_SLOT)
                    && isReferenceLoad(last[1], TILE_NAME_SLOT)
                    && last[2] instanceof FieldInstruction field
                    && field.opcode() == Opcode.GETFIELD
                    && field.owner().asInternalName().equals(FACE_INFO)
                    && field.name().equalsString(SPRITES_FIELD)
                    && field.type().equalsString(SPRITES_TYPE)
                    && isReferenceLoad(last[3], 0);
        }

        private static boolean isReferenceLoad(Instruction instruction, int slot) {
            return instruction instanceof LoadInstruction load
                    && load.typeKind() == TypeKind.REFERENCE
                    && load.slot() == slot;
        }

        /** Any put into a HashMap or Map counts, so a second map write anywhere in the method is refused. */
        private static boolean isMapPut(InvokeInstruction call) {
            String owner = call.owner().asInternalName();
            return (owner.equals("java/util/HashMap") || owner.equals("java/util/Map"))
                    && call.name().equalsString("put")
                    && call.type().equalsString(PUT_TYPE);
        }

        private static IllegalStateException refused(String why) {
            return new IllegalStateException("FaceInfo.CreateTile: " + why
                    + "; expected the 42.22.2 shape (see GlazierPatch). Game code changed?");
        }
    }
}
