# Silent Guard: مراجعة الكود (Audit)

**التاريخ:** 2026-12-02
**الأداة:** ECC agents (`kotlin-reviewer` و`code-reviewer` و`security-reviewer`)، ومعاهم تحليل يدوي لمشكلة أزرار الصوت.
**النتيجة:** ⛔ مينفعش ينزل للمستخدمين قبل ما تتصلح بنود الـ HIGH والـ CRITICAL.

كل المسارات في الملف ده جوه `app/src/main/java/com/example/`.
أي بند مكتوب جنبه **"محتاج اختبار"** معناه إن سببه مرجّح من قراءة الكود، بس لازم يتأكد بالتجربة على موبايل حقيقي.

---

## القسم 0: أزرار الصوت مش شغالة والبرنامج في الخلفية (طلب جديد)

### الخلاصة

- **والبرنامج مفتوح:** `MainActivity.dispatchKeyEvent` بيستلم ضغطة الزرار نفسها (`KeyEvent`) مباشرة، وبمصدر واحد. عشان كده الكشف بيشتغل.
- **والبرنامج في الخلفية:** مفيش أي Android API رسمي يدّي التطبيق ضغطات أزرار الصوت. فالـ `HardwareTriggerService` بيحاول **يستنتج** الضغطة بطرق غير مباشرة. الطرق دي بتعدّ الضغطة الواحدة أكتر من مرة، وبتطلّع ضغطات وهمية، وده بيبوّظ التسلسل.
- **وحتى لو الكشف اشتغل:** بدء تسجيل فيديو أو صوت من الخلفية ممنوع غالبًا على Android 14 وما بعده (targetSdk 36). فالـ trigger هيفشل أو يعمل crash.
- **علامة واضحة إن فيه حتة ناقصة:** الحل الصح كان متخطط له ومتعملش. فيه نص وصف لخدمة Accessibility في `res/values/strings.xml:50`، ودالة `setAccessibilityActive` في `HardwareTriggerController.kt:91`، بس **مفيش `AccessibilityService` في الكود ولا في الـ Manifest خالص**.

### الأسباب بالتفصيل

**BG-1 [CRITICAL] مفيش مصدر موثوق لضغطات الأزرار في الخلفية**

الخدمة بتعتمد على 3 مصادر غير مباشرة، وكلها بتشتغل في نفس الوقت:

| المصدر | المكان | المشكلة |
|---|---|---|
| `MediaSession` مع `VolumeProvider` (remote) | `service/HardwareTriggerService.kt:319-387` | النظام بيوجّه زرار الصوت للـ session دي بس لو هي الـ session الأعلى أولوية. لو أي تطبيق تاني فيه ميديا (يوتيوب أو سبوتيفاي مثلًا) شغّال أو اشتغل بعدها، بتخسر الأزرار. وده بيختلف من جهاز لجهاز ومن شركة لشركة (**محتاج اختبار**). |
| Broadcast اسمه `VOLUME_CHANGED_ACTION` | `:497-527` | broadcast مخفي ومش API رسمي. بيشتغل بس لو مستوى الصوت **اتغير فعلًا**. لو الصوت على أعلى أو أقل درجة، الضغطة مش بتتحسب. |
| `ContentObserver` على `Settings.System` | `:389-442` | النظام بيحفظ قيمة مستوى الصوت بعد حوالي 500ms من الضغطة، فالمصدر ده بيوصل متأخر. |

**BG-2 [HIGH] الضغطة الواحدة بتتحسب مرتين (مؤكد من الكود)**

- الـ broadcast بيبلّغ عن الضغطة فورًا.
- بعدها بحوالي 500ms، الـ `ContentObserver` بيبلّغ عن **نفس الضغطة** تاني. ده لأن `lastStreamVolumes` بيتحدّث بس من جوه الـ observer، والـ broadcast مش بيحدّثه.
- الـ debounce في `HardwareTriggerController.kt:158` مدته 100ms بس، فمش بيمسك المرة التانية. ومهلة الكاشف بين الضغطات 700ms، فالضغطة المكررة بتتحسب كأنها خطوة جديدة.
- مثال: المستخدم يضغط `DOWN-UP-DOWN`، فالكاشف يشوف `DOWN, DOWN, UP, UP, DOWN, DOWN`. النتيجة إن الفيديو مش بيشتغل، وممكن يشتغل تسلسل الصوت `UP_UP_DOWN` بالغلط.
- **ليه شغال والبرنامج مفتوح؟** لأن `dispatchKeyEvent` بيستلم `KeyEvent` حقيقي مرة واحدة على `ACTION_UP`.

**BG-3 [HIGH] ضغطات وهمية من "توسيط" الصوت**

- `centerStreamVolumes` في `:444` والكود اللي في `:411-420` بيعملوا `setStreamVolume` لما الصوت يوصل لأقل أو أعلى درجة.
- الاستدعاء ده نفسه بيطلّع `VOLUME_CHANGED_ACTION`، فبيتحسب كأنه ضغطة `UP` أو `DOWN` من المستخدم.
- كمان بيتحسب ضغطة وهمية أول ما الخدمة تبدأ.
- وبيغيّر صوت الرنة وصوت المكالمة للمستخدم من غير ما يطلب (ده موجود في القسم 2).

**BG-4 [HIGH] حتى بعد الكشف، التسجيل ممنوع يبدأ من الخلفية**

- `HardwareTriggerController.kt:243-252` بيعمل `startForegroundService(RecordingService)`، والخدمة دي نوعها `camera|microphone`.
- على Android 12 وما بعده، بدء foreground service من الخلفية بيطلّع `ForegroundServiceStartNotAllowedException`.
- على Android 14 وما بعده، الخدمات من نوع camera أو microphone محتاجة "while-in-use"، يعني التطبيق يكون ظاهر أو عنده استثناء.
- الاستدعاء ده جوه `CoroutineScope(Dispatchers.IO)` ومفيش try/catch، فالتطبيق بيعمل crash، وخدمة الـ trigger نفسها بتقع معاه.

**BG-5 [MEDIUM] إدارة البطارية عند الشركات المصنّعة**

- شاومي وسامسونج وهواوي وأوبو بيقفلوا الـ foreground services حتى لو `START_STICKY`.
- الكود مش بيطلب `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`، ومش بيوجّه المستخدم لإعدادات الـ autostart.
- (**محتاج اختبار** على الأجهزة المستهدفة.)

**BG-6 [MEDIUM] لما الشاشة مقفولة**

- لما الشاشة مطفية، Android مش بيبعت أزرار الصوت لأي تطبيق تقريبًا، إلا لو فيه ميديا شغالة فعلًا.
- الـ `AudioTrack` الصامت في `:460` محاولة للالتفاف على ده، ونتيجتها بتختلف من جهاز لجهاز (**محتاج اختبار**).

### الحلول المقترحة (القرار ليك)

| الخيار | الوصف | الاعتمادية | المخاطر |
|---|---|---|---|
| **A. AccessibilityService** (موصى به) | خدمة فيها `canRequestFilterKeyEvents=true`، وبتستلم `onKeyEvent` لكل ضغطة حقيقية على `VOLUME_UP`/`VOLUME_DOWN`. تبقى مصدر واحد بس، وتشيل المصادر التلاتة القديمة. | عالية والشاشة شغالة أو مقفولة. مع الشاشة المطفية بتختلف حسب الجهاز. | Google Play بيطلب تبرير لاستخدام Accessibility في غير غرضه، ولازم يتعرض على المستخدم إفصاح واضح (prominent disclosure). المستخدم لازم يفعّلها بإيده من الإعدادات. ممكن كمان تساعد في BG-4، لأن التطبيق اللي عنده accessibility service مفعّلة ممكن ياخد استثناء من قيود البدء من الخلفية (**محتاج اختبار**). |
| **B. إصلاح الطريقة الحالية** | مصدر واحد بس (`VolumeProvider` لوحده، أو broadcast مع تحديث `lastStreamVolumes`). يشيل التوسيط. debounce لكل stream وقيمة. يطلب استثناء من توفير البطارية. | متوسطة إلى ضعيفة، وبتختلف حسب الجهاز والتطبيقات التانية. | أقل مجهود، بس مش مضمون. |
| **C. البديل لـ BG-4** | بدل ما يبدأ التسجيل مباشرة: إشعار full-screen أو tile، أو يفتح Activity شفافة لثانية (لو الاستثناء متاح) عشان التطبيق يبقى "ظاهر"، وبعدها يبدأ التسجيل. | متوسطة. | تجربة الاستخدام: ممكن حاجة تبان على الشاشة. |

**الترتيب المقترح:** A، ثم C كاحتياطي لو التسجيل لسه بيترفض، ثم try/catch حوالين كل `startForegroundService`.

---

## القسم 1: الأمان (`security-reviewer`)

| # | الخطورة | المشكلة | المكان |
|---|---|---|---|
| S1 | CRITICAL | في وضع الـ decoy أو "قفل الخزنة بس"، الإعدادات بتسمح تشيل أو تغيّر الـ PIN من غير الـ PIN الحالي، فالخزنة الحقيقية بتتفتح. | `ui/screens/SettingsScreen.kt:1707,1723,1939` |
| S2 | HIGH | زرار البصمة بيقبل قفل الجهاز (`DEVICE_CREDENTIAL`) وبصمة أي حد مسجّل على الموبايل، حتى لو البصمة مقفولة في الإعدادات. | `ui/screens/AppLockScreen.kt:283`، `security/AppSecurityManager.kt:170,428` |
| S3 | HIGH | تخمين الـ PIN بلا حد. عداد المحاولات الغلط بيرجع صفر مع كل restart. الآلة الحاسبة بتجرب آخر 4 أرقام مع كل ضغطة، فممكن تجرب كل الـ PINs في سلسلة واحدة طويلة. | `AppLockScreen.kt:73`، `CalculatorDisguiseScreen.kt:110` |
| S4 | HIGH | `allowBackup=true` وقواعد الـ backup فاضية، فالتسجيلات والـ hashes بتاعة الـ PIN بتطلع في الـ cloud backup وفي نقل البيانات لجهاز تاني. | `AndroidManifest.xml:29`، `res/xml/data_extraction_rules.xml` |
| S5 | HIGH | الـ PIN متخزن كـ SHA-256 مرة واحدة بـ salt ثابت، فبيتكسر في أقل من ثانية. | `security/AppSecurityManager.kt:335` |
| S6 | MEDIUM | الخزنة بتفضل مفتوحة بعد ما البرنامج يروح للخلفية في وضع "قفل الخزنة بس". | `ui/navigation/AppNavigation.kt:69` |
| S7 | MEDIUM | الملفات متخزنة من غير تشفير، مع إن البرنامج بيقول "encrypted vault". | `storage/StorageRepository.kt:37` |
| S8 | MEDIUM | الـ panic wipe ناقص: مش بيمسح النسخ اللي اتصدّرت، ولا بيوقف التسجيل الشغال، وبيكتب في الـ log، وبيشتغل على الـ UI thread. | `StorageRepository.kt:462` |
| S9 | MEDIUM | الـ decoy بيكشف نفسه: الداشبورد بيعرض أرقام الخزنة الحقيقية، وفيه كارت مكتوب فيه "Decoy PIN: ACTIVE". | `ui/screens/DashboardScreen.kt:204`، `SettingsScreen.kt:2104` |
| S10 | MEDIUM | الـ Quick Settings tile بيوقف التسجيل من شاشة القفل. | `service/QuickRecordTileService.kt:36` |
| S11 | MEDIUM | الـ SOS عمره ما بيتنفذ: `triggerEmergencyAlert` مفيش حد بيستدعيها. وحتى لو اتنادت، بتفتح تطبيق الرسائل بس ومش بتبعت. | `emergency/EmergencyAlertManager.kt:39` |
| S12 | LOW | الـ logs في الـ release فيها أرقام تليفونات ومسارات ملفات، والـ minify مقفول. | متفرقة |
| S13 | LOW | مفيش `FLAG_SECURE`، فممكن تتاخد screenshots أو تسجيل شاشة. | `MainActivity.kt` |
| S14 | LOW | التنكر كآلة حاسبة مش بيرجع بعد أول فتح. | `MainActivity.kt:144` |
| S15 | LOW | لو اتحط Gemini key في `.env` هيتبني جوه الـ APK. | `app/build.gradle.kts` |

---

## القسم 2: جودة الكود Kotlin/Android (`kotlin-reviewer` و`code-reviewer`)

| # | الخطورة | المشكلة | المكان |
|---|---|---|---|
| K1 | HIGH | `stopSelf()` بيتنفذ قبل `startForeground()`، فالتطبيق بيعمل crash. | `service/EmergencyPhotoService.kt:78,109`، `service/EmergencyAudioService.kt:75`، `service/RecordingService.kt:138`، `service/HardwareTriggerService.kt:79` |
| K2 | HIGH | `startForegroundService` من الخلفية جوه coroutine من غير try/catch، فبيعمل crash (مرتبط بـ BG-4). | `trigger/HardwareTriggerController.kt:221,263`، `audio/EmergencyAudioRecordingController.kt:297` |
| K3 | HIGH | بدء الخدمة عند تشغيل الجهاز بنوع `mediaPlayback` ممنوع على Android 15. | `service/HardwareTriggerService.kt:175` |
| K4 | HIGH | الـ Quick Settings tile بيبطّل يشتغل بعد أول مرة تقفل فيها اللوحة، لأن الـ scope بيتعمله cancel ومش بيترجع. | `service/QuickRecordTileService.kt:273` |
| K5 | HIGH | الـ ViewModels معمولة بـ constructor عادي، فمش بتتنضف أبدًا وفيه leaks. | `MainActivity.kt:79` |
| K6 | HIGH | أول ما البرنامج يفتح، الداشبورد بيبان لحظة قبل شاشة القفل. | `MainActivity.kt:164`، `ui/viewmodel/MainViewModel.kt:48` |
| K7 | HIGH | `MediaRecorder` مش بيتعمله release لو حصل error، فالمايك بيفضل محجوز. | `service/EmergencyAudioService.kt:97,146` |
| K8 | HIGH | خدمة الـ trigger شغالة من غير ما المستخدم يفعّلها، وبتغيّر صوت الرنة والمكالمات، وماسكة wake lock لمدة 24 ساعة. | `service/HardwareTriggerService.kt:135,444`، `data/datastore/AppPreferences.kt:57,319` |
| K9 | HIGH | هزة واحدة بتبعت أمر START مرتين، لأن فيه كاشفين هز شغالين في نفس الوقت والخدمة مش بتتجاهل الأمر التاني. | `MainActivity.kt:228`، `service/RecordingService.kt:107` |
| K10 | HIGH | الـ thumbnails بتتحمّل بالدقة الكاملة في cache ملوش حد، فبيحصل OutOfMemoryError. | `storage/StorageRepository.kt:246`، `ui/viewmodel/VaultViewModel.kt:61` |
| K11 | MEDIUM | `ListenableFuture.get()` على الـ main thread، فممكن يحصل ANR. | `service/RecordingService.kt:205`، `ui/screens/CameraScreen.kt:167` |
| K12 | MEDIUM | `unbindAll()` في خدمة الصور بيطفّي الـ preview بتاع الكاميرا. | `service/EmergencyPhotoService.kt:153` |
| K13 | MEDIUM | إعادة المحاولة بعد الـ error ملهاش حد، فممكن تفضل تلف في loop. | `service/RecordingService.kt:349` |
| K14 | MEDIUM | الضغطة الواحدة بتتحسب أكتر من مرة (نفس مشكلة BG-2). | `service/HardwareTriggerService.kt`، `MainActivity.kt:238` |
| K15 | MEDIUM | الصور المعدّلة بتطلع مقلوبة لأن اتجاه الـ EXIF مش متقري. | `media/MediaProcessor.kt:327` |
| K16 | MEDIUM | فلتر إنهاء المكالمة مش بيشتغل لأن `READ_PHONE_STATE` مش متعرّفة في الـ Manifest. | `service/HardwareTriggerService.kt:195` |
| K17 | LOW | `unbindAll` بيتنفذ على IO مش على Main، وزرار Stop مش متضاف للإشعار، و`MediaMuxer` فيه leak، وإعدادات الـ build فيها مشاكل (الـ debug keystore مش موجود)، وصلاحيات الـ location مش مستخدمة، والـ tests قليلة. | متفرقة |

---

## ترتيب التنفيذ المقترح

1. **القسم 0:** AccessibilityService (الخيار A)، وتشيل المصادر الوهمية، وتحط try/catch حوالين كل بدء لخدمة (BG-1 لحد BG-4، ومعاها K1 وK2 وK8).
2. **الأمان الحرج:** S1 لحد S5.
3. **الاستقرار:** K3 لحد K7 وK9 وK10.
4. **باقي البنود:** MEDIUM وبعدها LOW.
