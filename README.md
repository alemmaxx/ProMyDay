# ProMyDay

Satu app untuk urusan harian: saya, isteri, anak, kerja dan lain-lain.

Status: **APK ujian**. Semua skrin dalam `index.html` (web dan APK guna fail yang sama). Dalam pelayar ia bermula dengan data contoh, dalam APK ia kosong.

## APK

- `android/` ialah cangkerang Kotlin: alarm sebenar (`Alarms.kt`, `RingService.kt`), bacaan gambar nota dalam telefon (ML Kit), backup, dan kemas kini dalam app.
- Backup dikunci dengan password backup (PBKDF2 + AES-GCM). Yang automatik ditulis semula ke satu fail pilihan pengguna, dan satu salinan (`auto.pmd`) boleh dibawa oleh backup Google telefon.
- Cap jari: password utama disulitkan dengan kunci Android Keystore yang hanya terbuka selepas cap jari.
- `Widget.kt`: waktu solat seterusnya dan urusan hari ini, boleh ditanda terus. "Siap" pada notifikasi guna laluan yang sama (`takeDone`).
- Skrin hantar senarai alarm setahun ke depan (`sync()` ke `Native.plan`). Telefon simpan dan bunyikan sendiri, tanpa buka app.
- Setiap push ke `main` bina APK dan uji dalam telefon maya. Gambar ujian ada di branch `ci`.
- Secret: `PM_KEYSTORE_B64` dan `PM_KS_PASS`. Tanpa secret, tiada APK di Releases.
- Waktu solat rasmi e-Solat JAKIM: `tools/solat.py`, dikemas kini setiap bulan ke branch `data`.
- Tarikh Hijrah: kalendar JAKIM (`HM`, dan `solat/hijri.json`). Tarikh penting ada dalam `IS`.
- Kata hari ini: `KQ` ialah intipati ayat Al-Quran dalam ayat sendiri (bukan terjemahan rasmi), `KS` ialah kata semangat biasa. Tiada kitab lain.
- Cuaca: MET Malaysia melalui data.gov.my (CC BY 4.0).

## Keputusan reka bentuk

- Skrin utama ialah pilihan tab sahaja, tiada kalendar atau jadual.
- Jadual diedit dalam pop-up setiap tab, dan tidak wajib.
- Bahagian atas ialah langit kampung. Warnanya berubah setiap minit ikut waktu solat (`KF`), dan ikut cuaca (hujan, mendung, cerah).
- Jam bulat ialah matahari pada waktu siang dan bulan pada waktu malam. Titik pada bingkai ialah 5 waktu solat, titik merah ialah waktu seterusnya.
- Bar bawah: Solat, Alarm, Tambah, Beli, Simpanan.
- Teks dalam app pendek dan guna BM yang biasa dipakai di Malaysia.
- Simpanan perlu password utama setiap kali satu simpanan dibuka.

## Yang dah ada

| Tab | Isi |
|---|---|
| Saya | Kereta, Dokumen, Kesihatan, Duit, Rumah, Diri |
| Isteri | Tarikh Penting, Kesihatan, Nafkah, Dokumen, Bantu, Info |
| Anak | Profil setiap anak (Belum sekolah / Sekolah): Sekolah atau Jagaan, Kesihatan, Yuran, Barang, Aktiviti, Info |
| Kerja | Tugasan, Mesyuarat, Tuntutan, Cuti, Dokumen, Info |
| Lain-lain | Jemputan, Mak Ayah, Komuniti, Pinjam, Cuti dan Jalan, Raya |
| Belanja | Kategori, rekod setiap bulan, gaji dan baki |
| Bil | Tanda bayar terus masuk Belanja, boleh dibatalkan |
| Beli | Tanda barang, "Selesai beli", isi jumlah resit, terus masuk Belanja |
| Rutin | Alarm siap: Harian, Mingguan, Bulanan, Tahunan. Hidupkan sekali, ulang sendiri |
| Lagi | Simpanan, Kecemasan, Kalendar Cuti, Tarikh Luput, Laporan, Backup, Cuaca, Rutin, Solat |
| Lain | Alarm, Tab baru |

Setiap urusan boleh ada nota, tarikh, masa, ulangan, ingatan awal dan jenis bunyi.

## Belum siap

- [ ] Cuti (`CU`, `CS`) setakat 31 Disember 2027. Kemas kini setiap tahun. Cuti negeri belum ada.
- [ ] Uji alarm pada telefon sebenar (Xiaomi, Oppo, Vivo, Samsung).
- [ ] Minta ustaz semak `KQ`, dan tanya KDN (LPPPQ) sama ada perlu perakuan.
- [ ] Semak syarat guna e-Solat sebelum dijual.
- [ ] Simpanan (PBKDF2 + AES-GCM) belum disemak pakar keselamatan. Jangan simpan kata laluan sebenar lagi.
- [ ] Semak nama ProMyDay di Play Store, App Store dan MyIPO.

## Untuk yang menyambung kod

- Data disimpan dalam `localStorage`, kunci `proharian1` (nama lama, jangan tukar tanpa pindahkan data).
- Kumpulan dan pilihan siap ada dalam `G` dan `AK`: `[nama, ulang, ingat awal (hari)]`.
- Bahasa: tulis teks dalam BM. Terjemahan EN ada dalam `EN` (ayat tetap) dan `PT` (corak), ditukar semasa dipaparkan.
- Rutin ada dalam `RT`. Rutin harian ditanda `rt:1`, berbunyi tetapi tidak dikira sebagai urusan.
- Urusan anak dalam kumpulan `sekolah` dengan ulangan `k` ikut hari sekolah sebenar (`scOn`), jadi berhenti masa cuti.
- Kod ulangan: `d` hari, `k` Isnin-Jumaat, `w` minggu, `m` bulan, `q` 3 bulan, `h` 6 bulan, `y` tahun.

## Lokasi dan profil (Dis 2026)
- Skrin mula: Lelaki/Wanita, Berkahwin/Belum, Ada anak/Tiada. `S.pf={j,nk,an}`; `setPf` tambah/buang tab, `RL()` tapis senarai Rutin, `GS()` pilih cepat. Tab pasangan sentiasa id `isteri` (nama Isteri atau Suami). Tab yang ada urusan tak dibuang.
- Lokasi: `NT.loc(ask)` -> `onLoc(st,lat,lon)`; kebenaran lokasi kasar sahaja, semasa app dibuka. Zon dan daerah dicari dalam telefon (`cari`, `web/daerah.json`), tiada data dihantar.
- `web/daerah.json` dibina oleh `tools/daerah.py` daripada sempadan daerah DOSM (data terbuka, CC BY 4.0). Kawasan khas (Genting, Tioman, Muadzam, Temengor dll.) dalam `ZK` ialah bulatan anggaran.
- Sumbangan: `SUMB` = `procentralizeapp.web.app/sumbangan/promyday`, dilencong (firebase.json ProCentralizeApp) ke bil `dnylmce7`: banyak bayaran, maklumat pembayar siap diisi, dibuat oleh `sumbangan.yml`. Tukar bil di situ, tak perlu APK baru. Kosong = Sokong Kami tak keluar.

## Cari Barang dan Scan tulisan (Dis 2026)
- `S.lf` = {id, n nama, p tempat, o nota, d, m, lk daerah, h hilang, ph}. Gambar dalam IndexedDB `ph` (`{img}`), ikut masuk ke backup berkunci. Gambar barang yang dipadam dibuang pada pembukaan app seterusnya (`lfClean`), supaya Batal masih boleh.
- `NT.look(id,b64)` -> `onLook`: label ML Kit (Inggeris) dipadan ke nama BM dalam `LB`. Label umum tidak dipadan.
- `scB(mod)` = butang Scan tulisan; `tek()` baca nama, nota, tarikh, masa, jumlah RM, telefon; `scFill()` isi borang. Mod: f urusan/bil, x luput, e nombor, r belanja, b senarai beli.
- `.github/cup.jpg`: gambar ujian dari scikit-image (CC0).

## Kemas (28 Dis 2026)
- Cuaca sekarang: `loadObs` ambil METAR stesen terdekat (aviationweather.gov, NOAA, domain awam) setiap 10 minit; hanya kod stesen dihantar. Hujan ditunjuk jika stesen dalam 20 km lapor hujan. Ramalan MET Malaysia kekal di halaman Cuaca sahaja dan tak pernah menurunkan hujan pada langit. Pengguna boleh betulkan (`S.wo`, sejam).
- Bil tiada tarikh: sekali sebulan, pilihan alarm (hari bulan dan masa). Bayar menandakan semua bulan tertunggak.
- Masa alarm: `tmB` + `data-tm` (id urusan, atau r<nombor> untuk Rutin).
- Tiada mesej selepas simpan atau padam. Padam terus hilang; hanya Padam tab dan padam profil anak perlu ditekan dua kali. `QT` = mesej yang disenyapkan.
- Muka depan: 4 petak sebaris, muat satu skrin pada telefon 740 px ke atas.
- Akan datang (`upc`): cuti umum ikut negeri, tarikh Islam, cuti sekolah, tarikh penting sendiri (tahunan atau ingat awal 7 hari ke atas), barang luput. 2 acara; 3 jika yang ketiga dalam 14 hari atau rapat dengan yang kedua.
- Pilih banyak: `SM`, `selR` (baris setiap halaman), `selUI`, `smdel`. Untuk urusan, bil, beli, belanja, Cari Barang dan Tarikh Luput. Belanja daripada bil yang dipadam mengembalikan bil itu sebagai belum bayar.
- Baki (`kira`): gaji `S.gj` tolak belanja bulan ini (termasuk bil dah bayar) tolak bil belum bayar. `S.gh` = sorok di muka depan.
- Reset bulanan: `S.rd` = hari mula bulan kira (0 = kalendar biasa), `S.rk` = bulan kira terakhir direset. Belanja, bil, baki dan Laporan ikut `pk()`. Urusan tanpa jadual kembali belum siap (`autoRe`).
- Kunci app: `Native.lockInit/lockSet`, ikut kunci telefon (BiometricPrompt, WEAK atau DEVICE_CREDENTIAL). Hidup sendiri selepas skrin mula. Minta semula selepas 1 minit di luar app (10 minit semasa memilih gambar atau fail). Simpanan kekal dengan password utama.
- Pangkah dan Back telefon: `bk()` balik satu langkah (`nav`), bukan terus ke muka depan.
- Hari Ini (`hari`): urusan hari ini, yang lewat dan bil belum bayar dalam satu senarai. Dibuka dari kiraan di muka depan.
- Duit tambahan: `S.inc`, dikira dalam `gaji()` untuk bulan kira semasa. Kuantiti: `S.sh[].q`, `S.sp[].q` dan `u` (harga seunit), `a` ialah jumlah.
- Skrin kunci: lukisan sendiri siang dan malam, dibina oleh `tools/kunci.py`.
- Arah kiblat (`kiblat`, butang tengah): bearing dikira dalam telefon, `Native.compassOn` -> `onKompas(darjah, ketepatan, uT)`. Tambah cepat dipindah ke kotak Tambah di muka depan.
- Memasak (`masak`): menu `S.mn`, bahan siap dalam `MS`, kuantiti ikut bilangan orang (`mQ`), `pB` baca "Telur 2 biji". Masuk senarai beli sebagai `S.sh[].z={q,u}`; bahan dan unit yang sama digabung.
- Lagu alarm: `Song` (Alarms.kt) simpan salinan lagu dalam `files/songs/<kunci>`: `all`, `solat` atau id urusan. Elemen ke-4 dalam `plan.n` ialah kunci lagu. Tak termasuk dalam backup.
- Insurans (`insurans`): `S.ins`. Tarikh perbaharui masuk peringatan, Akan Datang (`exs()`). Bayaran bulanan boleh jadi bil (`bl`). Kad perubatan dipapar dalam Kecemasan ikut orang.
- Kongsi (`kongsi`): `shI()` senaraikan semua info, `shE/shD` bina dan baca link (deflate + base64url selepas #), `RV` menapis setiap medan yang diterima. Page link: ProCentralizeApp `kongsi/promyday/`, `wellknown/assetlinks.json` (cap jari sijil APK). Simpanan (password) tak dikongsi.
- Kongsi album (Kenangan) ke telefon dekat: `WifiShare.kt`, QR + WiFi terus, AES-GCM dengan kunci sekali guna, tanpa internet. Scan QR: `web/jsqr.js` (jsQR, Apache 2.0).
- QR kongsi: `web/qr.js` (qrcode-generator, MIT), dimuat bila perlu sahaja.
- Kitaran haid (`kitaran`, `S.kt`): di tab Saya untuk wanita, di tab Isteri untuk lelaki berkahwin (`kOK`, `xT`). Kaedah kalendar; anggaran sahaja.
- Nak Makan Apa (`makan`, `FD`, `S.mk`) dan Idea Keluar Berdua (`dating`, `DT`): senarai dalam app, carian dibuka dalam app peta telefon (`Native.map`).
- Scan senarai: `scL` (tajuk masakan, simbol, tarikh, kuantiti), `shAdd`, `toMn`. Scan insurans: `insR` cari label dan nilai; scan kedua digabung. Screenshot: baris status telefon dibuang dalam `tek`.
- Had bulanan hantar guna ID: setiap telefon tambah anggaran KB pada `q/<yyyymm>`; pada 9 GB gambar dan PDF berhenti sampai bulan depan (had percuma Google 10 GB). Perlu `firebase/rules.json` terkini.
- Pasangan: `S.par` dan `pmd-sy`; Stok Rumah dan Beli Barang disegerakkan (hanya barang yang berubah, masa ubah terakhir menang) guna talian ID yang sama.
- Latar skrin alarm: `python3 tools/alarm.py` lukis `al_*.webp`; `alB` dalam `index.html` pilih ikut nama, kumpulan dan tab.
