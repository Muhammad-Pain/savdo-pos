; Насбкунандаи «Атлас Клуб» (Inno Setup 6)
#define AppVer "1.0.0"
#ifdef GH_RUN
  #define AppVerFull AppVer + "." + GH_RUN
#else
  #define AppVerFull AppVer
#endif

[Setup]
AppId={{B7C0E7B4-2B0E-4C57-9C0E-3C1B5C7A9D44}
AppName=Атлас Клуб
AppVersion={#AppVerFull}
AppVerName=Атлас Клуб {#AppVerFull}
AppPublisher=Атлас
AppPublisherURL=https://atlas-kassa.vercel.app/
AppSupportURL=https://atlas-kassa.vercel.app/
DefaultDirName={autopf}\Atlas Club
DisableProgramGroupPage=yes
DisableDirPage=yes
PrivilegesRequired=admin
OutputDir=..\out
OutputBaseFilename=atlas-club-setup
Compression=lzma2/max
SolidCompression=yes
WizardStyle=modern
WizardImageFile=wiz-164.bmp,wiz-328.bmp
WizardSmallImageFile=small-55.bmp,small-110.bmp
SetupIconFile=atlas.ico
UninstallDisplayIcon={app}\AtlasClub.exe
UninstallDisplayName=Атлас Клуб
VersionInfoVersion={#AppVer}.0
VersionInfoDescription=Атлас Клуб (насбкунанда)
VersionInfoProductName=Атлас Клуб
MinVersion=6.1sp1
CloseApplications=no

[Languages]
Name: "ru"; MessagesFile: "compiler:Languages\Russian.isl"

[Dirs]
Name: "{commonappdata}\AtlasClub"; Permissions: users-modify

[Files]
Source: "..\build\AtlasClub.exe"; DestDir: "{app}"; Flags: ignoreversion
Source: "..\build\AtlasClub.exe.config"; DestDir: "{app}"; Flags: ignoreversion skipifsourcedoesntexist
Source: "atlas.ico"; DestDir: "{app}"; Flags: ignoreversion

[Registry]
Root: HKLM; Subkey: "SOFTWARE\Microsoft\Windows\CurrentVersion\Run"; ValueType: string; ValueName: "AtlasClub"; ValueData: """{app}\AtlasClub.exe"""; Flags: uninsdeletevalue

[Icons]
Name: "{autoprograms}\Атлас Клуб"; Filename: "{app}\AtlasClub.exe"; IconFilename: "{app}\atlas.ico"

[Run]
Filename: "{app}\AtlasClub.exe"; Description: "«Атлас Клуб»-ро ҳозир оғоз кунед"; Flags: nowait postinstall skipifsilent

[UninstallRun]
Filename: "{sys}\taskkill.exe"; Parameters: "/f /im AtlasClub.exe"; Flags: runhidden; RunOnceId: "stop"

[UninstallDelete]
Type: files; Name: "{app}\club.ini"

[Code]
var
  Pass: TInputQueryWizardPage;

function HasOld: Boolean;
begin
  Result := FileExists(ExpandConstant('{autopf}\Atlas Club\club.ini'));
end;

procedure InitializeWizard;
begin
  Pass := CreateInputQueryPage(wpWelcome, 'Рамзи соҳибкор', 'Бо ин рамз қулфи компютер бе касса кушода ё барнома пӯшида мешавад.',
    'Ҳадди ақал 4 ҳарф ё рақам (лотинӣ). Ба мизоҷон нагӯед. Ҳангоми навсозӣ холӣ монед — рамзи пештара мемонад.');
  Pass.Add('Рамз:', True);
  Pass.Add('Такрор:', True);
end;

function GoodPass(S: String): Boolean;
var
  I: Integer;
begin
  Result := Length(S) >= 4;
  for I := 1 to Length(S) do
    if Pos(S[I], 'abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789') = 0 then
      Result := False;
end;

function NextButtonClick(CurPageID: Integer): Boolean;
begin
  Result := True;
  if CurPageID <> Pass.ID then
    Exit;
  if (Pass.Values[0] = '') and HasOld then
    Exit;
  if not GoodPass(Pass.Values[0]) then
  begin
    MsgBox('Рамз аз 4 ҳарфи лотинӣ ё рақам кам набошад.', mbError, MB_OK);
    Result := False;
  end
  else if Pass.Values[0] <> Pass.Values[1] then
  begin
    MsgBox('Рамзҳо якхела нестанд.', mbError, MB_OK);
    Result := False;
  end;
end;

function PrepareToInstall(var NeedsRestart: Boolean): String;
var
  R: Integer;
begin
  Exec(ExpandConstant('{sys}\taskkill.exe'), '/f /im AtlasClub.exe', '', SW_HIDE, ewWaitUntilTerminated, R);
  Result := '';
end;

procedure CurStepChanged(CurStep: TSetupStep);
var
  R: Integer;
  P: String;
begin
  if CurStep <> ssPostInstall then
    Exit;
  P := Pass.Values[0];
  if P = '' then
    P := ExpandConstant('{param:pass|}');
  if GoodPass(P) then
    if (not Exec(ExpandConstant('{app}\AtlasClub.exe'), '--setpass "' + P + '"', '', SW_HIDE, ewWaitUntilTerminated, R)) or (R <> 0) then
      SuppressibleMsgBox('Рамз сабт нашуд. Насбро такрор кунед.', mbError, MB_OK, IDOK);
end;
