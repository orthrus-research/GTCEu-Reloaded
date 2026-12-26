package gregtech.common.items.armor;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.authlib.GameProfile;
import gregtech.Bootstrap;
import gregtech.api.capability.GregtechCapabilities;
import gregtech.api.capability.IElectricItem;
import gregtech.api.items.armor.ArmorMetaItem;
import gregtech.api.util.GTUtility;
import gregtech.api.util.world.DummyWorld;
import gregtech.common.items.MetaItems;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.MobEffects;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.PotionEffect;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class ArmorNightVisionTest {

    private static final int POTION_DURATION = 3600;

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
    }

    @ParameterizedTest
    @EnumSource
    void nightVisionEndsWithTheChargeAndComesBackWithIt(Helmet helmet) {
        var wearer = new Wearer(helmet);
        wearer.charge(helmet.perTick);
        wearer.tick();
        assertNotNull(wearer.nightVision(), "the last charge still gives a tick of night vision");
        assertEquals(0, wearer.battery.getCharge());

        wearer.tick();
        assertNull(wearer.nightVision(), "an empty helmet gives none");

        wearer.charge(helmet.perTick);
        wearer.tick();
        assertNotNull(wearer.nightVision(), "a recharged helmet gives it back");
    }

    @ParameterizedTest
    @EnumSource
    void emptyHelmetLeavesOtherNightVisionAlone(Helmet helmet) {
        var wearer = new Wearer(helmet);
        wearer.drinkPotion();
        wearer.tick();
        assertEquals(POTION_DURATION, wearer.nightVision().getDuration());

        int commandDuration = 20_000_000;
        wearer.player.addPotionEffect(new PotionEffect(MobEffects.NIGHT_VISION, commandDuration, 0, false, false));
        wearer.tick();
        assertEquals(commandDuration, wearer.nightVision().getDuration());
    }

    @ParameterizedTest
    @EnumSource
    void potionDrunkBeforeDoesNotKeepNightVisionOn(Helmet helmet) {
        var wearer = new Wearer(helmet);
        wearer.drinkPotion();
        wearer.charge(helmet.perTick);
        wearer.tick();
        assertTrue(wearer.nightVision().getDuration() > POTION_DURATION, "the potion took the helmet's duration");

        wearer.tick();
        assertNull(wearer.nightVision());
    }

    @ParameterizedTest
    @EnumSource
    void potionDrunkMeanwhileDoesNotKeepNightVisionOn(Helmet helmet) {
        var wearer = new Wearer(helmet);
        wearer.charge(2 * helmet.perTick);
        wearer.tick();
        wearer.drinkPotion();
        wearer.tick();
        assertFalse(wearer.nightVision().getIsAmbient(), "the potion took the helmet's mark");

        wearer.tick();
        assertNull(wearer.nightVision());
    }

    private enum Helmet {
        GOGGLES(2, () -> MetaItems.NIGHTVISION_GOGGLES),
        NANO(4, () -> MetaItems.NANO_HELMET),
        QUANTUM(4, () -> MetaItems.QUANTUM_HELMET);

        private final int perTick;
        private final Supplier<ArmorMetaItem<?>.ArmorMetaValueItem> item;

        Helmet(int perTick, Supplier<ArmorMetaItem<?>.ArmorMetaValueItem> item) {
            this.perTick = perTick;
            this.item = item;
        }
    }

    /** A player wearing a helmet without charge whose night vision is switched on. */
    private static final class Wearer {

        private final ItemStack stack;
        private final IElectricItem battery;
        private final EntityPlayer player;

        private Wearer(Helmet helmet) {
            stack = helmet.item.get().getStackForm();
            battery = stack.getCapability(GregtechCapabilities.CAPABILITY_ELECTRIC_ITEM, null);
            var data = GTUtility.getOrCreateNbtCompound(stack);
            data.setBoolean("Nightvision", true);
            // still counting down, so the switch key is not read
            data.setByte("toggleTimer", (byte) 100);
            player = player();
            player.setItemStackToSlot(EntityEquipmentSlot.HEAD, stack);
        }

        private void charge(long amount) {
            assertEquals(amount, battery.charge(amount, battery.getTier(), true, false));
        }

        private void drinkPotion() {
            player.addPotionEffect(new PotionEffect(MobEffects.NIGHT_VISION, POTION_DURATION));
        }

        private void tick() {
            stack.getItem().onArmorTick(player.world, player, stack);
        }

        private PotionEffect nightVision() {
            return player.getActivePotionEffect(MobEffects.NIGHT_VISION);
        }
    }

    private static EntityPlayer player() {
        return new EntityPlayer(new DummyWorld(), new GameProfile(UUID.randomUUID(), "night_vision_test")) {

            @Override
            public boolean isSpectator() {
                return false;
            }

            @Override
            public boolean isCreative() {
                return false;
            }
        };
    }
}
