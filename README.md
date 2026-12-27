# FixCare POS — Native Android App (WebView ഇല്ല)

Second-hand mobile sales + repair service-ന് വേണ്ടിയുള്ള **100% native** Android app.
ഇതിൽ **WebView ഇല്ല** — പൂർണ്ണം Java + Android native widgets (SQLite storage).
ഒരു സാധാരണ Android app പോലെ ഫോണിൽ ഇൻസ്റ്റാൾ ചെയ്യാം (സ്വന്തം ഐക്കൺ, fullscreen).

## App-ൽ ഉള്ളത്
- 🛒 Mobile / accessory **sale** (profit സഹിതം)
- 🧾 Sale, Repair screens-ൽ വേർതിരിച്ച **New** / **List** sections; പഴയ sale അല്ലെങ്കിൽ repair edit ചെയ്ത് വീണ്ടും save ചെയ്യാം.
- 🔄 Stock-ൽ നിന്ന് sale item തിരഞ്ഞെടുക്കാം — വിൽപ്പന വിജയിച്ചാൽ quantity സ്വയം കുറയും; manual items-ഉം ചേർക്കാം.
- 🔧 Phone **repair job** (parts cost + service charge, Pending/Delivered/Cancelled), due dates, warranty, history, and customer update sharing
- 🧰 Repair intake: select common issues, enter extra complaint notes, and record each microphone, earpiece, speaker, camera, charging, display, touch, button, and Wi-Fi check as Working / Not working / Not checked.
- 📷 Attach multiple repair-condition photos from camera or gallery; remove unwanted photos before saving. Repair photos are included in database backups.
- 🔐 With customer consent, save a PIN/pattern and Apple/iCloud account ID (never an Apple password). Access details are encrypted on-device, excluded from AI and backups, and erased on Delivered, Cancelled, or Clear All Data.
- ✨ A draggable floating AI chat button is available throughout the app, with voice-to-text question entry.
- 👥 **Local accounts & roles** — Owner, technician, and cashier accounts; PBKDF2 password hashes; role-limited screens; auto-lock after 30 seconds; optional biometric unlock on Android 9+.
- 📄 **Receipts & exports** — Share sale/repair receipt PDFs; export sales, stock, repairs, and expenses as CSV.
- 📦 **Low-stock alerts & purchase history** — Set a minimum quantity and supplier when adding stock; see alerts and purchase history.
- 🔐 **Encrypted backup** — Password-protected AES-GCM database export; older unencrypted backups remain restorable.
- 🧠 **AI privacy controls** — Choose record categories and redact customer names, phone numbers, IMEIs, and consent names; optional spoken replies.
- 🔒 **Repair access expiry** — Choose a per-job expiration date for customer-consented access details; scheduled erasure and reminder; device-local role accounts only.
- 📦 **Stock** (mobile, accessory, spare part) — delete സഹിതം
- 💸 **Expense** ട്രാക്കിംഗ്
- 📈 **Reports** — Today / Week / Month / All profit
- 📒 **കണക്ക് Book** — personal accounts: എനിക്ക് കിട്ടാനുള്ളത് / ഞാൻ കൊടുക്കാനുള്ളത് (settle & delete സഹിതം)
- ⚙ Shop name / phone / address settings
- 🗑 Clear all data
- 💾 **Backup / Restore** — ഫോൺ മാറ്റുമ്പോൾ ഡാറ്റ കൈമാറാൻ
- 📷 **Scan** — barcode / IMEI ക്യാമറ കൊണ്ട് scan ചെയ്ത് ഫീൽഡിലേക്ക് ചേർക്കാം (Google ML Kit)
- 📱 **Stock phone photos** — പുതിയ stock item ചേർക്കുമ്പോൾ camera-യിൽ നിന്ന് ഫോട്ടോ എടുക്കുകയോ gallery-യിൽ നിന്ന് തിരഞ്ഞെടുക്കുകയോ ചെയ്യാം; stock list-ൽ preview കാണിക്കും, backup-ലും ഉൾപ്പെടും.
- ✨ **AI Business Assistant** — OpenAI അല്ലെങ്കിൽ OpenAI-compatible provider ചേർത്ത് sales, stock, repairs, expenses, ledger എന്നിവയെക്കുറിച്ച് ചോദിക്കാം.
- ഡാറ്റ ഫോണിൽ തന്നെ (SQLite, offline)

> Automatic Android cloud/device backup is disabled. Use the password-protected Backup / Restore flow to transfer business data; repair access details are excluded.

---

## ⚠️ APK build ചെയ്യാൻ — Android Studio ഇല്ലാതെ (GitHub Actions)

നിങ്ങൾക്ക് Android Studio ഇല്ലാത്തതിനാൽ, APK ബിൽഡ് ചെയ്യാൻ ഏറ്റവും എളുപ്പമുള്ള വഴി
**GitHub Actions** (സൗജന്യം, വെറും ഒരു ബ്രൗസർ മതി):

1. **github.com**-ൽ ഒരു സൗജന്യ account ഉണ്ടാക്കുക.
2. പുതിയ ഒരു repository ഉണ്ടാക്കുക (Private ആകാം).
3. ഈ `FixCareNative` ഫോൾഡറിലെ എല്ലാ ഫയലുകളും ആ repository-യിലേക്ക് upload ചെയ്യുക
   (GitHub-ൻ്റെ "Add file → Upload files" വഴി — `.github` ഫോൾഡറും ഉൾപ്പെടെ).
4. Upload കഴിഞ്ഞാൽ **Actions** ടാബിൽ "Build FixCare APK" തനിയെ ഓടും.
   (ഓടിയില്ലെങ്കിൽ: Actions → Build FixCare APK → "Run workflow" അമർത്തുക.)
5. Build പൂർത്തിയായാൽ ആ run-ന്റെ താഴെ **Artifacts**-ൽ നിന്ന്
   **FixCare-Android-APK** ഡൗൺലോഡ് ചെയ്യുക → അതിലെ `app-debug.apk` ഫോണിൽ install ചെയ്യുക.
   (ഫോൺ: Settings → "Install unknown apps" അനുവദിക്കുക.)

> ഇതിന് ആവശ്യം: ഒരു ബ്രൗസർ + സൗജന്യ GitHub account മാത്രം. Android Studio വേണ്ട.

## (ബദൽ) Android Studio ഉള്ള ആർക്കെങ്കിലും
Android Studio → Open → ഈ ഫോൾഡർ → **Build → Build APK(s)**.

## 💾 ഫോൺ മാറ്റുമ്പോൾ ഡാറ്റ കൈമാറാൻ (Backup / Restore)

പുതിയ ആപ്പിൽ **More → Backup & Restore** എന്നിടത്ത് രണ്ടു ബട്ടൺ ഉണ്ട്:

1. **Backup (Export)** അമർത്തുക → ഒരു password നിശ്ചയിച്ച് വീണ്ടും നൽകുക; ശേഷം സേവ് ചെയ്യാനുള്ള സ്ഥലം തിരഞ്ഞെടുക്കുക.
   **Google Drive** തിരഞ്ഞെടുത്താൽ encrypted backup Drive-ൽ സേവ് ആകും.
   ഫയൽ പേര്: `FixCare-backup-2026-12-27.fcbk` പോലെ.
2. പുതിയ ഫോണിൽ ആപ്പ് install ചെയ്ത് അതേ ഫയൽ Drive / WhatsApp-ൽ നിന്ന് തുറക്കുക.
3. **More → Backup & Restore → Restore (Import)** അമർത്തി ആ ഫയൽ തിരഞ്ഞെടുക്കുക; export സമയത്ത് ഉപയോഗിച്ച password നൽകുക.
   "Restore this backup?" എന്നു ചോദിക്കും → **Restore**.
4. ഇപ്പോൾ പഴയ ഫോണിലെ എല്ലാ sale, repair, stock, expense, കണക്ക് Book, settings-ഉം പുതിയ ഫോണിൽ വന്നു കഴിഞ്ഞു ✅

> കുറിപ്പ്: പഴയ ഫോണിലെ ഡാറ്റ മാറ്റിച്ചേർക്കില്ല — അത് പുതിയ ഫോണിലേക്ക് മാത്രം പകർത്തും.

## 📒 കണക്ക് Book (personal accounts)

വ്യക്തിപരമായ കണക്കുകൾ (ഷോപ്പ് sale/repair-ൽ നിന്ന് വേറെയായി) സൂക്ഷിക്കാൻ താഴെ **📒 Book** ടാബ് ഉണ്ട്:

- **കിട്ടാനുള്ളത് (To Receive)** — ആരിൽ നിന്ന് പണം കിട്ടാനുണ്ടോ (ഉദാ: കടം കൊടുത്തത്).
- **കൊടുക്കാനുള്ളത് (To Give)** — ആർക്ക് പണം കൊടുക്കാനുണ്ടോ (ഉദാ: കടം വാങ്ങിയത്).
- ഓരോ കണക്കിലും: **പേര്, തുക, phone, കുറിപ്പ്, തീയതി**.
- മുകളിൽ **ആകെ കിട്ടാനുള്ളത്**, **ആകെ കൊടുക്കാനുള്ളത്**, **Net Balance** കാണാം.
- **✓** അമർത്തിയാൽ ആ കണക്ക് "paid" ആകും (വരി strikethrough, total-ൽ നിന്ന് ഒഴിവാകും). **↺** അമർത്തിയാൽ തിരികെ.
- 🗑 അമർത്തി delete ചെയ്യാം. **All / കിട്ടാനുള്ളത് / കൊടുക്കാനുള്ളത്** എന്നു filter ചെയ്യാം.
- ഇതും Backup-ൽ ഉൾപ്പെടും — ഫോൺ മാറ്റുമ്പോൾ കണക്ക് Book-ഉം കൈമാറും.

## 🔍 Google Lens / Product Scan

**Google Lens** വേറെ ഒരു ആപ്പ് ആണ്. Google, മറ്റു ആപ്പുകൾക്ക് അതിന്റെ scan-result കിട്ടാൻ ഒരു public API നൽകുന്നില്ല.
അതിനാൽ Lens-ന്റെ scan ഫലം ഈ ആപ്പിലേക്ക് നേരിട്ട് കൊണ്ടുവരാൻ സാധിക്കില്ല.

പകരം, ഈ ആപ്പിൽ **Google ML Kit** (Google-ന്റെ തന്നെ on-device ML) ഉപയോഗിച്ച് **barcode / IMEI scan** ചെയ്യാം:
- **Sale / Stock / Repair** ഫോമിൽ IMEI ഫീൽഡിനു താഴെ **📷 Scan Barcode / IMEI** ബട്ടൺ ഉണ്ട്.
- അമർത്തിയാൽ ക്യാമറ തുറക്കും → ബാർകോഡ് / QR / IMEI സ്റ്റിക്കർ ഫോട്ടോ എടുക്കുക.
- സ്വയം scan ചെയ്ത് ഫീൽഡിൽ നിറയും. ഇന്റർനെറ്റ് വേണ്ട (on-device).
- **Stock → Add Stock Item**-ൽ **Take Photo** അല്ലെങ്കിൽ **Choose Photo** ഉപയോഗിച്ച് ഫോണിന്റെ ഫോട്ടോ ചേർക്കാം. ഫോട്ടോ stock item-നൊപ്പം സൂക്ഷിക്കും; stock list-ൽ thumbnail-ഉം backup-ൽ അതിന്റെ ഡാറ്റയും ഉൾപ്പെടും.
- **Repair → New Repair**-ൽ ഫോൺ condition-ന്റെ ഒന്നിലധികം ചിത്രങ്ങൾ attach/remove ചെയ്യാം. Common issue-കൾ തിരഞ്ഞെടുക്കാം, complaint notes എഴുതാം, ഓരോ component-ഉം Working / Not working / Not checked ആയി mark ചെയ്യാം.
- Repair job-ൽ due date, warranty end date നൽകാം; **History**, **Notify**, **Receipt** actions-ൽ timeline, preview/share customer update, PDF receipt എന്നിവ ലഭിക്കും.
- Lock PIN/pattern അല്ലെങ്കിൽ Apple/iCloud account ID രേഖപ്പെടുത്തുന്നതിന് മുമ്പ് customer-ന്റെ സമ്മതവും customer name-ഉം വേണം. PIN/pattern encrypted ആയി app-private, non-backup storage-ൽ സൂക്ഷിക്കും; AI-യിലേക്കോ backup-ിലേക്കോ അയക്കില്ല; Delivered/Cancelled അല്ലെങ്കിൽ per-job expiry date വന്നാൽ മായ്ക്കും. Apple ID password ഒരിക്കലും ചോദിക്കരുത്/നൽകരുത്. Consent timestamp രേഖപ്പെടുത്തും.
- **More → Local accounts & app lock**-ൽ Owner, Technician, Cashier account സൃഷ്ടിക്കാം. Owner എല്ലാ വിഭാഗങ്ങളും നിയന്ത്രിക്കും; Technician-ന് Repair; Cashier-ന് Sale, Stock മാത്രം. Password മറന്നാൽ Owner user list-ൽ നിന്ന് reset ചെയ്യാം. App 30 സെക്കൻഡ് background-ൽ കഴിഞ്ഞാൽ വീണ്ടും sign-in വേണം; optional biometric Android 9+ ആവശ്യപ്പെടുന്നു.
- **More → CSV exports**-ൽ Sales, Stock, Repairs, Expenses തിരഞ്ഞെടുക്കി CSV ഫയൽ സൃഷ്ടിക്കുക. Lists-ൽ **Receipt** ഉപയോഗിച്ച് PDF preview/share ചെയ്യാം.
- **Stock → Add Stock Item**-ൽ low-stock threshold, supplier ചേർക്കുക. Stock/Home-ൽ threshold-ൽ എത്തിയതോ താഴെയുള്ളതോ ആയ stock alert കാണാം; item-ിലെ **Purchases** ഉപയോഗിച്ച് purchase history പരിശോധിക്കാം.
- **More → Backup & Restore**-ൽ backup password നിശ്ചയിച്ച് encrypted backup export ചെയ്യാം. പഴയ unencrypted database backup-ുകളും import ചെയ്യാം; പുതിയ backup-ിന്റെ password നഷ്ടപ്പെട്ടാൽ അത് വീണ്ടെടുക്കാനാകില്ല.
- **More → AI Assistant**-ൽ AI data categories (Stock, Sales, Repairs, Expenses, Ledger), customer data redaction, spoken replies തിരഞ്ഞെടുക്കുക. തെരഞ്ഞെടുത്ത categories, redact setting ഓരോ request-ന് മുമ്പും കാണിക്കുന്ന confirmation-ൽ ഉൾപ്പെടും.
- **Cloud sync:** ഇപ്പോഴത്തെ app-ിൽ ഇല്ല. Local accounts ഒരേ ഫോണിനുള്ളതാണ്; പല ഫോണുകളും തമ്മിൽ live sync ചേർക്കാൻ backend തിരഞ്ഞെടുപ്പും server setup-ഉം പിന്നീട് വേണം.
- സ്ക്രീനിന്റെ floating **✨** ബട്ടൺ drag ചെയ്ത് മാറ്റാം; tap ചെയ്താൽ AI chat തുറക്കും. Mic വഴി ചോദ്യം dictate ചെയ്ത് അയയ്ക്കുന്നതിന് മുമ്പ് സാധാരണ AI confirmation കാണിക്കും.
- **More → Google Lens** ബട്ടൺ ഉപയോഗിച്ച് പ്രത്യേകം Lens ആപ്പും തുറക്കാം.

## ശ്രദ്ധിക്കുക
- Package name: `com.fixcare.pos` (വേണമെങ്കിൽ `app/build.gradle`-ൽ മാറ്റാം).
- minSdk 21 (Android 5.0+), targetSdk 34.
- ഡാറ്റ ഫോണിൽ തന്നെ (SQLite, offline). Backup / Restore വഴി ഫോൺ മാറ്റുമ്പോൾ ഡാറ്റ കൈമാറാം.
- AI ഉപയോഗിക്കുമ്പോൾ ഓരോ ചോദ്യത്തിനും മുമ്പ് സ്ഥിരീകരണം ചോദിക്കും. More → AI Assistant-ൽ തിരഞ്ഞെടുത്ത categories-ിലെ text records മാത്രം പോകും; redaction on ആണെങ്കിൽ customer name, phone, IMEI, consent name എന്നിവ മറയ്ക്കും; stock/repair photos, repair access details അയക്കില്ല. Provider API keys Android Keystore ഉപയോഗിച്ച് encrypt ചെയ്ത് app backup-ുകളിൽ നിന്ന് ഒഴിവാക്കിയിരിക്കുന്നു. AI provider-ുകൾക്ക് HTTPS base URL വേണം.
