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
