@echo off
echo ========================================
echo    ELEMENT DETECTOR SHORTCUT
echo ========================================
echo.
echo CACH SU DUNG ELEMENT DETECTOR (CAI THIEN):
echo.
echo 1. Vao Settings ^> Accessibility ^> Dịch vụ tự động TikTok
echo 2. Bat "Use Dịch vụ tự động TikTok"
echo 3. Nhan nut Volume Up (am luong) de mo Element Detector
echo 4. Hoac nhan accessibility button tren man hinh
echo 5. Element Detector se tu dong mo ngay lap tuc!
echo.
echo TINH NANG MOI:
echo - Khung vien ro rang hon voi mau sac phan biet
echo - So thu tu hien thi ro rang
echo - Thong tin element chi tiet hon
echo - De nhin va su dung hon
echo.
echo HOAC su dung ADB command:
echo.

adb shell am startservice -a com.tencongty.autobottiktok.SHOW_ELEMENT_DETECTOR

echo.
echo Element Detector da duoc mo!
echo Nhan nut "X Dong" de tat.
echo.
pause
