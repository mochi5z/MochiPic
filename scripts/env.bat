@echo off
rem MochiPic の開発ツールの場所（ほかの bat から call して使う）。すべて _tools\ の中に置き、C ドライブは使わない
for %%i in ("%~dp0..") do set "MP=%%~fi"
set "T=%MP%\_tools"
set "JAVA_HOME=%T%\jdk"
set "ANDROID_HOME=%T%\android-sdk"
set "ANDROID_SDK_ROOT=%T%\android-sdk"
set "ANDROID_USER_HOME=%T%\android-user"
set "ANDROID_AVD_HOME=%T%\android-user\avd"
set "GRADLE_USER_HOME=%T%\gradle-home"
rem 2026-11-15 PATH に " 付きの項目があると Gradle のテスト用プロセスが起動できないため、" を外す
set PATH=%PATH:"=%
set "PATH=%T%\jdk\bin;%T%\android-sdk\platform-tools;%T%\android-sdk\emulator;%PATH%"
set "AVD_NAME=MochiPic"
set "AVD_IMAGE=system-images;android-35;google_apis;x86_64"
set "APP_ID=com.mochipic.gallery"
