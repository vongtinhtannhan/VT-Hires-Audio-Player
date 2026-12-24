# VT Hires Audio Player

![VT Hires Audio Player](docs/assets/vt-hires-audio-player-banner.png)

Trình nghe nhạc cho Android, viết bằng Kotlin và Jetpack Compose. Phát nhạc trong máy, trên NAS (SMB/WebDAV) và từ máy chủ Navidrome; hỗ trợ USB DAC, lời bài hát đồng bộ và Android Auto.

> **English:** A Jetpack Compose music player for Android with local, SMB, WebDAV and Navidrome sources, USB DAC output, synced lyrics with on-device translation, and Android Auto support. The UI is available in Vietnamese and English. Licensed under Apache-2.0.

**[⬇ Tải bản APK mới nhất](https://github.com/vongtinhtannhan/VT-Hires-Audio-Player/releases/latest)** · Yêu cầu Android 7.1 (API 25) trở lên

## Tính năng

**Nguồn nhạc**
- Nhạc trong bộ nhớ máy, hoặc thư mục bạn chọn
- Chia sẻ SMB (mặc định SMB 2 trở lên) và WebDAV (hỗ trợ ghim chứng chỉ tự ký)
- Máy chủ Navidrome: đồng bộ thư viện, tải bài về máy, chọn luồng AAC 128 kbps

**Âm thanh**
- Định dạng: FLAC, ALAC, WAV, MP3, AAC/M4A, OGG, Opus, MKA/MP4
- USB Hi-Fi cho DAC cắm ngoài; chế độ **Strict** yêu cầu Android 14+ và DAC được hệ thống cấp `BIT_PERFECT`
- Equalizer 10 băng, ReplayGain (track/album), bỏ qua đoạn im lặng

**Thư viện và phát nhạc**
- Tìm kiếm không cần gõ dấu, sắp xếp, chọn nhiều bài
- Danh sách phát, nhập/xuất M3U8, yêu thích, tìm bài trùng
- Hẹn giờ tắt nhạc, dạng sóng trên thanh tua, giao diện sáng/tối/đen thuần

**Lời bài hát**
- Lời nhúng trong file và lời đồng bộ từ [LRCLIB](https://lrclib.net); karaoke theo từng từ với Enhanced LRC
- Lời nổi trên ứng dụng khác
- Dịch lời ngay trên máy bằng **Google Translate service** (ML Kit)

## Giới hạn

- Không phát DSD (DSF/DFF), APE, WMA và AIFF.
- Trạng thái `BIT_PERFECT` là do Android cấp; tín hiệu số tại DAC chưa được đo kiểm.
- Ogg/Opus và MP4 chưa đọc được lời nhúng.
- Một số thông báo trạng thái USB DAC mới chỉ có tiếng Việt.

## Quyền và dữ liệu

| Quyền | Dùng để |
| --- | --- |
| Đọc file âm thanh | Quét nhạc trong máy |
| Mạng | NAS, Navidrome, LRCLIB, tải gói ngôn ngữ dịch |
| Thông báo và dịch vụ nền | Điều khiển phát nhạc, quét và đồng bộ |
| Hiển thị trên ứng dụng khác | Lời nổi (tuỳ chọn) |

Khi tìm lời online, tên bài và thông tin bài hát được gửi tới LRCLIB. Việc dịch chạy trên máy; thư viện ML Kit có thể gửi số liệu chẩn đoán về Google theo điều khoản của ML Kit. Ứng dụng cho phép kết nối HTTP không mã hoá để dùng máy chủ trong mạng nội bộ, nên hãy dùng HTTPS khi truy cập qua Internet.

## Build từ mã nguồn

Cần Android Studio (hoặc JDK 17+), Android SDK 35, NDK 28.2.13676358 và CMake.

```bash
git clone https://github.com/vongtinhtannhan/VT-Hires-Audio-Player.git
cd VT-Hires-Audio-Player
./gradlew assembleDebug        # APK debug
./gradlew test lint            # kiểm thử và lint
```

Bản release chỉ được ký khi có file `keystore.properties` ở thư mục gốc (không đưa lên git):

```properties
storeFile=/duong/dan/toi/release.jks
keyAlias=...
storePassword=...
```

## Cấu trúc dự án

| Module | Nội dung |
| --- | --- |
| `app` | MainActivity, điều hướng |
| `core/*` | Model, tiện ích chung, cơ sở dữ liệu Room |
| `feature/*` | Trang chủ, thư viện, trình phát, cài đặt |
| `playback/*` | Dịch vụ Media3 và xử lý âm thanh native (C++) |
| `source/*` | Nguồn nhạc cục bộ và Navidrome |
| `baselineprofile` | Sinh Baseline Profile |

## Góp ý

Báo lỗi hoặc đề xuất tính năng tại [Issues](https://github.com/vongtinhtannhan/VT-Hires-Audio-Player/issues). Khi báo lỗi, vui lòng ghi phiên bản app, mẫu máy, phiên bản Android và DAC (nếu có).

## Giấy phép

Mã nguồn phát hành theo [Apache License 2.0](LICENSE). Thư viện bên thứ ba giữ giấy phép riêng, xem trong app tại *Cài đặt › Giấy phép mã nguồn mở*. Các logo và nhãn hiệu (Google Translate, Android Auto, Hi-Res Audio...) thuộc về chủ sở hữu tương ứng và không nằm trong giấy phép của dự án.
