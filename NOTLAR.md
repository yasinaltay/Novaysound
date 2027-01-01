# Notlar: Novaysound

Yeni sohbete başlarken önce bu dosyayı oku. Kullanıcıyla Türkçe, kısa ve sade yaz. Buraya şifre, anahtar ya da kişisel bilgi yazılmaz.
İş bitince "Güncel durum" ve "Açık işler" bölümlerini güncelle.
**Bu depo herkese açık.**

## Proje

- `app/`: Novay Sound, Android müzik uygulaması (`com.novay.sound`). `main`'deki sürüm 0.27.1.
- `speedo/`: Novay Hız, ayrı hız göstergesi uygulaması (`com.novay.speed`). `main`'deki sürüm 3.3.1. Play Console'da dahili test kanalından kurulur; her yükleme için `versionCode` artmalı.

## Çalışma düzeni

- İşler `deneme/...` dalında yapılır. Bu dallarda yalnızca test çalışır, sürüm yayınlanmaz.
- `main` dalına gönderim derleme başlatır: `app` için `build.yml`, `speedo` için `hiz.yml`. Yalnızca not değiştiyse kayıt mesajına `[skip ci]` yaz.
- Testler sanal Android telefonda çalışır, yalnızca Android'de çıkan hatalar için.

## Güncel durum (30.12.2026)

- v0.23.1: "Hey Müzik" kısık ve yankılı mikrofon sesinde de duyuyor. Ayarlar > Sesli komut içinde deneme alanı var.
- v0.23.2: "Şarjda değilken de dinle" seçeneği eklendi, normalde kapalı.
- v0.24.0: Onun yerine "Ne zaman dinlesin" ayarı: Uygulama ekrandayken / Şarjdayken / Her zaman (`WakeWhen`).
- v0.25.0: Sesli komut cevabı: iki notalı sesler (`WakeTone`), ekranda dalga (`WakeLight`), telefonun Türkçe sesiyle konuşma (`WakeVoice`). Ayar: Ses / Konuşma / Sessiz, dalga ayrıca kapatılabilir.
- v0.26.0: "Ne zaman dinlesin" içinde Android Auto'ya bağlıyken (`CarLink`; servis mikrofon kapalı bekler, Android arka planda mikrofonu başlatmaya izin vermez). Konuşarak cevapta en doğal telefon sesi ve ses seçimi (`WakeSpeakers`).
- v0.27.0 ve Novay Hız 2.3.0: Novay Hız'daki mikrofon düğmesi `novay.LISTEN` komutuyla `WakeService`'i dinletir, durum session extras ile geri gelir (`MusicLink`).
- Novay Hız 2.3.0: anahtarsız harita (`RoadMapLayer`, hız sınırıyla aynı OpenStreetMap verisi), Tam harita / Kartlar / Retro tasarımları, yolculuk geçmişi, uyarı payı, gündüz otomatik. `MAPS_API_KEY` secret'ı eklenirse onun yerine Google haritası (`MapLayer`) kullanılır.
- Novay Hız 2.4.0: telefonda dört sekme (`MainActivity.Tab`), haftalık grafik (`WeekChart`), arabada yolculuk listesi (`CarTripsScreen`).
- Novay Hız 2.5.0: on yeni tasarım, toplam 18. Yeni tasarım `Design` listesine ve `DashRenderer`'a eklenir; her `Group` en fazla 6 olmalı (Auto sürüşte 6 satır gösterir, test bunu denetler).
- Novay Hız 2.6.0: altı derinlikli tasarım (Neon, Krom, Kapak, Gün batımı, Gece şehri, Elektrikli) `DeepDesigns.kt` içinde, `Design.deep = true`. Gölge ve metal gibi pahalı parçalar arka ve ön katmana bir kez çizilir; katman tasarım, boyut, sınır, aşım ya da kapak değişince yenilenir. Her karede yalnızca hareketli parça çizilir. Basit bulunan Su, Yıldızlar, LED, Kartlar, Hız grafiği ve Kokpit çıkarıldı.
- Şarkı kapağı `MusicLink.loadCover` ile Novay Sound'un `ArtworkProvider`'ından okunur (hız rozeti ayıklanır), `DashModel.cover` olarak gelir.
- Novay Hız 2.7.0: bütün tasarımlar (14) `DeepDesigns.kt` içinde. `DashRenderer` yalnızca ölçek, düğme alanları, izin ve ses bilgisini çizer. Dalgalar, Afiş, Yol levhası, Pusula ve Panorama çıkarıldı. Arabanın haritadaki yeri `Design.focus`. `RoadMapLayer` öne eğik çizer. Koyu geçişler `dim {}` ile çizilir, Google yazısının şeridi açık kalır.
- Google haritası yok: kullanıcı kart vermek istemedi (30.12.2026), `MAPS_API_KEY` eklenmeyecek, harita OpenStreetMap kalıyor. Yol tarifi `Places.kt`: telefonda `google.navigation:`, arabada `startCarApp(ACTION_NAVIGATE, geo:0,0?q=)` ile Google Haritalar açılır. En fazla 6 kayıtlı adres.
- Sanal telefon testi `-gpu swangle_indirect` ile çalışır: `swiftshader_indirect` 2.7 ekranlarında sanal telefonun kendisini çökertiyordu (RenderThread segfault).
- Novay Hız 2.9.0: arka harita MapLibre (`org.maplibre.gl:android-sdk-opengl`) ve OpenFreeMap kareleri, kart ve anahtar yok. Renkler `MapStyle.kt`, kamera ve ok `MapLayer.kt`. Harita motoru açılmazsa `RoadMapLayer` devreye girer. Kaynak yazısı (OpenFreeMap, OpenMapTiles, OpenStreetMap) zorunlu, `DashView` çizer. Google harita kodu ve `MAPS_API_KEY` kaldırıldı.
- 2.9.0'da sekiz tasarım daha: `LuxDesigns.kt` (Lüks ve Yeni nesil grupları), toplam 22. Yeni simge: mavi kadran (Novay Sound ile karışmasın).
- 2.9.1: elle tasarım seçilince `autoDay` kapanır (`Settings.choose`). Telefondaki önizlemeler `Previews.kt` ile arka planda bir kez çizilir.
- 2.9.2: GPS gelmeden harita son bilinen ya da ağdan gelen yerde açılır (`DriveTracker.place`), boş kalırsa nedeni haritanın üstünde yazar (`MapLayer.problem`).
- 3.0.0: harita daha aydınlık, alçak binalı; yakıt, market, yemek gibi yerler simgeli (`MapStyle.Poi`); ok en yakın yola oturur (`DriveTracker.onRoad`).
- 3.0.0 yol tarifi: `Navigator` (tek rota, telefon ve araba ortak), `Route.kt` (Valhalla rotası, Photon adres araması; ikisi de anahtarsız, adil kullanım). Rotadan çıkınca en az 12 sn arayla yeniden sorulur. Şerit `DashRenderer.drawNav`: her tasarımın üstünde yer açar, tasarım altına küçülür. Canlı trafik yok.
- 3.0.0 tasarımlar Haritalı ve Haritasız diye ikiye ayrıldı (`Design.Group.map`), toplam 27. Yeni beş haritalı tasarım `MapDesigns.kt` içinde.
- 3.1.0: telefonda ayrı arama ekranı (`SearchActivity`): yazmaya 0,6 sn ara verince sorulur, sonuçta tür (`Hit.Kind`) ve kuş uçuşu uzaklık var. Son 8 hedef `Settings.recents`, yıldızla kaydedilen adresin konumu da saklanır.
- v0.27.1: YouTube Music araması Google'dan hata sayfası alırsa (29.12.2026'dan beri birçok uygulamada var, internet bağlantısına göre değişiyor) 15 dk normal YouTube araması kullanılır (`MusicGate`, `YouTubeErrors`). Oturumsuz çalınamayan şarkının yerine aynı şarkının başka yüklemesi çalınır (`SongRequest.replacement`).
- 3.2.0: haritada arama düğmesi (`DashRenderer.drawSearch`, yeri `Design.search`), yakında arama (`Nearby`), arabada sesle adres (`CarVoiceScreen`), trafik ışığı/dur/yol ver/tren geçidi (`RoadSign`, hız sınırı kareleriyle iner), tek yön okları, gündüz açık harita (`Settings.dayMap`), sıradaki sınır (`RoadMatcher.ahead`), hava (Open-Meteo), mola ve park yeri (`DriveHelp.kt`). Radar uyarısı bilerek yok: Almanya'da sürerken yasak.
- 3.3.0: harita görünümü (`Settings.look`), parmakla gezme ve Ortala (`MapLayer.pan/zoom/recenter`, 20 sn sonra döner), canlı trafik (`Traffic.kt`): TomTom Orbis v2, kullanıcı kendi anahtarını uygulamaya girer, anahtar repoya yazılmaz. Gerçek arabada kullanıcının anahtarıyla çalıştı. İnternetsiz harita istenmedi.
- 3.3.1: trafik çizgileri rotayı örtüyordu. Rota artık trafiğin üstünde, mor, kenarlı (gece beyaz, gündüz koyu) ve yön oklu (`MapStyle.ROUTE_*`); yol tarifi varken trafik renkleri rotanın yanına kayar (`Traffic.NAV_OFFSET`). `Traffic.demo` yalnız test içindir.
- Denendi, konmadı: "Hey Müzik / Hey Novay" için özel openWakeWord modeli. Yanlış uyanma azaldı (4,4 saat konuşmada 9 yerine 2) ama doğru anlaşılan komut 980'de 478'den 411'e düştü. Kod ve model `deneme/uyandirma-modeli` dalında, `olcum/` klasöründe.
- Sesli komut kodu `app/.../voice/`, testleri `WakePhraseTest` ve `HeyNovayTest`.

## Açık işler

- Novay Hız gerçek arabada denenecek: listede çıkıyor mu, telefon kilitliyken hız akıyor mu, ekrandaki düğmeler ve mikrofon çalışıyor mu. Kilitliyken durursa ön plan konum servisi gerekir (Play'de ayrıca beyan ister).
- "Hey Müzik" kullanıcının telefonunda ve arabasında denenecek.
