# Vyu Launcher · Phase 1 master prompt

Act as the lead Android launcher engineer, interaction designer and performance tester for **Vyu** (pronounced “view”). Work in the existing `view/` project directory. Build a working, installable Android home app for the Samsung Galaxy M32 4G, model SM-M325F/DS. Start with a short plan, then implement, run, inspect and refine it. Deliver the source, a test APK and evidence of what works. A design proposal alone is incomplete.

## 1. The experience to aim for

Use the **iOS 26 Liquid Glass Home Screen** as the visual and interaction reference. Match its proportions, typography hierarchy, icon spacing, dock, folder transitions, search gesture and touch feedback as closely as Android permits. The first impression should be a personal home screen with the owner's real apps, a luminous wallpaper, legible labels and a floating dock. The second impression should be how quickly everything responds.

Keep Vyu ad-free and offline. No account, analytics, subscriptions, sponsored apps, feeds, rating requests, promotional onboarding or artificial splash delay. Preserve Samsung's original launcher and system settings. Do not root, flash firmware or change the lock screen. The user must be able to try Vyu and leave it easily.

**Resolve tradeoffs in this order** — reliable access to apps, immediate touch response, readable text, faithful motion, then richer glass. Simplify an effect before sacrificing a frame or delaying a tap.

## 2. Start here

1. Inspect the working directory, existing changes, local project instructions, available JDK, Android SDK, Gradle, emulator and connected devices. Preserve unrelated work. If already in `view/`, work there directly. Avoid a nested `view/view` project.
2. Use the reference links at the end. If the owner supplies screenshots or recordings, identify their iOS version, display size and icon mode. Pick one consistent reference set. Compare layout in fractions of usable screen width and height. Measure motion from recordings when available. Treat the dimensions and timings below as starting values, never as measured Apple specifications.
3. Start a native Kotlin and Jetpack Compose project if one doesn't exist. Use a Gradle wrapper and mutually compatible stable tools. Record versions. The proposed application ID is `dev.vyu.launcher`. Use minSdk 30 for the first build and a current stable compile and target SDK. Check the actual phone's Android version when possible. Do not assume Android 13 is installed.
4. **First runnable milestone** — install on an emulator, open in preview, load genuine launchable apps, tap one, return Home and open another. Get this working before writing the glass shader. Then add the visual system, navigation, editing, persistence and performance tests. Keep the build runnable after each milestone.
5. Test on an emulator by default. Ask before installing on a personal phone or changing its default Home app. If hardware is unavailable, continue the build and emulator tests. Report what remains unverified.

## 3. Build the real Home experience

### Try it, choose it, leave it

- Provide a normal launch entry for preview and a proper Android Home entry with MAIN, HOME and DEFAULT. Preview must run the same working home UI. Allow Back to leave preview. Handle a repeated Home intent without duplicating the activity.
- Offer “Set as Home” in Vyu settings using the system Home role request when available. Handle a decline without nagging. Include “Change default Home app” to open the system chooser or Home settings. Explain how to restore One UI Home. Never silently change defaults.
- Keep real status indicators and system navigation. Respect the M32's camera cutout, system insets, gesture edges, keyboard and three-button navigation. Never draw a fake status bar, camera cutout, home line, battery reading or clock.

### Home, dock and library

- Query launchable activities for the personal profile using supported Android APIs. Use narrowly scoped package visibility for MAIN plus LAUNCHER. Key items by component and profile. Exclude Vyu's recursive launch entry, nonlaunchable placeholders and duplicates. Cache icons off the main thread. React to app installs, updates, removals, locale changes and temporary unavailability.
- Populate the first page with real apps. Prefer installed Phone, Messages, browser and Camera handlers for the four dock slots. Fall back to other usable apps if necessary. Never display a fake icon or open the wrong app. Keep dock items out of the initial page grid. The App Library always includes all launchable apps, including dock items.
- Swipe horizontally between pages. Keep the dock anchored across Home pages. Show a small “Search” capsule above it that changes into page dots during paging and returns after settling. On the last swipe, reveal App Library, moving the dock out with the Home surface.
- Give App Library a search field and grouped tiles based on reliable Android categories with an “Other” fallback. Tapping search reveals the complete alphabetical list. Provide “Add to Home” and handle a full page by finding a free slot or creating a page.
- Tap any icon to launch immediately. Use actual icon bounds and public Android launch options where supported. Respect system animations when Samsung controls the transition. Handle a missing or disabled app with a brief message and a refreshed list. Never fake another app's opening screen or hold a launch until an animation ends.

### Touch, folders and editing

- Pull down from free space in the grid or tap Search. Let the wallpaper soften, the grid recede and the search field follow the finger. Search local app names as the user types, prioritizing exact matches, then prefixes, then substrings. Use locale-aware matching, a clear button and a useful empty state. Keep the field and first results above the keyboard.
- Long-press an icon for a compact menu with “Edit Home Screen”, “Remove from Home Screen” and “App info” where applicable. Removing a shortcut must never uninstall the app. Long-press empty space to enter edit mode. Include “Customize” and “Done”. Give icons a small staggered wiggle only while editing.
- Drag to reorder, move across page edges or swap a dock item. Hover over another icon to preview folder creation. A short pass should reorder, a deliberate hold should form a folder. Provide a clear drop target, cancellation and undo. Never lose a displaced item.
- A folder tile shows a miniature preview of its actual icons. Opening it grows the tile into a rounded panel with a 3 × 3 grid, overflow pages and an editable name. The surrounding page dims and softens. Tap outside or use Back to reverse the animation into its exact source. Allow dragging items out and dissolve empty folders.
- Back dismisses the keyboard first, then closes the innermost surface. Home returns from search, folders, settings or edit mode to a usable Home page. A second Home action on a resting page returns to page one. Avoid intercepting system navigation.
- Save placements, folders, dock, theme and wallpaper choice locally. Commit complete edits atomically. Restore after process death and reboot. Keep intentionally removed shortcuts off Home when refreshing apps. Newly installed apps should always appear in the library.

## 4. Match the visual details

Make one shared set of design tokens for spacing, corners, typography, elevation, glass and motion. Keep these editable in one place. Use real device density and font scaling. The following values are starting points for a compact portrait phone.

| Element | Initial design direction |
| --- | --- |
| Home grid | Four evenly spaced columns, up to six rows if space allows. Start with 16 dp side margins. Center the icons in their cells. Reduce rows before clipping text or the dock. |
| App icons | Start near 60 dp with continuous rounded corners. Use one consistent optical size and mask. Keep at least 48 dp touch targets. Preserve the recognizable foreground of each installed app. |
| Text | Bundle a licensed local font such as Inter with its license. Start at 12 sp medium for labels, 16–17 sp for controls and 30–34 sp bold for large titles. Match baselines and optical weight. Use system fallbacks for missing scripts. |
| Dock | Four unlabeled icons in one floating translucent tray, roughly 84–92 dp high, 12–16 dp from each side, rounded ends and an inset-aware bottom gap. Align dock and grid icon centers. |
| Search and paging | One quiet, centered capsule. Keep the visual compact while providing a larger invisible hit area. No permanent second search bar. |
| Wallpaper | Provide an original, full-bleed layered wallpaper with broad, softly lit curves and quieter areas under labels. Include dark and light variants. Avoid text, logos and busy patterns. |

Use the real app labels, familiar short interface text and Android system language where supported. Put strings in resources. Keep the launcher name **Vyu** in settings. Do not redistribute Apple's SF Pro, SF Symbols, icons, screenshots or wallpapers. Use original artwork, installed app assets through public APIs and appropriately licensed resources.

**Customize** should preview changes directly on Home. Include Default, Dark, Clear and Tinted icon treatments, one tint control, small icons with labels or large icons without labels, wallpaper selection and Reduce Glass. Use monochrome adaptive icons where available. Preserve identifiable artwork for legacy icons instead of turning them into white squares. Let the user cancel and restore the previous look.

Offer an optional built-in clock and date tile that uses actual local time, locale and 12/24-hour preference. It must be removable. Leave general third-party widget hosting for later.

## 5. Make the glass look physical

Build one reusable glass surface for the dock, search capsule, folders, menus and settings controls. The wallpaper must remain aligned through every panel, as if the glass sits over one continuous image.

1. Draw the original wallpaper or a user-selected image inside Vyu. Use the system Photo Picker or document picker. Retain access safely or keep a private, appropriately sized copy. Handle cancellation, revoked access and image rotation. Do not require access to the entire photo library or silently change the system wallpaper.
2. Prepare a reduced-resolution blurred copy when the wallpaper, crop or screen size changes. Sample the matching region behind each panel. Reuse this layer across surfaces. Keep text and icon artwork in a separate sharp layer.
3. Add a translucent light or dark tint, a narrow bright upper rim, a more subtle lower edge and a soft contact shadow. Keep centers relatively clear. Adjust tint and label contrast for very bright or busy wallpaper.
4. On Android 13+ try an AGSL RuntimeShader for gentle refraction concentrated near curved edges. Shift the highlight toward the touch point. Let it relax on release. Limit work to visible panel bounds. No idle shimmer, thick white outlines, neon glow or permanent sensor polling.
5. On older devices, shader failure or Reduce Glass, use the prepared blur, tint and rim alone. Preserve the same geometry, text and gestures. Never depend on cross-window blur support. Avoid full-screen live blur on every frame and a separate blur pass per icon.
6. Compare on white, black, detailed photo and colorful backgrounds. Ensure the foreground stays sharp and readable, edges do not show seams during movement and the wallpaper never jumps when a panel opens.

## 6. Make motion follow touch

Use interruptible springs and gesture velocity. While dragging, update position directly from the finger. Only settle after release. A second gesture must pick up from the current position and velocity. Coordinate scale, position, backdrop and opacity with a shared progress value.

| Action | Initial motion to tune on device |
| --- | --- |
| Touch an icon | Give feedback on the next frame. Compress toward 0.95 scale over about 80 ms. Release with a restrained spring. Never delay launch. |
| Swipe a page | Track the drag 1:1, with gentle resistance at the outer boundary. Settle from release velocity, usually around 200–320 ms. |
| Open or close a folder | Expand from actual tile bounds over roughly 300–360 ms. Interpolate corner shape and miniature icon positions. Reverse in about 240–300 ms. |
| Pull down Search | Tie grid scale, backdrop and field position to drag progress. Settle in about 220–300 ms. Avoid a second jump as the keyboard appears. |
| Long-press and drag | Lift slightly, keep the icon under the finger, move neighboring icons smoothly and give one light haptic on a valid drop when enabled. |
| Change theme | Crossfade prepared surfaces together over about 180–220 ms. Keep icon positions stable. |

Respect disabled system animations and reduced motion. Provide standard touch alternatives to gestures, TalkBack labels and actions, sensible focus order and accessible controls for moving items. Test large text and long app names. Keep controls readable without motion or transparency.

## 7. Protect responsiveness and privacy

- Keep the project small. Separate app discovery and launching, layout storage, screen state, rendering and motion. Use stable item keys, bounded bitmap caches, background decoding and lazy lists. Do not query installed packages, access disk, allocate large bitmaps or recompile shaders while drawing a frame.
- Use Kotlin and Compose for Android behavior and interaction. Consider Rust through the NDK only for a measured CPU bottleneck such as wallpaper preprocessing. Compare it against the Kotlin baseline before adding ongoing build complexity. Avoid per-frame JNI calls. Never attribute performance gains to Rust without measurements.
- Use only necessary public APIs. The core launcher should work without Internet permission, Accessibility Service, overlay permission, notification access, contacts, broad storage access, device administrator privileges or QUERY_ALL_PACKAGES. Inspect the merged manifest, including permissions introduced by dependencies. Do not send the app inventory or wallpaper off device.
- Keep launcher settings consistent with Home. Show only working controls. Defer Control Center over other apps, lock-screen replacement, Dynamic Island overlays, notification mirroring, system Recents, Samsung Settings changes and changes inside other apps. Exclude placeholder switches for these features.
- Build an optimized, profileable test variant. Measure using Android Macrobenchmark FrameTimingMetric or equivalent frame traces. The M32 supports up to 90 Hz. At 90 Hz each display interval is about 11.1 ms, at 60 Hz about 16.7 ms. Use the observed refresh rate. These are frame budgets, not proof of achieved performance.

## 8. Prove Phase 1 works

Keep an acceptance table in the project README with **Pass**, **Fail** or **Untested**, device, Android version and evidence. Fix repeatable failures before handoff. Record any blockers precisely.

| Test | What counts as passing |
| --- | --- |
| Clean start and exit | Preview works without becoming default. Declining the role request is harmless. Selecting Vyu and later restoring the previous Home app both work. |
| Real apps | Launch from Home, dock, folder, library and search. Verify the correct app opens once. Return repeatedly with both navigation modes. No blank page, stuck animation or missed first tap. |
| Editing and recovery | Reorder, create, rename and empty a folder. Swap a full dock slot, cancel a drag and remove a shortcut. Kill and restart the process. No lost apps, duplicate placements or unwanted resets. |
| App changes | Install, update and remove a test app. The library refreshes and stale shortcuts cannot crash Vyu. A temporarily unavailable app retains its saved place. |
| Gesture stress | Interrupt an opening folder, reverse a swipe halfway, tap during settling, open and dismiss search rapidly and alternate Home and Back. No input lock, visual jump or touch passing through a panel. |
| Visual fidelity | Compare Home, dock, folder, Search and Customize side by side with available references at the same usable width. Check alignment, icon masks, label baselines, tint, edge lighting and animation origins. Document the three biggest differences and refine them. |
| Fallbacks | Test API 30 and API 33 or later, reduced glass, animation scale zero, large fonts, cutout and keyboard insets. No inaccessible apps, clipped actions, invisible labels or missing dock. |
| Smoothness | Warm up, then repeat paging, folders and Search at least 20 times each. Record median and 95th percentile frame times, missed deadlines and long stalls for each path. Aim for fewer than 5% missed deadlines and no launcher-caused stalls above 100 ms in these steady-state interactions. Compare glass on and reduced under identical conditions. |
| Stability | Run a 15-minute mixed-use session. Check crashes, application-not-responding events, sustained memory growth and unnecessary idle rendering. Confirm the phone remains usable after backgrounding and returning. |

Unit-test search ranking, grid and folder operations, layout serialization, migrations and undo. Add instrumented tests for critical flows. Use synthetic apps only in test fixtures. Distinguish emulator results from physical-phone results. **Do not claim verified M32 performance without an actual M32 test.**

## 9. Handoff

Provide the following when the implementation is complete.

- A reproducible Android Studio project, Gradle wrapper, exact build and test commands, and a brief architecture overview.
- An installable debug APK for testing, its SHA-256 checksum and the results of build, lint, tests and signature verification. Keep signing secrets out of version control. Do not publish the app.
- Screenshots from the running build of Home, an open folder, Search, App Library and Customize. Include a short real screen recording showing a continuous interaction if possible. Clearly identify the device used. Never substitute mockups for test evidence.
- A short plain-English guide to previewing Vyu, choosing it as Home, restoring One UI Home and uninstalling it. Explain that layouts are local and uninstalling Vyu removes its saved layout.
- A brief list of remaining gaps, Android-controlled transitions and untested cases. If a build or test cannot run, give the exact failure and continue independent work. Never invent artifacts, performance results or visual matches.

## Reference material

Use these as primary references. Apple's design material describes the intended behavior. The proposed Android dimensions, animation timings, feature scope and performance gates above are project choices.

- [Apple — Meet Liquid Glass](https://developer.apple.com/videos/play/wwdc2025/219/) · [Home Screen appearance](https://support.apple.com/guide/iphone/customize-apps-and-widgets-on-the-home-screen-iph385473442/26/ios/26) · [Folders](https://support.apple.com/en-gb/guide/iphone/iph822ece7dd/26/ios/26) · [App Library](https://support.apple.com/en-gb/guide/iphone/iph87abad19a/26/ios/26)
- [Apple font terms](https://developer.apple.com/fonts/) · [Inter typeface](https://rsms.me/inter/)
- [Samsung Galaxy M32 display](https://news.samsung.com/in/samsung-launches-bingemonster-galaxy-m32-with-segment-best-display-in-india)
- [Home role](https://developer.android.com/reference/android/app/role/RoleManager) · [LauncherApps](https://developer.android.com/reference/android/content/pm/LauncherApps) · [Package visibility](https://developer.android.com/training/package-visibility/declaring) · [ActivityOptions](https://developer.android.com/reference/android/app/ActivityOptions)
- [Photo Picker](https://developer.android.com/training/data-storage/shared/photo-picker) · [Adaptive icons](https://developer.android.com/develop/ui/compose/system/icon_design_adaptive) · [RuntimeShader](https://developer.android.com/reference/android/graphics/RuntimeShader) · [Window blur limitations](https://source.android.com/docs/core/display/window-blurs)
- [Compose gestures](https://developer.android.com/develop/ui/compose/animation/advanced) · [Frame metrics](https://developer.android.com/topic/performance/benchmarking/macrobenchmark-metrics) · [Rust for Android](https://doc.rust-lang.org/rustc/platform-support/android.html)
- [Backdrop example implementation](https://github.com/Kyant0/AndroidLiquidGlass) is an optional technical reference. Review its license, compatibility and measured cost before adopting any code.

Begin with the first runnable milestone in Section 2. Continue through the acceptance table and handoff. Keep Vyu useful at every stage.
