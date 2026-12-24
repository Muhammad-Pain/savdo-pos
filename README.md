# Атлас Бозор ва Атлас Админ (Android)

Ду APK аз як лоиҳа (Trusted Web Activity): `tj.atlas.bozor` → `/market.html`, `tj.atlas.admin` → `/admin.html`.
Сайт дар Chrome пурра экран кушода мешавад; навигариҳо бе насби дубора меоянд. Chrome набошад — WebView.
Пайванди имзо бо сайт: `/.well-known/assetlinks.json` (бе он сатри суроға намоён мешавад).

Сохтан: GitHub Actions → шохаи `android-apps-build` (беимзо) → имзо бо `tools/sign-tv.sh` (репои Atlas).
Санҷиш дар эмулятор: APK-и имзошударо ба `signed/` гузоред ва push кунед.
