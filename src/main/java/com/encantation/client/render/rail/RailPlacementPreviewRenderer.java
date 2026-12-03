package com.encantation.client.render.rail;

import com.encantation.Encantation;
import com.encantation.config.EncantationConfig;
import com.encantation.rail.RailKind;
import com.encantation.rail.RailPlacementEvents;
import com.encantation.rail.RailPlacementSession;
import com.encantation.rail.RailPlacementSolver;
import com.encantation.rail.RailPose;
import com.encantation.rail.SplineCurve;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Renders the simplified World-Border-style scrolling hazard spline plane preview during spline
 * placement, an always-on bidirectional rail placement guide when holding any rail, and the
 * survival material cost HUD badge + smooth-curve tip.
 */
public final class RailPlacementPreviewRenderer {
    private static final ResourceLocation PREVIEW_PLANE_TEXTURE =
            ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "textures/misc/spline_rail_preview.png");
    private static final ResourceLocation PLACEMENT_GUIDE_TEXTURE =
            ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "textures/misc/rail_placement_guide.png");

    private static final int VALID_COLOR = 0x95CD41;
    private static final int INVALID_COLOR = 0xEA5C2B;
    private static final int PLACEMENT_GUIDE_COLOR = 0xE8F7FF;

    private static final double RAIL_HALF_WIDTH = 0.5D;
    private static final double PLANE_LIFT = 0.025D;
    private static final double GUIDE_LIFT = 0.028D;
    private static final double SCROLL_SPEED_BLOCKS_PER_MS = 0.0014D;
    private static final ItemStack RAIL_ICON = new ItemStack(Items.RAIL);

    private record CurveSample(SplineCurve.Frame frame, double dist) {
    }

    @Nullable
    private static RailPlacementSolver.Result cachedResult;
    @Nullable
    private static SplineCurve cachedPreviewCurve;
    private static List<CurveSample> cachedSamples = List.of();

    @Nullable
    private static RailPose cachedSingleRailPose;

    private static float validAnim = 0.0F;
    private static int smoothTipWarmup = 0;

    private RailPlacementPreviewRenderer() {
    }

    public static boolean isSmoothCurveHeld() {
        Minecraft mc = Minecraft.getInstance();
        return mc.options != null && mc.options.keySprint.isDown();
    }

    public static void clientTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || player.isSpectator()
                || !EncantationConfig.isSplineRailsEnabled(true)) {
            resetPreview();
            return;
        }

        RailKind held = RailKind.fromItemStack(player.getMainHandItem());
        if (held == null) {
            resetPreview();
            return;
        }

        RailPlacementSession.Selection selection = RailPlacementSession.getClientSelection(mc.level);
        if (selection != null && held.canCreateSpline()) {
            cachedSingleRailPose = null;
            tickSplinePreview(mc, player, selection);
        } else {
            clearSplineState();
            if (EncantationConfig.getLocalShowRailPlacementPreviewEnabled()) {
                tickSingleRailIndicator(mc, player);
            } else {
                cachedSingleRailPose = null;
            }
        }
    }

    private static void tickSplinePreview(
            Minecraft mc, LocalPlayer player, RailPlacementSession.Selection selection
    ) {
        if (!(mc.hitResult instanceof BlockHitResult bhr) || bhr.getType() != HitResult.Type.BLOCK) {
            cachedResult = null;
            cachedPreviewCurve = null;
            cachedSamples = List.of();
            smoothTipWarmup = 0;
            validAnim += (0.0F - validAnim) * 0.25F;
            return;
        }

        BlockPos targetBlock = bhr.getBlockPos().immutable();
        Direction targetFace = bhr.getDirection();
        RailPlacementSolver.Result result = RailPlacementSolver.solve(
                mc.level,
                player,
                selection,
                targetBlock,
                targetFace,
                player.getLookAngle(),
                bhr.getLocation(),
                isSmoothCurveHeld()
        );
        cachedResult = result;
        validAnim += ((result.valid() ? 1.0F : 0.0F) - validAnim) * 0.25F;

        if (result.valid() && result.curve() != null) {
            if (result.straightVanillaGround()) {
                smoothTipWarmup = 0;
            } else if (smoothTipWarmup < 20) {
                smoothTipWarmup++;
            }
            player.displayClientMessage(
                    Component.translatable(result.statusTranslationKey(), result.requiredRails()).withStyle(ChatFormatting.GREEN),
                    true
            );
        } else {
            smoothTipWarmup = 0;
            String key = result.statusTranslationKey();
            ChatFormatting color = "encantation.rail.status.second_point".equals(key) ? ChatFormatting.WHITE : ChatFormatting.RED;
            player.displayClientMessage(
                    Component.translatable(key, result.requiredRails(), result.availableRails()).withStyle(color),
                    true
            );
        }
    }

    private static void tickSingleRailIndicator(Minecraft mc, LocalPlayer player) {
        if (!(mc.hitResult instanceof BlockHitResult bhr) || bhr.getType() != HitResult.Type.BLOCK) {
            cachedSingleRailPose = null;
            return;
        }
        BlockPos clickedPos = bhr.getBlockPos();
        Direction clickedFace = bhr.getDirection();
        BlockState clickedState = mc.level.getBlockState(clickedPos);
        if (RailPlacementSolver.isAnyRailBlock(clickedState)
                || RailPlacementEvents.shouldDeferToBlockInteraction(mc.level, clickedPos, clickedState, player)) {
            cachedSingleRailPose = null;
            return;
        }

        BlockPos placePos = clickedState.canBeReplaced() ? clickedPos : clickedPos.relative(clickedFace);
        Direction attachedFace = clickedFace.getOpposite();
        if (!mc.level.isInWorldBounds(placePos) || !mc.level.getBlockState(placePos).canBeReplaced()) {
            cachedSingleRailPose = null;
            return;
        }
        BlockPos supportPos = placePos.relative(attachedFace);
        if (!mc.level.getBlockState(supportPos).isFaceSturdy(mc.level, supportPos, clickedFace)) {
            cachedSingleRailPose = null;
            return;
        }

        cachedSingleRailPose = RailPose.resolveSurfacePlacementPose(
                mc.level,
                placePos,
                attachedFace,
                player.getLookAngle(),
                bhr.getLocation(),
                !player.isShiftKeyDown()
        );
    }

    private static void ensurePreviewSampled(SplineCurve curve) {
        if (cachedPreviewCurve == curve) {
            return;
        }
        int segCount = Math.max(8, curve.renderSegmentCount(
                EncantationConfig.getLocalSplineRenderSubdivisionsPerBlock(),
                EncantationConfig.getLocalSplineRenderMaxSegments()
        ));
        double arcLen = curve.arcLength();
        List<CurveSample> samples = new ArrayList<>(segCount + 1);
        for (int i = 0; i <= segCount; i++) {
            double d = (i == segCount) ? arcLen : (arcLen * i) / segCount;
            samples.add(new CurveSample(curve.evaluateAtDistance(d), d));
        }
        cachedSamples = samples;
        cachedPreviewCurve = curve;
    }

    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !EncantationConfig.isSplineRailsEnabled(true)) {
            return;
        }

        RailPlacementSession.Selection selection = RailPlacementSession.getClientSelection(mc.level);
        RailPose singlePose = EncantationConfig.getLocalShowRailPlacementPreviewEnabled() ? cachedSingleRailPose : null;
        if (selection == null && singlePose == null) {
            return;
        }

        PoseStack poseStack = event.getPoseStack();
        Vec3 camPos = event.getCamera().getPosition();
        MultiBufferSource.BufferSource bufferSource = mc.renderBuffers().bufferSource();

        poseStack.pushPose();
        poseStack.translate(-camPos.x, -camPos.y, -camPos.z);
        PoseStack.Pose pose = poseStack.last();

        RenderType guideRenderType = RenderType.entityTranslucentEmissive(PLACEMENT_GUIDE_TEXTURE);
        if (selection == null) {
            int r = (PLACEMENT_GUIDE_COLOR >> 16) & 0xFF;
            int g = (PLACEMENT_GUIDE_COLOR >> 8) & 0xFF;
            int b = PLACEMENT_GUIDE_COLOR & 0xFF;
            VertexConsumer guideConsumer = bufferSource.getBuffer(guideRenderType);
            emitPlacementGuidePad(pose, guideConsumer, singlePose, r, g, b, 215);
            bufferSource.endBatch(guideRenderType);
            poseStack.popPose();
            return;
        }

        float t = Mth.clamp(validAnim, 0.0F, 1.0F);
        int r = (int) Mth.lerp(t, (INVALID_COLOR >> 16) & 0xFF, (VALID_COLOR >> 16) & 0xFF);
        int g = (int) Mth.lerp(t, (INVALID_COLOR >> 8) & 0xFF, (VALID_COLOR >> 8) & 0xFF);
        int b = (int) Mth.lerp(t, INVALID_COLOR & 0xFF, VALID_COLOR & 0xFF);

        RailPlacementSolver.Result result = cachedResult;
        if (result != null && result.curve() != null) {
            ensurePreviewSampled(result.curve());
            if (cachedSamples.size() >= 2) {
                RenderType planeRenderType = RenderType.entityTranslucentEmissive(PREVIEW_PLANE_TEXTURE);
                VertexConsumer planeConsumer = bufferSource.getBuffer(planeRenderType);
                float scroll = (float) ((Util.getMillis() % 100000L) * SCROLL_SPEED_BLOCKS_PER_MS);
                emitScrollingSplinePlane(pose, planeConsumer, cachedSamples, scroll, r, g, b, 190);
                bufferSource.endBatch(planeRenderType);
            }
        }

        VertexConsumer guideConsumer = bufferSource.getBuffer(guideRenderType);
        RailPose startPadPose = result != null ? result.resolvedStartPose() : selection.startPose();
        emitPlacementGuidePad(pose, guideConsumer, startPadPose, r, g, b, 210);
        if (result != null && !result.startPos().equals(result.endPos())) {
            emitPlacementGuidePad(pose, guideConsumer, result.resolvedEndPose(), r, g, b, 210);
        }
        bufferSource.endBatch(guideRenderType);

        poseStack.popPose();
    }

    public static void renderHudOverlay(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || mc.gameMode == null
                || mc.gameMode.getPlayerMode() == GameType.SPECTATOR) {
            return;
        }
        RailPlacementSolver.Result result = cachedResult;
        if (result == null || result.curve() == null) {
            return;
        }

        int screenW = mc.getWindow().getGuiScaledWidth();
        int screenH = mc.getWindow().getGuiScaledHeight();

        if (!mc.player.getAbilities().instabuild && result.requiredRails() > 0) {
            boolean enough = result.hasEnoughRails();
            String text = result.requiredRails() + " / " + result.availableRails();
            int pillW = 32 + mc.font.width(text);
            int x = (screenW - pillW) / 2;
            int y = screenH - 78;

            guiGraphics.fill(x - 1, y - 1, x + pillW + 1, y + 21, enough ? 0xCC95CD41 : 0xCCEA5C2B);
            guiGraphics.fill(x, y, x + pillW, y + 20, 0xCC14181E);
            guiGraphics.renderItem(RAIL_ICON, x + 3, y + 2);
            guiGraphics.drawString(mc.font, text, x + 23, y + 6, enough ? VALID_COLOR : INVALID_COLOR, true);
        }

        if (result.valid() && smoothTipWarmup >= 4) {
            Component keyText = Component.keybind("key.sprint")
                    .withStyle(isSmoothCurveHeld() ? ChatFormatting.WHITE : ChatFormatting.GRAY);
            Component hint = Component.translatable("encantation.rail.hud.hold_smooth", keyText);
            float alpha = Mth.clamp((smoothTipWarmup - 4) / 6.0F, 0.15F, 1.0F);
            int color = ((int) (alpha * 255.0F) << 24) | 0x4ADB4A;
            guiGraphics.drawString(mc.font, hint, (screenW - mc.font.width(hint)) / 2, screenH - 54, color, true);
        }
    }

    private static void emitScrollingSplinePlane(
            PoseStack.Pose pose,
            VertexConsumer consumer,
            List<CurveSample> samples,
            float scroll,
            int r, int g, int b, int a
    ) {
        CurveSample prev = samples.get(0);
        for (int i = 1; i < samples.size(); i++) {
            CurveSample curr = samples.get(i);
            SplineCurve.Frame f0 = prev.frame();
            SplineCurve.Frame f1 = curr.frame();

            Vec3 p0 = f0.position().add(f0.up().scale(PLANE_LIFT));
            Vec3 p1 = f1.position().add(f1.up().scale(PLANE_LIFT));
            Vec3 halfR0 = f0.right().scale(RAIL_HALF_WIDTH);
            Vec3 halfR1 = f1.right().scale(RAIL_HALF_WIDTH);

            float v0 = (float) prev.dist() - scroll;
            float v1 = (float) curr.dist() - scroll;

            emitTexturedVertex(consumer, pose, p0.subtract(halfR0), f0.up(), 0.0F, v0, r, g, b, a);
            emitTexturedVertex(consumer, pose, p1.subtract(halfR1), f1.up(), 0.0F, v1, r, g, b, a);
            emitTexturedVertex(consumer, pose, p1.add(halfR1), f1.up(), 1.0F, v1, r, g, b, a);
            emitTexturedVertex(consumer, pose, p0.add(halfR0), f0.up(), 1.0F, v0, r, g, b, a);

            prev = curr;
        }
    }

    private static void emitPlacementGuidePad(
            PoseStack.Pose pose,
            VertexConsumer consumer,
            RailPose railPose,
            int r, int g, int b, int a
    ) {
        Vec3 up = railPose.up();
        Vec3 fwd = railPose.forward().scale(0.5D);
        Vec3 halfR = railPose.right().scale(RAIL_HALF_WIDTH);
        Vec3 base = railPose.position().add(up.scale(GUIDE_LIFT));

        Vec3 back = base.subtract(fwd);
        Vec3 front = base.add(fwd);

        emitTexturedVertex(consumer, pose, back.subtract(halfR), up, 0.0F, 1.0F, r, g, b, a);
        emitTexturedVertex(consumer, pose, front.subtract(halfR), up, 0.0F, 0.0F, r, g, b, a);
        emitTexturedVertex(consumer, pose, front.add(halfR), up, 1.0F, 0.0F, r, g, b, a);
        emitTexturedVertex(consumer, pose, back.add(halfR), up, 1.0F, 1.0F, r, g, b, a);
    }

    private static void emitTexturedVertex(
            VertexConsumer consumer,
            PoseStack.Pose pose,
            Vec3 pos,
            Vec3 normal,
            float u,
            float v,
            int r, int g, int b, int a
    ) {
        consumer.addVertex(pose, (float) pos.x, (float) pos.y, (float) pos.z)
                .setColor(r, g, b, a)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, (float) normal.x, (float) normal.y, (float) normal.z);
    }

    private static void clearSplineState() {
        cachedResult = null;
        cachedPreviewCurve = null;
        cachedSamples = List.of();
        validAnim = 0.0F;
        smoothTipWarmup = 0;
    }

    public static void resetPreview() {
        clearSplineState();
        cachedSingleRailPose = null;
    }
}
