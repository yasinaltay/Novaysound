# Notlar: Novaysound

Yeni sohbete başlarken önce bu dosyayı oku. Kullanıcıyla Türkçe, kısa ve sade yaz. Buraya şifre, anahtar ya da kişisel bilgi yazılmaz.
İş bitince "Güncel durum" ve "Açık işler" bölümlerini güncelle.
**Bu depo herkese açık.**

## Proje

- `app/`: Novay Sound, Android müzik uygulaması (`com.novay.sound`). `main`'deki sürüm 0.23.2.
- `speedo/`: Novay Hız, ayrı hız göstergesi uygulaması (`com.novay.speed`). `main`'deki sürüm 2.2.0.

## Çalışma düzeni

- İşler `deneme/...` dalında yapılır. Bu dallarda yalnızca test çalışır, sürüm yayınlanmaz.
- `main` dalına gönderim derleme başlatır: `app` için `build.yml`, `speedo` için `hiz.yml`. Yalnızca not değiştiyse kayıt mesajına `[skip ci]` yaz.
- Testler sanal Android telefonda çalışır, yalnızca Android'de çıkan hatalar için.

## Güncel durum (29.12.2026)

- v0.23.1: "Hey Müzik" kısık ve yankılı mikrofon sesinde de duyuyor. Ayarlar > Sesli komut içinde deneme alanı var.
- v0.23.2: "Şarjda değilken de dinle" seçeneği eklendi, normalde kapalı.
- Sesli komut kodu `app/.../voice/`, testleri `WakePhraseTest` ve `HeyNovayTest`.

## Açık işler

- "Hey Müzik" kullanıcının telefonunda ve arabasında denenecek.
