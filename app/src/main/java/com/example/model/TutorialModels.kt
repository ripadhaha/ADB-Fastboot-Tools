package com.example.model

data class TutorialTopic(
  val id: String,
  val category: String,
  val title: String,
  val summary: String,
  val steps: List<String>,
  val commands: List<String> = emptyList(),
  val tips: List<String> = emptyList(),
  val warning: String? = null
)

object TutorialRepository {
  val topics: List<TutorialTopic> = listOf(
    TutorialTopic(
      id = "otg_guide",
      category = "Koneksi OTG & Hardware",
      title = "Panduan Lengkap Kabel OTG & Mengatasi Tidak Terdeteksi",
      summary = "Langkah wajib agar HP target terdeteksi via kabel OTG seperti pada Bugjaeger.",
      steps = listOf(
        "Gunakan Adapter USB OTG (Type-C ke USB Type-A/C) di HP Controller (HP yang membuka aplikasi ini), bukan di HP target.",
        "Colokkan ujung OTG Host ke HP Controller ini, lalu kabel data USB biasa diarahkan ke HP Target.",
        "Di HP Target: Aktifkan 'Developer Options' (Opsi Pengembang) dengan mengetuk 'Nomor Versi / Build Number' 7 kali di Pengaturan.",
        "Di HP Target: Nyalakan 'USB Debugging' (Debugging USB). Jika ada opsi tambahan seperti 'Install via USB' dan 'USB Debugging (Security settings)', aktifkan keduanya.",
        "Jika perangkat memiliki toggle 'Koneksi OTG' di Pengaturan: Aktifkan toggle tersebut agar port USB menyuplai daya.",
        "Saat kabel dicolokkan, di layar HP Target akan muncul pop-up 'Izinkan Debugging USB?'. Centang 'Selalu izinkan dari komputer/HP ini' lalu tekan OKE.",
        "Di HP Controller ini, jika muncul dialog Android 'Izinkan aplikasi mengakses perangkat USB?', tekan OKE."
      ),
      commands = listOf(
        "adb devices",
        "fastboot devices"
      ),
      tips = listOf(
        "Pastikan kabel bukan kabel khusus charger murahan (kabel harus mendukung transfer DATA jalur 4-pin).",
        "Jika HP masuk mode Fastboot/Bootloader, HP target akan terdeteksi di mode FASTBOOT bukan ADB."
      ),
      warning = "Jangan gunakan port OTG terbalik. HP yang menjadi Controller harus memiliki ujung OTG (Host)."
    ),
    TutorialTopic(
      id = "fastboot_unlock",
      category = "Bootloader & Fastboot",
      title = "Cara Masuk Mode Fastboot & Unlock Bootloader",
      summary = "Prosedur masuk bootloader dan membuka kunci OEM untuk keperluan custom ROM dan root.",
      steps = listOf(
        "Di HP Target: Buka Pengaturan -> Opsi Pengembang -> Aktifkan toggle 'OEM Unlocking' (Buka Kunci OEM).",
        "Matikan HP Target. Tahan tombol 'Power + Volume Down' (atau kombinasi tombol mode fastboot perangkat) hingga muncul logo Fastboot.",
        "Colokkan HP Target ke HP Controller via kabel OTG.",
        "Buka tab 'Fastboot Mode' di aplikasi ini. Status bootloader akan ditampilkan.",
        "Tekan tombol 'UNLOCK OEM' atau ketik perintah 'fastboot flashing unlock' di tab Terminal.",
        "Di layar HP Target, gunakan tombol volume untuk memilih 'UNLOCK THE BOOTLOADER', lalu tekan tombol Power untuk konfirmasi."
      ),
      commands = listOf(
        "fastboot devices",
        "fastboot getvar all",
        "fastboot flashing unlock",
        "fastboot oem unlock (untuk HP model lama)"
      ),
      tips = listOf(
        "Beberapa produsen memerlukan verifikasi akun vendor sebelum membuka bootloader.",
        "Pada perangkat Android umum, perintah 'fastboot flashing unlock' langsung bekerja instan."
      ),
      warning = "Membuka Bootloader (Unlock) akan MENGHAPUS SELURUH DATA (Factory Reset) di HP Target. Selalu backup data penting!"
    ),
    TutorialTopic(
      id = "flash_partition",
      category = "Flashing Partisi",
      title = "Cara Flash Boot, Recovery, & Magisk Patched Boot",
      summary = "Panduan memasang TWRP/OrangeFox, Root Magisk, Kernel kustom, atau file boot.img.",
      steps = listOf(
        "Pastikan HP Target sudah dalam mode Fastboot dan Bootloader telah ter-unlock.",
        "Buka tab 'Flash Hub' di aplikasi ini.",
        "Pilih partisi target: misalnya 'boot' (untuk Magisk/Kernel), 'init_boot' (untuk Android 13+), atau 'recovery' (untuk TWRP).",
        "Pilih Slot Target: Jika HP menggunakan partisi A/B, Anda dapat memilih 'ACTIVE SLOT', 'SLOT A', atau 'SLOT B'.",
        "Ketuk kotak file lalu pilih file `.img` dari penyimpanan HP Anda.",
        "Tekan tombol besar 'FLASH BOOT' / 'FLASH PARTISI'. Perhatikan progress bar transfer hingga selesai (100%).",
        "Setelah selesai, reboot perangkat dengan memilih menu Reboot System."
      ),
      commands = listOf(
        "fastboot flash boot boot.img",
        "fastboot flash init_boot init_boot.img",
        "fastboot flash recovery twrp.img",
        "fastboot reboot"
      ),
      tips = listOf(
        "Jika hanya ingin mencoba TWRP tanpa memasang permanen, gunakan fitur 'Fastboot Boot Image' di bawah halaman Flash.",
        "Android 13+ seringkali memindahkan ramdisk ke partisi 'init_boot' bukan 'boot'."
      )
    ),
    TutorialTopic(
      id = "adb_debloat",
      category = "ADB Shell & Optimalisasi",
      title = "Hapus / Bekukan Bloatware & Aplikasi Bawaan",
      summary = "Menonaktifkan aplikasi bawaan pabrik (Facebook, Mi Video, Google bawaan) tanpa perlu akses Root.",
      steps = listOf(
        "Pastikan HP Target menyala di layar utama Android dengan 'USB Debugging' aktif.",
        "Buka tab 'ADB' lalu pilih sub-tab 'APP DEBLOATER'.",
        "Gunakan kotak pencarian untuk mencari nama aplikasi atau paket (contoh: 'facebook', 'browser', 'analytics').",
        "Gunakan saklar toggle untuk 'Membekukan/Disable' aplikasi tanpa menghapusnya (sangat aman, bisa diaktifkan kembali kapan saja).",
        "Atau tekan ikon Tempat Sampah untuk mencopot aplikasi dari profil user saat ini (`pm uninstall -k --user 0`)."
      ),
      commands = listOf(
        "adb shell pm list packages -s",
        "adb shell pm disable-user --user 0 <package_name>",
        "adb shell pm enable <package_name>",
        "adb shell pm uninstall -k --user 0 <package_name>"
      ),
      tips = listOf(
        "Membekukan (freeze) jauh lebih aman daripada uninstall. Jika terjadi error sistem, cukup hidupkan kembali saklarnya."
      ),
      warning = "Jangan menghapus paket sistem penting seperti 'com.android.systemui' atau 'com.android.phone' karena dapat menyebabkan bootloop."
    ),
    TutorialTopic(
      id = "wireless_adb",
      category = "Wireless Debugging",
      title = "Menghubungkan ADB via Wi-Fi Tanpa Kabel",
      summary = "Kontrol HP target nirkabel (mendukung Android 11+ Pairing 6 Digit TLS 1.3 & mode klasik Port 5555).",
      steps = listOf(
        "Nyalakan Hotspot di HP ini (Controller), lalu sambungkan Wi-Fi HP Target ke Hotspot tersebut (atau hubungkan kedua HP ke satu Wi-Fi router yang sama).",
        "Di HP Target: Buka Pengaturan -> Opsi Pengembang -> Aktifkan 'Proses debug nirkabel' (Wireless Debugging), lalu ketuk tulisannya.",
        "LANGKAH 1 (WAJIB 1x untuk Android 11+): Di HP Target ketuk 'Pasangkan perangkat dengan kode penyandingan'. Biarkan popup kode 6 digit & IP:Port Pairing tetap terbuka.",
        "Di aplikasi ini, buka Dialog Koneksi -> tab 'WIRELESS' -> pilih '1. PAIRING (6 DIGIT)' (atau tap hasil SCAN otomatis). Masukkan IP:Port Pairing & Kode 6 Digit, lalu tekan 'PASANGKAN (PAIR)'.",
        "LANGKAH 2 (Connect): Setelah Pairing sukses, tutup popup kode di HP Target dan lihat 'Alamat IP & port' UTAMA di halaman Proses debug nirkabel (angkanya BERBEDA dari port pairing!).",
        "Pilih tab '2. HUBUNGKAN (CONNECT)' (atau tap hasil SCAN bertanda CONNECT), masukkan IP:Port Utama tersebut lalu tekan 'HUBUNGKAN WIRELESS ADB'."
      ),
      commands = listOf(
        "adb pair 192.168.43.10:37421 482910",
        "adb connect 192.168.43.10:39421",
        "adb tcpip 5555"
      ),
      tips = listOf(
        "Port Pairing dan Port Utama (Connect) di Android 11+ SELALU BERBEDA, dan Port Utama berubah setiap kali Wireless Debugging dimatikan/dinyalakan.",
        "Jika memakai Hotspot tanpa internet, matikan sementara Data Seluler di HP ini agar Android tidak membelokkan trafik IP lokal (192.168.x.x) ke jaringan 4G/5G.",
        "Alternatif tanpa pairing: hubungkan sebentar lewat USB OTG lalu jalankan 'adb tcpip 5555', cabut kabel, lalu hubungkan ke IP_TARGET:5555."
      )
    )
  )
}
