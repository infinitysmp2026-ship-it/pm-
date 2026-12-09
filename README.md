# Pixy Mutant Player (Fabric, Minecraft Java 1.21.11)

Source project for a mod that turns you into a giant mutant while keeping **your own skin** (any skin, no hardcoding).

> **Status: source complete, NOT yet compiled or tested in-game.** It was written without network access, so Gradle,
> Minecraft and Fabric could not be downloaded and no `.jar` was built. Expect a short build-and-fix round (see below).

## Build
1. Install JDK 21.
2. Open https://fabricmc.net/develop , pick **1.21.11**, and copy the exact `yarn_mappings`, `loader_version`,
   `fabric_version` and `loom_version` into `gradle.properties` (the values in the file are best guesses).
3. Create the wrapper once: `gradle wrapper` (use the Gradle version the template generator lists), then `./gradlew build`.
4. Take `build/libs/pixy-mutant-player-1.0.0.jar` (not `-sources`) into `.minecraft/mods/` together with Fabric API.

If compile errors appear they will most likely be Yarn renames in 1.21.9–1.21.11 (e.g. `getEntityWorld`, `getPos`,
`KeyBinding.Category`, `Camera.setRotation`, render-state field names). Send me the error list and I will fix them.

## Controls (rebindable under Options > Controls > Pixy Mutant Player)
G transform/revert - R super jump - V ground smash (sneak = double-fist smash) - F shockwave punch - X grab/throw - C roar.
Left-clicking a mob as a mutant plays heavy left/right punches. A small HUD (bottom left) shows state and cooldowns.

## How it works
* **Size/physics/camera**: the vanilla `SCALE` attribute is changed smoothly during the transformation, so the hitbox,
  eye height, third-person camera and model all grow together. Extra temporary attributes add reach, step height and
  punch strength. The transformation waits (and aborts after 3s) if there is no room, so you cannot get stuck in blocks.
* **Model**: a mixin on `BipedEntityModel` re-proportions the *vanilla player model parts* (wide torso, large arms,
  thick legs, bigger head, hunched posture). UVs, skin and overlay layers are untouched, so every skin works, and armor
  follows automatically. Animations are a custom keyframe system with weighted blending (no external library).
* **State machine** (server authoritative): NORMAL, TRANSFORMING, MUTATED, ATTACKING, GRABBING, THROWING, REVERTING.
  Abilities are rejected unless MUTATED; death, respawn, disconnect and shutdown reset everything and release grabbed targets.
* **Safe by design**: ground-smash pillars are temporary BlockDisplay entities and cracks use the vanilla break overlay;
  **no block is ever changed**. Leftover pillars (after a crash) are removed on chunk load.
* **State is not saved to disk**: after reloading a world you are back to normal (the safe option you allowed).

## Config: `config/pixy_mutant_player.json`
Scale, jump strength, punch damage, ranges, knockback, smash radius, pillar duration, grab duration/range, roar range,
all cooldowns (ticks), per-ability enable flags, particle quality, sound volume, camera shake.

## Known limitations / honest notes
* The vanilla player model has no knees or jaw: "bend knees" is done by leaning, tilting legs and lowering the hips, and
  the roar is a head-back/chest-out pose without an opening mouth.
* **First-person hands are still vanilla-sized** (hooking that renderer is too version-fragile to do blind).
* **Sounds** map to vanilla Mojang sound events via `sounds.json` (licensed, but not custom). To use your own, add
  `.ogg` files under `assets/pixy_mutant_player/sounds/` and point `sounds.json` entries at them.
* Pillars are spawned through the `/summon` and `/data` command machinery for cross-version stability.
* Not tested: multiplayer, other mods that replace the player renderer, slim vs wide arm fit.
