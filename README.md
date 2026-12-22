# Interlock Brightness (iMin D1 Pro & iMin D1 Lite - Android 11)

Aplikasi utilitas Android untuk mengunci kecerahan layar (brightness) tablet POS **iMin D1 Pro** dan **iMin D1 Lite** (Android 11) dengan **batas maksimal default 70%** (`178 / 255`) yang bisa diatur ulang sesuai kebutuhan.

## Fitur Utama

- **Password Masuk Aplikasi (Default: `1891`)**: Setiap kali aplikasi dibuka atau kembali dari latar belakang, pengguna wajib memasukkan password terlebih dahulu. Password dapat diubah (4–8 digit angka) melalui tombol **Ubah Password**.
- **Batas Maksimal Brightness Fleksibel (Default: 70%)**: Admin dapat mengatur ulang batas maksimal kecerahan layar (`10%–100%`) menggunakan slider atau tombol preset cepat (`50%`, `60%`, `70%`, `80%`, `100%`), lalu tekan **Simpan Batas Maksimal**.
- **Penahanan Otomatis Real-Time**: Jika pengguna atau sistem menggeser brightness melewati batas maksimal, layanan `ContentObserver` + watchdog 3 detik langsung menahannya kembali ke batas yang ditentukan. Nilai di bawah batas tetap diperbolehkan.
- **Mematikan Auto-Brightness Otomatis**: Mencegah sensor cahaya/sistem menaikkan brightness melewati batas.
- **Auto-Start Setelah Reboot**: Otomatis aktif kembali setiap kali tablet POS dinyalakan ulang (`BOOT_COMPLETED`).
- **Tombol Kunci Manual**: Tekan **Kunci** di pojok kanan atas untuk langsung mengunci kembali layar aplikasi setelah selesai melakukan setup.
- **Log Penahanan**: Menampilkan status layanan, nilai brightness aktual (`0–255`), jumlah penahanan, dan waktu penahanan terakhir.

## Lokasi File APK

```
app/build/outputs/apk/debug/Interlock Brightness.apk
```

## Cara Instalasi di iMin D1 Pro / D1 Lite

1. Salin `Interlock Brightness.apk` ke tablet (via flashdisk/USB) atau pasang lewat ADB:
   ```powershell
   adb install -r "app\build\outputs\apk\debug\Interlock Brightness.apk"
   ```
2. Buka aplikasi **Interlock Brightness**.
3. Masukkan password default: **`1891`**, lalu tekan **Masuk**.
4. Pada bagian **Izin & Keamanan POS**:
   - Tekan **Beri Izin** pada **Ubah Pengaturan Sistem**, lalu aktifkan toggle untuk *Interlock Brightness*.
   - Tekan **Abaikan** pada **Optimasi Baterai**, lalu pilih **Izinkan**.
5. Pastikan status di bagian atas berwarna hijau (**Interlock Aktif**).
6. (Opsional) Ubah standar batas maksimal di bagian **Setup Batas Maksimal Brightness**.
7. (Opsional) Ubah password default `1891` melalui tombol **Ubah Password**.

## Deployment Massal via ADB (Opsional)

```powershell
adb install -r "app\build\outputs\apk\debug\Interlock Brightness.apk"
adb shell appops set com.pos.brightnesslock WRITE_SETTINGS allow
adb shell dumpsys deviceidle whitelist +com.pos.brightnesslock
adb shell am start -n com.pos.brightnesslock/com.imin.brightnesslock.MainActivity
```

## Catatan Teknis

- Nilai sistem Android `SCREEN_BRIGHTNESS` berada pada rentang `0–255`.
- Default `70%` dipetakan ke **`178`** (`floor(0.70 × 255) = 178`, yaitu `69.8%` sehingga tidak pernah melewati 70.0%).
- Kompatibel dengan Android 8.0+ (`minSdk = 26`), dioptimalkan untuk **Android 11 (API 30)** pada perangkat iMin D1 Pro dan iMin D1 Lite.
- `compileSdk = 34`, `targetSdk = 30`.
