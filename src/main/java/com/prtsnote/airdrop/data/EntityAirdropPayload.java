package com.prtsnote.airdrop.data;

import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Set;

/** An entity is held as frozen data during flight; its own tick/physics begins only after delivery. */
public record EntityAirdropPayload(ResourceLocation entity, CompoundTag nbt, float width, float length,
                                   float height, float parachuteScale, boolean fillEnergy, java.util.List<Vec3> attachments) {
    private static final Set<String> RESERVED = Set.of("id", "UUID", "UUIDMost", "UUIDLeast", "Pos", "Motion",
            "Rotation", "Passengers", "RootVehicle", "Leash", "Dimension", "PortalCooldown", "FallDistance", "NoGravity");

    public EntityAirdropPayload {
        nbt = nbt.copy();
        for (String key : RESERVED) if (nbt.contains(key)) throw new IllegalArgumentException("payload.nbt: reserved field " + key);
        if (nbt.toString().length() > 16384) throw new IllegalArgumentException("payload.nbt: exceeds 16384 characters");
        range(width, 1, 32, "width"); range(length, 1, 32, "length");
        range(height, 1, 16, "height"); range(parachuteScale, 1, 8, "parachute_scale");
        attachments = attachments == null ? java.util.List.of(new Vec3(-width * .2, height * .4, -length * .2),
                new Vec3(-width * .2, height * .4, length * .2), new Vec3(width * .2, height * .4, -length * .2),
                new Vec3(width * .2, height * .4, length * .2)) : java.util.List.copyOf(attachments);
        if (attachments.size() != 4) throw new IllegalArgumentException("payload.attachments: expected four [x,y,z] points");
        for (Vec3 point : attachments) if (!Double.isFinite(point.x) || !Double.isFinite(point.y) || !Double.isFinite(point.z)
                || Math.abs(point.x) > width / 2 || point.y < 0 || point.y > height || Math.abs(point.z) > length / 2) {
            throw new IllegalArgumentException("payload.attachments: points must be finite and inside the payload footprint");
        }
    }
    @Override public CompoundTag nbt() { return nbt.copy(); }

    private static float range(float value, float min, float max, String name) {
        if (!Float.isFinite(value) || value < min || value > max) throw new IllegalArgumentException("payload." + name + ": must be " + min + ".." + max);
        return value;
    }
    public static EntityAirdropPayload parse(JsonObject json) {
        AirdropRules.fields(json, Set.of("type", "entity", "nbt", "width", "length", "height", "parachute_scale", "fill_energy", "attachments"), "payload");
        if (!GsonHelper.getAsString(json, "type").equals("entity")) throw new IllegalArgumentException("payload.type: expected entity");
        try {
            return new EntityAirdropPayload(new ResourceLocation(GsonHelper.getAsString(json, "entity")),
                    TagParser.parseTag(GsonHelper.getAsString(json, "nbt", "{}")),
                    GsonHelper.getAsFloat(json, "width"), GsonHelper.getAsFloat(json, "length"),
                    GsonHelper.getAsFloat(json, "height"), GsonHelper.getAsFloat(json, "parachute_scale", 2),
                    GsonHelper.getAsBoolean(json, "fill_energy", false), points(json));
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException error) {
            throw new IllegalArgumentException("payload.nbt: " + error.getMessage());
        }
    }
    private static java.util.List<Vec3> points(JsonObject json) {
        if (!json.has("attachments")) return null;
        var result = new java.util.ArrayList<Vec3>();
        for (var value : GsonHelper.getAsJsonArray(json, "attachments")) {
            if (!value.isJsonArray() || value.getAsJsonArray().size() != 3) throw new IllegalArgumentException("payload.attachments: expected [x,y,z]");
            var point = value.getAsJsonArray();
            result.add(new Vec3(point.get(0).getAsDouble(), point.get(1).getAsDouble(), point.get(2).getAsDouble()));
        }
        return result;
    }
    public void validate() {
        EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(entity);
        if (!ForgeRegistries.ENTITY_TYPES.containsKey(entity) || type == null || !type.canSerialize() || entity.equals(new ResourceLocation("minecraft:player"))
                || entity.getNamespace().equals("airdrop_supply_drops")) {
            throw new IllegalArgumentException("payload.entity: unknown or unsupported entity " + entity);
        }
    }
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("entity", entity.toString()); tag.put("nbt", nbt.copy());
        tag.putFloat("width", width); tag.putFloat("length", length); tag.putFloat("height", height);
        tag.putFloat("parachute_scale", parachuteScale); tag.putBoolean("fill_energy", fillEnergy);
        var points = new net.minecraft.nbt.ListTag();
        for (Vec3 point : attachments) {
            var coordinates = new net.minecraft.nbt.ListTag();
            coordinates.add(net.minecraft.nbt.DoubleTag.valueOf(point.x)); coordinates.add(net.minecraft.nbt.DoubleTag.valueOf(point.y));
            coordinates.add(net.minecraft.nbt.DoubleTag.valueOf(point.z)); points.add(coordinates);
        }
        tag.put("attachments", points);
        return tag;
    }
    public static EntityAirdropPayload load(CompoundTag tag) {
        java.util.List<Vec3> attachments = null;
        if (tag.contains("attachments")) {
            attachments = new java.util.ArrayList<>();
            for (var value : tag.getList("attachments", 9)) {
                var point = (net.minecraft.nbt.ListTag) value;
                if (point.size() != 3) throw new IllegalArgumentException("payload.attachments: invalid saved coordinates");
                attachments.add(new Vec3(point.getDouble(0), point.getDouble(1), point.getDouble(2)));
            }
        }
        return new EntityAirdropPayload(new ResourceLocation(tag.getString("entity")), tag.getCompound("nbt"),
                tag.getFloat("width"), tag.getFloat("length"), tag.getFloat("height"),
                tag.getFloat("parachute_scale"), tag.getBoolean("fill_energy"), attachments);
    }
    public Entity create(Level level, CompoundTag saved) {
        if (!ForgeRegistries.ENTITY_TYPES.containsKey(entity)) return null;
        EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(entity);
        if (type == null) return null;
        Entity result = type.create(level);
        if (result != null && saved != null) result.load(saved.copy());
        return result;
    }
    public CompoundTag freeze(ServerLevel level) {
        validate();
        Entity nativeEntity = create(level, null);
        if (nativeEntity == null) throw new IllegalArgumentException("payload.entity: cannot create " + entity);
        // Merge into native defaults: loading only a partial tag would zero health/part health in some mods.
        CompoundTag state = nativeEntity.saveWithoutId(new CompoundTag());
        state.merge(nbt.copy());
        nativeEntity.load(state);
        if (nativeEntity.getBoundingBox().getXsize() > width || nativeEntity.getBoundingBox().getZsize() > length
                || nativeEntity.getBoundingBox().getYsize() > height) {
            throw new IllegalArgumentException("payload: configured clearance is smaller than the entity's native bounding box");
        }
        if (fillEnergy) nativeEntity.getCapability(ForgeCapabilities.ENERGY).ifPresent(storage ->
                storage.receiveEnergy(storage.getMaxEnergyStored(), false));
        CompoundTag frozen = nativeEntity.saveWithoutId(new CompoundTag());
        if (frozen.toString().length() > 131072) throw new IllegalArgumentException("payload: native entity data exceeds 128 KiB");
        return frozen;
    }
    public AABB bounds(Vec3 origin) {
        return new AABB(origin.x - width / 2, origin.y, origin.z - length / 2,
                origin.x + width / 2, origin.y + height, origin.z + length / 2);
    }
    /** Require a supported, dry footprint and clear volume, including the full descent corridor at selection time. */
    public boolean canLand(ServerLevel level, Vec3 origin, Entity ignored, int descentHeight) {
        AABB box = bounds(origin);
        AABB volume = box.expandTowards(0, descentHeight, 0);
        if (volume.minY < level.getMinBuildHeight() || volume.maxY >= level.getMaxBuildHeight()
                || !level.getWorldBorder().isWithinBounds(volume)) return false;
        int minX = Mth.floor(box.minX + .001), maxX = Mth.floor(box.maxX - .001);
        int minZ = Mth.floor(box.minZ + .001), maxZ = Mth.floor(box.maxZ - .001);
        int floor = Mth.floor(origin.y - .01);
        for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++) {
            BlockPos support = new BlockPos(x, floor, z);
            if (!level.hasChunkAt(support) || !level.getFluidState(support).isEmpty()
                    || !level.getBlockState(support).isFaceSturdy(level, support, Direction.UP)) return false;
        }
        return !level.getBlockCollisions(ignored, volume.deflate(.001)).iterator().hasNext()
                && !level.containsAnyLiquid(volume)
                && level.getEntities(ignored, box, entity -> entity.isAlive() && entity.isPickable() && !entity.isSpectator()).isEmpty();
    }
}
