# Klasik 8 — Android 8mm filmska kamera

Android aplikacija za snimanje videa koja u stvarnom vremenu (uživo u tražilu i izravno u `.mp4` datoteku) emulira **klasičnu 8mm (Regular 8 / Double 8 / Standard 8)** filmsku kameru iz 1950-ih i 1960-ih godina.

Prilagođena za moderne Android uređaje uključujući **Xiaomi 17T Pro (Android 17)** — čisti Kotlin + OpenGL ES 2.0/3.0 shader pipeline bez vanjskih nativnih biblioteka (100% kompatibilno s 16 KB veličinom memorijskih stranica).

---

## Značajke

### 1. Četiri autentične emulzije (kalibrirane prema stvarnim 8mm uzorcima)
- **`KODA 50` (Kodachrome 50D)** — bogate tamnocrvene/vermilion nijanse, duboka kobaltno plava, toplo medeno-zlatna žuta, kremasti bijeli tonovi i blago hladne sivo-plave sjene.
- **`KODA II` (Kodachrome II — interijer)** — izraženija kraljevska plava, topli tonovi kože, kremasto osvjetljenje i duboke crne sjene s hladnim plavkastim podtonom.
- **`AGFA 58` (Arhivska 1958)** — lagano izblijedjela emulzija (kao starije role), toplo zlatno-kremasto nebo i podignute prašnjavo plave sjene.
- **`TRI-X 8` (Tri-X 8mm C/B)** — klasični crno-bijeli film visokog kontrasta s izraženim srebrenim zrnom.

### 2. Autentična fizika klasičnog 8mm filma (zaključana na 16/18 fps!)
- **Korak snimanja 16 fps / 18 fps** (uz izbor 12 i 24 fps) — slika, zrno, podrhtavanje, treperenje, mrlje i crtice mijenjaju se zajedno točno jednim korakom po filmskom kadru (sprema se kao standardni `30 fps` MP4 kompatibilan sa svim galerijama i društvenim mrežama).
- **Krupnije organsko zrno** — Regular 8mm kadar (`4.8 × 3.5 mm`) je ~30% manji od Super 8 kadra (`5.79 × 4.01 mm`), pa je zrno vidljivije i taktilnije, najjače u srednjim tonovima.
- **Podrhtavanje (gate weave)** — dvostruki pomak okvira (spori drift + povremeni skokovi perforacije + mikro-rotacija).
- **Nečistoća i crne mrlje nepravilnog oblika** — proceduralne nepravilne tamne mrlje (manje i veće) te tanka zakrivljena vlakna koja se sporadično pojavljuju na 1–2 kadra.
- **Vertikalne crtice i ogrebotine** — tanke tamne (emulzijske) i povremene blijede linije koje se polako pomiču i trepere.
- **Treperenje i promjena svjetline (1–2 s)** — kombinacija brzog mehaničkog treperenja i sporijeg "disanja" ekspozicije koje na sekundu–dvije posvijetli ili potamni snimak.
- **Suptilna mekoća leće i halacija** — oštriji centar s blagim padom oštrine prema rubovima i toplom crvenkastom halacijom oko najsvjetlijih izvora (izbjegnuto pretjerano zamućenje kakvo nastaje na lošim YouTube digitalizacijama).

### 3. Okviri (Gate), zvuk i ugrađena arhiva
- Okviri: **4:3 Zaobljeni rubovi**, **Puni 4:3**, **Traka s perforacijom** (autentične veće kvadrataste rupice Regular 8mm filma!), **16:9**.
- Opcija **"Uvijek klasični horizontalni 4:3"** (čak i kad mobitel držiš uspravno).
- Zvuk: **Nijemo (autentično)**, **Zvuk motora 8mm** (sintetizirani rad opružnog mehanizma bez dozvole za mikrofon), **Mikrofon (vintage EQ)** i **Mikrofon (čisti)**.
- Ugrađena **Arhiva snimaka** (`Movies/Klasik8`) s pregledom, dijeljenjem i brisanjem.

---

## Kontrole u aplikaciji
- **Tap na tražilo**: fokus + mjerenje svjetla + klizač ekspozicije (`EV`).
- **Brzi zum gumbi** (`0.6× / 1× / 2× / 3×` ovisno o kamerama uređaja).
- **Filmski laboratorij (ikona klizača)**: 3 gotova profila (`Blago`, `Autentično`, `Stara rola`) i precizni klizači za svaki parametar uživo.

---

## Izgradnja (Build)
Potreban je JDK 17/21 i Android SDK (`platform 35`, `build-tools 35.0.0`):

```bash
gradle testDebugUnitTest assembleDebug
```

Izlazni APK:
```
app/build/outputs/apk/debug/app-debug.apk
```

Instalacija preko `adb`:
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```