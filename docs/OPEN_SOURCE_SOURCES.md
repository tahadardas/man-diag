# المصادر المفتوحة والتراخيص — OPEN_SOURCE_SOURCES

تمت مراجعة تراخيص المكتبات والمستودعات المفتوحة قبل الاعتماد عليها لضمان التوافق القانوني الكامل وعدم دمج أي شيفرة ذات ترخيص مقيد أو غير واضح.

## 1. المكتبات المدمجة فعلياً في التطبيق
| المكتبة | الترخيص | الغرض في التطبيق |
|---|---|---|
| Jetpack Compose & Material 3 (AndroidX) | Apache-2.0 | بناء واجهات المستخدم التفاعلية ورسوم Canvas |
| AndroidX Room + SQLite FTS4 | Apache-2.0 | قاعدة البيانات المحلية وفهرسة البحث النصي |
| AndroidX DataStore Preferences | Apache-2.0 | حفظ إعدادات المظهر واللغة وحجم الخط محلياً |
| Kotlinx Coroutines & Serialization JSON | Apache-2.0 | التنفيذ غير المتزامن وقراءة/تصدير JSON |
| ML Kit Text Recognition (Bundled) | Apache-2.0 / Google ML Kit ToS | قراءة أكواد الأعطال من الصور 100% دون إنترنت |
| Coil Compose | Apache-2.0 | تحميل الصور المحلية في بطاقات الورشة |
| IBM Plex Sans Arabic & JetBrains Mono | SIL Open Font License 1.1 | الخطوط المدمجة محلياً داخل `res/font/` |
| JUnit 4 & Robolectric | EPL-1.0 / MIT | الاختبارات المحلية واختبارات Robolectric JVM |

## 2. مستودعات J1939 / التشخيص المرجعية التي تمت مراجعة تراخيصها
| المستودع | الترخيص | القرار المعماري |
|---|---|---|
| `cantools/cantools` | MIT | مرجع لفهم بنية ملفات DBC (دعم استيراد DBC كملف مرجعي دون تشغيل Python داخل Android) |
| `nmfta-repo/pretty_j1939` | Apache-2.0 | مرجع لمعيار SAE J1939 SPN/FMI |
| `benkfra/j1939` | MIT | مرجع لبنية رسائل J1939 القياسية |
| `sqldelight/sqldelight` | Apache-2.0 | استلهام فصل النماذج (نُفذ التخزين محلياً بـ Room + KSP المتوافق مع AGP 9.1.1) |
| `AristarhUcolov/universal-diagnostic-tool` | AGPL-3.0 | **لم يتم نسخ أي شيفرة منه** بسبب قيود AGPL-3.0 |
| `typhoniks/Bosch-ECU-Pinout`, `jackm/j1939decode`, `arthithadee/J1939-DBC-Database` | بدون ترخيص صريح | **لم يتم نسخ أي ملفات منها**؛ اعتُبرت غير صالحة لإعادة التوزيع |
