package net.nekoyuni.SimpleEnemyMod.sound;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

public final class SndBombSirenSoundInstance extends AbstractTickableSoundInstance {
    private final ResourceLocation dimension;

    public SndBombSirenSoundInstance(SoundEvent sound, ResourceLocation dimension, Vec3 position) {
        super(sound, SoundSource.AMBIENT, RandomSource.create());
        this.dimension = dimension;
        this.volume = 0.65F;
        this.pitch = 1.0F;
        this.x = position.x;
        this.y = position.y;
        this.z = position.z;
        this.looping = true;
        this.delay = 0;
        this.attenuation = Attenuation.LINEAR;
        this.relative = false;
    }

    public void stopSiren() {
        stop();
    }

    @Override
    public void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || !minecraft.level.dimension().location().equals(dimension)) {
            stop();
        }
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }

    @Override
    public boolean canPlaySound() {
        return !isStopped();
    }
}
