package com.awa.simurailderail.block;

import com.awa.simurailderail.SimurailDerailToggle;
import com.awa.simurailderail.autopilot.AutopilotController;
import com.awa.simurailderail.registry.ModRegistry;
import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.schedule.ScheduleEntry;
import com.simibubi.create.content.trains.schedule.ScheduleItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;

public class AutopilotConsoleBlockEntity extends BlockEntity {
    public enum Phase {
        IDLE(0),
        CRUISING(1),
        CURVE_SLOW(2),
        APPROACHING(3),
        RED_SIGNAL(4),
        DOCKED(5),
        EMERGENCY_BRAKE(6),
        OVERHEAT(7),
        PAUSED_MANUAL(8),
        NO_DRIVER(9),
        NO_PATH(10),
        DISABLED(11),
        NO_POWER(12),
        OBSTACLE(13);

        public final int id;

        Phase(int id) {
            this.id = id;
        }

        public static Phase byId(int id) {
            Phase[] vals = values();
            if (id < 0 || id >= vals.length) return IDLE;
            return vals[id];
        }
    }

    private ItemStack scheduleStack = ItemStack.EMPTY;
    private int entryIndex = 0;
    private int waitTicks = 0;
    private boolean manualPaused = false;

    // Runtime autopilot state (not all needs persistence, persisted where useful)
    private Phase phase = Phase.IDLE;
    private String targetStation = "";
    private float targetDistanceMeters = -1f;
    private int overheatHeat = 0;
    private int overheatCooldownTicks = 0;
    private boolean reverseDirection = false;
    @Nullable
    private java.util.UUID departedStationId = null;
    private boolean scheduleCompleted = false;
    private int lastNoticeTick = -1000;

    public AutopilotConsoleBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.AUTOPILOT_CONSOLE_BE.get(), pos, state);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) {
            AutopilotController.registerConsole(this);
        }
    }

    @Override
    public void setRemoved() {
        if (level != null && !level.isClientSide) {
            AutopilotController.unregisterConsole(this);
        }
        super.setRemoved();
    }

    public boolean hasSchedule() {
        return !scheduleStack.isEmpty();
    }

    public ItemStack getScheduleStack() {
        return scheduleStack;
    }

    @Nullable
    public Schedule getParsedSchedule(HolderLookup.Provider registries) {
        if (scheduleStack.isEmpty() || !(scheduleStack.getItem() instanceof ScheduleItem)) {
            return null;
        }
        try {
            Schedule schedule = ScheduleItem.getSchedule(registries, scheduleStack);
            if (schedule == null || schedule.entries == null || schedule.entries.isEmpty()) {
                return null;
            }
            return schedule;
        } catch (Throwable t) {
            SimurailDerailToggle.LOGGER.debug("Failed to parse ScheduleItem: {}", t.toString());
            return null;
        }
    }

    @Nullable
    public ScheduleEntry getCurrentEntry(Schedule schedule) {
        if (schedule == null || schedule.entries.isEmpty()) return null;
        if (entryIndex < 0 || entryIndex >= schedule.entries.size()) {
            entryIndex = 0;
        }
        return schedule.entries.get(entryIndex);
    }

    public int getEntryIndex() {
        return entryIndex;
    }

    public void setEntryIndex(int entryIndex) {
        this.entryIndex = entryIndex;
        setChanged();
    }

    public int getWaitTicks() {
        return waitTicks;
    }

    public void setWaitTicks(int waitTicks) {
        this.waitTicks = Math.max(0, waitTicks);
    }

    public boolean isManualPaused() {
        return manualPaused;
    }

    public void setManualPaused(boolean manualPaused) {
        this.manualPaused = manualPaused;
        setChanged();
    }

    public Phase getPhase() {
        return phase;
    }

    public void setPhase(Phase phase) {
        this.phase = phase;
    }

    public String getTargetStation() {
        return targetStation;
    }

    public void setTargetStation(String targetStation) {
        this.targetStation = targetStation == null ? "" : targetStation;
    }

    public float getTargetDistanceMeters() {
        return targetDistanceMeters;
    }

    public void setTargetDistanceMeters(float targetDistanceMeters) {
        this.targetDistanceMeters = targetDistanceMeters;
    }

    public int getOverheatHeat() {
        return overheatHeat;
    }

    public void setOverheatHeat(int overheatHeat) {
        this.overheatHeat = Math.max(0, overheatHeat);
    }

    public int getOverheatCooldownTicks() {
        return overheatCooldownTicks;
    }

    public void setOverheatCooldownTicks(int overheatCooldownTicks) {
        this.overheatCooldownTicks = Math.max(0, overheatCooldownTicks);
    }

    public boolean isReverseDirection() {
        return reverseDirection;
    }

    public void setReverseDirection(boolean reverseDirection) {
        this.reverseDirection = reverseDirection;
    }

    @Nullable
    public java.util.UUID getDepartedStationId() {
        return departedStationId;
    }

    public void setDepartedStationId(@Nullable java.util.UUID departedStationId) {
        this.departedStationId = departedStationId;
    }

    public boolean isScheduleCompleted() {
        return scheduleCompleted;
    }

    public void setScheduleCompleted(boolean scheduleCompleted) {
        this.scheduleCompleted = scheduleCompleted;
    }

    public boolean canSendNotice(int currentTick, int cooldownTicks) {
        if (currentTick - lastNoticeTick >= cooldownTicks) {
            lastNoticeTick = currentTick;
            return true;
        }
        return false;
    }

    public boolean bindSchedule(ItemStack incomingStack, @Nullable Player player) {
        if (level == null || level.isClientSide) return false;
        Schedule parsed = ScheduleItem.getSchedule(level.registryAccess(), incomingStack);
        if (parsed == null || parsed.entries == null || parsed.entries.isEmpty()) {
            if (player != null) {
                player.displayClientMessage(Component.translatable("simurail_derail_toggle.autopilot.msg.empty_schedule"), true);
            }
            return false;
        }

        if (!this.scheduleStack.isEmpty() && player != null) {
            ItemStack old = this.scheduleStack.copy();
            if (!player.getInventory().add(old)) {
                player.drop(old, false);
            }
        } else if (!this.scheduleStack.isEmpty()) {
            Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 1.0, worldPosition.getZ() + 0.5, this.scheduleStack.copy());
        }

        this.scheduleStack = incomingStack.copyWithCount(1);
        if (player != null && !player.getAbilities().instabuild) {
            incomingStack.shrink(1);
        }

        this.entryIndex = 0;
        this.waitTicks = 0;
        this.manualPaused = false;
        this.overheatHeat = 0;
        this.overheatCooldownTicks = 0;
        this.reverseDirection = false;
        this.departedStationId = null;
        this.scheduleCompleted = false;
        setChanged();

        if (player != null) {
            AutopilotController.resetConsoleRoute(this);
            boolean hasDriver = AutopilotController.hasBlazeDriver(level, worldPosition);
            if (!SimurailDerailToggle.isAutopilotEnabled(level instanceof ServerLevel sl ? sl : null)) {
                player.displayClientMessage(Component.translatable("simurail_derail_toggle.autopilot.msg.bound_but_disabled"), true);
            } else if (!hasDriver) {
                player.displayClientMessage(Component.translatable("simurail_derail_toggle.autopilot.msg.need_blaze_driver"), true);
            } else {
                player.displayClientMessage(Component.translatable("simurail_derail_toggle.autopilot.msg.bound_started"), true);
            }
        }
        updateBlockActiveState(false);
        return true;
    }

    public ItemStack removeSchedule() {
        if (scheduleStack.isEmpty()) return ItemStack.EMPTY;
        ItemStack copy = scheduleStack.copy();
        scheduleStack = ItemStack.EMPTY;
        entryIndex = 0;
        waitTicks = 0;
        manualPaused = false;
        phase = Phase.IDLE;
        targetStation = "";
        targetDistanceMeters = -1f;
        overheatHeat = 0;
        overheatCooldownTicks = 0;
        departedStationId = null;
        scheduleCompleted = false;
        setChanged();
        AutopilotController.resetConsoleRoute(this);
        updateBlockActiveState(false);
        return copy;
    }

    public void updateBlockActiveState(boolean active) {
        if (level == null || level.isClientSide) return;
        BlockState state = getBlockState();
        if (state.getBlock() instanceof AutopilotConsoleBlock && state.getValue(AutopilotConsoleBlock.ACTIVE) != active) {
            level.setBlock(worldPosition, state.setValue(AutopilotConsoleBlock.ACTIVE, active), 3);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!scheduleStack.isEmpty()) {
            tag.put("ScheduleStack", scheduleStack.saveOptional(registries));
        }
        tag.putInt("EntryIndex", entryIndex);
        tag.putInt("WaitTicks", waitTicks);
        tag.putBoolean("ManualPaused", manualPaused);
        tag.putBoolean("ReverseDirection", reverseDirection);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("ScheduleStack")) {
            this.scheduleStack = ItemStack.parseOptional(registries, tag.getCompound("ScheduleStack"));
        } else {
            this.scheduleStack = ItemStack.EMPTY;
        }
        this.entryIndex = tag.getInt("EntryIndex");
        this.waitTicks = tag.getInt("WaitTicks");
        this.manualPaused = tag.getBoolean("ManualPaused");
        this.reverseDirection = tag.getBoolean("ReverseDirection");
    }
}
