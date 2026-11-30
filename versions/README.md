# Other Minecraft versions (work in progress)

The main build in the repository root targets Minecraft **1.21.11**. These folders hold builds of the same code
for other Minecraft versions; each one adds a small version-specific layer from `src/compat/<compat>`.

| Folder | Minecraft | Java | Status |
| --- | --- | --- | --- |
| `1.21.9` | 1.21.9 / 1.21.10 | 21 | Working. Fabric API for 1.21.9 has no world render events, so a small mixin hooks the world pass (`src/compat/mc1_21_9`) |
| `26.2` | 26.2 | 25 | Working. Minecraft 26.x ships unobfuscated and renamed much of its drawing code (`GuiGraphicsExtractor`, `SubmitNodeCollector`, Fabric's `LevelRenderEvents`); `src/compat/mc26_2` holds those calls and replaces a few whole files (see below) |
| `26.3` | 26.3 | 25 | Not compiling yet: API differences still to be ported |

Each version also has a few small mixins in `src/compat/<compat>/java/com/artlyrics/compat/mixin` (listed in
`src/compat/<compat>/resources/artlyrics.mixins.json`): the armor looks and "clear view" (lower fire, smaller shield
and totem). Their targets are written out in full for that version's Minecraft.

A file in `src/compat/<compat>/java` with the same path as one in `src/main/java` replaces it in that build. 26.2 uses
this for the GUI classes (`GuiCanvas`, `ArtlyricsScreen`, `SongCardHud`, `CoverTextures`) and `SkyArtRenderer`.

Build one with `./gradlew -p versions/<folder> build` (jar in `versions/<folder>/build/libs`).
`./gradlew -p versions/1.21.9 runClientGameTest` runs the screenshot test on that version, and
`./gradlew -p versions/1.21.9 prodRunClient -Pworld=<save folder>` starts the finished jar like a normal Fabric install.
