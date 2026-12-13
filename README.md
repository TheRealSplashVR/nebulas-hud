# Nebulas Minecraft HUD (Minecraft 26.3, Fabric, client-side)

Animated nebula-colored HUD: coords, facing, FPS, ping, session timer.
Keys: H = toggle, J = reset timer (rebindable in Controls).

## Get the finished jar (no installs needed)
1. Make a free account at github.com, click New repository, name it nebulas-hud.
2. Upload ALL files from this zip (unzipped) to the repo, including the hidden .github folder.
   Easiest: on your PC use "Add file > Upload files" and drag in the whole unzipped folder contents.
3. Open the Actions tab > "Build mod" > Run workflow.
4. When it turns green, click the run, scroll to Artifacts, download "nebulas-minecraft-hud".
5. Unzip that - the .jar inside (not -sources) is your mod.

## Install
Fabric installer (26.3) + Fabric API 26.3 + the jar, all in .minecraft/mods.

## Build locally instead
JDK 25 + `gradle build` (Gradle 9.6).
