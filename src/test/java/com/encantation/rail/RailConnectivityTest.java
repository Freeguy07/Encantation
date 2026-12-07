package com.encantation.rail;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RailConnectivityTest {

    // -------------------------------------------------------------------------
    // Fake in-memory RailGraphView for deterministic topology tests
    // -------------------------------------------------------------------------

    private static final class FakeRailGraphView implements RailTopology.RailGraphView {
        private final Map<BlockPos, RailTopology.AnchorNode> anchors = new HashMap<>();
        private final Map<BlockPos, RailTopology.VanillaPoweredRailNode> vanillaRails = new HashMap<>();
        private final Set<BlockPos> signaled = new HashSet<>();
        private final Set<BlockPos> unloaded = new HashSet<>();

        FakeRailGraphView addFloorAnchor(BlockPos pos, RailKind kind, Direction forward) {
            return addAnchor(pos, Direction.DOWN, kind, floorPose(pos, forward), Map.of());
        }

        FakeRailGraphView addAnchor(
                BlockPos pos,
                Direction attachedFace,
                RailKind kind,
                RailPose pose,
                Map<BlockPos, SplineConnection> connections
        ) {
            BlockPos imm = pos.immutable();
            this.anchors.put(imm, new RailTopology.AnchorNode(imm, attachedFace, kind, pose, connections));
            return this;
        }

        FakeRailGraphView addVanillaRail(BlockPos pos, RailKind kind, RailShape shape) {
            BlockPos imm = pos.immutable();
            this.vanillaRails.put(imm, new RailTopology.VanillaPoweredRailNode(imm, kind, shape));
            return this;
        }

        FakeRailGraphView withSignal(BlockPos pos) {
            this.signaled.add(pos.immutable());
            return this;
        }

        FakeRailGraphView markUnloaded(BlockPos pos) {
            this.unloaded.add(pos.immutable());
            return this;
        }

        @Override
        public boolean isLoaded(BlockPos pos) {
            return !this.unloaded.contains(pos);
        }

        @Nullable
        @Override
        public RailTopology.AnchorNode anchorAt(BlockPos pos) {
            if (!isLoaded(pos)) {
                return null;
            }
            return this.anchors.get(pos);
        }

        @Nullable
        @Override
        public RailTopology.VanillaPoweredRailNode vanillaPoweredRailAt(BlockPos pos) {
            if (!isLoaded(pos)) {
                return null;
            }
            return this.vanillaRails.get(pos);
        }

        @Override
        public boolean hasNeighborSignal(BlockPos pos) {
            return isLoaded(pos) && this.signaled.contains(pos);
        }
    }

    private static RailPose floorPose(BlockPos pos, Direction forward) {
        return RailPose.of(
                RailPose.anchorPosition(pos, Direction.DOWN),
                Vec3.atLowerCornerOf(forward.getNormal()),
                new Vec3(0.0D, 1.0D, 0.0D)
        );
    }

    private static RailPose ascendingFloorPose(BlockPos pos, Direction ascendingToward) {
        Vec3 forward = new Vec3(ascendingToward.getStepX(), 1.0D, ascendingToward.getStepZ()).normalize();
        Vec3 up = new Vec3(-ascendingToward.getStepX(), 1.0D, -ascendingToward.getStepZ()).normalize();
        return RailPose.of(RailPose.anchorPosition(pos, Direction.DOWN).add(0.0D, 0.5D, 0.0D), forward, up);
    }

    private static RailPose wallPose(BlockPos pos, Direction attachedFace, Direction forward) {
        return RailPose.of(
                RailPose.anchorPosition(pos, attachedFace),
                Vec3.atLowerCornerOf(forward.getNormal()),
                Vec3.atLowerCornerOf(attachedFace.getOpposite().getNormal())
        );
    }

    // -------------------------------------------------------------------------
    // RailKind & SplineConnection serialization / symmetry tests
    // -------------------------------------------------------------------------

    @Test
    void railKindFromSerializedNameHandlesAllKindsAndInvalidInputs() {
        for (RailKind kind : RailKind.values()) {
            assertEquals(kind, RailKind.fromSerializedName(kind.getSerializedName()));
        }
        assertNull(RailKind.fromSerializedName(null));
        assertNull(RailKind.fromSerializedName(""));
        assertNull(RailKind.fromSerializedName("laser_rail"));
    }

    @Test
    void splineConnectionSaveLoadRoundTripAndSchemaVersion() {
        BlockPos startPos = new BlockPos(1, 64, 2);
        BlockPos endPos = new BlockPos(7, 64, 8);
        RailPose startEdge = floorPose(startPos, Direction.EAST).offsetAlongForward(0.5D);
        RailPose endEdge = floorPose(endPos, Direction.SOUTH).offsetAlongForward(-0.5D);
        SplineCurve curve = SplineCurve.create(startEdge, endEdge, false);
        SplineConnection original = SplineConnection.fromCurve(startPos, endPos, curve, RailKind.NORMAL, curve.railCost());

        CompoundTag tag = original.save();
        assertEquals(SplineConnection.SCHEMA_VERSION, tag.getInt("schema_version"));

        SplineConnection loaded = SplineConnection.tryLoad(tag);
        assertNotNull(loaded);
        assertEquals(startPos, loaded.startPos());
        assertEquals(endPos, loaded.endPos());
        assertEquals(original.railKind(), loaded.railKind());
        assertEquals(original.railCost(), loaded.railCost());
        assertEquals(original.isPrimary(), loaded.isPrimary());
        assertEquals(original.isEdgeAnchored(), loaded.isEdgeAnchored());
        assertEquals(original.startHandle(), loaded.startHandle(), 1.0E-9D);
        assertEquals(original.endHandle(), loaded.endHandle(), 1.0E-9D);
        assertVecClose(original.startPose().position(), loaded.startPose().position(), 1.0E-6D);
        assertVecClose(original.endPose().position(), loaded.endPose().position(), 1.0E-6D);
    }

    @Test
    void splineConnectionTryLoadRejectsCorruptAndSelfLoopAndDefaultsUnknownKind() {
        // Missing start_pos / end_pos
        assertNull(SplineConnection.tryLoad(new CompoundTag()));

        CompoundTag missingEnd = new CompoundTag();
        missingEnd.putLong("start_pos", new BlockPos(0, 64, 0).asLong());
        assertNull(SplineConnection.tryLoad(missingEnd));

        // Self-loop
        BlockPos pos = new BlockPos(3, 64, 3);
        CompoundTag selfLoop = new CompoundTag();
        selfLoop.putLong("start_pos", pos.asLong());
        selfLoop.putLong("end_pos", pos.asLong());
        assertNull(SplineConnection.tryLoad(selfLoop));

        // Unknown rail_kind defaults to NORMAL
        BlockPos a = new BlockPos(0, 64, 0);
        BlockPos b = new BlockPos(5, 64, 5);
        SplineCurve curve = SplineCurve.create(
                floorPose(a, Direction.EAST).offsetAlongForward(0.5D),
                floorPose(b, Direction.SOUTH).offsetAlongForward(-0.5D),
                false
        );
        CompoundTag unknownKindTag = SplineConnection.fromCurve(a, b, curve, RailKind.NORMAL, 7).save();
        unknownKindTag.putString("rail_kind", "future_maglev");
        SplineConnection recovered = SplineConnection.tryLoad(unknownKindTag);
        assertNotNull(recovered);
        assertEquals(RailKind.NORMAL, recovered.railKind());
        assertEquals(7, recovered.railCost());
    }

    @Test
    void splineConnectionSecondaryMirrorsEndpointsHandlesAndCurveGeometry() {
        BlockPos a = new BlockPos(0, 64, 0);
        BlockPos b = new BlockPos(6, 66, 6);
        SplineCurve curve = SplineCurve.create(
                floorPose(a, Direction.EAST).offsetAlongForward(0.5D),
                floorPose(b, Direction.SOUTH).offsetAlongForward(-0.5D),
                true
        );
        SplineConnection primary = SplineConnection.fromCurve(a, b, curve, RailKind.NORMAL, curve.railCost());
        SplineConnection secondary = primary.secondary();

        assertTrue(primary.isPrimary());
        assertFalse(secondary.isPrimary());
        assertEquals(b, secondary.startPos());
        assertEquals(a, secondary.endPos());
        assertEquals(primary.endHandle(), secondary.startHandle(), 1.0E-9D);
        assertEquals(primary.startHandle(), secondary.endHandle(), 1.0E-9D);
        assertEquals(primary.isEdgeAnchored(), secondary.isEdgeAnchored());

        SplineCurve forwardCurve = primary.curve();
        SplineCurve reverseCurve = secondary.curve();
        assertEquals(forwardCurve.arcLength(), reverseCurve.arcLength(), 1.0E-3D);
        double len = forwardCurve.arcLength();
        for (int i = 0; i <= 16; i++) {
            double s = (len * i) / 16.0D;
            Vec3 pFwd = forwardCurve.evaluateAtDistance(s).position();
            Vec3 pRev = reverseCurve.evaluateAtDistance(reverseCurve.arcLength() - s).position();
            assertVecClose(pFwd, pRev, 2.0E-2D);
        }
    }

    // -------------------------------------------------------------------------
    // RailTopology: floor anchor connectability & vanilla rail neighbor rules
    // -------------------------------------------------------------------------

    @Test
    void floorAnchorConnectableChecksCollinearityDiagonalAndSurface() {
        BlockPos ewPos = new BlockPos(0, 64, 0);
        BlockPos diagPos = new BlockPos(2, 64, 0);
        BlockPos wallPos = new BlockPos(4, 64, 0);

        RailPose diagPose = RailPose.of(
                RailPose.anchorPosition(diagPos, Direction.DOWN),
                new Vec3(1.0D, 0.0D, 1.0D).normalize(),
                new Vec3(0.0D, 1.0D, 0.0D)
        );

        FakeRailGraphView view = new FakeRailGraphView()
                .addFloorAnchor(ewPos, RailKind.NORMAL, Direction.EAST)
                .addAnchor(diagPos, Direction.DOWN, RailKind.NORMAL, diagPose, Map.of())
                .addAnchor(wallPos, Direction.EAST, RailKind.NORMAL, wallPose(wallPos, Direction.EAST, Direction.UP), Map.of());

        // Cardinal E-W floor anchor accepts E/W, rejects N/S
        assertTrue(RailTopology.isFloorAnchorConnectableFrom(view, ewPos, Direction.EAST));
        assertTrue(RailTopology.isFloorAnchorConnectableFrom(view, ewPos, Direction.WEST));
        assertFalse(RailTopology.isFloorAnchorConnectableFrom(view, ewPos, Direction.NORTH));
        assertFalse(RailTopology.isFloorAnchorConnectableFrom(view, ewPos, Direction.SOUTH));
        assertTrue(RailTopology.isFloorAnchorConnectableFrom(view, ewPos, null));

        // Non-cardinal floor anchor accepts any horizontal direction
        assertTrue(RailTopology.isFloorAnchorConnectableFrom(view, diagPos, Direction.NORTH));
        assertTrue(RailTopology.isFloorAnchorConnectableFrom(view, diagPos, Direction.EAST));

        // Wall anchor is never a floor rail neighbor
        assertFalse(RailTopology.isFloorAnchorConnectableFrom(view, wallPos, Direction.EAST));
        assertFalse(RailTopology.isFloorAnchorConnectableFrom(view, wallPos, null));
    }

    // -------------------------------------------------------------------------
    // RailTopology: redstone strip power propagation
    // -------------------------------------------------------------------------

    @Test
    void findSignalAlongStripBridgesAnchorsVanillaRailsSlopesAndWalls() {
        // 1. Flat floor strip mixing powered anchors and vanilla powered rails
        FakeRailGraphView flat = new FakeRailGraphView()
                .addFloorAnchor(new BlockPos(0, 64, 0), RailKind.POWERED, Direction.EAST)
                .addVanillaRail(new BlockPos(1, 64, 0), RailKind.POWERED, RailShape.EAST_WEST)
                .addFloorAnchor(new BlockPos(2, 64, 0), RailKind.POWERED, Direction.EAST)
                .withSignal(new BlockPos(2, 64, 0));
        assertTrue(RailTopology.findSignalAlongStrip(flat, new BlockPos(0, 64, 0), Direction.DOWN, Direction.EAST, RailKind.POWERED, 0));

        // Mismatched kind (ACTIVATOR vs POWERED) must NOT bridge
        FakeRailGraphView mismatch = new FakeRailGraphView()
                .addFloorAnchor(new BlockPos(0, 64, 0), RailKind.POWERED, Direction.EAST)
                .addVanillaRail(new BlockPos(1, 64, 0), RailKind.ACTIVATOR, RailShape.EAST_WEST)
                .addFloorAnchor(new BlockPos(2, 64, 0), RailKind.POWERED, Direction.EAST)
                .withSignal(new BlockPos(2, 64, 0));
        assertFalse(RailTopology.findSignalAlongStrip(mismatch, new BlockPos(0, 64, 0), Direction.DOWN, Direction.EAST, RailKind.POWERED, 0));

        // 2. Ascending slope bridge: (0,64,0) ascending east -> (1,65,0) vanilla ascending east -> (2,66,0) powered anchor
        FakeRailGraphView ascending = new FakeRailGraphView()
                .addAnchor(new BlockPos(0, 64, 0), Direction.DOWN, RailKind.POWERED,
                        ascendingFloorPose(new BlockPos(0, 64, 0), Direction.EAST), Map.of())
                .addVanillaRail(new BlockPos(1, 65, 0), RailKind.POWERED, RailShape.ASCENDING_EAST)
                .addFloorAnchor(new BlockPos(2, 66, 0), RailKind.POWERED, Direction.EAST)
                .withSignal(new BlockPos(2, 66, 0));
        assertTrue(RailTopology.findSignalAlongStrip(ascending, new BlockPos(0, 64, 0), Direction.DOWN, Direction.EAST, RailKind.POWERED, 0));

        // Descending walk back from (2,66,0) going west reaches signal at (0,64,0)
        FakeRailGraphView descending = new FakeRailGraphView()
                .addAnchor(new BlockPos(0, 64, 0), Direction.DOWN, RailKind.POWERED,
                        ascendingFloorPose(new BlockPos(0, 64, 0), Direction.EAST), Map.of())
                .addVanillaRail(new BlockPos(1, 65, 0), RailKind.POWERED, RailShape.ASCENDING_EAST)
                .addFloorAnchor(new BlockPos(2, 66, 0), RailKind.POWERED, Direction.EAST)
                .withSignal(new BlockPos(0, 64, 0));
        assertTrue(RailTopology.findSignalAlongStrip(descending, new BlockPos(2, 66, 0), Direction.DOWN, Direction.WEST, RailKind.POWERED, 0));

        // 3. Wall strip propagation along UP on EAST wall, rejecting different attached face
        FakeRailGraphView wall = new FakeRailGraphView()
                .addAnchor(new BlockPos(0, 64, 0), Direction.EAST, RailKind.POWERED,
                        wallPose(new BlockPos(0, 64, 0), Direction.EAST, Direction.UP), Map.of())
                .addAnchor(new BlockPos(0, 65, 0), Direction.EAST, RailKind.POWERED,
                        wallPose(new BlockPos(0, 65, 0), Direction.EAST, Direction.UP), Map.of())
                .addAnchor(new BlockPos(0, 66, 0), Direction.EAST, RailKind.POWERED,
                        wallPose(new BlockPos(0, 66, 0), Direction.EAST, Direction.UP), Map.of())
                .withSignal(new BlockPos(0, 66, 0));
        assertTrue(RailTopology.findSignalAlongStrip(wall, new BlockPos(0, 64, 0), Direction.EAST, Direction.UP, RailKind.POWERED, 0));

        // 4. Perpendicular floor anchor breaks propagation
        FakeRailGraphView blocked = new FakeRailGraphView()
                .addFloorAnchor(new BlockPos(0, 64, 0), RailKind.POWERED, Direction.EAST)
                .addFloorAnchor(new BlockPos(1, 64, 0), RailKind.POWERED, Direction.NORTH)
                .addFloorAnchor(new BlockPos(2, 64, 0), RailKind.POWERED, Direction.EAST)
                .withSignal(new BlockPos(2, 64, 0));
        assertFalse(RailTopology.findSignalAlongStrip(blocked, new BlockPos(0, 64, 0), Direction.DOWN, Direction.EAST, RailKind.POWERED, 0));

        // 5. Unloaded boundary stops propagation
        FakeRailGraphView unloaded = new FakeRailGraphView()
                .addFloorAnchor(new BlockPos(0, 64, 0), RailKind.POWERED, Direction.EAST)
                .addFloorAnchor(new BlockPos(1, 64, 0), RailKind.POWERED, Direction.EAST)
                .withSignal(new BlockPos(1, 64, 0))
                .markUnloaded(new BlockPos(1, 64, 0));
        assertFalse(RailTopology.findSignalAlongStrip(unloaded, new BlockPos(0, 64, 0), Direction.DOWN, Direction.EAST, RailKind.POWERED, 0));
    }

    @Test
    void findSignalAlongStripRespectsMaxPropagationDistanceOfEightBlocks() {
        FakeRailGraphView atLimit = new FakeRailGraphView();
        for (int x = 0; x <= RailTopology.MAX_POWER_PROPAGATION_STEPS; x++) {
            atLimit.addFloorAnchor(new BlockPos(x, 64, 0), RailKind.POWERED, Direction.EAST);
        }
        atLimit.withSignal(new BlockPos(RailTopology.MAX_POWER_PROPAGATION_STEPS, 64, 0));
        assertTrue(RailTopology.findSignalAlongStrip(
                atLimit, new BlockPos(0, 64, 0), Direction.DOWN, Direction.EAST, RailKind.POWERED, 0));

        FakeRailGraphView beyondLimit = new FakeRailGraphView();
        for (int x = 0; x <= RailTopology.MAX_POWER_PROPAGATION_STEPS + 1; x++) {
            beyondLimit.addFloorAnchor(new BlockPos(x, 64, 0), RailKind.POWERED, Direction.EAST);
        }
        beyondLimit.withSignal(new BlockPos(RailTopology.MAX_POWER_PROPAGATION_STEPS + 1, 64, 0));
        assertFalse(RailTopology.findSignalAlongStrip(
                beyondLimit, new BlockPos(0, 64, 0), Direction.DOWN, Direction.EAST, RailKind.POWERED, 0));
    }

    // -------------------------------------------------------------------------
    // RailTopology: segment picking, rider steering, adjacent chaining
    // -------------------------------------------------------------------------

    @Test
    void pickBestConnectionEnforcesEdgeAlignmentExcludesIncomingAndRespectsSteerHint() {
        BlockPos start = new BlockPos(0, 64, 0);
        BlockPos leftEnd = new BlockPos(6, 64, -5);
        BlockPos rightEnd = new BlockPos(6, 64, 5);
        BlockPos backEnd = new BlockPos(-6, 64, 0);

        RailPose startEdgeEast = floorPose(start, Direction.EAST).offsetAlongForward(0.5D);
        SplineConnection leftBranch = SplineConnection.fromCurve(
                start, leftEnd,
                SplineCurve.create(startEdgeEast, floorPose(leftEnd, Direction.NORTH).offsetAlongForward(-0.5D), false),
                RailKind.NORMAL, 8
        );
        SplineConnection rightBranch = SplineConnection.fromCurve(
                start, rightEnd,
                SplineCurve.create(startEdgeEast, floorPose(rightEnd, Direction.SOUTH).offsetAlongForward(-0.5D), false),
                RailKind.NORMAL, 8
        );
        SplineConnection backBranch = SplineConnection.fromCurve(
                start, backEnd,
                SplineCurve.create(floorPose(start, Direction.WEST).offsetAlongForward(0.5D),
                        floorPose(backEnd, Direction.WEST).offsetAlongForward(-0.5D), false),
                RailKind.NORMAL, 6
        );

        List<SplineConnection> conns = List.of(leftBranch, rightBranch, backBranch);

        // Steer north (-Z) picks leftBranch; steer south (+Z) picks rightBranch
        SplineConnection chosenLeft = RailTopology.pickBestConnection(
                conns, new Vec3(1.0D, 0.0D, 0.0D), null, RailTopology.LEGACY_TRAVERSAL_ALIGN_MIN, new Vec3(0.0D, 0.0D, -1.0D));
        assertNotNull(chosenLeft);
        assertEquals(leftEnd, chosenLeft.endPos());

        SplineConnection chosenRight = RailTopology.pickBestConnection(
                conns, new Vec3(1.0D, 0.0D, 0.0D), null, RailTopology.LEGACY_TRAVERSAL_ALIGN_MIN, new Vec3(0.0D, 0.0D, 1.0D));
        assertNotNull(chosenRight);
        assertEquals(rightEnd, chosenRight.endPos());

        // Excluded end is skipped even when steer prefers it
        SplineConnection skippedLeft = RailTopology.pickBestConnection(
                conns, new Vec3(1.0D, 0.0D, 0.0D), leftEnd, RailTopology.LEGACY_TRAVERSAL_ALIGN_MIN, new Vec3(0.0D, 0.0D, -1.0D));
        assertNotNull(skippedLeft);
        assertEquals(rightEnd, skippedLeft.endPos());

        // Misaligned travel direction (60° off, dot = 0.5 < 0.85) rejects edge-anchored connections
        SplineConnection misaligned = RailTopology.pickBestConnection(
                List.of(leftBranch), new Vec3(0.5D, 0.0D, Math.sqrt(0.75D)), null, RailTopology.LEGACY_ENTRY_ALIGN_MIN, null);
        assertNull(misaligned);
    }

    @Test
    void findNextSegmentChainsAdjacentWallAnchorsAndPrefersExplicitConnection() {
        BlockPos wall0 = new BlockPos(0, 64, 0);
        BlockPos wall1 = new BlockPos(0, 65, 0);
        BlockPos wall2 = new BlockPos(0, 66, 0);

        FakeRailGraphView view = new FakeRailGraphView()
                .addAnchor(wall0, Direction.EAST, RailKind.NORMAL, wallPose(wall0, Direction.EAST, Direction.UP), Map.of())
                .addAnchor(wall1, Direction.EAST, RailKind.NORMAL, wallPose(wall1, Direction.EAST, Direction.UP), Map.of())
                .addAnchor(wall2, Direction.EAST, RailKind.NORMAL, wallPose(wall2, Direction.EAST, Direction.UP), Map.of());

        // Single-anchor stepping from wall0 to wall1
        RailTopology.AnchorTransition fromSingle = RailTopology.findNextSegment(
                view, wall0, wall0, new Vec3(0.0D, 1.0D, 0.0D), null, true);
        assertNotNull(fromSingle);
        assertEquals(wall1, fromSingle.startPos());
        assertEquals(wall1, fromSingle.endPos());
        assertTrue(fromSingle.straightLink());

        // Multi-anchor arrival at wall1 (came from wall0) chains straight to wall2
        RailTopology.AnchorTransition fromMulti = RailTopology.findNextSegment(
                view, wall1, wall0, new Vec3(0.0D, 1.0D, 0.0D), null, false);
        assertNotNull(fromMulti);
        assertEquals(wall1, fromMulti.startPos());
        assertEquals(wall2, fromMulti.endPos());
        assertTrue(fromMulti.straightLink());

        // Reversing toward cameFromPos (wall0) is blocked
        assertNull(RailTopology.findNextSegment(
                view, wall1, wall0, new Vec3(0.0D, -1.0D, 0.0D), null, false));
    }

    // -------------------------------------------------------------------------
    // RailTopology: orphan / asymmetric connection reconciliation
    // -------------------------------------------------------------------------

    @Test
    void findOrphanedConnectionTargetsPrunesLoadedOrphansWithoutTouchingUnloadedPartners() {
        BlockPos origin = new BlockPos(0, 64, 0);
        BlockPos validPartner = new BlockPos(6, 64, 0);
        BlockPos missingPartner = new BlockPos(0, 64, 6);
        BlockPos oneWayPartner = new BlockPos(-6, 64, 0);
        BlockPos unloadedPartner = new BlockPos(0, 64, -200);

        SplineConnection toValid = dummyConnection(origin, validPartner);
        SplineConnection toMissing = dummyConnection(origin, missingPartner);
        SplineConnection toOneWay = dummyConnection(origin, oneWayPartner);
        SplineConnection toUnloaded = dummyConnection(origin, unloadedPartner);
        SplineConnection selfLoop = dummyConnection(origin, origin);

        Map<BlockPos, SplineConnection> originConns = new LinkedHashMap<>();
        originConns.put(validPartner, toValid);
        originConns.put(missingPartner, toMissing);
        originConns.put(oneWayPartner, toOneWay);
        originConns.put(unloadedPartner, toUnloaded);
        originConns.put(origin, selfLoop);

        FakeRailGraphView view = new FakeRailGraphView()
                .addAnchor(origin, Direction.DOWN, RailKind.NORMAL, floorPose(origin, Direction.EAST), originConns)
                .addAnchor(validPartner, Direction.DOWN, RailKind.NORMAL, floorPose(validPartner, Direction.EAST),
                        Map.of(origin, toValid.secondary()))
                .addAnchor(oneWayPartner, Direction.DOWN, RailKind.NORMAL, floorPose(oneWayPartner, Direction.WEST),
                        Map.of())
                .markUnloaded(unloadedPartner);

        List<BlockPos> orphaned = RailTopology.findOrphanedConnectionTargets(view, origin, originConns);
        assertEquals(3, orphaned.size());
        assertTrue(orphaned.contains(missingPartner));
        assertTrue(orphaned.contains(oneWayPartner));
        assertTrue(orphaned.contains(origin));
        assertFalse(orphaned.contains(validPartner));
        assertFalse(orphaned.contains(unloadedPartner));
    }

    private static SplineConnection dummyConnection(BlockPos a, BlockPos b) {
        RailPose pA = floorPose(a, Direction.EAST);
        RailPose pB = floorPose(b, Direction.EAST);
        return new SplineConnection(a, b, pA, pB, 1.0D, 1.0D, RailKind.NORMAL, 4, true, true);
    }

    // -------------------------------------------------------------------------
    // RailPlacementSolver: pure geometry solver tests
    // -------------------------------------------------------------------------

    @Test
    void placementSolverHandlesValidQuarterTurnAutoFlipExistingRailAndErrorCases() {
        BlockPos start = new BlockPos(0, 64, 0);
        BlockPos end = new BlockPos(6, 64, 6);

        // 1. Standard quarter turn
        RailPlacementSolver.GeometrySolution quarter = RailPlacementSolver.solveGeometry(
                floorPose(start, Direction.EAST),
                floorPose(end, Direction.SOUTH),
                false,
                false,
                SplineCurve.DEFAULT_MAX_LENGTH
        );
        assertTrue(quarter.valid());
        assertEquals("encantation.rail.status.valid", quarter.statusTranslationKey());
        assertNotNull(quarter.curve());
        assertTrue(quarter.spanRails() >= 6);

        // 2. Start facing away (-X) auto-flips toward +X target
        RailPlacementSolver.GeometrySolution flippedStart = RailPlacementSolver.solveGeometry(
                floorPose(start, Direction.WEST),
                floorPose(end, Direction.SOUTH),
                false,
                false,
                SplineCurve.DEFAULT_MAX_LENGTH
        );
        assertTrue(flippedStart.valid());
        assertTrue(flippedStart.resolvedStartPose().forward().x > 0.9D, "Start pose should auto-flip toward destination");

        // 3. Existing rail whose raw forward points backward (-Z) chooses cleaner forward (+Z) orientation
        RailPlacementSolver.GeometrySolution existingFlipped = RailPlacementSolver.solveGeometry(
                floorPose(start, Direction.EAST),
                floorPose(end, Direction.NORTH),
                true,
                false,
                SplineCurve.DEFAULT_MAX_LENGTH
        );
        assertTrue(existingFlipped.valid());
        assertTrue(existingFlipped.resolvedEndPose().forward().z > 0.9D, "Existing rail should pick shorter cleaner entry sign");

        // 4. Adjacent collinear anchors touch edge-to-edge -> already_connected
        RailPlacementSolver.GeometrySolution adjacent = RailPlacementSolver.solveGeometry(
                floorPose(start, Direction.EAST),
                floorPose(start.east(), Direction.EAST),
                true,
                false,
                SplineCurve.DEFAULT_MAX_LENGTH
        );
        assertFalse(adjacent.valid());
        assertEquals("encantation.rail.status.already_connected", adjacent.statusTranslationKey());

        // 5. Beyond maxLength -> too_far
        RailPlacementSolver.GeometrySolution tooFar = RailPlacementSolver.solveGeometry(
                floorPose(start, Direction.EAST),
                floorPose(new BlockPos(80, 64, 0), Direction.EAST),
                false,
                false,
                32
        );
        assertFalse(tooFar.valid());
        assertEquals("encantation.rail.status.too_far", tooFar.statusTranslationKey());

        // 6. Very tight 1-block lateral offset U-turn -> too_sharp
        RailPlacementSolver.GeometrySolution tooSharp = RailPlacementSolver.solveGeometry(
                floorPose(start, Direction.EAST),
                floorPose(new BlockPos(0, 64, 1), Direction.WEST),
                false,
                false,
                SplineCurve.DEFAULT_MAX_LENGTH
        );
        assertFalse(tooSharp.valid());
        assertEquals("encantation.rail.status.too_sharp", tooSharp.statusTranslationKey());
    }

    @Test
    void anchorPortOccupancyDetectsPrimarySecondaryAndFullAnchors() {
        BlockPos a = new BlockPos(0, 64, 0);
        BlockPos b = new BlockPos(8, 64, 0);
        BlockPos c = new BlockPos(16, 64, 0);
        Vec3 east = new Vec3(1.0D, 0.0D, 0.0D);
        Vec3 west = new Vec3(-1.0D, 0.0D, 0.0D);

        // No connections -> both ports free
        assertFalse(RailTopology.isAnchorPortOccupiedBySpline(List.of(), east));
        assertFalse(RailTopology.isAnchorPortOccupiedBySpline(List.of(), west));

        // Primary spline leaving A toward +X occupies +X port only; -X remains free
        SplineCurve abCurve = SplineCurve.create(
                floorPose(a, Direction.EAST).offsetAlongForward(0.5D),
                floorPose(b, Direction.EAST).offsetAlongForward(-0.5D),
                false
        );
        SplineConnection abPrimary = SplineConnection.fromCurve(a, b, abCurve, RailKind.NORMAL, abCurve.railCost());
        assertTrue(RailTopology.isAnchorPortOccupiedBySpline(List.of(abPrimary), east));
        assertFalse(RailTopology.isAnchorPortOccupiedBySpline(List.of(abPrimary), west));

        // Secondary spline on B arriving from A (-X) occupies -X port only; +X remains free for chaining B -> C
        SplineConnection abSecondary = abPrimary.secondary();
        assertTrue(RailTopology.isAnchorPortOccupiedBySpline(List.of(abSecondary), west));
        assertFalse(RailTopology.isAnchorPortOccupiedBySpline(List.of(abSecondary), east));

        // Chained anchor B with both -X (from A) and +X (to C) connections saturates both ports
        SplineCurve bcCurve = SplineCurve.create(
                floorPose(b, Direction.EAST).offsetAlongForward(0.5D),
                floorPose(c, Direction.EAST).offsetAlongForward(-0.5D),
                false
        );
        SplineConnection bcPrimary = SplineConnection.fromCurve(b, c, bcCurve, RailKind.NORMAL, bcCurve.railCost());
        assertTrue(RailTopology.isAnchorPortOccupiedBySpline(List.of(abSecondary, bcPrimary), east));
        assertTrue(RailTopology.isAnchorPortOccupiedBySpline(List.of(abSecondary, bcPrimary), west));
    }

    @Test
    void placementSolverPreventsBranchingOutOfOccupiedPorts() {
        BlockPos start = new BlockPos(0, 64, 0);
        BlockPos eastTarget = new BlockPos(8, 64, 4);
        BlockPos westTarget = new BlockPos(-8, 64, 4);

        // 1. Both start ports occupied -> rail_full
        RailPlacementSolver.GeometrySolution startFull = RailPlacementSolver.solveGeometry(
                floorPose(start, Direction.EAST),
                floorPose(eastTarget, Direction.EAST),
                false,
                false,
                SplineCurve.DEFAULT_MAX_LENGTH,
                false, false, true, true
        );
        assertFalse(startFull.valid());
        assertEquals("encantation.rail.status.rail_full", startFull.statusTranslationKey());

        // 2. Both ports of an existing end rail occupied -> rail_full
        RailPlacementSolver.GeometrySolution endFull = RailPlacementSolver.solveGeometry(
                floorPose(start, Direction.EAST),
                floorPose(eastTarget, Direction.EAST),
                true,
                false,
                SplineCurve.DEFAULT_MAX_LENGTH,
                true, true, false, false
        );
        assertFalse(endFull.valid());
        assertEquals("encantation.rail.status.rail_full", endFull.statusTranslationKey());

        // 3. Start +X port occupied -> strictly locks to -X port even when target is in +X direction
        RailPlacementSolver.GeometrySolution startPosOccupied = RailPlacementSolver.solveGeometry(
                floorPose(start, Direction.EAST),
                floorPose(eastTarget, Direction.EAST),
                false,
                false,
                SplineCurve.DEFAULT_MAX_LENGTH,
                false, true, true, true
        );
        assertTrue(startPosOccupied.resolvedStartPose().forward().x < -0.9D,
                "Occupied +X start port must never be used; solver must lock to -X");

        // 4. Start -X port occupied -> strictly locks to +X port even when target is in -X direction (never flips onto occupied end)
        RailPlacementSolver.GeometrySolution startNegOccupied = RailPlacementSolver.solveGeometry(
                floorPose(start, Direction.EAST),
                floorPose(westTarget, Direction.WEST),
                false,
                false,
                SplineCurve.DEFAULT_MAX_LENGTH,
                true, false, true, true
        );
        assertTrue(startNegOccupied.resolvedStartPose().forward().x > 0.9D,
                "Occupied -X start port must never be flipped into; solver must stay locked to +X");

        // 5. Existing end rail has -Z port occupied (endNegativeFree=false), +Z port free (endPositiveFree=true)
        //    -> must enter through +Z (endCandidateB = flipped forward = NORTH), never through occupied -Z (SOUTH)
        BlockPos southEnd = new BlockPos(6, 64, 6);
        RailPlacementSolver.GeometrySolution endNegOccupied = RailPlacementSolver.solveGeometry(
                floorPose(start, Direction.EAST),
                floorPose(southEnd, Direction.SOUTH),
                true,
                false,
                SplineCurve.DEFAULT_MAX_LENGTH,
                true, true, true, false
        );
        assertTrue(endNegOccupied.resolvedEndPose().forward().z < -0.9D,
                "When existing end's -forward (-Z) port is occupied, spline must enter via +forward (+Z) -> NORTH pose");

        // 6. Existing end rail has +Z port occupied (endPositiveFree=false), -Z port free (endNegativeFree=true)
        //    -> must enter through -Z (endCandidateA = SOUTH), never through occupied +Z
        RailPlacementSolver.GeometrySolution endPosOccupied = RailPlacementSolver.solveGeometry(
                floorPose(start, Direction.EAST),
                floorPose(southEnd, Direction.SOUTH),
                true,
                false,
                SplineCurve.DEFAULT_MAX_LENGTH,
                true, true, false, true
        );
        assertTrue(endPosOccupied.valid());
        assertTrue(endPosOccupied.resolvedEndPose().forward().z > 0.9D,
                "When existing end's +forward (+Z) port is occupied, spline must enter via -forward (-Z) -> SOUTH pose");
    }

    @Test
    void placementSolverConnectsIntoSingleFreePortRegardlessOfAnchorOrStartOrientation() {
        // Reproduces: place rail A, create spline A -> B (occupying one port of A), then place rail C
        // and extend a spline from C into A's remaining free port. Must succeed identically regardless
        // of which direction A was originally placed in or which initial sign C's start pose had.
        BlockPos a = new BlockPos(0, 64, 0);

        // Case 1: C is laterally offset from A (perpendicular to C's axis, so baseStart.dot(chord) == 0).
        // Previously, greedy start-before-end locking left C pointing the wrong way (+X), causing a
        // sharp S-kink into A's free -X port and failing depending on A's placement direction.
        for (Direction occupiedPort : List.of(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST)) {
            Direction freePort = occupiedPort.getOpposite();
            Direction lateral = occupiedPort.getClockWise();
            BlockPos c = a.relative(lateral, 6);

            // Test BOTH ways A's stored anchorPose could be oriented (aligned with occupiedPort vs freePort)
            // and BOTH initial look signs of C (aligned with occupiedPort vs freePort).
            for (Direction storedAnchorDir : List.of(occupiedPort, freePort)) {
                boolean endPosFree = storedAnchorDir == freePort;
                boolean endNegFree = storedAnchorDir == occupiedPort;

                for (Direction initialStartDir : List.of(occupiedPort, freePort)) {
                    RailPlacementSolver.GeometrySolution sol = RailPlacementSolver.solveGeometry(
                            floorPose(c, initialStartDir),
                            floorPose(a, storedAnchorDir),
                            true,
                            false,
                            SplineCurve.DEFAULT_MAX_LENGTH,
                            true, true, endPosFree, endNegFree
                    );
                    assertTrue(sol.valid(),
                            "Expected valid connection into A's free " + freePort + " port (occupied=" + occupiedPort
                                    + ", storedA=" + storedAnchorDir + ", initC=" + initialStartDir
                                    + "), got " + sol.statusTranslationKey());
                    // Spline must enter A through freePort (traveling along occupiedPort through A)
                    Vec3 expectedEntryDir = Vec3.atLowerCornerOf(occupiedPort.getNormal());
                    assertTrue(sol.resolvedEndPose().forward().dot(expectedEntryDir) > 0.9D,
                            "Spline must enter A via free port " + freePort + " (heading " + occupiedPort + "), never occupied port");
                    // And start C must exit toward freePort (forming a clean U-arc, not a backward S-kink)
                    Vec3 expectedStartDir = Vec3.atLowerCornerOf(freePort.getNormal());
                    assertTrue(sol.resolvedStartPose().forward().dot(expectedStartDir) > 0.9D,
                            "Start rail C should choose " + freePort + " to curve smoothly into A's free port");
                }
            }
        }

        // Case 2: C is placed diagonally on the free side of A with both parallel and perpendicular axes.
        for (Direction occupiedPort : List.of(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST)) {
            Direction freePort = occupiedPort.getOpposite();
            Direction side = occupiedPort.getClockWise();
            BlockPos c = a.relative(freePort, 6).relative(side, 5);

            for (Direction storedAnchorDir : List.of(occupiedPort, freePort)) {
                boolean endPosFree = storedAnchorDir == freePort;
                boolean endNegFree = storedAnchorDir == occupiedPort;

                for (Direction startAxisDir : List.of(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST)) {
                    RailPlacementSolver.GeometrySolution sol = RailPlacementSolver.solveGeometry(
                            floorPose(c, startAxisDir),
                            floorPose(a, storedAnchorDir),
                            true,
                            false,
                            SplineCurve.DEFAULT_MAX_LENGTH,
                            true, true, endPosFree, endNegFree
                    );
                    assertTrue(sol.valid(),
                            "Expected valid diagonal connection into A's free " + freePort + " port (storedA="
                                    + storedAnchorDir + ", startDir=" + startAxisDir + "), got " + sol.statusTranslationKey());
                    Vec3 expectedEntryDir = Vec3.atLowerCornerOf(occupiedPort.getNormal());
                    assertTrue(sol.resolvedEndPose().forward().dot(expectedEntryDir) > 0.9D,
                            "Spline must enter A via free port " + freePort + ", never branching into occupied port " + occupiedPort);
                }
            }
        }
    }

    @Test
    void straightGroundDetectionIdentifiesFlatAxisAlignedGroundRunsOnly() {
        BlockPos origin = new BlockPos(0, 64, 0);

        // All 4 horizontal cardinal directions with distance >= 2
        for (Direction dir : List.of(Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.NORTH)) {
            BlockPos dest = origin.relative(dir, 5);
            assertEquals(dir, RailPlacementSolver.detectStraightGroundDirection(
                    origin, Direction.DOWN, floorPose(origin, dir),
                    dest, Direction.DOWN, floorPose(dest, dir)
            ));
        }

        // Distance 1 (adjacent) -> null
        BlockPos adjacent = origin.east();
        assertNull(RailPlacementSolver.detectStraightGroundDirection(
                origin, Direction.DOWN, floorPose(origin, Direction.EAST),
                adjacent, Direction.DOWN, floorPose(adjacent, Direction.EAST)
        ));

        // Diagonal / lateral offset -> null
        BlockPos diag = new BlockPos(5, 64, 2);
        assertNull(RailPlacementSolver.detectStraightGroundDirection(
                origin, Direction.DOWN, floorPose(origin, Direction.EAST),
                diag, Direction.DOWN, floorPose(diag, Direction.EAST)
        ));

        // Height difference -> null
        BlockPos higher = new BlockPos(5, 65, 0);
        assertNull(RailPlacementSolver.detectStraightGroundDirection(
                origin, Direction.DOWN, floorPose(origin, Direction.EAST),
                higher, Direction.DOWN, floorPose(higher, Direction.EAST)
        ));

        // Ascending floor pose -> null
        BlockPos east5 = origin.east(5);
        assertNull(RailPlacementSolver.detectStraightGroundDirection(
                origin, Direction.DOWN, ascendingFloorPose(origin, Direction.EAST),
                east5, Direction.DOWN, floorPose(east5, Direction.EAST)
        ));

        // Wall or ceiling attachment -> null
        assertNull(RailPlacementSolver.detectStraightGroundDirection(
                origin, Direction.NORTH, wallPose(origin, Direction.NORTH, Direction.EAST),
                east5, Direction.NORTH, wallPose(east5, Direction.NORTH, Direction.EAST)
        ));
        assertNull(RailPlacementSolver.detectStraightGroundDirection(
                origin, Direction.UP, RailPose.of(RailPose.anchorPosition(origin, Direction.UP), new Vec3(1, 0, 0), new Vec3(0, -1, 0)),
                east5, Direction.UP, RailPose.of(RailPose.anchorPosition(east5, Direction.UP), new Vec3(1, 0, 0), new Vec3(0, -1, 0))
        ));

        // Curved / turned or reversed end pose -> null
        assertNull(RailPlacementSolver.detectStraightGroundDirection(
                origin, Direction.DOWN, floorPose(origin, Direction.EAST),
                east5, Direction.DOWN, floorPose(east5, Direction.SOUTH)
        ));
        assertNull(RailPlacementSolver.detectStraightGroundDirection(
                origin, Direction.DOWN, floorPose(origin, Direction.EAST),
                east5, Direction.DOWN, floorPose(east5, Direction.WEST)
        ));
    }

    @Test
    void orphanSavedDataPersistsAndConsumesUnloadedPartnerTombstonesOnce() {
        SplineRailOrphanSavedData data = new SplineRailOrphanSavedData();
        BlockPos anchorA = new BlockPos(0, 64, 0);
        BlockPos anchorB = new BlockPos(32, 64, 0);
        BlockPos anchorC = new BlockPos(0, 64, 32);

        // Anchor A breaks while Anchor B's chunk is unloaded
        data.recordPendingDetach(anchorB, anchorA);
        data.recordPendingDetach(anchorC, anchorA);
        // Reconnecting C <-> A clears both directions
        data.clearPendingDetachPair(anchorA, anchorC);

        net.minecraft.nbt.CompoundTag saved = data.save(new net.minecraft.nbt.CompoundTag(), null);
        SplineRailOrphanSavedData reloaded = SplineRailOrphanSavedData.load(saved, null);

        assertTrue(reloaded.consumePendingDetaches(anchorC).isEmpty(), "Cleared pair should not persist");
        java.util.Set<BlockPos> consumedForB = reloaded.consumePendingDetaches(anchorB);
        assertEquals(java.util.Set.of(anchorA), consumedForB);
        assertTrue(reloaded.consumePendingDetaches(anchorB).isEmpty(), "Tombstone must be consumed once");
    }

    private static void assertVecClose(Vec3 expected, Vec3 actual, double tol) {
        assertEquals(expected.x, actual.x, tol, "X mismatch: expected=" + expected + " actual=" + actual);
        assertEquals(expected.y, actual.y, tol, "Y mismatch: expected=" + expected + " actual=" + actual);
        assertEquals(expected.z, actual.z, tol, "Z mismatch: expected=" + expected + " actual=" + actual);
    }
}
