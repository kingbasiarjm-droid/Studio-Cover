# Studio Cover

DAW sederhana Android untuk cover lagu: import musik, take vokal di layer terpisah,
EQ, reverb, mastering, export WAV. Minimal Android 8.0.

## Membuat APK

**Cara A - Android Studio (komputer):** Open folder ini, tunggu Gradle sync (butuh internet),
lalu Build > Build APK(s). Bila diminta Gradle wrapper, pilih Gradle 8.9.
APK ada di `app/build/outputs/apk/debug/app-debug.apk`.

**Cara B - GitHub (tanpa Android Studio):** buat repository, unggah semua isi folder ini
(termasuk folder tersembunyi `.github`), buka tab Actions > Build APK > Run workflow.
Setelah selesai, unduh `StudioCover-apk`, ekstrak, lalu pasang APK di HP.

## Cara pakai
1. Tab Cover > Import lagu (minus one / karaoke, maksimal 10 menit).
2. Pasang headphone (disarankan kabel).
3. Rekam Vokal. Tekan Selesai untuk menyimpan layer. Ulangi untuk layer lain.
4. Bila vokal terasa telat atau kecepatan, atur "Geser timing" (negatif = lebih cepat).
5. Atur EQ, Reverb, Master, lalu Export.

## Soal musik ikut terekam
Take vokal hanya berisi sinyal mikrofon; file musik tidak pernah dicampur ke dalamnya.
Tetapi mikrofon tetap menangkap suara di udara, jadi gunakan headphone, bukan speaker.

## Tes pemrosesan audio
    javac -d out app/src/main/java/com/studiocover/app/dsp/*.java tests/DspTest.java && java -cp out DspTest
