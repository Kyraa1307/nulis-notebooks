<p align="center"><img src="docs/icon.png" width="128" alt="Ikon Nulis"></p>

<h1 align="center">Nulis</h1>

Aplikasi catatan tulisan tangan untuk Android dengan gaya mirip GoodNotes, dibuat untuk pemakaian pribadi. Dirancang untuk tablet **Xiaomi Pad 6S Pro** dengan **Xiaomi Focus Pen**.

- Android 10 ke atas (minSdk 29, targetSdk 36). Versi 1.2.1, masih dikembangkan.
- Semua data di perangkat. Tanpa akun, server, atau sinkronisasi cloud, dan tidak meminta izin apa pun.
- Kotlin, Jetpack Compose, androidx.ink 1.1.0-alpha13, Room 2.8.5.

## Daftar isi

1. [Beranda](#beranda)
2. [Notebook baru](#notebook-baru)
3. [Editor](#editor)
4. [Gestur dan stylus](#gestur-dan-stylus)
5. [PDF](#pdf)
6. [Cadangan dan pemulihan](#cadangan-dan-pemulihan)
7. [Batasan](#batasan)
8. [Build dan pasang](#build-dan-pasang)
9. [Struktur kode](#struktur-kode)
10. [Format data dan migrasi](#format-data-dan-migrasi)

## Beranda

- Bagian samping: `Dokumen`, `Favorit`, `Sampah`. `Cari judul` mencari di semua folder.
- Folder dan notebook tampil terpisah. Urutkan menurut `Tanggal` (terbaru dulu) atau `Nama` (A-Z); ketuk lagi untuk membalik arah.
- `+ Baru`: `Notebook`, `Impor PDF`, `Folder`. Folder hanya satu tingkat.
- Menu kartu notebook: `Ganti nama`, `Warna kertas`, `Pindahkan ke folder`, `Ekspor PDF`, `Buang ke Sampah`. Bintang di kartu menandai favorit.
- Menu folder: `Ganti nama`, `Buang ke Sampah`.
- **Tahan lalu seret** notebook: ke folder untuk memindah; ke notebook lain untuk membuat folder berisi keduanya; di dalam folder, ke `Keluarkan ke Dokumen`. Tahan tanpa menyeret membuka menu.
- `Pilih` (banyak sekaligus): `Pindahkan`, `Favorit` / `Hapus favorit`, `Buang`, `Selesai`.
- Setelah membuang ada `Urungkan`. Di Sampah: `Pulihkan` atau `Hapus permanen` (dengan konfirmasi).
- `Pengaturan` (ikon gir, panel dari samping): `Tema gelap`, `Buat cadangan`, `Pulihkan`, `Cadangan otomatis`.

## Notebook baru

- `Judul` (boleh kosong, otomatis menjadi `My Notebook 1`, `2`, dan seterusnya; maksimal 60 karakter), `Cover`, dan `Kertas`.
- 40 cover bawaan (Polos, Simpel, Cerah, Perayaan, Motif) atau `+ Foto sendiri`.
- Ukuran: A7, A6, A5, A4 (bawaan), A3, Letter, Tabloid; `Tegak` atau `Mendatar`.
- Warna kertas: Putih, Kuning, Biru, Merah muda, Hijau, Gelap, bisa diganti kemudian. Di kertas gelap, tinta hitam atau abu tua ditampilkan terang (warna tersimpan tidak berubah).
- Template: Polos, Titik, Bergaris, Kotak, Cornell, Legal, Satu kolom, Planner bulanan, Daftar tugas.
- `Jarak garis`: Rapat 5 mm, Sedang 7 mm, Lebar 9 mm, atau angka 3 sampai 20.

## Editor

### Tab

Notebook yang dibuka menjadi tab dan diingat setelah aplikasi ditutup. Ikon beranda dan `+` membuka beranda. Menu tab aktif: `Ganti nama`, `Warna kertas`, `Ekspor PDF`, favorit.

### Bar atas

`Panel halaman`, `Pena`, `Penghapus`, `Lasso`, `Teks`, `Foto`, `Tambah halaman`, `Menu` (`Warna kertas`, `Pas lebar layar`).

### Alat tulis

- Empat alat: `Pena` (peka tekanan), `Pensil` (bertekstur, ada `Kepekatan` 20-100%), `Stabilo`, `Kaligrafi` (ujung pipih bersudut tetap, lebar sangat mengikuti tekanan).
- Tiap alat punya 3 preset ukuran; ketuk preset yang sudah terpilih untuk membuka slider. Ukuran dan warna diingat per alat.
- Titik warna favorit (maksimal 8). `Pilih warna lain`: roda warna, terang-gelap, kode `Hex`, `Simpan ke favorit`.
- `Batalkan` / `Ulangi` sampai 100 langkah. Riwayat hilang saat pindah tab atau keluar dari notebook.

### Penghapus

`Goresan` (menghapus satu goresan utuh, bawaan) atau `Standar` (hanya bagian yang digosok), dengan 3 ukuran dan slider. Ukuran pena, penghapus, dan huruf ditampilkan dalam px.

### Bentuk otomatis

Setelah menggambar, **tahan ujung pena diam sekitar 0,5 detik** sebelum diangkat: garis lurus, persegi (boleh miring), elips, atau segitiga dirapikan. Coretan sangat kecil atau yang meragukan dibiarkan. `Batalkan` pertama mengembalikan coretan asli.

### Lasso

Lingkari goresan (terpilih bila lebih dari separuhnya di dalam). Seret untuk memindah, ketuk titik warna untuk mengganti warna, `Duplikat`, atau `Hapus pilihan`.

- **Ubah ukuran:** seret lingkaran di pojok kanan bawah bingkai. Skala seragam dari pojok kiri atas, ketebalan garis ikut, hasilnya tidak melewati tepi halaman. Lingkaran tidak muncul kalau pilihan memuat potongan hasil penghapus `Standar`.
- **Salin-tempel:** `Salin`, pindah ke halaman (atau notebook) tujuan, lalu `Tempel` di alat Lasso. Hasil menempel di halaman yang nomornya sedang tampil, pada posisi yang sama (digeser bila perlu agar muat; sedikit bergeser di halaman asal) dan langsung terpilih.

### Kotak teks

Alat `Teks`: ketuk halaman lalu **ketik langsung di situ**; ketuk kotak yang ada untuk mengubahnya. Ukuran huruf, warna, dan hapus ada di pil atas dan menjadi bawaan kotak berikutnya. Saat kotak sedang diketik, pegangan di pojok kanan bawah mengatur lebarnya (tinggi mengikuti isi). Seret kotak untuk memindah. Selesai dengan mengetuk di luar, ganti alat, back, atau menutup keyboard; kotak kosong tidak disimpan. Maksimal 5000 karakter per kotak.

### Foto

Tombol `Foto` membuka pemilih foto Android. Ketuk foto untuk memilih, seret untuk memindah, seret lingkaran di pojok untuk mengubah ukuran (rasio tetap), `Hapus foto` untuk menghapus. Di mode lain, ketukan jari pada foto langsung masuk mode foto dengan foto itu terpilih. Foto disalin ke aplikasi dengan sisi terpanjang maksimal 2048 piksel.

Teks dan foto digambar **di bawah** goresan sehingga bisa ditulisi, tidak bergerak saat memakai pena atau penghapus, dan ikut undo, simpan otomatis, ekspor, serta cadangan. Maksimal 100 teks atau foto per halaman.

### Halaman

- Tersusun ke bawah; halaman pertama adalah cover dan bisa ditulisi.
- Menambah halaman: tarik terus melewati halaman terakhir lalu lepas, atau tombol `Tambah halaman`.
- Kiri bawah menampilkan nomor halaman (`1 dari 3`) dan zoom 50-500%.
- `Panel halaman`: `Miniatur` atau `Bookmark`, tandai halaman, ketuk untuk membuka, `Pilih` lalu `Ekspor PDF`, `Bagikan`, atau `Hapus` (permanen; cover tidak bisa dihapus). Tab `Tampilan` mengganti cover dan tipe kertas seluruh notebook (notebook PDF tidak punya pilihan cover).
- Kelola satu halaman: tahan miniaturnya atau ketuk `⋮`. `Ganti tipe kertas` (tipe dan jarak garis halaman itu saja, warna tetap ikut notebook; `Ikut notebook` mengembalikan; tidak ada untuk halaman berlatar PDF), `Sisipkan halaman sesudahnya`, `Duplikat` (tanpa bookmark), `Pindahkan ke nomor…`. Di cover: `Ganti cover` dan `Sisipkan halaman sesudahnya`.
- Mengganti tipe kertas di tab `Tampilan` menghapus pilihan per halaman; mengganti jarak garis di sana hanya menghapus jarak per halaman.

### Simpan otomatis

Tidak ada tombol simpan. Kalau gagal muncul `Gagal menyimpan, mencoba lagi...` dan dicoba ulang. Halaman yang gagal dimuat tidak bisa ditulisi dan isinya tidak diubah.

## Gestur dan stylus

| Masukan | Fungsi |
|---|---|
| Stylus | Satu-satunya yang menulis |
| Satu jari | Menggeser halaman |
| Dua jari | Cubit untuk zoom |
| Telapak tangan | Diabaikan selama pena menempel dan 0,5 detik sesudahnya |
| Tombol Xiaomi Focus Pen | Bolak-balik antara pena dan penghapus |
| Ujung penghapus (stylus lain) | Menghapus |
| Gestur back | Mundur satu tingkat: tutup panel, ke beranda, keluar folder |

Tombol Focus Pen dikenali dari nama perangkat "Xiaomi Focus Pen Mouse", jadi tombol stylus merek lain tidak didukung.

## PDF

**Impor** (`+ Baru` > `Impor PDF`): menjadi notebook baru di folder yang sedang dibuka, berjudul nama file, satu halaman per halaman PDF sebagai latar yang bisa ditulisi. File disalin ke dalam aplikasi. PDF berkata sandi, rusak, atau kosong ditolak.

**Ekspor** (`Ekspor PDF`): pilih lokasi simpan; seluruh notebook termasuk cover. Tiap halaman berupa gambar (200 DPI), jadi tampil sama seperti di layar tetapi **teksnya tidak bisa diseleksi atau dicari**, termasuk teks asli PDF impor.

**Halaman tertentu:** `Panel halaman` > `Pilih` > `Ekspor PDF` (simpan) atau `Bagikan` (kirim lewat aplikasi lain). Halaman ditulis sesuai urutan notebook; cover boleh dipilih. `Bagikan` menaruh salinan PDF sementara di cache aplikasi (yang lebih lama dari sehari dibuang saat membagikan berikutnya) dan hanya memberi aplikasi tujuan izin baca file itu.

## Cadangan dan pemulihan

- `Pengaturan` > `Buat cadangan` menghasilkan `Nulis-cadangan-YYYY-MM-DD-HHmm.zip`. Simpan di luar aplikasi (Download, Drive) supaya selamat kalau aplikasi dihapus.
- Isi: folder, notebook (termasuk di Sampah), halaman, goresan, teks dan foto halaman, bookmark, favorit, foto cover, PDF impor.
- Tidak ikut: setelan alat, warna favorit, tema, tab terbuka.
- `Pulihkan` **menambahkan** sebagai data baru; data lama tidak diubah, jadi memulihkan dua kali menghasilkan salinan ganda. Gagal di tengah jalan tidak menyisakan data setengah.
- File **tidak dienkripsi**.
- `Cadangan otomatis` > `Pilih folder` (pemilih folder Android, tanpa izin penyimpanan; Android 11 ke atas tidak mengizinkan memilih akar penyimpanan atau folder Download itu sendiri, jadi buat subfolder): paling sering sekali per 24 jam, dibuat saat aplikasi ditinggalkan, isinya sama dengan cadangan manual, bernama `Nulis-otomatis-YYYY-MM-DD-HHmm.zip`. Selagi ditulis namanya berakhiran `-proses`; kalau gagal dihapus dan dicoba lagi saat aplikasi ditinggalkan berikutnya.
- Setelah sukses hanya 7 cadangan otomatis terbaru yang disimpan. File lain di folder itu (termasuk cadangan manual) tidak disentuh. `Matikan` tidak menghapus file yang sudah ada.
- Panel menampilkan `Terakhir: tanggal` atau `Gagal: pesan`. Android bisa menghentikan aplikasi di latar belakang sebelum cadangan selesai, jadi sesekali periksa tanggalnya.
- Batas: total 4 GiB, 1 GiB per PDF atau cover, 32 MiB per foto, 64 MiB goresan per halaman, 100.000 halaman. Cadangan dari versi yang lebih baru ditolak.

## Batasan

- Hanya Android; tanpa sinkronisasi atau kolaborasi.
- Pencarian hanya judul, belum bisa mencari tulisan tangan.
- Lasso hanya untuk goresan: tidak bisa diputar atau diseret ke halaman lain (pakai `Salin`/`Tempel`). Lasso dan penghapus tidak mengenai teks dan foto.
- Ubah ukuran lasso hanya untuk goresan utuh, bukan potongan hasil hapus sebagian.
- Papan klip lasso hanya di dalam aplikasi dan hilang saat aplikasi ditutup sistem.
- Latar PDF agak lunak pada zoom tinggi.
- androidx.ink masih alpha dan versinya dikunci.
- Belum ada rilis di Play Store.

## Build dan pasang

Butuh JDK 17 dan Android SDK platform 37.1. Gradle 9.4.1 sudah lewat wrapper (AGP 9.2.1, Kotlin 2.2.10). Lokasi SDK diatur lewat `ANDROID_HOME` atau `local.properties` (`sdk.dir=...`).

```
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Di Windows pakai `gradlew.bat`. APK dengan kunci tanda tangan berbeda tidak bisa menimpa yang terpasang, jadi perlu uninstall dulu. **Buat cadangan sebelum uninstall.**

### Kunci tetap (opsional)

Tanpa pengaturan, APK ditandatangani kunci debug bawaan komputer, yang berbeda di tiap komputer. Agar tetap sama, buat `keystore.properties` di akar proyek (tidak ikut git):

```
storeFile=nulis.jks
storePassword=...
keyAlias=...
keyPassword=...
```

`storeFile` relatif terhadap akar proyek atau path penuh (pakai `/`, bukan `\`). Dipakai untuk build debug dan release. Kalau file ini tidak ada, build berjalan seperti biasa. Simpan salinan keystore dan sandinya di tempat aman. Kalau kunci berbeda dari yang dipakai APK terpasang, pemasangan pertama tetap perlu uninstall.

### Tes

```
./gradlew testDebugUnitTest
```

Tes perangkat ada di `app/src/androidTest`.

> **Peringatan:** jangan jalankan `connectedAndroidTest` di perangkat yang berisi catatan, karena aplikasi beserta datanya ikut terhapus. Pasang APK aplikasi dan APK tes dengan `adb install -r`, lalu jalankan `adb shell am instrument -w id.nulis.test/androidx.test.runner.AndroidJUnitRunner`.

## Struktur kode

Semua di `app/src/main/java/id/nulis/`:

| File | Isi |
|---|---|
| `MainActivity`, `Tabs` | Activity, tab, tema |
| `NotebookList`, `NotebookRules` | Beranda; urut, seret, hapus |
| `NewNotebook`, `Cover` | Dialog notebook baru dan cover |
| `Editor`, `Toolbar`, `Tools` | Layar tulis, bar alat, setelan alat |
| `PagePanel`, `Viewport`, `History` | Panel halaman, ukuran dan zoom, undo |
| `Spike` | Brush, tekstur pensil, penghapus (nama warisan uji coba pena) |
| `Shapes`, `Lasso`, `Objects` | Bentuk otomatis, lasso, teks dan foto |
| `NulisDb`, `PageStore`, `PageCodec` | Database dan migrasi, simpan otomatis, format goresan |
| `Backup`, `Pdf`, `PdfExport`, `ImagePdfWriter` | Cadangan, impor dan ekspor PDF |
| `Icons`, `Glass` | Ikon dan efek kaca |

Lainnya: `app/schemas/` (skema Room), `app/src/test`, `app/src/androidTest`.

## Format data dan migrasi

- Room (SQLite): tabel `folder`, `notebook`, `page` (`idx` -1 = cover; kolom `strokes`, `bookmarked`, `pdf_page`, `ratio`, `objects`, `page_type`, `spacing_mm`). Foto cover di `filesDir/covers/`, PDF di `filesDir/pdf/`, foto halaman di `filesDir/images/`. Setelan di SharedPreferences `nulis`.
- Satuan halaman 0,1 mm dari pojok kiri atas halaman.
- Blob goresan: penanda `NULS`, versi 1; versi 2 (menambah geseran dx, dy) hanya ditulis bila potongan hasil hapus sebagian dipindah. Id tekstur `nulis-grain` tidak boleh diganti.
- Blob objek: penanda `NULO`.
- Zip cadangan versi 3 (versi 1 dan 2 masih bisa dipulihkan).
- Skema database versi 5. Migrasi hanya menambah: 1→2 folder, favorit, sampah, ukuran, orientasi, cover; 2→3 bookmark; 3→4 latar PDF; 4→5 teks dan foto. Tidak bisa turun versi.
- Aturan pengembangan: setiap kenaikan versi wajib punya `Migration`; jangan memakai `fallbackToDestructiveMigration`; nama enum tersimpan sebagai teks, jangan diganti.
