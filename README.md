# DualBridge

پل پروکسی محلی **Shadowsocks (AEAD)** و **VLESS (TCP / WS / TLS)** برای اندروید که بدون اشغال اسلات `VpnService` اجرا می‌شود تا امکان استفاده هم‌زمان از **ExpressVPN** (یا OpenVPN Connect / هات‌اسپات) فراهم باشد.

---

## ساخت APK با GitHub Actions

### ۱) بیلد خودکار Debug APK (بدون نیاز به هیچ تنظیمی)
1. پروژه را در یک مخزن (Repository) گیتهاب آپلود کنید.
2. پس از هر `push` روی شاخه `main` یا `master` (یا اجرای دستی از تب **Actions → Build Debug APK → Run workflow**)، فایل APK به‌صورت خودکار ساخته می‌شود.
3. از صفحه اجرای Workflow در بخش **Artifacts** فایل **`DualBridge-debug-apk`** را دانلود، اکسترکت و روی گوشی نصب کنید.

> فایل `debug.keystore.base64` توسط workflow به‌طور خودکار به `debug.keystore` تبدیل می‌شود (و در صورت نبود آن یک کلید موقت تولید می‌شود).

### ۲) بیلد نسخه Release (امضاشده)
برای ساخت APK نسخه Release از طریق workflow **`Build Release APK`**:

1. یک کلید امضا با alias برابر `upload` بسازید:
   ```bash
   keytool -genkeypair -v -keystore my-upload-key.jks -keyalg RSA -keysize 2048 -validity 10000 -alias upload
   ```
2. خروجی Base64 کلید را بگیرید:
   - در Linux / macOS:
     ```bash
     base64 -w 0 my-upload-key.jks
     ```
   - در Windows PowerShell:
     ```powershell
     [Convert]::ToBase64String([IO.File]::ReadAllBytes("my-upload-key.jks"))
     ```
3. در تنظیمات مخزن گیتهاب (**Settings → Secrets and variables → Actions**) این ۳ Secret را اضافه کنید:
   - `RELEASE_KEYSTORE_BASE64`: متن Base64 فایل `.jks`
   - `STORE_PASSWORD`: رمز Keystore
   - `KEY_PASSWORD`: رمز کلید `upload`
4. از تب **Actions → Build Release APK → Run workflow** بیلد را اجرا کنید (یا یک تگ مثل `v1.0.0` push کنید تا APK به‌طور خودکار در بخش **Releases** قرار بگیرد).

---

## بیلد محلی با Gradle
```bash
chmod +x gradlew
./gradlew :app:assembleDebug
```
خروجی در مسیر `app/build/outputs/apk/debug/` ساخته می‌شود.
