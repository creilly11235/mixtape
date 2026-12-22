# Mixtape illustration guide

Use this prompt to make a startup image that feels at home beside the [blank cassette](../assets/ui/cassette.png), [microphone](../assets/ui/microphone.png) and [shelf icons](../assets/ui/skate.png). If your image tool accepts references, attach one of those files. Replace the brackets with one subject and one distinctive detail.

## Copy this prompt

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
3. Save the PNG as `local/startup.png` and rebuild with `./build.sh`. The build makes both sizes. The player draws the profile name separately.

The [default cassette](../assets/ui/cassette.png) is a transparent 4∶3 template. Keep the original label blank in the repository. Save a personalized copy under `local/`. To return to the default cassette, move the custom file out of that directory and rebuild.
