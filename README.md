# LogLensBE

## Chuẩn bị môi trường trên máy Windows

Máy hiện tại đã có JDK 8 (Corretto 1.8.0_492); không cần cài thêm Java, Maven hoặc Tomcat. Maven Wrapper tự tải đúng Maven 3.9.9. Các helper chỉ đặt JAVA_HOME/PATH cho terminal đang chạy, không thay Java mặc định của các project khác.

```powershell
. .\tools\Use-Java8.ps1
.\mvnw.cmd clean verify
.\tools\Start-LogLensBE.ps1
```

Có thể truyền đường dẫn JDK: `. .\tools\Use-Java8.ps1 -JdkPath "D:\Java\jdk8"`. Helper tìm JDK 8 trong JAVA_HOME hoặc thư mục `.jdks` của người dùng. Trong IntelliJ chọn Project SDK và Maven Runner là JDK 8 đã cài; class chạy là `com.loglens.LogLensApplication`.

Copy `.env.example` thành `.env` để cấu hình local. `Start-LogLensBE.ps1` nạp file này; chạy Maven/JAR trực tiếp thì cần đặt biến môi trường trong terminal. `.env` không được đưa lên Git. Đổi cổng nhanh: `.\tools\Start-LogLensBE.ps1 -Port 8081`. Dùng `-SkipBuild` khi JAR đã build.

Phạm vi lần này: chuẩn bị môi trường, cấu hình và đẩy khung backend lên GitHub. Hiện chỉ có API thông tin/echo/health. Các biến AI/key/Firebase là chỗ cấu hình dành cho bước sau, **chưa triển khai nhận log, gọi AI hoặc push sang app**.

Hướng xử lý: hệ thống nguồn → LogLensBE nhận log → xử lý AI tại backend → lưu incident → thông báo / FCM → LogLensApp gọi API xem chi tiết. Khóa AI và service account giữ ở backend. Hợp đồng cần ghép nằm trong `docs/app-contract/`; đây là tài liệu mục tiêu, không phải API đã có trong khung này.

Xem `docs/INTEGRATION_PLAN.md` để nối tiếp phần nghiệp vụ.

Project Spring Boot dùng **Java 8**, mở và chạy trực tiếp trong IntelliJ IDEA.

## Cấu hình

| Mục | Giá trị |
|---|---|
| Tên | LogLensBE |
| Group ID / package gốc | `com.loglens` |
| Artifact ID | `loglensbe` |
| Phiên bản | `1.0.0` |
| Java | JDK 8 / 1.8 |
| Spring Boot | 2.7.18 |
| Build | Maven Wrapper 3.9.9 |
| Kiểu đóng gói | Executable JAR |
| Cổng mặc định | 8080 |

Spring Boot 2.7.18 được chọn vì hỗ trợ Java 8. Source và bytecode được cấu hình ở mức Java 8. Dùng các package `javax.validation`, phù hợp với Spring Boot 2.x.

Đây là bộ khung backend để bắt đầu phát triển LogLensBE: Spring Web, Bean Validation, Actuator, API mẫu và xử lý lỗi đầu vào. Chưa cấu hình database, đăng nhập hoặc nghiệp vụ phân tích log/AI. Không cần cài riêng Tomcat.

## Mở trong IntelliJ IDEA

1. Giải nén ZIP vào một thư mục, ví dụ `D:\Projects\LogLensBE`.
2. Trong IntelliJ, chọn **File → Open**, mở thư mục chứa `pom.xml`, chọn mở dưới dạng project nếu được hỏi.
3. Đợi IntelliJ tải dependencies Maven. Nếu chưa nhận Maven project, bấm chuột phải `pom.xml` → **Add as Maven Project**.
4. Vào **File → Project Structure → Project**, chọn **Project SDK = JDK 1.8**, **Language level = 8**. Nếu chưa có JDK 8, chọn **Add SDK / Download JDK**, chọn version 8.
5. Trong **Settings → Build, Execution, Deployment → Build Tools → Maven**, chọn dùng Maven Wrapper của project; chọn JDK 8 cho Maven Importer/Runner nếu IDE có các mục này.
6. Mở `src/main/java/com/loglens/LogLensApplication.java`, bấm nút Run cạnh `main()`.
7. Khi console hiện `Started LogLensApplication`, mở <http://localhost:8080/>.

Có thể Run class `main()` như một chương trình Java thông thường; không cần công cụ tạo project Spring riêng của IDE.

## Chạy bằng Terminal

Yêu cầu: cài **JDK 8**, đặt `JAVA_HOME` trỏ vào thư mục JDK và thêm thư mục `bin` vào `PATH`. Kiểm tra:

```text
java -version
```

Kết quả cần thể hiện `1.8.0_...`. Lần đầu dùng Maven Wrapper cần Internet để tải Maven và dependencies; không cần cài Maven riêng.

Windows PowerShell, đứng tại thư mục có `pom.xml`:

```powershell
.\mvnw.cmd spring-boot:run
```

macOS/Linux:

```bash
chmod +x mvnw
./mvnw spring-boot:run
```

Nếu máy đã có Maven tương thích:

```bash
mvn spring-boot:run
```

Dừng server bằng **Ctrl+C** hoặc nút Stop trong IntelliJ.

## API có sẵn

| Method | Đường dẫn | Công dụng |
|---|---|---|
| GET | `/` | Thông tin project và Java đang chạy |
| GET | `/api/v1/info` | Thông tin project và Java đang chạy |
| POST | `/api/v1/echo` | Gửi JSON mẫu, kiểm tra đầu vào, trả lại message |
| GET | `/actuator/health` | Tình trạng ứng dụng |
| GET | `/actuator/info` | Tên và phiên bản cấu hình |

Mở <http://localhost:8080/> sẽ nhận JSON có dạng:

```json
{
  "application": "LogLensBE",
  "version": "1.0.0",
  "javaVersion": "1.8.0_...",
  "message": "LogLensBE đang chạy.",
  "timestamp": "2026-12-11T02:00:00Z"
}
```

`javaVersion` và `timestamp` là giá trị thực tại thời điểm gọi API. Timestamp dùng UTC theo ISO 8601.

Thử Echo trong Postman: **POST** `http://localhost:8080/api/v1/echo`, Body → raw → JSON:

```json
{
  "message": "Xin chào LogLensBE"
}
```

Hoặc PowerShell:

```powershell
$body = @{ message = "Xin chao LogLensBE" } | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/v1/echo" -ContentType "application/json" -Body $body
```

macOS/Linux:

```bash
curl -X POST http://localhost:8080/api/v1/echo \
  -H 'Content-Type: application/json' \
  -d '{"message":"Xin chao LogLensBE"}'
```

`message` bắt buộc, không được toàn khoảng trắng, tối đa 2.000 ký tự. Đầu vào không hợp lệ trả HTTP 400. Endpoint này chỉ trả lại dữ liệu gửi lên, không lưu dữ liệu hay phân tích log.

## Vị trí code

| Đường dẫn | Vai trò |
|---|---|
| `src/main/java/com/loglens/LogLensApplication.java` | Class khởi động ứng dụng |
| `controller/AppController.java` | Nhận HTTP request, khai báo các API mẫu |
| `service/AppService.java` | Xử lý dữ liệu trả về |
| `dto/` | Các lớp request/response |
| `exception/` | Response lỗi và xử lý lỗi đầu vào chung |
| `src/main/resources/application.yml` | Tên app, cổng, mức log, Actuator |
| `src/test/java/com/loglens/AppControllerIntegrationTest.java` | Test API, validation và health check |
| `requests.http` | Request mẫu để chạy bằng HTTP Client hỗ trợ định dạng này |
| `pom.xml` | Java 8, Spring Boot và dependencies |

Các thư mục `controller`, `service`, `dto`, `exception` trong bảng nằm dưới `src/main/java/com/loglens/`. Thêm các controller/service mới dưới package gốc này để Spring tự quét bean.

## Build JAR và chạy

Windows:

```powershell
.\mvnw.cmd clean verify
java -jar target\loglensbe-1.0.0.jar
```

macOS/Linux:

```bash
./mvnw clean verify
java -jar target/loglensbe-1.0.0.jar
```

Nếu nhận thêm JAR đã build sẵn, chỉ cần JDK/JRE 8 và chạy `java -jar loglensbe-1.0.0.jar` tại nơi chứa JAR; không cần tải dependencies riêng cho JAR đó.

Chạy test riêng:

```powershell
.\mvnw.cmd test
```

## Đổi cổng

Sửa `server.port` trong `application.yml`, hoặc truyền lúc chạy:

```bash
java -jar target/loglensbe-1.0.0.jar --server.port=8081
```

Cũng có thể đặt biến môi trường `SERVER_PORT`. Code mặc định dùng 8080 nếu biến này không có.

## Lỗi thường gặp

| Lỗi | Cách xử lý |
|---|---|
| Không nhận lệnh `java` | Cài JDK 8, kiểm tra `JAVA_HOME` và `PATH` |
| IDE chọn nhầm Java | Chọn JDK 1.8 cho Project SDK và Maven Runner |
| `Port 8080 was already in use` | Dừng tiến trình đang dùng cổng hoặc chạy với `--server.port=8081` |
| Không tải được dependencies | Kiểm tra Internet/proxy, Reload Maven Project |
| Maven Wrapper chưa có quyền chạy trên Linux/macOS | Chạy `chmod +x mvnw` |
| Thấy lỗi 400 khi gửi Echo | Gửi JSON có trường `message` đúng điều kiện; đặt Content-Type là application/json |
| Gọi GET vào `/api/v1/echo` | Endpoint mẫu này nhận POST |

Xem kết quả kiểm tra của bản bàn giao trong `KIEM_TRA.md`.

Tài liệu chính thức về yêu cầu Java của phiên bản này: <https://docs.spring.io/spring-boot/docs/2.7.18/reference/html/getting-started.html>.
