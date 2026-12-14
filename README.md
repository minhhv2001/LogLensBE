# LogLensBE

Backend Maven / Java 8 / Spring Boot 2.7.18, 6 entity + 6 Spring Data JPA repository cho Oracle. API hiện có info, echo, health; nghiệp vụ ingest/AI/đăng nhập/FCM sẽ thêm sau.

## Cấu hình

- src/main/resources/application.properties: Oracle datasource, JPA/Hibernate, HikariCP, port 1703, context path /loglens/api và banner (cùng cách tổ chức với GPG).
- src/main/resources/app_config.cfg: thông số ứng dụng, hiện có app.version; Spring nạp qua spring.config.import.
- config/app_config-local.cfg: URL/username/password riêng trên máy, không lên Git. Clone mới cần tạo file này với spring.datasource.url/username/password hoặc cấp ORACLE_JDBC_URL/ORACLE_USERNAME/ORACLE_PASSWORD qua môi trường.
- ddl-auto=none: dùng bảng và sequence đã có, không tự thay đổi DB.

## Build và chạy

Dùng JDK 8 (JAVA_HOME trỏ tới JDK 8 khi chạy terminal).

```powershell
.\mvnw.cmd clean verify
java -jar target/loglensbe-1.0.0.jar
```

IntelliJ: mở pom.xml, chọn JDK 8, chạy com.loglens.LogLensApplication; working directory là thư mục repo.
Health: http://localhost:1703/loglens/api/actuator/health

Các package Oracle theo bố cục GPG: com.loglens.oracle.dao, entity, repository, secondentity, secondrepository. Entity dùng Lombok, ví dụ LlProject/LlErrorLog; repository tương ứng LlProjectRepository/LlErrorLogRepository. DAO chứa truy vấn lọc/phân trang. Hai package second* là dự phòng, chưa cấu hình datasource thứ hai. Các package ứng dụng khác: controller, service, dto, exception. Test dùng H2 riêng trong bộ nhớ. SQL/note cũ lưu local tại .local-backup, không đưa lên Git.
