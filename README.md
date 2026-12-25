# XemTrenXe v1.1.0 — Dự án Android xem YouTube dành cho ô tô

Ứng dụng xem YouTube tối ưu cho màn hình Android trên ô tô (`vn.canhan.xemtrenxe`), đã khắc phục triệt để lỗi màn hình đen / chỉ có tiếng không có hình và nâng cấp trọn bộ tính năng lái xe thông minh.

---

## 1. Các tính năng mới trong phiên bản v1.1.0

1. **Chọn chất lượng video (`Settings.kt`, `MainActivity.kt`, `PlaybackService.kt`)**
   - Nút chọn chất lượng ngay trên màn hình phát video: **Tự động (Auto)**, **1080p Full HD**, **720p HD**, **480p SD**, **360p Tiết kiệm 4G**.
   - Hiển thị trực tiếp độ phân giải đang phát thực tế (ví dụ `Auto (720p)`) và tự ghi nhớ lựa chọn cho các lần mở sau.
2. **Tự động phát video kế tiếp thông minh (`PlaybackService.kt`, `YouTube.kt`)**
   - Nút bật/tắt nhanh **Tự tiếp / Dừng cuối** ngay trên thanh điều khiển trình phát.
   - Khi bật: tự chuyển video kế tiếp trong danh sách; nếu phát đến bài cuối (hoặc mở 1 link chia sẻ lẻ), ứng dụng tự động tải danh sách **video liên quan trên YouTube** để nối tiếp liên tục.
3. **Nút tua nhanh / tua lùi 10 giây & chuyển bài lớn (`activity_main.xml`, `MainActivity.kt`)**
   - Cụm 4 nút kích thước lớn dễ chạm cho tài xế: **Tua lùi -10s**, **Video trước**, **Video tiếp theo**, **Tua nhanh +10s**, kèm nhãn phản hồi nổi giữa màn hình (`-10s` / `+10s`).
   - Bước tua chuẩn 10 giây đồng bộ cả trên `ExoPlayer`, thông báo media và phím vô lăng.
4. **Điều khiển phím vô lăng & núm xoay xe (`MainActivity.kt`, `PlaybackService.kt`)**
   - Hỗ trợ 2 tầng (cả khi mở app lẫn khi chạy nền qua `MediaSession`):
     - `Next` / `Channel+`: Video tiếp theo (tự lấy video liên quan nếu hết hàng đợi).
     - `Prev` / `Channel-`: Quay về đầu bài hoặc về video trước.
     - `Play/Pause` / `Headset`: Phát / Tạm dừng.
     - `Fast Forward` / `Rewind` / `Phím trái-phải`: Tua tới/lùi **±10 giây**.
     - `Voice Assist` / `Search`: Mở tìm kiếm bằng giọng nói tiếng Việt.
   - Giữ nguyên phím âm lượng (`Volume+/-`, `Mute`) cho hệ thống xe xử lý.
5. **Đồng hồ & Thời tiết theo GPS / Thành phố (`WeatherService.kt`)**
   - Sử dụng **Open-Meteo** (miễn phí, không cần API key), tự cập nhật mỗi 15 phút và có bộ nhớ đệm.
   - Ưu tiên lấy tọa độ **GPS của xe/điện thoại**, tự động chuyển sang thành phố dự phòng (12 tỉnh/thành phố Việt Nam, mặc định **Hải Phòng**) nếu chưa có GPS.
   - Hiển thị ở **2 vị trí trong app**: thanh dashboard đầu màn hình chọn video + HUD nhỏ gọn góc trên phải khi xem video (có nút ẩn/hiện riêng). Chạm vào thẻ thời tiết để đổi GPS / chọn thành phố / cập nhật ngay.
6. **Widget màn hình chính đầu Android ô tô (`CarWidgetProvider.kt`, `widget_car.xml`)**
   - Ghim trực tiếp lên màn hình chính xe (kích thước mặc định 4×2, kéo giãn tự do): hiển thị **đồng hồ lớn**, **ngày thứ**, **nhiệt độ + thời tiết**, **tên video đang phát** và **4 nút thao tác nhanh** (*Bài trước, Phát/Tạm dừng, Bài tiếp, Tìm giọng nói*).

---

## 2. Cấu trúc thư mục dự án

```text
XemTrenXe-Project/
├── .github/workflows/build-apk.yml           # Tự động build APK trên GitHub Actions miễn phí
├── README.md
├── .gitignore
├── settings.gradle.kts
├── build.gradle.kts                          # AGP 8.10.1 + Kotlin 2.1.0
├── gradle.properties
├── app/
│   ├── build.gradle.kts                      # v1.1.0 (minSdk 26, compileSdk 36, Media3 1.8.0)
│   └── src/main/
│       ├── AndroidManifest.xml               # MainActivity, CarActivity, PlaybackService, CarWidgetProvider
│       ├── java/vn/canhan/xemtrenxe/
│       │   ├── App.kt
│       │   ├── Settings.kt                   # Lưu cài đặt chất lượng, tự chuyển bài, HUD, GPS/thành phố
│       │   ├── WeatherService.kt             # Lấy thời tiết Open-Meteo + GPS + cache
│       │   ├── CarWidgetProvider.kt          # Widget đồng hồ, thời tiết & điều khiển media
│       │   ├── MainActivity.kt               # Giao diện chính, điều khiển phím vô lăng, chất lượng, tua 10s
│       │   ├── CarActivity.kt                # Activity cho màn hình xe / Android Auto
│       │   ├── PlaybackService.kt            # MediaSessionService + ExoPlayer (tự nối bài liên quan, ±10s)
│       │   ├── YouTube.kt                    # NewPipeExtractor + lấy video liên quan
│       │   ├── YtDataSource.kt
│       │   ├── Mpd.kt
│       │   ├── HttpDownloader.kt
│       │   ├── Library.kt
│       │   ├── Search.kt
│       │   ├── VideoAdapter.kt
│       │   ├── Video.kt
│       │   └── Track.kt
│       └── res/
│           ├── layout/ (activity_main.xml, item_video.xml, widget_car.xml)
│           ├── xml/car_widget_info.xml
│           ├── drawable/ (các icon vector ±10s, next/prev, đồng hồ, nền widget...)
│           ├── color/tab_text.xml
│           ├── mipmap-anydpi-v21/ic_launcher.xml
│           └── values/ (colors.xml, strings.xml, styles.xml)
├── apk/
│   ├── XemTrenXe_original.apk                # Bản APK gốc ban đầu
│   └── XemTrenXe_Fixed.apk                   # Bản APK v1.0.1 đã vá lỗi phát video sẵn cài ngay
└── patch_tools/                              # Bộ script Python vá & ký nhanh APK v1.0.1
```

---

## 3. Cách build ra file `.apk` phiên bản v1.1.0

### Cách 1: Build tự động miễn phí bằng GitHub Actions (không cần cài Android Studio)
1. Tạo một kho lưu trữ (Repository) mới trên [GitHub](https://github.com) (có thể để chế độ **Private**).
2. Tải toàn bộ nội dung thư mục `XemTrenXe-Project` lên nhánh `main` của kho GitHub đó.
3. Vào tab **Actions** trên GitHub → chọn workflow **Build XemTrenXe APK** (nếu chưa tự chạy thì bấm **Run workflow**).
4. Chờ khoảng 2–3 phút build xong, kéo xuống mục **Artifacts** và tải gói `XemTrenXe-APK-v1.1.0` về (bên trong có sẵn file `XemTrenXe-v1.1.0-release.apk` đã ký sẵn để cài lên đầu Android ô tô!).
   - *(Tùy chọn cho bản phát hành lâu dài)*: Nếu muốn ký bằng khóa riêng cố định, thêm 4 Secrets trong **Settings → Secrets and variables → Actions**: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.

### Cách 2: Mở trực tiếp bằng Android Studio trên máy tính
1. Cài đặt **Android Studio** (có sẵn JDK 17 & Android SDK).
2. Mở thư mục `XemTrenXe-Project/`.
3. Chờ Gradle đồng bộ thư viện xong → chọn **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
