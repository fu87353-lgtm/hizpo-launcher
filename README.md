# Hizpo Launcher (Opel Corsa D) – Türkçe Özel Ana Ekran

Hizpo P2CP (2 GB RAM, Android, 16:9 yatay) için hafif Kotlin + XML/View launcher.
WebView, 3D kütüphane veya ağır animasyon yok; sadece Canvas, ObjectAnimator ve ViewPropertyAnimator.

## Derleme
1. Android Studio (Hedgehog veya yeni) ile `HizpoLauncher` klasörünü açın, Gradle senkronizasyonunu bekleyin.
   (Gradle wrapper JAR dosyası pakette yok; Android Studio kendi Gradle'ını kullanır veya wrapper'ı oluşturmanızı ister.)
2. `Build > Build APK(s)` ile APK üretin ya da `./gradlew assembleRelease`.
   Release derlemesi kolay kurulum için debug anahtarıyla imzalanır.
3. Cihaza kurun: `adb install -r app-release.apk`

## Varsayılan ana ekran yapma
Cihazda HOME tuşuna basıp "Hizpo Launcher"ı seçin ya da:
`adb shell cmd package set-home-activity com.hizpo.launcher/.MainActivity`

## Araç görselleri (ÖNEMLİ)
Dosyaları şuraya koyun (aynı adlarla, üzerine yazın):

    app/src/main/res/drawable-nodpi/car_view_0.png   3/4 ön-yan   (senin gönderdiğin Corsa D, arka planı temizlenmiş)
    app/src/main/res/drawable-nodpi/car_view_1.png   tam yan profil      -> şu an YER TUTUCU
    app/src/main/res/drawable-nodpi/car_view_2.png   kuşbakışı üst       -> şu an YER TUTUCU
    app/src/main/res/drawable-nodpi/car_view_3.png   arka-yan            -> şu an YER TUTUCU

İpuçları: şeffaf arka planlı PNG, araca sıkı kırpılmış, alt kenar tekerleklerin altı, genişlik en fazla ~1100 px
(2 GB RAM için). `res/drawable/` yerine `drawable-nodpi` kullanılır; Android görseli yeniden ölçeklemez, bellek şişmez.
Klasör adı değişmediği sürece kodda değişiklik gerekmez.

## Müzik çalar
Albüm/şarkı bilgisi için bir kez **Bildirim erişimi** vermek gerekir: müzik kartına dokunun, açılan listede
"Hizpo Launcher"ı etkinleştirin. Sonra Spotify, YouTube Music veya cihazın dahili çaları otomatik algılanır.

## Dock
- Uygulama simgesine dokun: açar. Uzun bas: dock'tan kaldırır.
- Sağdaki "Uygulama Ekle": yüklü uygulamaları listeler; dokunarak ekleyin/kaldırın. Seçimler kalıcıdır.
- Varsayılan dock, cihazda bulunan Navigasyon, Radyo, Müzik, Bluetooth, Ayarlar ve YouTube öğelerinden oluşur.
  Radyo uygulaması tanınmazsa "Uygulama Ekle"den kendiniz ekleyin.

## Dosyalar
`MainActivity.kt`, `GpsSpeedManager.kt`, `WeatherManager.kt`, `MusicControllerHelper.kt`, `AppDockManager.kt`,
`LauncherViews.kt` (hız göstergesi, yol çizgileri, zemin efekti), `MediaNotificationListener.kt`.
Düzenler: `res/layout/activity_main.xml`, `dialog_app_picker.xml`, `item_app_icon.xml`, `item_dock_app.xml`.
