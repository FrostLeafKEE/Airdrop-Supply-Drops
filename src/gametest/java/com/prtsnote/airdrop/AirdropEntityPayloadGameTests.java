package com.prtsnote.airdrop;

import com.google.gson.JsonParser;
import com.prtsnote.airdrop.data.AirdropTypes;
import com.prtsnote.airdrop.data.AirdropValidation;
import com.prtsnote.airdrop.registry.ModEntities;
import com.prtsnote.airdrop.world.entity.FallingAirdrop;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("airdrop_supply_drops")
@PrefixGameTestTemplate(false)
public final class AirdropEntityPayloadGameTests {
    public static AirdropTypes.Type boat() {
        var json = JsonParser.parseString("""
                {"schema_version":1,"display_name":{"text":"Boat delivery"},"weight":1,"appearance":"mineral",
                 "payload":{"type":"entity","entity":"minecraft:boat","width":2,"length":3,"height":2,
                 "parachute_scale":2}}
                """).getAsJsonObject();
        json.getAsJsonObject("payload").addProperty("nbt", "{Type:\"birch\",CustomName:'{\"text\":\"Delivered boat\"}'}");
        return AirdropTypes.parse(new ResourceLocation("airdrop_supply_drops:boat_probe"), json);
    }
    private static Vec3 platform(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            helper.setBlock(x, 1, z, Blocks.STONE);
            for (int y = 2; y < 10; y++) helper.setBlock(x, y, z, Blocks.AIR);
        }
        return Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
    }
    private static FallingAirdrop prepare(GameTestHelper helper, Vec3 origin) {
        var drop = ModEntities.FALLING_AIRDROP.get().create(helper.getLevel());
        drop.setPos(origin.add(0, 4, 0));
        helper.assertTrue(drop.prepare(boat()), "Entity cargo must prepare without a loot table");
        return drop;
    }
    @GameTest(template = "empty")
    public static void schemaAndReferences(GameTestHelper helper) {
        var type = boat();
        helper.assertTrue(type.isEntity() && type.lootTable() == null, "Entity payload must not need or roll crate loot");
        AirdropValidation.validate(helper.getLevel().getServer(), type);
        var config = type.payload().save();
        helper.assertTrue(com.prtsnote.airdrop.data.EntityAirdropPayload.load(config).equals(type.payload()), "Payload config must round trip");
        for (String mutation : new String[]{"\"width\":0", "\"width\":33", "\"width\":\"wide\""}) {
            String json = "{\"schema_version\":1,\"display_name\":{\"text\":\"Bad\"},\"weight\":1,\"payload\":{\"type\":\"entity\",\"entity\":\"minecraft:boat\",\"length\":3,\"height\":2," + mutation + "}}";
            rejects(helper, () -> AirdropTypes.parse(type.id(), JsonParser.parseString(json).getAsJsonObject()));
        }
        var invalid = JsonParser.parseString("{\"type\":\"entity\",\"entity\":\"minecraft:boat\",\"width\":2,\"length\":3,\"height\":2,\"nbt\":\"{Passengers:[]}\"}").getAsJsonObject();
        rejects(helper, () -> com.prtsnote.airdrop.data.EntityAirdropPayload.parse(invalid));
        boolean addonInstalled = net.minecraftforge.fml.ModList.get().isLoaded("sbw_airdrops");
        for (String id : new String[]{"pickup", "armored_car"}) {
            var resource = helper.getLevel().getServer().getResourceManager().getResource(
                    new ResourceLocation("sbw_airdrops", "airdrop_types/" + id + ".json"));
            helper.assertTrue(resource.isPresent() == addonInstalled,
                    "SBW type resources must be supplied by the separate addon, never by the base mod");
            resource.ifPresent(value -> helper.assertTrue(!value.sourcePackId().startsWith("file/"),
                    "The addon JAR must supply its resources without an external datapack"));
        }
        if (addonInstalled) {
            helper.assertTrue(net.minecraftforge.fml.ModList.get().isLoaded("superbwarfare"), "The addon requires SBW");
            for (String id : new String[]{"pickup", "armored_car"}) {
                var nativeType = AirdropTypes.all().get(new ResourceLocation("sbw_airdrops", id));
                helper.assertTrue(nativeType != null && nativeType.isEntity(), "The separate SBW addon must enable its types");
                helper.assertTrue(nativeType.appearance().equals(new ResourceLocation("sbw_airdrops:military")),
                        "Both vehicle types must select the addon's independent military canopy");
                var frozen = nativeType.payload().freeze(helper.getLevel());
                var vehicle = nativeType.payload().create(helper.getLevel(), frozen);
                var energy = vehicle.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.ENERGY).resolve().orElseThrow();
                helper.assertTrue(energy.getEnergyStored() == energy.getMaxEnergyStored() && energy.getEnergyStored() > 0,
                        "Dedicated-server initialization must preserve full native SBW energy");
                helper.assertTrue(frozen.getFloat("Health") > 0 && vehicle.getUUID().equals(frozen.getUUID("UUID")),
                        "SBW default health and delivery identity must survive NBT initialization");
            }
        } else {
            for (String id : new String[]{"pickup", "armored_car"}) {
                helper.assertTrue(!AirdropTypes.all().containsKey(new ResourceLocation("sbw_airdrops", id)),
                        "Installing SBW without the addon must not enable vehicle deliveries");
            }
        }
        helper.succeed();
    }
    @GameTest(template = "empty", timeoutTicks = 130)
    public static void descentDeliversNativeEntityOnce(GameTestHelper helper) {
        Vec3 ground = platform(helper);
        var drop = prepare(helper, ground);
        var nativeId = drop.nativeEntityData().getUUID("UUID");
        var snapshot = drop.saveWithoutId(new CompoundTag());
        helper.getLevel().addFreshEntity(drop);
        helper.runAfterDelay(10, () -> {
            helper.assertTrue(helper.getLevel().getEntity(nativeId) == null, "No active native physics/interaction entity may exist during descent");
            helper.assertTrue(drop.getY() < ground.y + 4 && drop.getY() > ground.y, "Carrier must descend smoothly with full payload bounds");
        });
        helper.runAfterDelay(80, () -> {
            var delivered = helper.getLevel().getEntity(nativeId);
            helper.assertTrue(drop.isRemoved() && delivered != null && delivered.getType() == EntityType.BOAT,
                    "Landing must remove the parachute carrier and create the actual entity");
            helper.assertTrue("Delivered boat".equals(delivered.getName().getString()), "Configured entity NBT must survive delivery");
            helper.assertTrue(helper.getLevel().getBlockEntity(BlockPos.containing(ground)) == null, "Vehicle delivery must not leave a loot crate");
            var recovered = ModEntities.FALLING_AIRDROP.get().create(helper.getLevel());
            recovered.load(snapshot); recovered.setUUID(java.util.UUID.randomUUID()); recovered.setPos(ground);
            helper.getLevel().addFreshEntity(recovered);
        });
        helper.runAfterDelay(110, () -> {
            long count = helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.vehicle.Boat.class,
                    boat().payload().bounds(ground).inflate(1)).stream().filter(entity -> entity.getUUID().equals(nativeId)).count();
            helper.assertTrue(count == 1, "Recovery of an already delivered UUID must not duplicate the vehicle");
            helper.succeed();
        });
    }
    @GameTest(template = "empty")
    public static void snapshotAndFootprint(GameTestHelper helper) {
        Vec3 ground = platform(helper);
        var drop = prepare(helper, ground);
        CompoundTag snapshot = drop.saveWithoutId(new CompoundTag());
        var restored = ModEntities.FALLING_AIRDROP.get().create(helper.getLevel());
        restored.load(snapshot);
        helper.assertTrue(restored.entityPayload().equals(drop.entityPayload()) && restored.nativeEntityData().equals(drop.nativeEntityData()),
                "Restart/reload must preserve frozen native state, UUID, canopy size and footprint");
        helper.assertTrue(restored.getBoundingBox().getXsize() == 2 && restored.getBoundingBox().getZsize() == 3,
                "Collision must cover the configured vehicle, not a one-block crate");
        var payload = boat().payload();
        helper.assertTrue(payload.canLand(helper.getLevel(), ground, null, 0), "A clear supported footprint must be accepted");
        var edge = helper.absolutePos(new BlockPos(2, 2, 3));
        helper.getLevel().setBlockAndUpdate(edge, Blocks.STONE.defaultBlockState());
        helper.assertTrue(!payload.canLand(helper.getLevel(), ground, null, 0), "Obstructions away from center must reject the landing");
        helper.getLevel().setBlockAndUpdate(edge, Blocks.AIR.defaultBlockState());
        helper.getLevel().setBlockAndUpdate(edge.below(), Blocks.WATER.defaultBlockState());
        helper.assertTrue(!payload.canLand(helper.getLevel(), ground, null, 0), "Vehicle footprint must reject liquid or missing support");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "vehicle_flight_height")
    public static void raisedVehicleDescentChecksHigherObstructions(GameTestHelper helper) {
        var level = helper.getLevel();
        var ground = helper.absolutePos(new BlockPos(2, 2, 2)).atY(180);
        // Give the vehicle a clear footprint and a separate column from the ground-level probes.
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                var column = ground.offset(x, 0, z);
                level.setBlockAndUpdate(column.below(), Blocks.STONE.defaultBlockState());
                for (int y = 0; y < 122; y++) level.setBlock(column.above(y), Blocks.AIR.defaultBlockState(), 2);
            }
        }
        var payload = boat().payload();
        Vec3 origin = Vec3.atBottomCenterOf(ground);
        var obstruction = ground.south().above(75);
        level.setBlockAndUpdate(obstruction, Blocks.STONE.defaultBlockState());
        helper.assertTrue(payload.canLand(level, origin, null, 60), "The obstruction must be above the default flight height");
        helper.assertTrue(!payload.canLand(level, origin, null, 120), "Higher flights must check the extra descent space");
        level.setBlockAndUpdate(obstruction, Blocks.AIR.defaultBlockState());
        helper.assertTrue(payload.canLand(level, origin, null, 120), "Removing the obstruction must make the taller corridor valid");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void obstructionDoesNotOverwriteBlocks(GameTestHelper helper) {
        Vec3 ground = platform(helper);
        var drop = prepare(helper, ground);
        var nativeId = drop.nativeEntityData().getUUID("UUID");
        helper.getLevel().addFreshEntity(drop);
        helper.setBlock(2, 2, 3, Blocks.CHEST);
        helper.runAfterDelay(80, () -> {
            helper.assertTrue(drop.isRemoved() && helper.getLevel().getEntity(nativeId) == null, "Obstructed cargo must not spawn inside blocks");
            helper.assertBlockPresent(Blocks.CHEST, new BlockPos(2, 2, 3));
            helper.succeed();
        });
    }
    private static void rejects(GameTestHelper helper, Runnable operation) {
        try { operation.run(); } catch (RuntimeException expected) { return; }
        helper.fail("Invalid entity payload was accepted");
    }
}
