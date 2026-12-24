; Насбкунандаи «Атлас — касса» барои Windows (Inno Setup 6)
#define AppVer "2.0.0"
#ifdef GH_RUN
  #define AppVerFull AppVer + "." + GH_RUN
#else
  #define AppVerFull AppVer
#endif

[Setup]
AppId={{6C1E4E2B-5E3A-4C2B-9D6F-A71A5A7C0B21}
AppName=Атлас — касса
AppVersion={#AppVerFull}
AppVerName=Атлас — касса {#AppVerFull}
AppPublisher=Атлас
AppPublisherURL=https://atlas-kassa.vercel.app/
AppSupportURL=https://atlas-kassa.vercel.app/
DefaultDirName={autopf}\Atlas Kassa
DefaultGroupName=Атлас
DisableProgramGroupPage=yes
DisableDirPage=auto
PrivilegesRequired=lowest
UsePreviousAppDir=yes
OutputDir=..\out
OutputBaseFilename=atlas-setup
Compression=lzma2/max
SolidCompression=yes
WizardStyle=modern
WizardImageFile=wiz-164.bmp,wiz-328.bmp
WizardSmallImageFile=small-55.bmp,small-110.bmp
SetupIconFile=atlas.ico
UninstallDisplayIcon={app}\AtlasKassa.exe
UninstallDisplayName=Атлас — касса
VersionInfoVersion={#AppVer}.0
VersionInfoDescription=Атлас — касса (насбкунанда)
VersionInfoProductName=Атлас — касса
MinVersion=6.1sp1
CloseApplications=no

[Languages]
Name: "ru"; MessagesFile: "compiler:Languages\Russian.isl"

[CustomMessages]
ru.Extra=Иловагӣ:
ru.DesktopIcon=Нишона дар мизи корӣ (Desktop)
ru.SilentPrint=Чеки фурӯш бе тиреза ба принтери асосии Windows чоп шавад
ru.AutoStart=Касса бо оғози Windows худкор кушода шавад
ru.FullScreen=Пурраэкран кушода шавад (барои моноблок ва сенсорӣ)
ru.Launch=Кассаи «Атлас»-ро кушоед

[Tasks]
Name: "desktopicon"; Description: "{cm:DesktopIcon}"; GroupDescription: "{cm:Extra}"
Name: "silentprint"; Description: "{cm:SilentPrint}"; GroupDescription: "{cm:Extra}"
Name: "autostart"; Description: "{cm:AutoStart}"; GroupDescription: "{cm:Extra}"; Flags: unchecked
Name: "fullscreen"; Description: "{cm:FullScreen}"; GroupDescription: "{cm:Extra}"; Flags: unchecked

[Files]
Source: "..\build\AtlasKassa.exe"; DestDir: "{app}"; Flags: ignoreversion
Source: "..\build\AtlasKassa.exe.config"; DestDir: "{app}"; Flags: ignoreversion skipifsourcedoesntexist
Source: "atlas.ico"; DestDir: "{app}"; Flags: ignoreversion

[INI]
Filename: "{app}\atlas.ini"; Section: "app"; Key: "silent_print"; String: "1"; Tasks: silentprint
Filename: "{app}\atlas.ini"; Section: "app"; Key: "silent_print"; String: "0"; Tasks: not silentprint
Filename: "{app}\atlas.ini"; Section: "app"; Key: "fullscreen"; String: "1"; Tasks: fullscreen
Filename: "{app}\atlas.ini"; Section: "app"; Key: "fullscreen"; String: "0"; Tasks: not fullscreen

[Icons]
Name: "{autoprograms}\Атлас — касса"; Filename: "{app}\AtlasKassa.exe"; IconFilename: "{app}\atlas.ico"; Comment: "Кассаи «Атлас»"
Name: "{autodesktop}\Атлас — касса"; Filename: "{app}\AtlasKassa.exe"; IconFilename: "{app}\atlas.ico"; Tasks: desktopicon
Name: "{userstartup}\Атлас — касса"; Filename: "{app}\AtlasKassa.exe"; IconFilename: "{app}\atlas.ico"; Tasks: autostart

[Run]
Filename: "{app}\AtlasKassa.exe"; Description: "{cm:Launch}"; Flags: nowait postinstall skipifsilent

[UninstallRun]
Filename: "{sys}\taskkill.exe"; Parameters: "/F /IM AtlasKassa.exe"; Flags: runhidden; RunOnceId: "StopHelper"

[Code]
// «Ёвар»-и нусхаи пешина файлро банд медорад — пеш аз насб мебандем (равзанаи касса кушода мемонад)
function PrepareToInstall(var NeedsRestart: Boolean): String;
var R: Integer;
begin
  Exec(ExpandConstant('{sys}\taskkill.exe'), '/F /IM AtlasKassa.exe', '', SW_HIDE, ewWaitUntilTerminated, R);
  Sleep(400);
  Result := '';
end;
