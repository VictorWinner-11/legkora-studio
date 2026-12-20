; Legkora Studio – NSIS Installer-Erweiterungen

!macro customInstall
  ; Datei-Assoziation für .legkora
  WriteRegStr HKCU "Software\Classes\.legkora" "" "LegkoraProject"
  WriteRegStr HKCU "Software\Classes\LegkoraProject" "" "Legkora Project"
  WriteRegStr HKCU "Software\Classes\LegkoraProject\DefaultIcon" "" "$INSTDIR\Legkora Studio.exe,0"
  WriteRegStr HKCU "Software\Classes\LegkoraProject\shell\open\command" "" '"$INSTDIR\Legkora Studio.exe" "%1"'
!macroend

!macro customUnInstall
  DeleteRegKey HKCU "Software\Classes\LegkoraProject"
!macroend
