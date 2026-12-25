package com.awa.simurailderail.block;

import com.awa.simurailderail.SimurailDerailToggle;
import com.awa.simurailderail.autopilot.AutopilotController;
import com.mojang.serialization.MapCodec;
import com.simibubi.create.content.trains.schedule.ScheduleItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

import javax.annotation.Nullable;

public class AutopilotConsoleBlock extends HorizontalDirectionalBlock implements EntityBlock {
    public static final MapCodec<AutopilotConsoleBlock> CODEC = simpleCodec(AutopilotConsoleBlock::new);
    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");

    public AutopilotConsoleBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
            .setValue(FACING, Direction.NORTH)
            .setValue(ACTIVE, false));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, ACTIVE);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState()
            .setValue(FACING, context.getHorizontalDirection().getOpposite())
            .setValue(ACTIVE, false);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new AutopilotConsoleBlockEntity(pos, state);
    }

    @Override
    protected ItemInteractionResult useItemOn(
        ItemStack stack,
        BlockState state,
        Level level,
        BlockPos pos,
        Player player,
        InteractionHand hand,
        BlockHitResult hitResult
    ) {
        if (stack.getItem() instanceof ScheduleItem) {
            if (level.isClientSide) {
                return ItemInteractionResult.SUCCESS;
            }
            if (level.getBlockEntity(pos) instanceof AutopilotConsoleBlockEntity console) {
                console.bindSchedule(stack, player);
                return ItemInteractionResult.CONSUME;
            }
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(
        BlockState state,
        Level level,
        BlockPos pos,
        Player player,
        BlockHitResult hitResult
    ) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (!(level.getBlockEntity(pos) instanceof AutopilotConsoleBlockEntity console)) {
            return InteractionResult.PASS;
        }

        if (player.isShiftKeyDown()) {
            if (console.hasSchedule()) {
                ItemStack removed = console.removeSchedule();
                if (!removed.isEmpty()) {
                    if (!player.getInventory().add(removed)) {
                        player.drop(removed, false);
                    }
                    player.displayClientMessage(Component.translatable("simurail_derail_toggle.autopilot.msg.schedule_removed"), true);
                    return InteractionResult.CONSUME;
                }
            }
            return InteractionResult.PASS;
        }

        if (!console.hasSchedule()) {
            player.displayClientMessage(Component.translatable("simurail_derail_toggle.autopilot.msg.no_schedule"), true);
            return InteractionResult.SUCCESS;
        }

        if (!SimurailDerailToggle.isAutopilotEnabled(level instanceof ServerLevel sl ? sl : null)) {
            player.displayClientMessage(Component.translatable("simurail_derail_toggle.autopilot.msg.disabled"), true);
            return InteractionResult.SUCCESS;
        }

        if (!AutopilotController.hasBlazeDriver(level, pos)) {
            player.displayClientMessage(Component.translatable("simurail_derail_toggle.autopilot.msg.need_blaze_driver"), true);
            return InteractionResult.SUCCESS;
        }

        boolean nextPaused = !console.isManualPaused();
        console.setManualPaused(nextPaused);
        AutopilotController.resetConsoleRoute(console);
        player.displayClientMessage(
            Component.translatable(nextPaused
                ? "simurail_derail_toggle.autopilot.msg.paused_manual"
                : "simurail_derail_toggle.autopilot.msg.resumed"),
            true
        );
        return InteractionResult.SUCCESS;
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock())) {
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof AutopilotConsoleBlockEntity console) {
                ItemStack dropped = console.removeSchedule();
                if (!dropped.isEmpty()) {
                    Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, dropped);
                }
                AutopilotController.unregisterConsole(console);
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
