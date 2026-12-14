# LogLensBE

Backend Maven / Java 8 / Spring Boot 2.7.18, 6 entity + 6 repository cho Oracle.

## Cấu hình và chạy

Tất cả key cấu hình nằm trực tiếp trong src/main/resources/application.properties: Oracle, JPA/Hibernate, HikariCP, port 1703, context path /loglens/api và banner. Không dùng file cfg hoặc spring.config.import.

Oracle URL/username/password lấy từ ORACLE_JDBC_URL, ORACLE_USERNAME, ORACLE_PASSWORD khi chạy. Trên máy hiện tại đã có IntelliJ Run Configuration "LogLensBE (local)" với các biến này; file .run/LogLensBE-local.run.xml chỉ giữ local và không nằm trong Git/JAR.

```powershell
.\mvnw.cmd clean verify
java -jar target/loglensbe-1.0.0.jar
```

Dùng JDK 8/JAVA_HOME trỏ tới JDK 8. Chạy terminal/JAR cần cấp ba biến môi trường Oracle cho process; IntelliJ chọn LogLensBE (local).
Health: http://localhost:1703/loglens/api/actuator/health

Package Oracle theo mẫu GPG: com.loglens.oracle.dao, entity, repository, secondentity, secondrepository. Entity dùng Lombok; hai package second* chưa kích hoạt datasource thứ hai.

API ingest/AI/đăng nhập/FCM chưa triển khai. Test dùng H2 riêng trong bộ nhớ; ddl-auto=none trên Oracle.
