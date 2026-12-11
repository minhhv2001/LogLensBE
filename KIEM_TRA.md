# Kết quả kiểm tra LogLensBE

Ngày kiểm tra: 11/12/2026.

| Hạng mục | Kết quả |
|---|---|
| JDK đã có trên máy, dùng build và chạy | Corretto 1.8.0_492 |
| Maven Wrapper | 3.9.9, bootstrap/chạy bằng Java 8 |
| Spring Boot | 2.7.18, giữ theo project gốc |
| `.mvn/wrapper/maven-wrapper.jar` | SHA-256 khớp wrapperSha256Sum trong properties |
| `clean verify` | BUILD SUCCESS |
| Integration test | 8 tests, 0 failures, 0 errors, 0 skipped |
| Bytecode ứng dụng | major version 52 (Java 8) |
| `tools/Use-Java8.ps1` | Tự chọn đúng JDK 8 đã cài |
| `tools/Start-LogLensBE.ps1 -SkipBuild -Port 18081` | Nạp `.env` và chạy executable JAR trên Tomcat thật |
| GET `/api/v1/info` | HTTP 200, tên LogLensBE và Java 1.8.0_492 |
| GET `/actuator/health` | HTTP 200, status UP |
| GET `/actuator/info` | HTTP 200, tên LogLensBE |
| POST `/api/v1/echo` | HTTP 200, giữ tiếng Việt và trim khoảng trắng ngoài |
| POST Echo toàn khoảng trắng | HTTP 400 |

JAR: `target/loglensbe-1.0.0.jar`. HTTP smoke test dùng cổng riêng 18081 để không chiếm cổng 8080 đang có thể được sử dụng. Server thử được dừng sau kiểm tra.

## Phạm vi

Đây là lượt chuẩn bị môi trường/cấu hình và đưa khung lên GitHub theo xác nhận của người dùng. JDK 8 và Maven đã có sẵn; không cần cài thêm database, broker hoặc Tomcat. Helper chỉ chỉnh biến môi trường của terminal đang chạy.

Hiện có thông tin ứng dụng, echo, validation và Actuator. Chưa có nhận exception, gọi AI, lưu incident, đăng nhập hay FCM thực tế. Biến AI/key/Firebase trong cấu hình chỉ dành cho giai đoạn sau. Tài liệu API trong `docs/app-contract/` là mục tiêu ghép với LogLensApp, không phải endpoint đã được khung này triển khai.

## Chạy lại

```powershell
. .\tools\Use-Java8.ps1
.\mvnw.cmd clean verify
.\tools\Start-LogLensBE.ps1
```

File `.env`, `.idea`, `target`, dữ liệu local và credentials không đưa lên Git. `.env.example` chỉ chứa biến rỗng/mặc định để hướng dẫn cấu hình.
