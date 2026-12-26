# Nhắc Con — Quản lý thời gian xem TV qua Wi-Fi nội bộ

Repository gồm 2 ứng dụng Android độc lập (AGP 8.7.2, Kotlin 2.0.21, Compose Compiler 2.0.21, Java 17):
- `NhacConTV/`: Ứng dụng Android TV / Google TV (ViewBinding + XML D-Pad, NanoHTTPD cổng `8686`, Foreground Service, Overlay & Cảnh báo đỏ).
- `NhacConPhone/`: Ứng dụng điện thoại bố mẹ (Jetpack Compose, Material 3 Dark/Light, Retrofit2 + OkHttp + ViewModel).
- `.github/workflows/build-apk.yml`: Workflow GitHub Actions tự động build và xuất 2 file APK.

## 1. Đẩy lên GitHub & tải 2 file APK
```bash
git init
git add .
git commit -m "Initial commit: Nhac Con TV & Phone"
git branch -M main
git remote add origin https://github.com/<tai-khoan>/<ten-repo>.git
git push -u origin main
```
Sau khi push, vào tab **Actions** trên GitHub → chọn lần chạy **Build NhacCon APKs** mới nhất → tải 2 artifact:
- `NhacConTV-debug.apk`
- `NhacConPhone-debug.apk`

## 2. Cài đặt lên Samsung S24 Ultra
Chép `NhacConPhone-debug.apk` vào máy và mở để cài đặt (bật cho phép cài đặt từ nguồn không xác định nếu được hỏi).

## 3. Cài đặt & cấp quyền cho Sony TV / Google TV qua ADB
Trên TV: **Cài đặt → Hệ thống → Giới thiệu → nhấn 7 lần vào "Bản dựng"** để bật Tùy chọn nhà phát triển → bật **Gỡ lỗi USB / Gỡ lỗi qua mạng**.

Trên máy tính (cùng mạng Wi-Fi với TV):
```bash
adb connect <IP_CUA_TV>:5555
adb install -r NhacConTV/app/build/outputs/apk/debug/app-debug.apk

# Cấp quyền Hiển thị đè lên ứng dụng khác (Overlay)
adb shell appops set com.nhaccon.tv SYSTEM_ALERT_WINDOW allow

# Cấp quyền Usage Stats (đọc tên ứng dụng đang mở)
adb shell appops set com.nhaccon.tv GET_USAGE_STATS allow

# Mở ứng dụng Nhắc Con TV
adb shell am start -n com.nhaccon.tv/.ui.MainActivity
```

## 4. Kết nối sử dụng
1. Mở **Nhắc Con TV** → đặt mã PIN bố mẹ 4 số.
2. Ghi lại địa chỉ `IP:8686` và mã ghép nối 6 số (hiệu lực 5 phút).
3. Mở **Nhắc Con** trên Samsung S24 Ultra → nhập IP, Port `8686` và mã 6 số → nhấn **Ghép nối ngay**.
