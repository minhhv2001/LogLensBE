# Luồng dự kiến LogLensBE → LogLensApp

## Hiện đã có

- Spring Boot 2.7.18 / Java 8, Maven Wrapper 3.9.9, API mẫu, validation, Actuator và 8 integration tests.
- Cấu hình SERVER_PORT, mẫu biến môi trường, helper chọn JDK 8 và chạy JAR.

## Chưa triển khai trong lượt chuẩn bị này

- Nhận và lưu exception từ hệ thống khác, worker/hàng đợi, lưu trữ incident.
- Phân tích AI thực tế, xác thực/định tuyến Dev, hộp thư và đăng ký token FCM.
- Các endpoint theo hợp đồng app trong `app-contract/openapi.yaml`.

## Quyết định ghép

AI chạy tại backend. App Android chỉ hiển thị chẩn đoán, nhận cảnh báo và cập nhật xử lý. Log là dữ liệu đầu vào, không phải chỉ dẫn để AI tự thực thi lệnh. Không đặt khóa AI/Firebase service account trong APK.

1. Làm API ingest với project, service, environment, codeAuthor, sourceHost, release, occurredAt và raw stack trace; dùng eventId chống trùng.
2. Che dữ liệu, gom lỗi theo project/service/environment/fingerprint; giữ timestamp nguồn riêng với lúc nhận.
3. Worker gọi AI từ backend, giữ class/hàm/dòng lấy từ stack trace; đánh dấu rõ kết quả demo/dự phòng.
4. Lưu incident và notification trước khi gửi push; triển khai GET danh sách/chi tiết, status, notes theo schema của app.
5. Ghép hộp thư, read state và FCM; backend lưu token theo danh tính người dùng/installationId và kiểm tra quyền truy cập.

App hiện cấu hình endpoint mặc định /api/...; skeleton này chỉ có /api/v1/info, /api/v1/echo và /actuator/health. Sau khi có API nghiệp vụ, chỉnh base URL/token trong app; không coi echo hoặc actuator health là API incident.

Giữ nguyên nền Java 8 hiện tại theo project. Có thể bắt đầu bằng HTTP ingest; chọn broker/database sau khi chốt hạ tầng, không cần cài RabbitMQ/Kafka/database để chạy khung này.
