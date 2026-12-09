package com.pixy.mutant;

/** Order matters: index == key binding index == network id == cooldown slot. */
public enum Ability {
    TRANSFORM, SUPER_JUMP, GROUND_SMASH, SHOCKWAVE, GRAB_THROW, ROAR;

    public static Ability byIndex(int i) {
        Ability[] v = values();
        return i >= 0 && i < v.length ? v[i] : null;
    }

    public boolean enabled(MutantConfig c) {
        return switch (this) {
            case TRANSFORM -> true;
            case SUPER_JUMP -> c.enableSuperJump;
            case GROUND_SMASH -> c.enableGroundSmash;
            case SHOCKWAVE -> c.enableShockwave;
            case GRAB_THROW -> c.enableGrab;
            case ROAR -> c.enableRoar;
        };
    }

    public int cooldown(MutantConfig c) {
        return switch (this) {
            case TRANSFORM -> 0;
            case SUPER_JUMP -> c.cooldownSuperJump;
            case GROUND_SMASH -> c.cooldownGroundSmash;
            case SHOCKWAVE -> c.cooldownShockwave;
            case GRAB_THROW -> c.cooldownGrab;
            case ROAR -> c.cooldownRoar;
        };
    }
}
