package dev.garon.laidtorest.fabric;

import com.mojang.authlib.GameProfile;
import dev.garon.laidtorest.LaidToRest;
import dev.garon.laidtorest.interop.OtherBodies;
import dev.garon.laidtorest.inventory.SlotAddress;
import dev.garon.laidtorest.storage.CorpseStore;
import eu.pb4.graves.GravesApi;
import eu.pb4.graves.event.PlayerGraveCreationEvent;
import eu.pb4.graves.grave.Grave;
import eu.pb4.graves.grave.PositionedItemStack;
import eu.pb4.graves.other.VanillaInventoryMask;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.phys.Vec3;

/** Universal Graves: deaths leave our bodies instead of its graves, and graves already in the world become bodies as they load. */
final class UniversalGraves {
    private static final ResourceLocation GRAVE = ResourceLocation.fromNamespaceAndPath("universal_graves", "grave");
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};

    private UniversalGraves() {
    }

    static void register() {
        PlayerGraveCreationEvent.EVENT.register(player -> LaidToRest.config().replaceOtherCorpseMods()
            ? PlayerGraveCreationEvent.CreationResult.BLOCK_SILENT : PlayerGraveCreationEvent.CreationResult.ALLOW);
        ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register((blockEntity, level) -> {
            if (LaidToRest.config().replaceOtherCorpseMods() && GRAVE.equals(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(blockEntity.getType()))) {
                BlockPos pos = blockEntity.getBlockPos();
                OtherBodies.later(() -> replace(level, pos));
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % 200 == 0 && LaidToRest.config().replaceOtherCorpseMods()) {
                dropAdopted(server);
            }
        });
    }

    /** A crash can save our body without Universal Graves saving that its grave is gone; a grave we already hold is removed. */
    private static void dropAdopted(MinecraftServer server) {
        CorpseStore store = CorpseStore.getIfOpen(server);
        if (store == null) {
            return;
        }
        for (Grave grave : List.copyOf(GravesApi.getAllGraves())) {
            if (!grave.isRemoved() && store.get(OtherBodies.id("graves:" + grave.getId())) != null) {
                grave.asInventory().clearContent();
                grave.destroyGrave(server, server.getPlayerList().getPlayer(grave.getProfile().getId()));
            }
        }
    }

    private static void replace(ServerLevel level, BlockPos pos) {
        Grave grave = GravesApi.getGraveAt(level.dimension().location(), pos).orElse(null);
        if (grave == null || grave.isRemoved()) {
            return;
        }
        List<OtherBodies.Item> items = new ArrayList<>();
        for (PositionedItemStack item : grave.getItems()) {
            if (!item.stack().isEmpty()) {
                items.add(new OtherBodies.Item(origin(item), item.stack().copy()));
            }
        }
        if (items.isEmpty()) {
            return;
        }
        GameProfile profile = grave.getProfile();
        OtherBodies.replace(level, new OtherBodies.Body(OtherBodies.id("graves:" + grave.getId()), profile.getId(), profile.getName(), grave.getDeathCause(), Vec3.atBottomCenterOf(pos), items), () -> {
            grave.asInventory().clearContent();
            // Naming the owner as the breaker skips the "your grave was broken" message.
            grave.destroyGrave(level.getServer(), level.getServer().getPlayerList().getPlayer(profile.getId()));
        });
    }

    private static SlotAddress origin(PositionedItemStack item) {
        if (item.inventoryMask() != VanillaInventoryMask.INSTANCE) {
            return SlotAddress.UNKNOWN;
        }
        if (item.slot() >= 0 && item.slot() < Inventory.INVENTORY_SIZE) {
            return SlotAddress.inventory(item.slot());
        }
        int armor = item.slot() - Inventory.INVENTORY_SIZE;
        if (armor >= 0 && armor < ARMOR.length) {
            return SlotAddress.equipment(ARMOR[armor]);
        }
        return item.slot() == Inventory.SLOT_OFFHAND ? SlotAddress.equipment(EquipmentSlot.OFFHAND) : SlotAddress.UNKNOWN;
    }
}
