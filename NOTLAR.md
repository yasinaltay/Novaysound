# Notlar: Novaysound

Yeni sohbete başlarken önce bu dosyayı oku. Kullanıcıyla Türkçe, kısa ve sade yaz. Buraya şifre, anahtar ya da kişisel bilgi yazılmaz.
İş bitince "Güncel durum" ve "Açık işler" bölümlerini güncelle.
**Bu depo herkese açık.**

## Proje

- `app/`: Novay Sound, Android müzik uygulaması (`com.novay.sound`). `main`'deki sürüm 0.23.0.
- `speedo/`: Novay Hız, ayrı hız göstergesi uygulaması (`com.novay.speed`). `main`'deki sürüm 2.2.0.

## Çalışma düzeni

- İşler `deneme/...` dalında yapılır. Bu dallarda yalnızca test çalışır, sürüm yayınlanmaz.
- `main` dalına gönderim derleme başlatır: `app` için `build.yml`, `speedo` için `hiz.yml`. Yalnızca not değiştiyse kayıt mesajına `[skip ci]` yaz.
- Testler sanal Android telefonda çalışır, yalnızca Android'de çıkan hatalar için.

## Güncel durum (28.12.2026)

- Son iş: v0.23.0, Novay Hız 2.2 ve sesle istenen şarkının benzerleri `main`'de birleştirildi.

## Açık işler

- Kayıtlı açık iş bulunamadı.
