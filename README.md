# BS Assist — free on-device aim / dodge overlay

Android app, no PC, no root, no APK from a stranger. Built from source.

## What it does
- MediaProjection captures the screen, scans for red enemy blips
- AccessibilityService injects real touch gestures (swipe the aim stick, dodge the move stick)
- Floating panel with Auto aim / Auto dodge / Auto fire / FOV

## Build it free in the cloud (GitHub Actions)
1. Create a public GitHub repo, upload everything in this folder
2. Actions tab → the `build-apk` workflow runs on push
3. Wait for the green check → click the run → Artifacts → download `bs-assist-debug`
4. Unzip, copy `app-debug.apk` to the tablet
5. On the tablet: Settings → Apps → Special access → Install unknown apps → allow browser → install

## Run on the tablet
1. Open BS Assist → tap "1 · Allow display over other apps" → enable
2. Tap "2 · Enable accessibility service" → find "BS Assist" → enable
3. Tap "3 · Start assist" → Accept the screen capture prompt
4. Open Brawl Stars → floating panel appears → tick Aim / Dodge / Fire

## Tuning
Layout constants in `CaptureService.java` are normalised 0..1 over the landscape frame.
Adjust MOVE_X/MOVE_Y, ATK_X/ATK_Y if your tablet aspect differs.
`DODGE_RADIUS` and the FOV slider control how eagerly it reacts.
