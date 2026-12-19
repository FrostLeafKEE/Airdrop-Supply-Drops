package com.prtsnote.airdrop.world.entity;

import com.prtsnote.airdrop.data.AirdropTypes;
import com.prtsnote.airdrop.server.AirdropEvents;
import com.prtsnote.airdrop.registry.ModBlocks;
import com.prtsnote.airdrop.world.block.entity.AirdropCrateBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import com.prtsnote.airdrop.world.block.AirdropCrateBlock;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;

public final class FallingAirdrop extends Entity {
    private static final double GRAVITY = 0.04;
    private static final double FREE_FALL_SPEED = 0.28;
    private static final double PARACHUTE_SPEED = 0.12;
    private final DescentInterpolation interpolation = new DescentInterpolation();
    private static final byte FOLD_CANOPY = 67;

    @Override public void handleEntityEvent(byte event) {
        if (event == FOLD_CANOPY && level().isClientSide) {
            com.prtsnote.airdrop.client.LandingCanopy.spawn(this);
        } else super.handleEntityEvent(event);
    }

    private void landingEffects(ServerLevel level, BlockPos pos) {
        // Only successful deliveries send this transient effect, before the tracking entity is removed.
        if (deploymentTicks() > 10) level.broadcastEntityEvent(this, FOLD_CANOPY);
        var below = pos.below();
        var fluid = level.getFluidState(below);
        double x = pos.getX() + 0.5, y = pos.getY() + 0.1, z = pos.getZ() + 0.5;
        if (fluid.is(net.minecraft.tags.FluidTags.WATER)) {
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.SPLASH, x, y, z, 28, .55, .18, .55, .12);
            level.playSound(null, pos, net.minecraft.sounds.SoundEvents.GENERIC_SPLASH,
                    net.minecraft.sounds.SoundSource.BLOCKS, 2F, .75F);
        } else {
            if (fluid.isEmpty()) {
                var dust = new net.minecraft.core.particles.BlockParticleOption(
                        net.minecraft.core.particles.ParticleTypes.BLOCK, level.getBlockState(below));
                level.sendParticles(dust, x, y, z, 20, .5, .09, .5, .1);
            } else if (fluid.is(net.minecraft.tags.FluidTags.LAVA)) {
                level.sendParticles(net.minecraft.core.particles.ParticleTypes.LAVA, x, y, z, 8, .45, .05, .45, .03);
            }
            level.playSound(null, pos, com.prtsnote.airdrop.registry.ModSounds.LANDING.get(),
                    net.minecraft.sounds.SoundSource.BLOCKS, 3F, 1F);
        }
    }

    @Override public boolean shouldRenderAtSqrDistance(double distance) { return distance < 256 * 256; }
    private static final EntityDataAccessor<Boolean> FOOD = SynchedEntityData.defineId(FallingAirdrop.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DEPLOYMENT = SynchedEntityData.defineId(FallingAirdrop.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<String> APPEARANCE = SynchedEntityData.defineId(FallingAirdrop.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<CompoundTag> ENTITY_PAYLOAD = SynchedEntityData.defineId(FallingAirdrop.class, EntityDataSerializers.COMPOUND_TAG);
    private com.prtsnote.airdrop.data.EntityAirdropPayload entityPayload;
    private Entity payloadPreview;
    public com.prtsnote.airdrop.data.EntityAirdropPayload entityPayload() { return entityPayload; }
    public CompoundTag nativeEntityData() { return entityData.get(ENTITY_PAYLOAD).getCompound("entity_data").copy(); }
    public Entity payloadPreview() {
        if (!level().isClientSide || entityPayload == null) return null;
        if (payloadPreview == null) payloadPreview = entityPayload.create(level(), nativeEntityData());
        return payloadPreview;
    }
    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (ENTITY_PAYLOAD.equals(key)) {
            CompoundTag tag = entityData.get(ENTITY_PAYLOAD);
            entityPayload = tag.contains("config") ? com.prtsnote.airdrop.data.EntityAirdropPayload.load(tag.getCompound("config")) : null;
            payloadPreview = null;
            refreshDimensions();
        }
    }
    @Override protected net.minecraft.world.phys.AABB makeBoundingBox() {
        return entityPayload == null ? super.makeBoundingBox() : entityPayload.bounds(position());
    }
    public net.minecraft.resources.ResourceLocation appearance() {
        return com.prtsnote.airdrop.data.AirdropAppearance.saved(entityData.get(APPEARANCE), entityData.get(FOOD));
    }
    public boolean isFood() { return entityData.get(FOOD) || appearance().equals(com.prtsnote.airdrop.data.AirdropAppearance.FOOD); }
    public int deploymentTicks() { return entityData.get(DEPLOYMENT); }
    private static final TicketType<java.util.UUID> TICKET = TicketType.create("airdrop_descent", java.util.UUID::compareTo);
    private final NonNullList<ItemStack> contents = NonNullList.withSize(27, ItemStack.EMPTY);
    private Component title = Component.translatable("container.airdrop_supply_drops.airdrop_crate");
    private long expiresAt;
    private com.prtsnote.airdrop.data.AirdropRules.Settings settings;
    private ChunkPos ticketChunk;
    private java.util.UUID eventId;
    public void bindEvent(java.util.UUID id) { eventId = id; }

    public FallingAirdrop(EntityType<? extends FallingAirdrop> type, Level level) {
        super(type, level);
        setNoGravity(false);
    }

    @Override public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps, boolean teleport) {
        if (!level().isClientSide) {
            super.lerpTo(x, y, z, yaw, pitch, steps, teleport);
            return;
        }
        interpolation.synchronize(new Vec3(x, y, z), steps);
        setRot(yaw, pitch);
    }

    public boolean prepare(AirdropTypes.Type type) {
        ServerLevel level = (ServerLevel) level();
        if (type.isEntity()) {
            try {
                CompoundTag payload = new CompoundTag();
                payload.put("config", type.payload().save());
                payload.put("entity_data", type.payload().freeze(level));
                entityData.set(ENTITY_PAYLOAD, payload);
                settings = type.settings().resolve();
                title = type.name().copy();
                entityData.set(APPEARANCE, type.appearance().toString());
                expiresAt = level.getServer().overworld().getGameTime() + 12000;
                return true;
            } catch (RuntimeException error) {
                com.mojang.logging.LogUtils.getLogger().error("Cannot prepare entity airdrop {}", type.id(), error);
                return false;
            }
        }
        var cargo = type.roll(level.random);
        LootTable table = level.getServer().getLootData().getLootTable(cargo.lootTable());
        if (table == LootTable.EMPTY) return false;
        // Freeze the loot at release; /reload must not change an existing drop.
        var inventory = new net.minecraft.world.SimpleContainer(27);
        table.fill(inventory, new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, position())
                .create(LootContextParamSets.CHEST), random.nextLong());
        for (int i = 0; i < 27; i++) contents.set(i, inventory.getItem(i).copy());
        title = cargo.name().copy();
        settings = type.settings().resolve();
        entityData.set(FOOD, type.appearance().equals(com.prtsnote.airdrop.data.AirdropAppearance.FOOD));
        entityData.set(APPEARANCE, cargo.appearance().toString());
        expiresAt = level.getServer().overworld().getGameTime() + 12000;
        return true;
    }

    @Override protected void defineSynchedData() {
        entityData.define(FOOD, false);
        entityData.define(DEPLOYMENT, 0);
        entityData.define(APPEARANCE, com.prtsnote.airdrop.data.AirdropAppearance.MINERAL.toString());
        entityData.define(ENTITY_PAYLOAD, new CompoundTag());
    }

    @Override
    public void onAddedToWorld() {
        super.onAddedToWorld();
        if (level() instanceof ServerLevel level) {
            ticketChunk = chunkPosition();
            level.getChunkSource().addRegionTicket(TICKET, ticketChunk, 2, getUUID());
        }
    }

    @Override
    public void remove(RemovalReason reason) {
        if (eventId != null && level() instanceof ServerLevel level
                && (reason == RemovalReason.KILLED || reason == RemovalReason.DISCARDED)
                && AirdropEvents.get(level.getServer()).ownsDrop(eventId, getUUID())) {
            AirdropEvents.get(level.getServer()).forget(level.getServer(), eventId);
        }
        if (ticketChunk != null && level() instanceof ServerLevel level) {
            level.getChunkSource().removeRegionTicket(TICKET, ticketChunk, 2, getUUID());
            ticketChunk = null;
        }
        super.remove(reason);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            Vec3 position = interpolation.tick(position());
            setPos(position.x, position.y, position.z);
            return;
        }
        if (!(level() instanceof ServerLevel level)) return;
        if (eventId != null && !AirdropEvents.get(level.getServer()).ownsDrop(eventId, getUUID())) {
            discard();
            return;
        }
        if (level.getServer().overworld().getGameTime() >= expiresAt || getY() < level.getMinBuildHeight()) {
            discard();
            return;
        }
        int deployment = Math.min(30, deploymentTicks() + 1);
        entityData.set(DEPLOYMENT, deployment);
        if (deployment == 11) {
            level.playSound(null, getX(), getY(), getZ(), com.prtsnote.airdrop.registry.ModSounds.PARACHUTE.get(),
                    net.minecraft.sounds.SoundSource.AMBIENT, 5F, 1F);
        }
        double opening = Math.max(0, deployment - 10) / 20.0;
        double speedLimit = FREE_FALL_SPEED + (PARACHUTE_SPEED - FREE_FALL_SPEED) * opening;
        double fallingSpeed = Math.max(-speedLimit, getDeltaMovement().y - GRAVITY);
        setDeltaMovement(0, fallingSpeed, 0);
        move(MoverType.SELF, getDeltaMovement());
        if (tickCount % 4 == 0) {
            com.prtsnote.airdrop.server.AirdropSmoke.emit(level, getX(), getY() + 0.6, getZ(), true, settings);
        }
        if (entityPayload != null) {
            if (onGround()) deliverEntity(level);
            // Entity payloads require dry ground, even if ordinary crates allow water landings.
            else if (level.containsAnyLiquid(getBoundingBox())) discard();
            return;
        }
        BlockPos pos = BlockPos.containing(getX(), getY(), getZ());
        // If restored inside a liquid column, surface above it without replacing liquid blocks.
        while (!level.isOutsideBuildHeight(pos) && !level.getFluidState(pos).isEmpty()) pos = pos.above();
        boolean fluidLanding = !level.getFluidState(pos.below()).isEmpty();
        if (!onGround() && !fluidLanding) return;
        if (fluidLanding && settings != null && !settings.allowLiquidLanding()) { discard(); return; }
        if (!level.isOutsideBuildHeight(pos) && level.getWorldBorder().isWithinBounds(pos)
                && level.getFluidState(pos).isEmpty() && level.getBlockState(pos).canBeReplaced()
                && level.getBlockEntity(pos) == null
                && (fluidLanding || (level.getFluidState(pos).isEmpty()
                && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)))
                && level.setBlock(pos, ModBlocks.AIRDROP_CRATE.get().defaultBlockState().setValue(AirdropCrateBlock.FOOD, isFood()), 3)
                && level.getBlockEntity(pos) instanceof AirdropCrateBlockEntity crate) {
            for (int i = 0; i < 27; i++) crate.setItem(i, contents.get(i).copy());
            crate.setAppearance(appearance());
            crate.initialize(title, settings == null ? com.prtsnote.airdrop.data.AirdropRules.defaults() : settings);
            landingEffects(level, pos);

            if (eventId != null) {
                AirdropEvents.get(level.getServer()).landed(level.getServer(), eventId, pos);
                crate.bindEvent(eventId);
            }
        }
        // An obstructed landing is cancelled, never overwrites an existing container.
        discard();
    }

    private void deliverEntity(ServerLevel level) {
        CompoundTag frozen = nativeEntityData();
        if (!frozen.hasUUID("UUID")) { discard(); return; }
        Entity existing = level.getEntity(frozen.getUUID("UUID"));
        if (existing == null) {
            if (!entityPayload.canLand(level, position(), this, 0)) {
                com.mojang.logging.LogUtils.getLogger().warn("Cancelled entity airdrop {}: landing footprint became obstructed", getUUID());
                discard(); return;
            }
            Entity delivered = entityPayload.create(level, frozen);
            if (delivered == null) { discard(); return; }
            delivered.moveTo(getX(), getY(), getZ(), 0, 0);
            delivered.setDeltaMovement(Vec3.ZERO);
            delivered.fallDistance = 0;
            if (!level.addFreshEntity(delivered)) {
                com.mojang.logging.LogUtils.getLogger().warn("Entity airdrop {} could not spawn {}", getUUID(), entityPayload.entity());
                discard(); return;
            }
        } else if (!net.minecraft.world.entity.EntityType.getKey(existing.getType()).equals(entityPayload.entity())) {
            com.mojang.logging.LogUtils.getLogger().error("Entity airdrop {}: delivery UUID conflicts with another entity", getUUID());
            discard(); return;
        }
        if (eventId != null) AirdropEvents.get(level.getServer()).landed(level.getServer(), eventId, blockPosition());
        landingEffects(level, blockPosition());
        discard();
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        ContainerHelper.saveAllItems(tag, contents);
        tag.putString("title", Component.Serializer.toJson(title));
        tag.putLong("expires_at", expiresAt);
        tag.putBoolean("food", isFood());
        tag.putString("appearance", appearance().toString());
        tag.putInt("deployment", deploymentTicks());
        if (entityPayload != null) tag.put("entity_payload", entityData.get(ENTITY_PAYLOAD).copy());
        if (settings != null) tag.put("airdrop_settings", settings.save());
        if (eventId != null) tag.putUUID("event_id", eventId);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        contents.clear();
        ContainerHelper.loadAllItems(tag, contents);
        Component savedTitle = Component.Serializer.fromJson(tag.getString("title"));
        if (savedTitle != null) title = savedTitle;
        expiresAt = tag.getLong("expires_at");
        if (!level().isClientSide) settings = com.prtsnote.airdrop.data.AirdropRules.Settings.load(tag.getCompound("airdrop_settings"));
        entityData.set(FOOD, tag.getBoolean("food"));
        entityData.set(APPEARANCE, com.prtsnote.airdrop.data.AirdropAppearance.saved(
                tag.getString("appearance"), tag.getBoolean("food")).toString());
        entityData.set(DEPLOYMENT, Math.max(0, Math.min(30, tag.getInt("deployment"))));
        entityData.set(ENTITY_PAYLOAD, tag.getCompound("entity_payload").copy());
        // Earlier builds saved NoGravity=true; resumed crates now use the capped gravity motion too.
        setNoGravity(false);
        eventId = tag.hasUUID("event_id") ? tag.getUUID("event_id") : null;
    }

    @Override public Packet<ClientGamePacketListener> getAddEntityPacket() { return NetworkHooks.getEntitySpawningPacket(this); }
}
