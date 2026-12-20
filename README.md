# Camera CS 0.8.0 — Android camera laser-tag prototype

Camera CS is intended as a harmless, camera-based virtual laser-tag game for consenting players in a clear play area. Each phone processes its own camera frames locally. No camera frames are sent to the other phone.

## This update
- Red pose-skeleton overlay: detected pose landmarks are connected on the camera preview.
- Red damage vignette when local HP decreases.
- Tactical four-part center reticle; it briefly turns green on a registered hit.
- Minimal HUD with round label, timer, health, score and ammo.
- Headshot notification, hit marker text, low-health warning and a compact hit feed.
- GitHub Actions workflow moved to the correct repository-root location: `.github/workflows/android.yml`.
- Project version: 0.8.1.

## Build with GitHub Actions (otomatik)
1. ZIP'in **içeriğini** deponun köküne yükle (ek bir klasör içine koyma). `.github/workflows/android.yml` görünmeli.
2. `main`/`master` dalına her push'ta workflow otomatik çalışır (ya da **Actions → Run workflow**).
3. Sonuç iki yerde çıkar: **Actions → run → Artifacts → Camera-CS-APK** ve deponun **Releases** sayfası (`v0.8.1-buildN`).
4. Secret gerekmez: secret yoksa sabit bir CI anahtarıyla imzalanır, böylece her yeni APK öncekinin üstüne kurulabilir. Kendi anahtarını istersen `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` secret'larını ekle; workflow onları kullanır.

Workflow JDK 17, Gradle 8.9, Android platform 35 / build-tools 35.0.0 kullanır; APK'yi `apksigner verify` ile doğrular ve SHA-256 üretir.

## Current limitations — not field tested
- This is still a prototype, not a validated competitive multiplayer game.
- ML Kit Pose Detection provides 2D body landmarks. The red skeleton is an overlay of detected landmarks; it does not prove that the full body is visible or unobstructed.
- Current hit-region logic is based on 2D landmark geometry. It is not a reliable wall/occlusion detector. Do not treat a pose skeleton as proof that a target is visible through obstacles.
- Camera crop/orientation alignment between PreviewView and ImageAnalysis needs testing on actual phone models.
- The existing TCP LAN prototype has no robust per-player/team match authority, discovery, reconnect, anti-cheat or complete damage replication. It must not be represented as finished multiplayer.
- Filament loads the GLB, but the weapon's exact screen placement, scale, animation timing and Mag2/bullet mesh visibility require device validation.
- No Android build or physical-device test has been run in this environment.

## Safe play
Use only with consenting friends, in a clear agreed play area, with virtual effects only. Never use a real weapon or aim physical objects at faces. Stop if a player or bystander enters the play area.
