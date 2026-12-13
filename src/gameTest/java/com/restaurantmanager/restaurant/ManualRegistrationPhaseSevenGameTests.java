package com.restaurantmanager.restaurant;

import com.mojang.authlib.GameProfile;
import com.restaurantmanager.block.CashRegisterBlock;
import com.restaurantmanager.block.DoorBellBlock;
import com.restaurantmanager.block.RestaurantSignBlock;
import com.restaurantmanager.block.RestaurantSignBlockEntity;
import com.restaurantmanager.entity.CustomerLifecycle;
import com.restaurantmanager.entity.DineInCustomerEntity;
import com.restaurantmanager.item.RestaurantAreaToolItem;
import com.restaurantmanager.setup.ModBlocks;
import com.restaurantmanager.setup.ModEntities;
import com.restaurantmanager.setup.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@GameTestHolder("restaurantmanager")
@PrefixGameTestTemplate(false)
public final class ManualRegistrationPhaseSevenGameTests {
    private ManualRegistrationPhaseSevenGameTests() {
    }

    @GameTest(template = "seat_room")
    public static void areaToolWorkflowDefinesPreviewsAndRemovesArea(GameTestHelper helper) {
        buildFloor(helper);
        BlockPos sign = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos c1 = helper.absolutePos(new BlockPos(4, 1, 4));
        BlockPos c2 = helper.absolutePos(new BlockPos(6, 2, 6));

        helper.getLevel().setBlock(sign, ModBlocks.RESTAURANT_SIGN.get().defaultBlockState()
                .setValue(RestaurantSignBlock.FACING, Direction.SOUTH), 3);
        UUID ownerId = UUID.randomUUID();
        Restaurant restaurant = Restaurant.createManual(sign, ownerId, "Owner");
        RestaurantManager manager = RestaurantManager.get(helper.getLevel());
        manager.addRestaurant(restaurant);
        if (helper.getLevel().getBlockEntity(sign) instanceof RestaurantSignBlockEntity signBe) {
            signBe.setRestaurantId(restaurant.getId());
        }

        ServerPlayer owner = FakePlayerFactory.get(helper.getLevel(), new GameProfile(ownerId, "Owner"));
        owner.setPos(sign.getX() + 0.5, sign.getY(), sign.getZ() + 0.5);
        ItemStack tool = new ItemStack(ModItems.RESTAURANT_AREA_TOOL.get());
        owner.setItemInHand(InteractionHand.MAIN_HAND, tool);

        // Step 1: Select restaurant sign with Area Tool.
        ModBlocks.RESTAURANT_SIGN.get().use(
                helper.getLevel().getBlockState(sign),
                helper.getLevel(),
                sign,
                owner,
                InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(sign), Direction.SOUTH, sign, false)
        );
        helper.assertTrue(RestaurantAreaToolItem.hasRestaurantSelection(tool),
                "Clicking Restaurant Sign with Area Tool must select the restaurant");

        // Step 2: Click first and second corners -> preview state.
        tool.useOn(new net.minecraft.world.item.context.UseOnContext(
                owner, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(c1), Direction.UP, c1, false)));
        helper.assertTrue(RestaurantAreaToolItem.getCorner1(tool).filter(c1::equals).isPresent()
                        && !RestaurantAreaToolItem.hasPreview(tool),
                "First click must store Corner1 without yet entering preview");

        tool.useOn(new net.minecraft.world.item.context.UseOnContext(
                owner, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(c2), Direction.UP, c2, false)));
        helper.assertTrue(RestaurantAreaToolItem.hasPreview(tool),
                "Second click must enter preview state");

        // Step 3: Confirm preview -> creates restricted area and clears preview.
        tool.use(helper.getLevel(), owner, InteractionHand.MAIN_HAND);
        helper.assertTrue(restaurant.getRestrictedAreas().size() == 1
                        && !RestaurantAreaToolItem.hasPreview(tool),
                "Confirming preview must save the restricted area and clear pending corners");

        // Step 4: Non-owner cannot remove via tool or setup action.
        ServerPlayer stranger = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "Stranger"));
        stranger.setPos(sign.getX() + 0.5, sign.getY(), sign.getZ() + 0.5);
        helper.assertTrue(!RestaurantAreaToolItem.removeRestrictedAreaAt(
                        helper.absolutePos(new BlockPos(5, 1, 5)),
                        ItemStack.EMPTY, stranger, helper.getLevel(), manager),
                "Non-owners must not remove restricted areas");

        // Step 5: Owner can remove via management setup action.
        var removed = RestaurantSetupActions.execute(
                helper.getLevel(), owner, sign,
                RestaurantSetupActions.SetupAction.UNREGISTER_RESTRICTED_AREA, null, c1);
        helper.assertTrue(removed.success() && restaurant.getRestrictedAreas().isEmpty(),
                "Owner must be able to remove restricted area through setup action");

        manager.removeRestaurantAt(sign);
        helper.succeed();
    }

    @GameTest(template = "seat_room")
    public static void serviceInteractionTargetsCannotBeCovered(GameTestHelper helper) {
        buildFloor(helper);
        BlockPos sign = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos register = helper.absolutePos(new BlockPos(4, 1, 2));
        BlockPos registerInteraction = register.south();

        helper.getLevel().setBlock(sign, ModBlocks.RESTAURANT_SIGN.get().defaultBlockState(), 3);
        helper.getLevel().setBlock(register, ModBlocks.CASH_REGISTER.get().defaultBlockState()
                .setValue(CashRegisterBlock.FACING, Direction.NORTH), 3);

        UUID ownerId = UUID.randomUUID();
        Restaurant restaurant = Restaurant.createManual(sign, ownerId, "Owner");
        RestaurantManager manager = RestaurantManager.get(helper.getLevel());
        manager.addRestaurant(restaurant);
        manager.bindServiceBlock(restaurant.getId(), RestaurantServiceRole.CASH_REGISTER, register, true);
        if (helper.getLevel().getBlockEntity(sign) instanceof RestaurantSignBlockEntity signBe) {
            signBe.setRestaurantId(restaurant.getId());
        }

        ServerPlayer owner = FakePlayerFactory.get(helper.getLevel(), new GameProfile(ownerId, "Owner"));
        ItemStack tool = new ItemStack(ModItems.RESTAURANT_AREA_TOOL.get());
        RestaurantAreaToolItem.selectRestaurant(tool, restaurant, helper.getLevel());

        // Attempt to set a restricted area covering the Cash Register's customer interaction spot.
        tool.useOn(new net.minecraft.world.item.context.UseOnContext(
                owner, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(registerInteraction), Direction.UP, registerInteraction, false)));
        tool.useOn(new net.minecraft.world.item.context.UseOnContext(
                owner, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(registerInteraction.east()), Direction.UP, registerInteraction.east(), false)));

        helper.assertTrue(!RestaurantAreaToolItem.hasPreview(tool) && restaurant.getRestrictedAreas().isEmpty(),
                "Restricted areas covering service interaction targets must be rejected");

        manager.removeRestaurantAt(sign);
        helper.succeed();
    }

    @GameTest(template = "seat_room")
    public static void onlyOwningRestaurantCustomersAvoidRestrictedAreas(GameTestHelper helper) {
        buildFloor(helper);
        BlockPos sign1 = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos sign2 = helper.absolutePos(new BlockPos(1, 1, 9));
        BlockPos start = helper.absolutePos(new BlockPos(2, 1, 3));
        BlockPos target = helper.absolutePos(new BlockPos(8, 1, 3));
        // Restricted area spans x=4..6, y=1..2, z=1..4, leaving an open detour at z=5..9.
        RestrictedArea area = new RestrictedArea(
                UUID.randomUUID(),
                helper.absolutePos(new BlockPos(4, 1, 1)),
                helper.absolutePos(new BlockPos(6, 2, 4))
        );

        Restaurant owning = Restaurant.createManual(sign1, UUID.randomUUID(), "Owner1");
        owning.addRestrictedArea(area);
        Restaurant other = Restaurant.createManual(sign2, UUID.randomUUID(), "Owner2");
        RestaurantManager manager = RestaurantManager.get(helper.getLevel());
        manager.addRestaurant(owning);
        manager.addRestaurant(other);

        DineInCustomerEntity ownerCustomer = helper.spawn(ModEntities.DINE_IN_CUSTOMER.get(), new BlockPos(2, 1, 3));
        ownerCustomer.assignRestaurant(owning);
        ownerCustomer.setOnGround(true);
        DineInCustomerEntity otherCustomer = helper.spawn(ModEntities.DINE_IN_CUSTOMER.get(), new BlockPos(2, 1, 3));
        otherCustomer.assignRestaurant(other);
        otherCustomer.setOnGround(true);
        Zombie unrelatedMob = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 3));
        unrelatedMob.setOnGround(true);

        Path ownerPath = ownerCustomer.getNavigation().createPath(target, 0);
        Path otherPath = otherCustomer.getNavigation().createPath(target, 0);
        Path zombiePath = unrelatedMob.getNavigation().createPath(target, 0);

        helper.assertTrue(ownerPath != null && ownerPath.canReach(),
                "Owning customer must find a detour path around the restricted area (path="
                        + ownerPath + ", canReach=" + (ownerPath != null && ownerPath.canReach())
                        + ", end=" + (ownerPath == null ? null : ownerPath.getEndNode())
                        + ", mobPos=" + ownerCustomer.blockPosition()
                        + ", target=" + target + ")");
        for (int i = 0; i < ownerPath.getNodeCount(); i++) {
            BlockPos nodePos = ownerPath.getNode(i).asBlockPos();
            helper.assertTrue(!area.contains(nodePos),
                    "Owning customer path node must never enter its restaurant's restricted area: " + nodePos);
        }

        helper.assertTrue(otherPath != null && otherPath.canReach() && pathEntersArea(otherPath, area),
                "Customers of another restaurant must ignore foreign restricted areas");
        helper.assertTrue(zombiePath != null && zombiePath.canReach() && pathEntersArea(zombiePath, area),
                "Unrelated mobs must ignore restricted areas");

        // Editing areas invalidates active customer paths.
        ownerCustomer.getNavigation().moveTo(ownerPath, 1.0);
        helper.assertTrue(!ownerCustomer.getNavigation().isDone(), "Owning customer has active path before edit");
        CustomerLifecycle.invalidateRestaurantCustomerPaths(helper.getLevel(), owning.getId());
        helper.assertTrue(ownerCustomer.getNavigation().isDone(),
                "Editing restricted areas must invalidate active paths of owning customers");

        ownerCustomer.discard();
        otherCustomer.discard();
        unrelatedMob.discard();
        manager.removeRestaurantAt(sign1);
        manager.removeRestaurantAt(sign2);
        helper.succeed();
    }

    @GameTest(template = "seat_room")
    public static void unreachableSetupWarnsAndBlocksSpawningAndFiltersSpawnPositions(GameTestHelper helper) {
        buildFloor(helper);
        BlockPos sign = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos bell = helper.absolutePos(new BlockPos(2, 1, 2));
        BlockPos register = helper.absolutePos(new BlockPos(8, 1, 5));

        helper.getLevel().setBlock(sign, ModBlocks.RESTAURANT_SIGN.get().defaultBlockState(), 3);
        helper.getLevel().setBlock(bell, ModBlocks.DOOR_BELL.get().defaultBlockState()
                .setValue(DoorBellBlock.FACING, Direction.SOUTH), 3);
        helper.getLevel().setBlock(register, ModBlocks.CASH_REGISTER.get().defaultBlockState()
                .setValue(CashRegisterBlock.FACING, Direction.NORTH), 3);

        Restaurant restaurant = Restaurant.createManual(sign, UUID.randomUUID(), "Owner");
        RestaurantManager manager = RestaurantManager.get(helper.getLevel());
        manager.addRestaurant(restaurant);
        manager.bindServiceBlock(restaurant.getId(), RestaurantServiceRole.DOOR_BELL, bell, true);
        manager.bindServiceBlock(restaurant.getId(), RestaurantServiceRole.CASH_REGISTER, register, true);

        // Enclose the Cash Register interaction area (x=7..9, z=4..7) with restricted walls so it is unreachable.
        restaurant.addRestrictedArea(new RestrictedArea(
                UUID.randomUUID(),
                helper.absolutePos(new BlockPos(6, 1, 3)),
                helper.absolutePos(new BlockPos(6, 2, 7))
        ));
        restaurant.addRestrictedArea(new RestrictedArea(
                UUID.randomUUID(),
                helper.absolutePos(new BlockPos(10, 1, 3)),
                helper.absolutePos(new BlockPos(10, 2, 7))
        ));
        restaurant.addRestrictedArea(new RestrictedArea(
                UUID.randomUUID(),
                helper.absolutePos(new BlockPos(6, 1, 3)),
                helper.absolutePos(new BlockPos(10, 2, 3))
        ));
        restaurant.addRestrictedArea(new RestrictedArea(
                UUID.randomUUID(),
                helper.absolutePos(new BlockPos(6, 1, 7)),
                helper.absolutePos(new BlockPos(10, 2, 7))
        ));

        // Spawn candidates must never fall inside the restricted area.
        var spawns = RestaurantAreaValidation.findValidSpawnCandidates(helper.getLevel(), restaurant, bell);
        helper.assertTrue(!spawns.isEmpty() && spawns.stream().noneMatch(restaurant::isPositionRestricted),
                "Customer spawn positions must exclude restricted areas");

        RestaurantSetupStatus status = RestaurantSetupStatus.inspect(restaurant, helper.getLevel());
        boolean registerUnreachable = status.bindings().stream()
                .anyMatch(entry -> entry.kind() == RestaurantSetupStatus.BindingKind.CASH_REGISTER
                        && entry.issue() == RestaurantSetupStatus.BindingIssue.UNREACHABLE);
        helper.assertTrue(registerUnreachable && !status.takeoutReady(),
                "Unreachable Cash Register must produce UNREACHABLE warning and mark takeout not ready");

        RestaurantCustomerAccess access = RestaurantCustomerAccess.inspect(restaurant, helper.getLevel());
        helper.assertTrue(!access.capabilities().takeout(),
                "Unreachable takeout capability must be disabled so doomed customers do not spawn");

        manager.removeRestaurantAt(sign);
        helper.succeed();
    }

    @GameTest(template = "seat_room")
    public static void customerInsideNewRestrictedAreaCanPathOut(GameTestHelper helper) {
        buildFloor(helper);
        BlockPos sign = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos exitTarget = helper.absolutePos(new BlockPos(8, 1, 5));

        Restaurant restaurant = Restaurant.createManual(sign, UUID.randomUUID(), "Owner");
        restaurant.addRestrictedArea(new RestrictedArea(
                UUID.randomUUID(),
                helper.absolutePos(new BlockPos(2, 1, 4)),
                helper.absolutePos(new BlockPos(4, 2, 6))
        ));
        RestaurantManager manager = RestaurantManager.get(helper.getLevel());
        manager.addRestaurant(restaurant);

        // Customer starts inside the newly restricted zone at (3, 1, 5) and must still be able to path out.
        DineInCustomerEntity customer = helper.spawn(ModEntities.DINE_IN_CUSTOMER.get(), new BlockPos(3, 1, 5));
        customer.assignRestaurant(restaurant);
        customer.setOnGround(true);

        Path escapePath = customer.getNavigation().createPath(exitTarget, 0);
        helper.assertTrue(escapePath != null && escapePath.canReach(),
                "Customer trapped inside a newly added restricted area must be able to path out");

        customer.discard();
        manager.removeRestaurantAt(sign);
        helper.succeed();
    }

    private static boolean pathEntersArea(Path path, RestrictedArea area) {
        for (int i = 0; i < path.getNodeCount(); i++) {
            if (area.contains(path.getNode(i).asBlockPos())) {
                return true;
            }
        }
        return false;
    }

    private static void buildFloor(GameTestHelper helper) {
        for (int x = 0; x < 11; x++) {
            for (int z = 0; z < 11; z++) {
                helper.setBlock(x, 0, z, Blocks.STONE);
            }
        }
    }
}
