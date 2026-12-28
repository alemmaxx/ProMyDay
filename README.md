# ProMyDay

Satu app untuk urusan harian: saya, isteri, anak, kerja dan lain-lain.

Status: **contoh (prototaip)**. Semua kod dalam `index.html`, tiada langkah build. Buka terus dalam pelayar.

## Keputusan reka bentuk

- Skrin utama ialah pilihan tab sahaja, tiada kalendar atau jadual.
- Jadual diedit dalam pop-up setiap tab, dan tidak wajib.
- Bahagian atas ialah langit kampung yang bertukar ikut waktu: pagi, siang, senja, malam.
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
| Belanja | Kategori, bajet, rekod setiap bulan |
| Bil | Tanda bayar terus masuk Belanja, boleh dibatalkan |
| Beli | Tanda barang, "Selesai beli", isi jumlah resit, terus masuk Belanja |
| Lain | Solat, Alarm, Simpanan, Tab baru |

Setiap urusan boleh ada nota, tarikh, masa, ulangan, ingatan awal dan jenis bunyi.

## Belum siap

- [ ] Waktu solat masih contoh. Perlu data rasmi JAKIM ikut zon.
- [ ] Alarm berbunyi semasa halaman dibuka sahaja. Perlu APK Android.
- [ ] Simpanan (PBKDF2 + AES-GCM) belum disemak pakar keselamatan. Jangan simpan kata laluan sebenar lagi.
- [ ] Cap jari, sekat screenshot dan backup bersulit.
- [ ] Pilihan "Suami / Isteri" semasa mula guna.
- [ ] BM | EN.
- [ ] Semak nama ProMyDay di Play Store, App Store dan MyIPO.

## Untuk yang menyambung kod

- Data disimpan dalam `localStorage`, kunci `proharian1` (nama lama, jangan tukar tanpa pindahkan data).
- Kumpulan dan pilihan siap ada dalam `G` dan `AK`: `[nama, ulang, ingat awal (hari)]`.
- Kod ulangan: `d` hari, `k` Isnin-Jumaat, `w` minggu, `m` bulan, `q` 3 bulan, `h` 6 bulan, `y` tahun.
