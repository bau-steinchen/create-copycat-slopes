package de.bausteinchen.ccslopes.geometry;

/** Read-only view on the real world, so the planner can be tested without Minecraft. */
@FunctionalInterface
public interface WorldProbe {
    enum Kind {
        /** Air, plants, snow layers, fluids: may be filled. */
        REPLACEABLE,
        /** Any solid block: never replaced, ends the subgrade. */
        SOLID,
        /** A train track block: cells here are left out. */
        TRACK
    }

    Kind probe(int x, int y, int z);

    WorldProbe ALL_AIR = (x, y, z) -> Kind.REPLACEABLE;
}
