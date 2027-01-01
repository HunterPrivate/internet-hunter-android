# راه‌اندازی مخزن خصوصی و ساخت APK

این پروژه از مخزن BULLX جداست. آن را در مخزن جدید و خصوصی منتشر کن.

## ۱) ساخت مخزن

در GitHub یک repository جدید با نام `internet-hunter-android` بساز و گزینه **Private** را انتخاب کن. مخزن را با README، License یا فایل اولیه مقداردهی نکن؛ باید خالی باشد.

## ۲) ارسال از Termux

فایل `INTERNET-HUNTER-ANDROID-SOURCE.zip` را در Downloads گوشی ذخیره کن و در Termux اجرا کن:

```bash
pkg update -y
pkg install -y git unzip
cd ~/storage/downloads
unzip -o INTERNET-HUNTER-ANDROID-SOURCE.zip
cd internet-hunter-project

git init -b main
git add .
git commit -m "Initial Internet Hunter Android source"
git remote add origin https://github.com/<GITHUB-USERNAME>/internet-hunter-android.git
git push -u origin main
```

به‌جای `<GITHUB-USERNAME>` نام کاربری GitHub خودت را قرار بده. احراز هویت را فقط از روش رسمی GitHub انجام بده؛ رمز، توکن یا کلید را داخل چت، فایل منبع یا دستورهای قابل‌اشتراک قرار نده.

## ۳) دریافت APK

بعد از Push، در همان مخزن وارد **Actions → Android build and test** شو. Workflow به‌طور خودکار تست‌ها و build را اجرا می‌کند. پس از سبزشدن کامل اجرا:

1. اجرای موفق را باز کن.
2. از بخش Artifacts فایل `internet-hunter-android-debug` را دریافت کن.
3. ZIP آرتیفکت را باز کن و `app-debug.apk` را روی گوشی نصب کن.

اگر Workflow قرمز شد، ابتدا لاگ اولین مرحله شکست‌خورده را بررسی کن. سبزشدن تست‌های محلی به معنی عبور از build اندروید نیست.

## ۴) نصب و استفاده

نسخه فعلی APK آزمایشی است و برای اتصال باید حداقل یک پروفایل معتبر از سرویس‌دهنده‌ای که به آن اعتماد داری وارد کنی. برنامه سرور رایگان یا کانفیگ آماده تولید نمی‌کند. اولین بار Android مجوز VPN را می‌پرسد؛ فقط در صورت تأیید خودت ادامه بده.
