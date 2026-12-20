package net.nekoyuni.SimpleEnemyMod.registry;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import net.nekoyuni.SimpleEnemyMod.SimpleEnemyMod;

public class ModSounds {

    public static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, SimpleEnemyMod.MODID);

    // Us_Units Sounds
    public static final RegistryObject<SoundEvent> SOUND_US_UNIT_HURT = registerSoundEvents("sound_us_unit_hurt");
    public static final RegistryObject<SoundEvent> SOUND_US_UNIT_DEATH = registerSoundEvents("sound_us_unit_death");
    public static final RegistryObject<SoundEvent> SOUND_US_UNIT_ALERT = registerSoundEvents("sound_us_unit_alert");

    // Ru_Units Sounds
    public static final RegistryObject<SoundEvent> SOUND_RU_UNIT_HURT = registerSoundEvents("sound_ru_unit_hurt");
    public static final RegistryObject<SoundEvent> SOUND_RU_UNIT_DEATH = registerSoundEvents("sound_ru_unit_death");
    public static final RegistryObject<SoundEvent> SOUND_RU_UNIT_ALERT = registerSoundEvents("sound_ru_unit_alert");

    // Bullet Impact Sounds
    public static final RegistryObject<SoundEvent> SOUND_BULLET_IMPACT = registerSoundEvents("sound_bullet_impact");
    public static final RegistryObject<SoundEvent> SND_BOMB_SIREN = registerSoundEvents("snd_bomb_siren");

    public static final RegistryObject<SoundEvent> RADIO_US_CONTACT = registerSoundEvents("radio_us_contact");
    public static final RegistryObject<SoundEvent> RADIO_RU_CONTACT = registerSoundEvents("radio_ru_contact");
    public static final RegistryObject<SoundEvent> RADIO_US_SUPPORT = registerSoundEvents("radio_us_support");
    public static final RegistryObject<SoundEvent> RADIO_RU_SUPPORT = registerSoundEvents("radio_ru_support");
    public static final RegistryObject<SoundEvent> RADIO_US_FLANK = registerSoundEvents("radio_us_flank");
    public static final RegistryObject<SoundEvent> RADIO_RU_FLANK = registerSoundEvents("radio_ru_flank");
    public static final RegistryObject<SoundEvent> RADIO_US_HOLD = registerSoundEvents("radio_us_hold");
    public static final RegistryObject<SoundEvent> RADIO_RU_HOLD = registerSoundEvents("radio_ru_hold");
    public static final RegistryObject<SoundEvent> RADIO_US_ADVANCE = registerSoundEvents("radio_us_advance");
    public static final RegistryObject<SoundEvent> RADIO_RU_ADVANCE = registerSoundEvents("radio_ru_advance");
    public static final RegistryObject<SoundEvent> RADIO_US_OBJECTIVE = registerSoundEvents("radio_us_objective");
    public static final RegistryObject<SoundEvent> RADIO_RU_OBJECTIVE = registerSoundEvents("radio_ru_objective");
    public static final RegistryObject<SoundEvent> RADIO_US_SNIPER = registerSoundEvents("radio_us_sniper");
    public static final RegistryObject<SoundEvent> RADIO_RU_SNIPER = registerSoundEvents("radio_ru_sniper");
    public static final RegistryObject<SoundEvent> RADIO_US_WOUNDED = registerSoundEvents("radio_us_wounded");
    public static final RegistryObject<SoundEvent> RADIO_RU_WOUNDED = registerSoundEvents("radio_ru_wounded");

    private static RegistryObject<SoundEvent> registerSoundEvents(String name) {
        return SOUND_EVENTS.register(name, () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(SimpleEnemyMod.MODID, name)));

    }

    public static void register(IEventBus eventBus) {
        SOUND_EVENTS.register(eventBus);
    }

}
