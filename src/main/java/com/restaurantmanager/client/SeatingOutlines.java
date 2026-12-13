package com.restaurantmanager.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.restaurantmanager.RestaurantManagerMod;
import com.restaurantmanager.item.RestaurantAreaToolItem;
import com.restaurantmanager.network.packet.RestrictedAreasPacket;
import com.restaurantmanager.network.packet.SeatingOutlinesPacket;
import com.restaurantmanager.restaurant.RestaurantSetupStatus;
import com.restaurantmanager.restaurant.RestrictedArea;
import com.restaurantmanager.seating.SeatingDebugEvents;
import com.restaurantmanager.setup.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = RestaurantManagerMod.MODID, value = Dist.CLIENT)
public final class SeatingOutlines {
    // Okabe-Ito palette remains distinguishable with common color-vision deficiencies.
    private static final float CHAIR_RED = 0x00 / 255.0F;
    private static final float CHAIR_GREEN = 0x72 / 255.0F;
    private static final float CHAIR_BLUE = 0xB2 / 255.0F;
    private static final float TABLE_RED = 0xD5 / 255.0F;
    private static final float TABLE_GREEN = 0x5E / 255.0F;
    private static final float TABLE_BLUE = 0x00 / 255.0F;

    private static final float SIGN_RED = 0xE6 / 255.0F;
    private static final float SIGN_GREEN = 0x9F / 255.0F;
    private static final float SIGN_BLUE = 0x00 / 255.0F;
    private static final float BELL_RED = 0x00 / 255.0F;
    private static final float BELL_GREEN = 0x9E / 255.0F;
    private static final float BELL_BLUE = 0x73 / 255.0F;
    private static final float REGISTER_RED = 0x56 / 255.0F;
    private static final float REGISTER_GREEN = 0xB4 / 255.0F;
    private static final float REGISTER_BLUE = 0xE9 / 255.0F;
    private static final float INVALID_RED = 0xF0 / 255.0F;
    private static final float INVALID_GREEN = 0xE4 / 255.0F;
    private static final float INVALID_BLUE = 0x42 / 255.0F;
    private static final float AREA_RED = 0xE5 / 255.0F;
    private static final float AREA_GREEN = 0x22 / 255.0F;
    private static final float AREA_BLUE = 0x22 / 255.0F;

    private static final double HIGHLIGHT_RANGE_SQR = 80.0 * 80.0;
    private static final int HIGHLIGHT_DURATION_TICKS = 20 * 30;

    private static ClientLevel snapshotLevel;
    private static SeatingOutlinesPacket snapshot;
    private static ClientLevel restrictedLevel;
    private static RestrictedAreasPacket restrictedSnapshot;
    private static ClientLevel highlightLevel;
    private static BlockPos highlightSignPos;
    private static RestaurantSetupStatus highlightStatus;
    private static int highlightTicksRemaining;

    private SeatingOutlines() {
    }

    public static void accept(SeatingOutlinesPacket packet) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null && minecraft.level.dimension().location().equals(packet.dimension())) {
            snapshotLevel = minecraft.level;
            snapshot = packet;
        }
    }

    public static void acceptRestrictedAreas(RestrictedAreasPacket packet) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null && minecraft.level.dimension().location().equals(packet.dimension())) {
            restrictedLevel = minecraft.level;
            restrictedSnapshot = packet;
        }
    }

    public static void activateRestaurantHighlight(BlockPos signPos, RestaurantSetupStatus status) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || signPos == null || status == null) {
            return;
        }
        highlightLevel = minecraft.level;
        highlightSignPos = signPos.immutable();
        highlightStatus = status;
        highlightTicksRemaining = HIGHLIGHT_DURATION_TICKS;
    }

    public static void refreshRestaurantHighlightIfActive(BlockPos signPos, RestaurantSetupStatus status) {
        if (isRestaurantHighlighted(signPos) && status != null) {
            highlightStatus = status;
        }
    }

    public static void clearRestaurantHighlight() {
        highlightLevel = null;
        highlightSignPos = null;
        highlightStatus = null;
        highlightTicksRemaining = 0;
    }

    public static boolean isRestaurantHighlighted(BlockPos signPos) {
        Minecraft minecraft = Minecraft.getInstance();
        return signPos != null
                && highlightTicksRemaining > 0
                && highlightLevel == minecraft.level
                && signPos.equals(highlightSignPos)
                && highlightStatus != null;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        ClientLevel currentLevel = Minecraft.getInstance().level;
        if (currentLevel != snapshotLevel) {
            snapshotLevel = null;
            snapshot = null;
        }
        if (currentLevel != restrictedLevel) {
            restrictedLevel = null;
            restrictedSnapshot = null;
        }
        if (currentLevel != highlightLevel) {
            clearRestaurantHighlight();
        } else if (highlightTicksRemaining > 0) {
            highlightTicksRemaining--;
            if (highlightTicksRemaining == 0) {
                clearRestaurantHighlight();
            }
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null || minecraft.options.hideGui) {
            return;
        }
        ItemStack tool = heldTool(minecraft);
        ItemStack areaTool = heldAreaTool(minecraft);
        boolean showHighlight = highlightTicksRemaining > 0
                && highlightLevel == minecraft.level
                && highlightSignPos != null
                && highlightStatus != null;
        if (tool.isEmpty() && areaTool.isEmpty() && !showHighlight) {
            return;
        }

        PoseStack poses = event.getPoseStack();
        Vec3 camera = event.getCamera().getPosition();
        poses.pushPose();
        poses.translate(-camera.x, -camera.y, -camera.z);
        var buffers = minecraft.renderBuffers().bufferSource();

        // TRANSLUCENT_BOX and OUTLINES are custom RenderTypes that share BufferSource's fallback
        // BufferBuilder, so never hold both VertexConsumers simultaneously — finish quads before lines.
        if (showHighlight || !areaTool.isEmpty()) {
            VertexConsumer quads = buffers.getBuffer(SeatingOutlineRenderType.TRANSLUCENT_BOX);
            if (showHighlight) {
                renderRestaurantHighlightQuads(poses, quads);
            }
            if (!areaTool.isEmpty()) {
                renderAreaToolQuads(minecraft, poses, quads, areaTool);
            }
            buffers.endBatch(SeatingOutlineRenderType.TRANSLUCENT_BOX);
        }

        VertexConsumer lines = buffers.getBuffer(SeatingOutlineRenderType.OUTLINES);
        if (showHighlight) {
            renderRestaurantHighlightLines(minecraft, poses, lines);
        }
        if (!tool.isEmpty()) {
            renderToolOutlines(minecraft, poses, lines, tool);
        }
        if (!areaTool.isEmpty()) {
            renderAreaToolLines(minecraft, poses, lines, areaTool);
        }
        buffers.endBatch(SeatingOutlineRenderType.OUTLINES);
        poses.popPose();
    }

    private static void renderRestaurantHighlightQuads(PoseStack poses, VertexConsumer quads) {
        for (RestaurantSetupStatus.SetupBindingEntry entry : highlightStatus.bindings()) {
            if (entry.kind() == RestaurantSetupStatus.BindingKind.RESTRICTED_AREA) {
                float r = entry.issue().isInvalid() ? INVALID_RED : AREA_RED;
                float g = entry.issue().isInvalid() ? INVALID_GREEN : AREA_GREEN;
                float b = entry.issue().isInvalid() ? INVALID_BLUE : AREA_BLUE;
                RestrictedArea area = new RestrictedArea(null, entry.pos(), entry.secondaryPos());
                drawCuboidQuads(poses, quads, area.toAabb(), r, g, b, 0.22F);
            }
        }
    }

    private static void renderRestaurantHighlightLines(Minecraft minecraft, PoseStack poses, VertexConsumer lines) {
        outlineColor(minecraft, poses, lines, highlightSignPos, SIGN_RED, SIGN_GREEN, SIGN_BLUE,
                HIGHLIGHT_RANGE_SQR, false);
        for (RestaurantSetupStatus.SetupBindingEntry entry : highlightStatus.bindings()) {
            if (entry.kind() == RestaurantSetupStatus.BindingKind.RESTRICTED_AREA) {
                float r = entry.issue().isInvalid() ? INVALID_RED : AREA_RED;
                float g = entry.issue().isInvalid() ? INVALID_GREEN : AREA_GREEN;
                float b = entry.issue().isInvalid() ? INVALID_BLUE : AREA_BLUE;
                RestrictedArea area = new RestrictedArea(null, entry.pos(), entry.secondaryPos());
                drawCuboidLines(poses, lines, area.toAabb(), r, g, b, 0.95F);
                continue;
            }
            if (entry.issue().isInvalid()) {
                outlineColor(minecraft, poses, lines, entry.pos(), INVALID_RED, INVALID_GREEN, INVALID_BLUE,
                        HIGHLIGHT_RANGE_SQR, true);
                if (entry.kind() == RestaurantSetupStatus.BindingKind.SEAT_LINK) {
                    outlineColor(minecraft, poses, lines, entry.secondaryPos(), INVALID_RED, INVALID_GREEN, INVALID_BLUE,
                            HIGHLIGHT_RANGE_SQR, true);
                    connectorColor(poses, lines, Vec3.atCenterOf(entry.pos()), Vec3.atCenterOf(entry.secondaryPos()),
                            INVALID_RED, INVALID_GREEN, INVALID_BLUE);
                }
                continue;
            }
            switch (entry.kind()) {
                case DOOR_BELL -> {
                    outlineColor(minecraft, poses, lines, entry.pos(), BELL_RED, BELL_GREEN, BELL_BLUE,
                            HIGHLIGHT_RANGE_SQR, false);
                    if (entry.primary()) {
                        connectorColor(poses, lines, Vec3.atCenterOf(highlightSignPos), Vec3.atCenterOf(entry.pos()),
                                SIGN_RED, SIGN_GREEN, SIGN_BLUE);
                    }
                }
                case CASH_REGISTER -> outlineColor(minecraft, poses, lines, entry.pos(),
                        REGISTER_RED, REGISTER_GREEN, REGISTER_BLUE, HIGHLIGHT_RANGE_SQR, false);
                case SEAT_LINK -> {
                    outlineColor(minecraft, poses, lines, entry.pos(), CHAIR_RED, CHAIR_GREEN, CHAIR_BLUE,
                            HIGHLIGHT_RANGE_SQR, false);
                    outlineColor(minecraft, poses, lines, entry.secondaryPos(), TABLE_RED, TABLE_GREEN, TABLE_BLUE,
                            HIGHLIGHT_RANGE_SQR, false);
                    connector(poses, lines, Vec3.atCenterOf(entry.pos()), Vec3.atCenterOf(entry.secondaryPos()));
                }
                case RESTRICTED_AREA -> {
                }
            }
        }
    }

    private static void renderAreaToolQuads(Minecraft minecraft, PoseStack poses,
                                            VertexConsumer quads, ItemStack areaTool) {
        if (restrictedSnapshot != null && restrictedLevel == minecraft.level) {
            for (RestrictedAreasPacket.AreaEntry area : restrictedSnapshot.areas()) {
                AABB box = new RestrictedArea(area.areaId(), area.minCorner(), area.maxCorner()).toAabb();
                drawCuboidQuads(poses, quads, box, AREA_RED, AREA_GREEN, AREA_BLUE, 0.20F);
            }
        }

        BlockPos c1 = RestaurantAreaToolItem.getCorner1(areaTool).orElse(null);
        BlockPos c2 = RestaurantAreaToolItem.getCorner2(areaTool).orElse(null);
        BlockPos aimed = minecraft.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                ? hit.getBlockPos() : null;

        if (c1 != null && c2 != null) {
            AABB preview = new RestrictedArea(null, c1, c2).toAabb();
            drawCuboidQuads(poses, quads, preview, AREA_RED, AREA_GREEN, AREA_BLUE, 0.34F);
        } else if (c1 != null) {
            BlockPos second = aimed != null ? aimed : c1;
            AABB preview = new RestrictedArea(null, c1, second).toAabb();
            drawCuboidQuads(poses, quads, preview, AREA_RED, AREA_GREEN, AREA_BLUE, 0.25F);
        }
    }

    private static void renderAreaToolLines(Minecraft minecraft, PoseStack poses,
                                            VertexConsumer lines, ItemStack areaTool) {
        if (restrictedSnapshot != null && restrictedLevel == minecraft.level) {
            for (RestrictedAreasPacket.AreaEntry area : restrictedSnapshot.areas()) {
                AABB box = new RestrictedArea(area.areaId(), area.minCorner(), area.maxCorner()).toAabb();
                drawCuboidLines(poses, lines, box, AREA_RED, AREA_GREEN, AREA_BLUE, 0.85F);
            }
        }

        BlockPos c1 = RestaurantAreaToolItem.getCorner1(areaTool).orElse(null);
        BlockPos c2 = RestaurantAreaToolItem.getCorner2(areaTool).orElse(null);
        BlockPos aimed = minecraft.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                ? hit.getBlockPos() : null;

        if (c1 != null && c2 != null) {
            AABB preview = new RestrictedArea(null, c1, c2).toAabb();
            drawCuboidLines(poses, lines, preview, AREA_RED, AREA_GREEN, AREA_BLUE, 1.0F);
        } else if (c1 != null) {
            BlockPos second = aimed != null ? aimed : c1;
            AABB preview = new RestrictedArea(null, c1, second).toAabb();
            drawCuboidLines(poses, lines, preview, AREA_RED, AREA_GREEN, AREA_BLUE, 0.95F);
        } else if (aimed != null) {
            outlineColor(minecraft, poses, lines, aimed, AREA_RED, AREA_GREEN, AREA_BLUE,
                    SeatingDebugEvents.AREA_RANGE * SeatingDebugEvents.AREA_RANGE, true);
        }
    }

    private static ItemStack heldAreaTool(Minecraft minecraft) {
        ItemStack main = minecraft.player.getMainHandItem();
        if (main.is(ModItems.RESTAURANT_AREA_TOOL.get())) {
            return main;
        }
        ItemStack off = minecraft.player.getOffhandItem();
        return off.is(ModItems.RESTAURANT_AREA_TOOL.get()) ? off : ItemStack.EMPTY;
    }

    private static void drawCuboidQuads(PoseStack poses, VertexConsumer quads,
                                        AABB box, float red, float green, float blue, float fillAlpha) {
        float minX = (float) box.minX - 0.002F;
        float minY = (float) box.minY - 0.002F;
        float minZ = (float) box.minZ - 0.002F;
        float maxX = (float) box.maxX + 0.002F;
        float maxY = (float) box.maxY + 0.002F;
        float maxZ = (float) box.maxZ + 0.002F;

        PoseStack.Pose pose = poses.last();
        // Bottom (-Y)
        quad(pose, quads, minX, minY, minZ, maxX, minY, minZ, maxX, minY, maxZ, minX, minY, maxZ, red, green, blue, fillAlpha);
        // Top (+Y)
        quad(pose, quads, minX, maxY, maxZ, maxX, maxY, maxZ, maxX, maxY, minZ, minX, maxY, minZ, red, green, blue, fillAlpha);
        // North (-Z)
        quad(pose, quads, minX, minY, minZ, minX, maxY, minZ, maxX, maxY, minZ, maxX, minY, minZ, red, green, blue, fillAlpha);
        // South (+Z)
        quad(pose, quads, maxX, minY, maxZ, maxX, maxY, maxZ, minX, maxY, maxZ, minX, minY, maxZ, red, green, blue, fillAlpha);
        // West (-X)
        quad(pose, quads, minX, minY, maxZ, minX, maxY, maxZ, minX, maxY, minZ, minX, minY, minZ, red, green, blue, fillAlpha);
        // East (+X)
        quad(pose, quads, maxX, minY, minZ, maxX, maxY, minZ, maxX, maxY, maxZ, maxX, minY, maxZ, red, green, blue, fillAlpha);
    }

    private static void drawCuboidLines(PoseStack poses, VertexConsumer lines,
                                        AABB box, float red, float green, float blue, float lineAlpha) {
        float minX = (float) box.minX - 0.002F;
        float minY = (float) box.minY - 0.002F;
        float minZ = (float) box.minZ - 0.002F;
        float maxX = (float) box.maxX + 0.002F;
        float maxY = (float) box.maxY + 0.002F;
        float maxZ = (float) box.maxZ + 0.002F;

        Shapes.create(minX, minY, minZ, maxX, maxY, maxZ).forAllEdges((x1, y1, z1, x2, y2, z2) ->
                line(poses, lines, x1, y1, z1, x2, y2, z2, red, green, blue, lineAlpha));
    }

    private static void quad(PoseStack.Pose pose, VertexConsumer quads,
                             float x1, float y1, float z1,
                             float x2, float y2, float z2,
                             float x3, float y3, float z3,
                             float x4, float y4, float z4,
                             float red, float green, float blue, float alpha) {
        quads.vertex(pose.pose(), x1, y1, z1).color(red, green, blue, alpha).endVertex();
        quads.vertex(pose.pose(), x2, y2, z2).color(red, green, blue, alpha).endVertex();
        quads.vertex(pose.pose(), x3, y3, z3).color(red, green, blue, alpha).endVertex();
        quads.vertex(pose.pose(), x4, y4, z4).color(red, green, blue, alpha).endVertex();
    }

    private static void renderToolOutlines(Minecraft minecraft, PoseStack poses, VertexConsumer lines, ItemStack tool) {
        BlockPos selected = tool.hasTag() && tool.getTag().contains("SelectedSeat", Tag.TAG_COMPOUND)
                ? NbtUtils.readBlockPos(tool.getTag().getCompound("SelectedSeat")) : null;
        BlockPos aimed = minecraft.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                ? hit.getBlockPos() : null;
        if (snapshot != null && snapshotLevel == minecraft.level) {
            for (BlockPos chair : snapshot.chairs()) {
                outline(minecraft, poses, lines, chair, true);
            }
            for (BlockPos table : snapshot.tables()) {
                outline(minecraft, poses, lines, table, false);
            }
            if (aimed != null) {
                for (var link : snapshot.links()) {
                    if (aimed.equals(link.chair()) || aimed.equals(link.table())) {
                        connector(poses, lines, Vec3.atCenterOf(link.chair()), Vec3.atCenterOf(link.table()));
                    }
                }
            }
        }
        if (selected != null) {
            outline(minecraft, poses, lines, selected, true);
        }
        if (aimed != null) {
            boolean chair = selected == null || aimed.equals(selected);
            // Existing markers retain their actual color when aimed at.
            if (snapshot != null && snapshotLevel == minecraft.level) {
                if (snapshot.chairs().contains(aimed)) {
                    chair = true;
                } else if (snapshot.tables().contains(aimed)) {
                    chair = false;
                }
            }
            outline(minecraft, poses, lines, aimed, chair);
            if (selected != null && !selected.equals(aimed)
                    && selected.distSqr(minecraft.player.blockPosition()) <= SeatingDebugEvents.RANGE * SeatingDebugEvents.RANGE
                    && minecraft.level.hasChunkAt(selected)) {
                connector(poses, lines, Vec3.atCenterOf(selected), Vec3.atCenterOf(aimed));
            }
        }
    }

    private static ItemStack heldTool(Minecraft minecraft) {
        ItemStack main = minecraft.player.getMainHandItem();
        if (main.is(ModItems.TABLE_LINK_TOOL.get())) {
            return main;
        }
        ItemStack off = minecraft.player.getOffhandItem();
        return off.is(ModItems.TABLE_LINK_TOOL.get()) ? off : ItemStack.EMPTY;
    }

    private static void outline(Minecraft minecraft, PoseStack poses, VertexConsumer lines, BlockPos pos, boolean chair) {
        float red = chair ? CHAIR_RED : TABLE_RED;
        float green = chair ? CHAIR_GREEN : TABLE_GREEN;
        float blue = chair ? CHAIR_BLUE : TABLE_BLUE;
        outlineColor(minecraft, poses, lines, pos, red, green, blue,
                SeatingDebugEvents.RANGE * SeatingDebugEvents.RANGE, false);
    }

    private static void outlineColor(Minecraft minecraft, PoseStack poses, VertexConsumer lines, BlockPos pos,
                                     float red, float green, float blue, double maxRangeSqr, boolean allowAirBox) {
        if (pos == null || pos.distSqr(minecraft.player.blockPosition()) > maxRangeSqr
                || !minecraft.level.hasChunkAt(pos)) {
            return;
        }
        var state = minecraft.level.getBlockState(pos);
        if (state.isAir() && !allowAirBox) {
            return;
        }
        var shape = state.isAir()
                ? Shapes.block()
                : state.getShape(minecraft.level, pos, CollisionContext.of(minecraft.player));
        if (shape.isEmpty()) {
            shape = Shapes.block();
        }
        poses.pushPose();
        poses.translate(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        poses.scale(1.004F, 1.004F, 1.004F);
        poses.translate(-0.5, -0.5, -0.5);
        shape.forAllEdges((x1, y1, z1, x2, y2, z2) ->
                line(poses, lines, x1, y1, z1, x2, y2, z2, red, green, blue, 1.0F));
        poses.popPose();
    }

    private static void connector(PoseStack poses, VertexConsumer lines, Vec3 chair, Vec3 table) {
        connectorColor(poses, lines, chair, table, 1.0F, 0.9F, 0.5F);
    }

    private static void connectorColor(PoseStack poses, VertexConsumer lines, Vec3 first, Vec3 second,
                                       float red, float green, float blue) {
        line(poses, lines, first.x, first.y + 0.55, first.z, second.x, second.y + 0.55, second.z,
                red, green, blue, 0.85F);
    }

    private static void line(PoseStack poses, VertexConsumer lines, double x1, double y1, double z1,
                             double x2, double y2, double z2, float red, float green, float blue, float alpha) {
        double length = Math.sqrt((x2 - x1) * (x2 - x1) + (y2 - y1) * (y2 - y1) + (z2 - z1) * (z2 - z1));
        if (length < 1.0E-6) {
            return;
        }
        float nx = (float) ((x2 - x1) / length);
        float ny = (float) ((y2 - y1) / length);
        float nz = (float) ((z2 - z1) / length);
        PoseStack.Pose pose = poses.last();
        lines.vertex(pose.pose(), (float) x1, (float) y1, (float) z1).color(red, green, blue, alpha)
                .normal(pose.normal(), nx, ny, nz).endVertex();
        lines.vertex(pose.pose(), (float) x2, (float) y2, (float) z2).color(red, green, blue, alpha)
                .normal(pose.normal(), nx, ny, nz).endVertex();
    }
}
