# Notlar: Novaysound

Yeni sohbete başlarken önce bu dosyayı oku. Kullanıcıyla Türkçe, kısa ve sade yaz. Buraya şifre, anahtar ya da kişisel bilgi yazılmaz.
İş bitince "Güncel durum" ve "Açık işler" bölümlerini güncelle.
**Bu depo herkese açık.**

## Proje

- `app/`: Novay Sound, Android müzik uygulaması (`com.novay.sound`). `main`'deki sürüm 0.26.0.
- `speedo/`: Novay Hız, ayrı hız göstergesi uygulaması (`com.novay.speed`). `main`'deki sürüm 2.2.0.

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
- Denendi, konmadı: "Hey Müzik / Hey Novay" için özel openWakeWord modeli. Yanlış uyanma azaldı (4,4 saat konuşmada 9 yerine 2) ama doğru anlaşılan komut 980'de 478'den 411'e düştü. Kod ve model `deneme/uyandirma-modeli` dalında, `olcum/` klasöründe.
- Sesli komut kodu `app/.../voice/`, testleri `WakePhraseTest` ve `HeyNovayTest`.

## Açık işler

- "Hey Müzik" kullanıcının telefonunda ve arabasında denenecek.
