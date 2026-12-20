# Camera CS 0.8.0 handoff

## User-selected presentation
- Pose skeleton: red.
- Damage feedback: red screen-edge vignette.
- Reticle: tactical four-part crosshair.
- HUD: minimal.
- Extras: headshot notification, hit marker, low-HP warning, kill feed, round label.

## Changes in 0.8.0
- Added a red skeleton overlay from ML Kit pose landmarks.
- Added a red damage vignette when local HP decreases.
- Tactical reticle turns green briefly after a hit.
- Added round label, low-health warning, hit/headshot label and hit-feed text.
- Version bumped to 0.8.0.
- Flattened the project archive layout and moved workflow to `.github/workflows/android.yml` at repository root.
- Workflow builds debug, verifies with apksigner, prints SHA-256; signed release is conditional on four GitHub Secrets.

## Important known limitations
- No Gradle/Android SDK build was run here; compilation is unverified.
- No physical device test was run.
- Pose overlay coordinates are normalized ImageAnalysis coordinates and need camera crop/rotation calibration against PreviewView on real devices.
- ML Kit pose landmarks are 2D. Current implementation does not robustly detect walls/occlusion; a skeleton may be estimated despite partial obstruction. Do not claim wall-proof hit detection.
- Existing LAN implementation is a minimal TCP prototype, not a finished multiplayer system: no complete per-player/team authority, room discovery, reconnect, packet authentication or full replication.
- Filament GLB loads in the current prototype, but exact weapon placement, animation timing and magazine/bullet mesh hiding need validation.

## Next required engineering work
1. Run GitHub Actions and fix actual Kotlin/Gradle errors from the build log.
2. Calibrate pose overlay to PreviewView crop/orientation on the target phones.
3. Implement occlusion-aware visibility before enabling wall-blocked hit registration; validate with real obstacles and device depth support where available.
4. Replace the minimal TCP state model with a tested per-player authoritative match protocol, including disconnect/reconnect and team modes.
5. Validate Filament model placement, animation clips, reload timing and mesh visibility on devices.

## 0.8.1 düzeltmeleri
- Çökme: Filament native kütüphanesi `Utils.init()` ile yüklenmiyordu; `ModelViewer` oluşturulurken uygulama çöküyordu.
- Derleme: Var olmayan `viewer.autoPlayAnimations` kaldırıldı; GLB `allocateDirect` buffer ile yükleniyor; Filament 1.75.0'a sabitlendi (1.82.0 doğrulanamadı).
- `@ExperimentalGetImage` eklendi; analiz hatasında `proxy` kapanıyor.
- Kamera/ML Kit oyundan çıkınca kapanıyor (önceden arka planda çalışmaya devam ediyordu).
- İskelet, PreviewView FILL_CENTER kırpmasına göre ekrana eşleniyor.
- LAN: ağ yazımı ana thread'de yapılıyordu (NetworkOnMainThreadException); artık ayrı thread. Tek paylaşılan HP yerine her telefon kendi canını tutuyor; rakip isabeti `HIT|BÖLGE` ile iletiliyor. Yalnızca 1v1.
- Kontrol düzenleyici sürükleme hızı (düğme boyutuna göre bölünüyordu) ve düğme içi boşlukları düzeltildi.
- Tam ekran modu Android 11+/targetSdk 35 için WindowInsetsController ile yapıldı; IP bulma NetworkInterface ile.
- Silah ekran merkezinden sağ alta kaydırıldı (cihazda ince ayar gerekir). Vuruşta kırmızı ekran flaşı kaldırıldı (yalnız hasar alınca).
- APK'yı şişiren kaynak FBX/dokular `tools/source_assets/` altına taşındı.
- Workflow: APK Releases'e otomatik yükleniyor.
