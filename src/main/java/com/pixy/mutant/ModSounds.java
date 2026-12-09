package com.pixy.mutant;

import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;

public final class ModSounds {
    public static SoundEvent TRANSFORM_START, TRANSFORM_COMPLETE, IDLE_BREATH, HEAVY_STEP, SUPER_JUMP, LANDING,
            GROUND_SMASH, SHOCKWAVE_PUNCH, GRAB, THROW, ROAR, REVERSE_TRANSFORM;

    private static SoundEvent reg(String name) {
        Identifier id = PixyMutantPlayer.id(name);
        return Registry.register(Registries.SOUND_EVENT, id, SoundEvent.of(id));
    }

    public static void register() {
        TRANSFORM_START = reg("transform_start");
        TRANSFORM_COMPLETE = reg("transform_complete");
        IDLE_BREATH = reg("idle_breath");
        HEAVY_STEP = reg("heavy_step");
        SUPER_JUMP = reg("super_jump");
        LANDING = reg("landing");
        GROUND_SMASH = reg("ground_smash");
        SHOCKWAVE_PUNCH = reg("shockwave_punch");
        GRAB = reg("grab");
        THROW = reg("throw");
        ROAR = reg("roar");
        REVERSE_TRANSFORM = reg("reverse_transform");
    }
}
