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
"fill subgrade" with depth 1–32 and its own material slot, "half layers") and a material mix with 5 ghost slots.
"Half layers" uses Copycats+ half layers on slopes: each block gets two heights, so straight slopes along X or Z
come out twice as smooth; each half takes its own material from the mix.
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

## Replacing curves bit by bit

With [Steam 'n' Rails](https://github.com/Porters-of-Railways/Railway-1.21.1) installed, its roller mode "Replace Tracks"
converts curves and slopes only below the roller, instead of the whole curve at once. Build a line from phantom tracks,
put the new track into the filter of a roller on a train and a stock of it into a chest on the same carriage, and drive:
the track appears under the train.

* Each block of curve costs one track, the same total as building the curve.
* If the tracks run out, the train keeps going and the rest of the curve stays as it is. A second run fills the gaps.
* A started curve can only be finished with the same track. Breaking it gives back both kinds.
* Old and new track need the same gauge, otherwise Steam 'n' Rails converts the whole curve as before.
* The replaced tracks go into the storage of the same carriage, one for one, also for straight track and for curves that
  Steam 'n' Rails converts as a whole. What does not fit is dropped at the roller, so leave some room.
* Trains keep running: straight track, ramps, diagonals and crossings change under the train without interrupting the
  line, so it neither stops nor loses its destination. Portal tracks and special blocks of Steam 'n' Rails are still
  replaced by Steam 'n' Rails itself.
* Server config: `piecewiseTrackReplace` (default `true`) set to `false` converts whole curves again,
  `returnReplacedTracks` (default `true`) set to `false` makes the old tracks disappear as in plain Steam 'n' Rails,
  `smoothTrackReplace` (default `true`) set to `false` lets Steam 'n' Rails replace straight track itself.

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
