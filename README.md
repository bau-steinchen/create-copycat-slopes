# Create: Copycat Slopes

Minecraft 1.21.1 (NeoForge) addon for **Create 6** and **Create: Copycats+**.

The **Track Bed Planner** (Gleisbett-Planer) builds a smooth track bed under a sloped Create track out of
copycat layers (1/8 block steps), and turns it into a normal Create schematic that is already placed at the
right spot. The Schematicannon or creative "Print" builds it directly.

## Usage

* Right-click a track slope (curve or 45° ramp) with the planner: the menu opens.
* Sneak + right-click a track block with several curves: switch between them.
* Sneak + right-click the air: remove the preview.

The menu has a rotatable 3D preview (left drag rotates, right drag pans, wheel zooms, double-click resets),
the settings (bed width 1–9, offset, bed depth, clearance, parallel tracks with spacing 3–16, count and side,
"fill subgrade" with depth 1–32 and its own material slot) and a material mix with 6 ghost slots.
Click a slot with a block from the inventory, shift-click a block in the inventory or drag one in from JEI.
Right-click clears a slot. Percentages are applied exactly and the materials are scattered randomly over the bed
with a stored seed ("Reroll" picks a new one), so the cannon builds exactly what the preview shows. No material at all means empty copycats.

"Create schematic" writes `schematics/uploaded/<player>/<name>.nbt` on the server (plus a copy in the client's
`schematics/` folder) and gives a deployed schematic item anchored at the bed's lower corner.

The schematic never contains air, so blocks already standing in the way (for example dirt a roller paved
under the slope) would stay. The preview marks them: red inside a bed cell, purple between bed and rails.
"Remove N obstacles" in the top left corner of the preview breaks them before building. Tracks, blocks with
contents and protected blocks are left alone; in survival the drops go to the player's inventory.

## Roller guard

Create's mechanical roller on a train paves in full blocks and slabs, so it would tear down the copycat layers
of a track bed. This mod keeps rollers away from them (server config `rollerGuard`, default `BOTH`):

* `SLOPES`: a roller in "Tunnel Pave" mode is switched off completely (no breaking, no paving) while it runs
  over sloped track. Flat track and flat curves are rolled as usual. Rollers in "Straight Fill" or "Wide Fill"
  keep working on slopes: they never replace solid blocks, and addons such as
  [Create Copycats Roller](https://modrinth.com/project/kYMo8tnL) pave copycat layers in those modes.
* `COPYCATS`: a roller never breaks a copycat block (Create's or Copycats+), on any track.
* `BOTH`: both of the above. `OFF`: rollers work as in Create.

## Building

```
./gradlew build          # jar in build/libs
./gradlew test           # geometry unit tests
./gradlew runClient
./gradlew runGameTestServer   # in-game tests; needs eula.txt accepted in runs/gameTestServer
```

Dependencies: Create 6.0.8+, Copycats+ 3.x (required), JEI (optional).

## Releases

Versioning, changelog and CurseForge upload are automated, see [RELEASING.md](RELEASING.md).
