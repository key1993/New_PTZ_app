@echo off
echo Cleaning previous build...
call .\gradlew clean

echo Removing old CMake cache...
if exist app\.cxx rmdir /s /q app\.cxx
if exist app\build\intermediates\cxx rmdir /s /q app\build\intermediates\cxx

echo Building project...
call .\gradlew assembleDebug --info

echo Build completed!
pause
