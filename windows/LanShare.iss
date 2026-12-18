[Setup]
AppId=LanShare.Local.Windows
AppName=局域网分享
AppVersion={#AppVersion}
DefaultDirName={localappdata}\Programs\LanShare
UsePreviousAppDir=yes
DefaultGroupName=局域网分享
DisableDirPage=auto
DisableProgramGroupPage=yes
PrivilegesRequired=lowest
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
CloseApplications=yes
CloseApplicationsFilter=LanShare.exe
RestartApplications=no
UninstallDisplayIcon={app}\LanShare.ico
SetupIconFile=LanShare.ico
OutputBaseFilename=LanShare-Windows-x64-Setup-v{#AppVersion}
Compression=lzma2/max
SolidCompression=yes
WizardStyle=modern
#ifdef SignBuild
SignTool=lanShare
SignedUninstaller=yes
SignedUninstallerDir={#SigningCache}
#endif

[Languages]
Name: "zhcn"; MessagesFile: "ChineseSimplified.isl"
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"; Flags: unchecked

[Files]
Source: "{#AppSource}"; DestDir: "{app}"; DestName: "LanShare.exe"; Flags: ignoreversion
Source: "LanShare.ico"; DestDir: "{app}"; Flags: ignoreversion

[Icons]
Name: "{userprograms}\局域网分享"; Filename: "{app}\LanShare.exe"; WorkingDir: "{app}"; IconFilename: "{app}\LanShare.ico"
Name: "{userdesktop}\局域网分享"; Filename: "{app}\LanShare.exe"; WorkingDir: "{app}"; IconFilename: "{app}\LanShare.ico"; Tasks: desktopicon

[Run]
Filename: "{app}\LanShare.exe"; Description: "{cm:LaunchProgram,局域网分享}"; Flags: nowait postinstall skipifsilent
