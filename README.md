# PixelLens Launcher

تطبيق لانشر أندرويد مخصص لهواتف **Google Pixel** بنمط **Material You**، مع **فاحص محتويات الجهاز والنظام (Device Inspector)** مدمج داخل اللانشر، ودعم كامل للغتين **العربية والإنجليزية (RTL / LTR)**.

---

## تحميل التطبيق (APK)

اضغط مباشرة لتحميل ملف التثبيت **`PixelLensLauncher-debug.apk`** (حجم ~16 MB):

**[⬇️ تحميل PixelLensLauncher-debug.apk](https://github.com/monasr202710-star/PixelLensLauncher/raw/main/release/PixelLensLauncher-debug.apk)**

ثم:
1. افتح الملف على موبايل **Google Pixel**.
2. لو ظهر تنبيه **Install unknown apps**، فعّل السماح للمتصفح/مدير الملفات واضغط **Install**.
3. افتح **PixelLens Launcher** → انتقل لصفحة **فاحص الجهاز** → اضغط **إعدادات الشاشة الرئيسية** → اختر **PixelLens Launcher**.
4. داخل بطاقة **فحص محتويات الجهاز** اضغط **سماح بالوصول** لعرض أحجام الصور والفيديو والصوتيات والمستندات وأكبر الملفات.

---

## المميزات

- **الشاشة الرئيسية (Home Screen):** شفافة وتعرض خلفية Pixel مباشرة مع ألوان Material You الديناميكية (`dynamicDarkColorScheme` / `dynamicLightColorScheme`).
- **الساعة والتاريخ + الحالة:** ساعة Pixel مع نسبة البطارية وتبديل سريع بين **عربي / EN**.
- **شريط المفضلة (Dock):** تثبيت/إزالة أي تطبيق بالضغط المطوّل.
- **درج التطبيقات (App Drawer):** بحث فوري بالاسم أو الحزمة مع فلاتر (`الكل` / `المستخدم` / `الأكثر` / `النظام`).
- **فاحص الجهاز (Device Inspector):**
  - التخزين الداخلي (`Used` / `Free` / `Total`)
  - فحص الملفات عبر `MediaStore` (صور، فيديو، صوتيات، مستندات، APK وأرشيف)
  - قائمة **أكبر الملفات** مع فتح مباشر
  - مراقبة **RAM** و**البطارية** (النسبة، الشحن، الحرارة، الحالة)
  - مراجعة التطبيقات المثبتة وأكثر التطبيقات طلباً للصلاحيات الحساسة
  - مواصفات العتاد (`Model`, Android, Security Patch, CPU, Display)

## البناء من الكود المصدري

- Android SDK 35 (`minSdk 26`, `targetSdk 35`)
- Gradle 8.8 / AGP 8.5.2 / Kotlin 2.0.20 / Jetpack Compose BOM `2024.09.02`

```bash
gradle assembleDebug
```

الناتج يكون في:
`app/build/outputs/apk/debug/app-debug.apk`
