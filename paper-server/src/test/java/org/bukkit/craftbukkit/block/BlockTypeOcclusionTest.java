package org.bukkit.craftbukkit.block;

import org.bukkit.block.BlockType;
import org.bukkit.support.environment.AllFeatures;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@AllFeatures
public class BlockTypeOcclusionTest {

    // Observer occludes light (canOcclude=true) but is hard-coded as NOT a redstone conductor.
    // This is the canonical mismatch case from issue #13790.
    @Test
    public void observerHasMismatchedOcclusionAndConduction() {
        assertTrue(BlockType.OBSERVER.canOcclude(), "Observer should occlude light");
        assertFalse(BlockType.OBSERVER.isRedstoneConductor(), "Observer should not be a redstone conductor");
    }

    // Redstone Block: same shape of mismatch as Observer.
    @Test
    public void redstoneBlockHasMismatchedOcclusionAndConduction() {
        assertTrue(BlockType.REDSTONE_BLOCK.canOcclude(), "Redstone block should occlude light");
        assertFalse(BlockType.REDSTONE_BLOCK.isRedstoneConductor(), "Redstone block should not be a redstone conductor");
    }

    // Plain full opaque block: both predicates agree (true).
    @Test
    public void stoneIsBothOccludingAndRedstoneConductor() {
        assertTrue(BlockType.STONE.canOcclude());
        assertTrue(BlockType.STONE.isRedstoneConductor());
    }

    // Non-block / empty block: both predicates agree (false).
    @Test
    public void airIsNeitherOccludingNorRedstoneConductor() {
        assertFalse(BlockType.AIR.canOcclude());
        assertFalse(BlockType.AIR.isRedstoneConductor());
    }

    // Backwards-compatibility guarantee: the deprecated isOccluding() must keep
    // returning the historical (isRedstoneConductor) value for every BlockType.
    // If this ever changes, every plugin using isOccluding for spawn / chest /
    // redstone checks would silently break.
    @Test
    @SuppressWarnings("deprecation")
    public void legacyIsOccludingMatchesIsRedstoneConductorForEveryType() {
        for (BlockType type : org.bukkit.Registry.BLOCK) {
            assertEquals(
                type.isRedstoneConductor(),
                type.isOccluding(),
                () -> "isOccluding() must equal isRedstoneConductor() for " + type.key()
                    + " (legacy compatibility for issue #13790)"
            );
        }
    }

    // BlockData side already had correct canOcclude semantics; assert the new
    // BlockType#canOcclude is aligned with BlockData#isOccluding on the default state.
    @Test
    public void blockTypeCanOccludeMatchesBlockDataIsOccluding() {
        for (BlockType type : org.bukkit.Registry.BLOCK) {
            assertEquals(
                type.canOcclude(),
                type.createBlockData().isOccluding(),
                () -> "BlockType#canOcclude() must match default BlockData#isOccluding() for " + type.key()
            );
        }
    }
}
