# Mixtape illustration guide

Use this guide for startup, Home, shelves, Audio Output, device pictures and prompts. Small status and control glyphs can use simple geometry. Never enlarge a glyph or draw a placeholder with Canvas primitives to fill an illustration slot.

1. Open the [microphone](../assets/ui/microphone.png), [shelf artwork](../assets/ui/skate.png) and [blank cassette](../assets/ui/cassette.png). Pick the closest style references and attach the actual images when generating art. Reuse a matching original when possible.
2. For a specific device, also use a verified photo or drawing for its shape. Preserve its proportions, controls and identifying details. If the reference is missing, obtain it before depicting that model. Keep personal references private.
3. Start a new set with one representative subject. Show it beside an original at the size it will appear on screen. Wait for the user's approval of that sample before making the rest. Keep rejected drafts out of the app, reference set and test fixtures.

## Copy this prompt

Replace the brackets and identify which attachments show the style and which show the subject.

> Draw **[subject]** with **[distinctive detail]** as a single original graphic for a pocket music player. Give it the energy of a late-1980s screen-printed skateboard deck. Make the silhouette instantly readable, with one strong diagonal, sharp corners and confident curves. Give it a little attitude while keeping it friendly for a young listener.
>
> Ink a heavy, slightly irregular black outer contour. Use tapered interior strokes, a few solid black shadow shapes and short clusters of fine parallel hatching where forms turn away from the light. Leave broad, clean areas of flat color. Use warm cream highlights, electric blue, bright yellow and one small hit of red. Add at most two little lightning sparks if they help show motion.
>
> Center the entire subject in a square, leaving about 8% transparent space on each side. Keep every tip and spark inside the frame. Make the main shape easy to recognize at 96 pixels. Export a single 1024 × 1024 transparent PNG. Leave out lettering, names, logos, signatures, scenery, sticker borders, gradients, airbrushing and 3D effects.

## Ideas to try

| Subject | Distinctive detail |
| --- | --- |
| A cobalt cassette tilted forward | A loop of loose tape curling into a lightning bolt |
| A fox in profile | Oversized blue headphones tucked behind one pointed ear |
| A rocket climbing diagonally | A yellow flame shaped like a musical note |

## Check it on the player

1. Preview the transparent artwork against yellow `#FFCF32`, coral `#FF7059`, indigo `#353486` and turquoise `#64D4C7`. Check for a white halo, clipped edges or a background baked into the image.
2. Check it inside a 320 × 240 box and at 96 px. If the shape disappears at the smaller size, simplify the inside lines and enlarge the main feature.
3. For a custom startup only, save the PNG as `local/startup.png` and rebuild with `./build.sh`. The build makes both sizes. The player draws the profile name separately.

The [default cassette](../assets/ui/cassette.png) is a transparent 4∶3 template. Keep the original label blank in the repository. Save a personalized copy under `local/`. To return to the default cassette, move the custom file out of that directory and rebuild.

## Review shared artwork

1. Run `./tests/run.sh` and `python3 -B simulator/test.py` with JDK 17. After a pass, open [the matching comparison](../simulator/illustrations.png). On a visual mismatch, compare it with `illustrations.png` in the retained capture directory printed by the test. Also capture the affected screen with fictional data if it falls outside the Home and output comparison.
2. Have a second reviewer compare the rendered result with the originals and any subject reference. Check silhouette, proportions, ink weight, hatching, color, clipping and recognition at the smallest displayed size. Stop on a mismatch. Existing geometric output pictures in the snapshot record an unresolved issue and must never serve as style references.
3. After visual review, update only the changed public PNG entries in `tests/illustrations.sha256` using `shasum -a 256 assets/ui/<filename>.png`. For an intentional rendering change, copy the reviewed comparison to `simulator/illustrations.png`. Inspect the diff, rerun both checks and include the public comparison in the PR. Never refresh expected results just to make a test pass.
