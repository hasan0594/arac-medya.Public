# Araç Medya

Android Auto için video, YouTube, IPTV, radyo ve ekran yansıtma uygulaması.

Bu proje, Andrey Pavlenko'nun açık kaynak **Fermata Auto** uygulamasının (https://github.com/AndreyPavlenko/Fermata) kişisel bir uyarlamasıdır ve onun gibi **GPL-3.0** lisanslıdır (LICENSE dosyasına bakın).

**Kurulum:** [KURULUM.md](KURULUM.md) · **İndirme:** [Releases](https://github.com/hasan0594/arac-medya.Public/releases/latest)

## Ad ve logo

Kaynak kodu GPL-3.0 koşullarıyla kullanılabilir, değiştirilebilir ve dağıtılabilir. Araç Medya için eklenen bölümlerde, GPL-3.0'ın 7. maddesinin (c) ve (e) bentlerine göre şu ek koşullar geçerlidir:

- Değiştirilmiş sürümler, değiştirildiklerini açıkça belirtmeli ve özgün Araç Medya gibi tanıtılmamalıdır.
- "Araç Medya" adı ve HK logosu için kullanım izni verilmez. Değiştirilmiş sürümler başka bir ad ve logo kullanmalıdır.

Fermata'dan gelen bölümler kendi GPL-3.0 koşullarına bağlıdır. Uygulama garanti verilmeden sunulur.

## Derleme ve güncelleme

- `main` dalına her gönderimde GitHub Actions APK derler (Actions › son çalışma › Artifacts).
- `SURUM` dosyasındaki numara (örn. 1.0.1) artırılıp gönderilince imzalı APKler **Releases** sayfasına konur; telefondaki uygulama yeni sürümü buradan görür.
- İmza anahtarı depoda şifreli durur (`keystore.jks.enc`). Derleme için depo ayarlarında tek bir gizli değer gerekir: `KEYSTORE_PWD`.

---

## !!!Be aware of scam!!! The sites like https :// fermata-auto . com  are 100% scam. This app is free and opensource!


## Fermata Media Player
[![Download the latest APK](https://img.shields.io/github/v/release/AndreyPavlenko/Fermata?label=Download%20APK&logo=github&style=for-the-badge)](https://github.com/AndreyPavlenko/Fermata/releases/latest)

## About
Fermata Media Player is a free, open source audio, video and TV player with a simple and intuitive interface. It is focused on playing media files organized in folders and playlists.

Supported features:

* Play media files organized in folders
* IPTV addon with support for XMLTV EPG and Catchup
* Remembers the last played track and position for each folder
* Support for favorites and playlists
* Support for CUE and M3U playlists
* Support for bookmarks
* Audio effects: Equalizer, Bass/Volume Boost and Virtualizer
* Configure audio effects for individual tracks and folders
* Configure playback speed for individual tracks and folders
* Customizable titles and subtitles
* Support for Android Auto
* Support for Android TV
* Show favorites and playlists on Android TV home screen
* Pluggable media engines: MediaPlayer, ExoPlayer and VLC
* Video player with support for subtitles and audio streams (VLC Engine only)

## Building the project
* Download and install the latest Android SDK or Android Studio from https://developer.android.com/studio/
* Set the environment variable ANDROID_SDK_ROOT pointing to the SDK directory
```bash
export ANDROID_SDK_ROOT=<path to android SDK>
```

### Clone the repository
```bash
git clone --recurse-submodules https://github.com/AndreyPavlenko/Fermata.git
cd Fermata
```

### Build AAB
```bash
./gradlew bundleAutoRelease -PAPP_ID_SFX=.type.your.pkg.sfx.here
find $PWD -name *.aab
```

### Build APK
```bash
./gradlew bundleAutoRelease -PAPP_ID_SFX=.type.your.pkg.sfx.here
find $PWD -name *.apk
```

### Building in docker
```bash
docker run -ti --name Fermata andreypavlenko/fermata
```
Enter the requested key alias and password, when prompted.
Build the required package using the above commands.
To copy the built package to the host machine, open a new terminal and run:
```bash
docker cp Fermata:/home/mobiledevops/Fermata/fermata/build/outputs/bundle/autoRelease/ .
```


## Donation
If you like the application, please consider making a donation:

[PayPal](https://www.paypal.com/donate/?hosted_button_id=NP5Q3YDSCJ98N)

[CloudTips](https://pay.cloudtips.ru/p/a03a73da)

[Yandex Money](https://money.yandex.ru/to/410014661137336)
