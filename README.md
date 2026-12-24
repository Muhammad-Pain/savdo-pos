# Атлас — касса (Windows)

Барномаи Windows барои кассаи «Атлас». Насбкунанда (`atlas-setup.exe`) дар GitHub Actions сохта мешавад
ва дар https://atlas-kassa.vercel.app/atlas-setup.exe гузошта мешавад.

* `windows/Program.cs` — оғозкунанда: кассаро дар равзанаи алоҳидаи Edge/Chrome (`--app`) бо профили худ мекушояд.
* `windows/atlas.iss` — насбкунандаи Inno Setup (бе ҳуқуқи администратор).
* `windows/Bridge.cs` — «ёвар»: сервери маҳаллӣ (127.0.0.1:47611) барои чеку стикер (ду принтер), қуттии пул ва тарозуи COM. Танҳо ба сайти Атлас ҷавоб медиҳад.
* `windows/test.ps1` — санҷиши ёвар дар GitHub Actions (принтерҳои сохта, драйвер, Edge).
