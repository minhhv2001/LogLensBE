# LogLensBE

Maven / Java 8 / Spring Boot 2.7.18.

## Cấu hình

Mở src/main/resources/application.properties: toàn bộ URL Oracle, username, password, JPA/Hibernate, HikariCP, port và context path đều ghi trực tiếp tại đây, cùng kiểu với GPG. Không dùng biến ORACLE_*, file cfg hoặc Run Configuration riêng.

File thật giữ local, Git chỉ có application.properties.example. Maven loại application.properties khỏi resources của JAR. Khi chạy từ thư mục project, ứng dụng tự đọc file nguồn này từ ngoài JAR.

Clone mới: copy application.properties.example thành application.properties rồi điền thông tin DB.

```powershell
.\mvnw.cmd clean verify
java -jar target/loglensbe-1.0.0.jar
```

IntelliJ chạy com.loglens.LogLensApplication, working directory là thư mục project, dùng JDK 8. Khi deploy nơi khác truyền --spring.config.additional-location=file:/duong-dan/application.properties.

Health: http://localhost:1703/loglens/api/actuator/health. Oracle ddl-auto=none; test dùng H2 riêng trong bộ nhớ.

## Phân loại và dữ liệu trang chủ

- LL_ERROR_LOG.ENVIRONMENT: TEST, STAGING, PRODUCTION trên từng log; cùng ID_PROJECT có đủ ba môi trường. PROD/PRO được chuẩn hóa về PRODUCTION khi nhận giá trị trong entity.
- LL_AI_ANALYSIS.SEVERITY: CRITICAL, HIGH, MEDIUM, LOW, UNKNOWN; SEVERITY_REASON là CLOB lưu lý do phân loại. UNKNOWN gồm kết quả chưa đủ thông tin, không tự coi là MEDIUM.
- LlErrorLogDao hỗ trợ search/searchAnalyzed lọc thêm môi trường + severity, và dashboard tổng hợp tổng lỗi, đã phân tích, trạng thái Dev và số lỗi từng mức độ theo dự án/môi trường/thời gian. DTO là DashboardSummary.
- Chưa triển khai endpoint dashboard hoặc luồng gọi AI; worker AI sau này phải điền severity/reason khi lưu kết quả. Schema vẫn 6 bảng, không có FOREIGN KEY.
