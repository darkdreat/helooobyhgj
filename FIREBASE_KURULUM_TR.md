# Firebase kurulumu (Türkçe)

1. https://console.firebase.google.com/ adresinden yeni bir Firebase projesi oluştur.
2. Projeye Android uygulaması ekle. Paket adı **com.lightwars.ar** olmalı.
3. Firebase Console > Authentication > Sign-in method bölümünden **Anonymous** giriş yöntemini etkinleştir.
4. Build > Realtime Database bölümünden veritabanı oluştur. İlk kurulumda test modunu seçme; aşağıdaki kuralları kullan.
5. Realtime Database > Rules sekmesine git. Projedeki `database.rules.json` içeriğini buraya yapıştırıp Publish'e bas.
6. Project settings > General > Your apps bölümünden `google-services.json` dosyasını indir.
7. Dosyayı bilgisayarda `LightWarsAR/app/google-services.json` konumuna koy. Bu dosyayı herkese açık depoya yükleme.
8. Android uygulamasını yeniden derle. Gradle dosyası, JSON bulunduğunda Google Services eklentisini uygular.
9. İki farklı cihazda anonim giriş ve oda koduyla katılma akışını dene.

Önemli güvenlik sınırı:
- Bu örnek, odanın host cihazını maç state'inin yazarı yapar. Bu, istemci taraflı host-authoritative modeldir; kötü niyetli host'a karşı güvenli sunucu otoritesi değildir.
- Gerçek rekabetçi skor/can doğrulaması için Cloud Functions veya kendi güvenilir sunucun gerekir.
- Kurallar oyuncunun kendi player kaydını yazmasına, host'un state yazmasına izin verir. Yayına almadan önce Firebase Emulator Suite ile kuralları test et.
- Oda kodları 6 basamaklıdır; hassas veri olarak değerlendirme.
