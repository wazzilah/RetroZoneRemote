# RetroZone Remote

## Membuat APK
- Android Studio: Open folder ini, lalu Build > Build APK(s).
- Tanpa PC kuat: unggah semua isi folder (termasuk .github) ke repositori GitHub, buka tab Actions, unduh artifact "RetroZoneRemote".

## SSH (paling mudah)
HP dan PC satu jaringan. Tekan SSH, isi IP Batocera (menu Network Settings), user root, password default linux.

## Bluetooth
Butuh Android 9+ dan HP yang mendukung profil HID Device.
1. Tekan Bluetooth di aplikasi, lalu "Buat HP terlihat".
2. Di Batocera pasangkan HP lewat menu Bluetooth. Jika tidak muncul, via SSH jalankan `bluetoothctl`:
   `scan on`, `pair MAC_HP`, `trust MAC_HP`
3. Tekan Bluetooth lagi, pilih PC Batocera.
