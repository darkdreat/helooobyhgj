# Camera CS 0.8.0 — test status

## Checked in source
- Workflow is located at repository-root `.github/workflows/android.yml`.
- Workflow paths point to root `app/build/outputs/...`.
- User-selected UI options are represented in Compose code: red skeleton, red damage vignette, tactical reticle, minimal HUD, headshot, hit marker, low-HP warning and round/feed labels.
- Original FBX, textures, GLB and two MP3 assets remain in the project archive.

## Not tested / not verified
- Kotlin compilation and Gradle dependency resolution.
- Debug APK build, apksigner verification and release signing.
- App installation or runtime on any Android phone.
- Pose overlay alignment, skeleton quality, occlusion/wall blocking or hitbox accuracy.
- LAN host/join, simultaneous play, damage replication, disconnect/reconnect or team modes.
- Filament rendering, animation timing, screen placement or mesh visibility.

No item in the second list should be treated as tested. The project remains a prototype.
