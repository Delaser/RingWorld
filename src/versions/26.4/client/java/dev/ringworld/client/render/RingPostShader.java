package dev.ringworld.client.render;

import java.util.function.Predicate;
import net.minecraft.resources.Identifier;

/** Resolve a missing standard post vertex against the active resources at pass construction. */
public final class RingPostShader {
    private static final Identifier QUAD = Identifier.parse("minecraft:core/screenquad");
    private static final Identifier TRIANGLE = Identifier.parse("minecraft:core/screentriangle");
    private static final Identifier OLD_SOURCE = Identifier.parse("minecraft:shaders/core/screenquad.vsh");
    private static final Identifier NEW_SOURCE = Identifier.parse("minecraft:shaders/core/screentriangle.vsh");

    private RingPostShader() {}

    public static Identifier vertex(Identifier original, Predicate<Identifier> available) {
        if (!QUAD.equals(original) || available.test(OLD_SOURCE) || !available.test(NEW_SOURCE)) {
            return original;
        }
        // PostChain already issues one fullscreen triangle. Both shaders supply texCoord.
        return TRIANGLE;
    }
}
