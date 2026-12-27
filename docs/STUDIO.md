# Vyu Studio

Long-press empty space on Home, tap **Customize**, then **Studio**. Tapping a print updates the live home screen. Use **Preview** to hide the controls, then tap the screen or go back to continue editing. **Done** saves the changes. **Cancel** restores the original look.

**Wallpaper only** keeps the current icon design and glass opacity. A Studio design can stay paired with a different wallpaper, even a private photo. Changing the tint slider switches to a custom tint. Select the original Studio card again to restore its exact icon colors and outline. Label size, icon placement, accessibility and privacy settings stay with the user.

## Four drawings

| Print | Composition | Icon treatment |
| --- | --- | --- |
| Himal | Broken edges of a high ridge, blue ink, birds and a low apricot sun | Navy on ice blue, 28% corner radius |
| Koi | Two fish circling on warm paper, scales cut into each body, fine ripples | Cream on charcoal circles with dark Home labels |
| Apex | Six parallel racing stripes, a checkered strip and track markings | Orange on graphite with tight 17% corners |
| Echo | A saddle-shaped ring described by 172 overlapping ribs | Deep plum on lilac, 38% corners |

The four new prints are original vector drawings expressed in [studio.mjs](../tools/studio.mjs). A deterministic seed places texture and small details. The Android project carries the finished 1080 × 2400 WebP files. It needs no new permission, network access, live wallpaper service or runtime drawing library. The Android build never runs the artwork tool. To regenerate the prints separately, install Node, librsvg's `rsvg-convert` and FFmpeg with libwebp, then run the following from the project root.

```sh
node tools/studio.mjs app/src/main/res/drawable-nodpi
```

## Design references

- [Android theme design](https://developer.android.com/design/ui/mobile/guides/styles/themes) describes the role of color and shape. Vyu uses separate colors for the symbol, tile and control surface. [Niagara’s palette system](https://help.niagaralauncher.app/article/133-color-system) inspired the connection between wallpaper, search and picker controls.
- [Apple’s icon guidance](https://developer.apple.com/design/human-interface-guidelines/app-icons) emphasizes recognition across appearances. These finishes use the installed app’s monochrome artwork where possible and preserve tonal detail in legacy icons.
- [Android accessibility](https://developer.android.com/design/ui/mobile/guides/foundations/accessibility) recommends 4.5 to 1 for normal text. The tests check the four icon color pairs, sample the upper caption rows and compare preview colors with the prepared wallpaper. Lower captions use a backing where the artwork crosses the grid. Koi also adjusts Android’s own system bar appearance. These checks cover the specified sample regions, not every app or screen.
- [Niagara’s wallpaper collection](https://help.niagaralauncher.app/article/145-wallpapers) prioritizes legibility. Vyu keeps the upper grid quiet and places the main drawing below the first three rows on a tall phone. The contrast and scale in [MoMA’s poster collection](https://www.moma.org/collection/works/6239) informed the decision to try flat, print-like shapes.

## Storage and display

The original ten presets and saved wallpaper keys remain available. Layouts using Studio icon colors store an independent icon set key in layout version 6. Other layouts still use version 5. Versions 1–5 remain readable. Older Vyu builds cannot read version 6, so avoid downgrading over a saved Studio layout. The existing one-at-a-time renderer, small blur buffers and capped preview memory stay in place. The thumbnail cache now holds at most 14 small images, around 3.74 MiB of raw pixels. The four additional slots account for about 1.07 MiB.

The physical Galaxy M32 still needs checks of scrolling, theme changes, sunlight contrast, the camera cutout, vendor icons, gesture and three-button navigation, and a reboot with a Studio theme saved.
