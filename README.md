# Aetherstaff

An overpowered magic staff for **Minecraft 1.21.1** on **Fabric**. Hold right-click to charge,
release to cast. Three tiers, a big particle blast, and a full-charge cutscene made of impact
frames, speed lines and a title card.

Built and tested against Fabric Loader 0.16.x, Fabric API 0.116.19+1.21.1, Yarn 1.21.1+build.3, Java 21.

## What it does

| Tier | Charge | Damage | Radius | Notes |
| --- | --- | --- | --- | --- |
| Aether Spark | under 40% | 14 | 3 blocks | Cheap beam, flash impact, 1.5 s cooldown |
| Aether Lance | 40 - 84% | 26 | 5 blocks | Lights targets with levitation, short cutscene |
| Celestial Cataclysm | 85% and up | 55 at the core, ~25 at the edge | 11 blocks | Four shockwave rings, burn, weakness, slowness, caster heal + absorption + resistance + slow falling, 8 s cooldown, 3.2 s cutscene |

Details:

- Charge time to full is 60 ticks (three seconds). The action bar shows the percentage while you hold.
- Damage falls off with distance: `1.0 - 0.55 * (distance / radius)`, floored at 0.45.
- The staff never breaks terrain. It only touches living entities.
- One point of durability per cast, 2048 total. Mending and Unbreaking work as usual, and two
  staffs can be combined in an anvil.
- The cutscene packet is sent to every player within 64 blocks of the impact. For the Cataclysm
  it goes out four ticks before the blast so the impact frames land on the same tick as the damage.

## An important note about the jar

This repository is the complete source project. A jar is compiled JVM bytecode, so it has to be
built once; there is no prebuilt `aetherstaff-1.0.0.jar` checked in. Two ways to get one:

### Option A - GitHub Actions, no Java install

1. Push this folder to a GitHub repository.
2. The included workflow (`.github/workflows/build.yml`) runs on every push to `main`.
3. Open the **Actions** tab, wait for the run to finish, download the `aetherstaff-jar` artifact
   and unzip it. You get `aetherstaff-1.0.0.jar`.

### Option B - build it locally

You need JDK 21 and Gradle 8.10 (Loom 1.7 needs Gradle 8.8 or newer).

```
gradle wrapper          # only once, creates gradlew
./gradlew build         # Windows: gradlew.bat build
```

The jar is written to `build/libs/aetherstaff-1.0.0.jar`. The first build downloads Minecraft,
the libraries and the mappings, so it takes a few minutes and a few hundred megabytes of cache.
In IntelliJ IDEA you can just open the folder, let Gradle finish importing, and run the `build`
task.

## Installing

1. Install Fabric Loader 0.16 or newer for Minecraft 1.21.1.
2. Drop `fabric-api-0.116.19+1.21.1.jar` and `aetherstaff-1.0.0.jar` into `.minecraft/mods/`.
3. Start the game. Singleplayer is fine; nothing here needs a remote server.

Get the staff:

```
/give @s aetherstaff:aetherstaff
```

Or craft it: nether star (top right), blaze rod (centre), end crystal (bottom left) in any
3x3 grid.

## Performance notes

This was written with low-end machines in mind.

- No mixins, no shaders, no custom particle types, no post-processing.
- The only textures are `item/aetherstaff.png` (16x16) and the 128x128 mod icon.
- Everything visual in the world is vanilla `ParticleTypes`, so the client's Particles setting
  (Minimal / Decreased / All) thins the blast out for free.
- Particles are spawned server-side with the normal `spawnParticles` overloads, which only send
  to players within about 32 blocks of where the particle appears.
- The cutscene is a HUD overlay drawn with axis-aligned fills and the vanilla font. It costs
  a few hundred rectangle draws per frame, and it allocates nothing per frame.
- The server side of the effects is one `END_SERVER_TICK` hook over a list that is empty unless a
  cast is in flight.
- Camera handling changes the player's yaw and pitch for the first few ticks, then leaves them
  where they are. FOV is borrowed from the client option and restored afterwards, including on
  disconnect or world change.

If you use Sodium, Iris or a shader pack: they do not conflict, because the mod does not touch
the renderer or register any render layer.

## Project layout

```
aetherstaff/
  build.gradle, settings.gradle, gradle.properties
  .github/workflows/build.yml
  README.md, LICENSE, .gitignore
  src/main/
    java/dev/aetherstaff/
      AetherstaffMod.java              registry entrypoints, payload type, tick hook
      item/AetherstaffItem.java        charging and the three casts
      network/CutsceneS2CPayload.java  single S2C packet: tier, impact position, duration
      server/ServerScheduler.java      delayed tasks, ticked once per server tick
      client/AetherstaffClient.java    client entrypoint, event wiring
      client/CutsceneManager.java      camera, FOV, HUD state, timeline
      client/CutsceneOverlay.java      the actual frames: fills, rings, lines, text
    resources/
      fabric.mod.json
      assets/aetherstaff/
        lang/en_us.json
        models/item/aetherstaff.json
        textures/item/aetherstaff.png
        icon.png
      data/aetherstaff/recipe/aetherstaff.json
```

## Tuning

The numbers live at the top of `AetherstaffItem.java`:

```java
public static final int CHARGE_TICKS = 60;
private static final float[] RADIUS = { 3.0F, 5.0F, 11.0F };
private static final float[] DAMAGE = { 14.0F, 26.0F, 55.0F };
private static final int[] COOLDOWN = { 30, 70, 160 };
```

Cutscene timing is in `CutsceneManager.java` and the drawing is in `CutsceneOverlay.java`. All of
the timings there are milliseconds from the start of the cutscene, so the numbers in the shot list
in the README of the website match one-to-one.

## Licence

MIT. See LICENSE.
