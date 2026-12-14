# LogLensBE — PHÂN TÍCH LỖI

Spring Boot2.7.18, Java8, Maven, Oracle12c+. Backend lưu exception và hàng đợi trước khi AI chạy; app luôn xem được log dù AI tắt/hết quota/lỗi. Không có demo runtime hoặc chẩn đoán giả.

Base URL mặc định http://localhost:1703/loglens/api/v1. Các controller giữ alias /loglens/api cũ. Máy chạy GPG và LogLens cùng lúc phải dùng hai cổng khác nhau. File private application.properties không được đọc/sửa ở lượt này và không đóng gói JAR. Cấu hình công khai trong src/main/resources/application.properties.example.

## SQL do người vận hành tự chạy

Không chạy SQL/migration tự động. Không có khóa ngoại. Chạy riêng các script CHƯA áp dụng, không chạy lại ALTER nếu đã thêm cột:

1. database/developer_auth.sql:8 cột tài khoản/JWT/OTP; không có cờ kiểm tra lần đầu.
2. database/exception_dedupe.sql:6 cột tổng hợp LL_ERROR_LOG, LL_INGEST_RECEIPT nhỏ để chống retry, không lưu CLOB trùng.
3. database/project_environments.sql:ENVIRONMENT của LL_PROJECT và unique CODE_PROJECT+ENVIRONMENT. Dự án hiện có mặc định TEST; không tự sửa các log cũ. Nếu dự án cũ thực tế thuộc môi trường khác, người vận hành tự điều chỉnh sau khi kiểm tra dữ liệu.
4. database/projects_insert.sql:16 cặp TEST/PRODUCTION cho HRM,AOM,KPI,EAM,GPG,HOLARETAIL,FINANCE,ITOPUP; bỏ qua cặp đã tồn tại.
5. database/developers_insert.sql:4 câu INSERT chạy một lần, không reset tài khoản cũ. Username/email: minhhv,anhnq,trungtt,huyln @imediatech.com.vn; họ tên đúng yêu cầu. Mật khẩu 123456 lưu BCrypt cost12,salt riêng; tất cả DEV. ADMIN ban đầu do quản trị viên cấp riêng.

READ_DATE trên LL_NOTIFICATION là trường DUY NHẤT xác định đã xem:NULL chưa xem,có timestamp đã xem, dùng chung tài khoản Dev. Không cần LL_NOTIFICATION_READ. File/entity/repository theo máy đã bỏ khỏi code; không DROP hay đọc bảng thật trên Oracle.

## Tài khoản

Cấu hình LOGLENS_JWT_SECRET (ngẫu nhiên >=32byte); token mặc định1giờ, không refresh token. POST /auth/login(username,password), GET /auth/me, POST /auth/logout. JWT ràng buộc X-Device-Id với phiên, không dùng thiết bị để chia cờ đã xem. Đổi mật khẩu/verify email/logout tăng AUTH_VERSION thu hồi token cũ.

Đổi mật khẩu:POST /auth/password/send-code rồi /auth/password/change(currentPassword,newPassword,code). Quên mật khẩu:/auth/password/forgot(email) trả202 thống nhất; /auth/password/reset(email,code,newPassword) rồi đăng nhập lại. Xác thực email độc lập:/auth/email/send-code và /auth/email/verify(code). Mật khẩu mới >=10ký tự hoa/thường/số,<=72byte và khác mật khẩu cũ. Không kiểm tra lần đầu.

SMTP_HOST,SMTP_PORT(587),SMTP_USERNAME,SMTP_PASSWORD,SMTP_FROM cấu hình môi trường hoặc properties local; STARTTLS bắt buộc, timeout10giây. OTP6số,hạn10phút,5lần sai,gửi lại sau60giây; lưu HMAC không lưu mã rõ. Một mã hiện hành mỗi tài khoản; mã mới thay mã cũ. Email cần duy nhất một tài khoản hoạt động để reset. Giới hạn login/gửi mã theo tiến trình; nhiều instance cần rate limit dùng chung ở gateway. Chưa có SMTP/khóa thì API báo chưa cấu hình, không giả gửi mail thành công.

POST /developers chỉ ADMIN, body username/name/code/email, mật khẩu khởi tạo123456 băm BCrypt; không public signup.

## Nhận log và chống trùng

POST /logs dùng X-LogLens-Key từ LOGLENS_INGEST_API_KEY, khác JWT Dev. Body eventId,project,environment(TEST/STAGING/PRODUCTION),occurredAt ISO8601 có timezone,stackTrace; tùy chọn functionName,codeAuthor,message,host,release,traceId,requestPath,context. Cặp project+environment phải đăng ký trước. Che bí mật, lấy code từ stack chứ không để AI tự tạo, tối đa2MiBJSON/1triệukýtựstack.

Cùng eventId+payload →200 duplicate=true, không tăng đếm; đổi payload cùng ID →409. Event mới cùng fingerprint đang mở STATUS1/2 trong hạn gom →202 aggregated=true,cùnglogId/job, chỉ tăng occurrences và thời gian gần nhất. Mặc định24h im lặng,gia hạn khi lặp. Đã xử lý,hết hạn,khác release hoặc sang tháng nguồn →sự cố mới. Không gộp xuyên tháng để thống kê tháng vẫn giữ đủ lượt. Log CLOB giữ mẫu đầu, raw sampleOccurredAt riêng với lastOccurredAt.

Fingerprint gồm dự án/môi trường/release/chức năng/chuỗi exception/code location/stack frames, chuẩn hóa số/UUID/timestamp/request ID. Không khẳng định cùng fingerprint luôn cùng nguyên nhân. Format lạ không có location dùng stack nguyên văn bảo thủ. KEY_HASH vẫn là hash nguyên payload để kiểm tra retry. LL_INGEST_RECEIPT chỉ ID/hash/thời gian, không tự xóa; cần chính sách retry trước khi dọn.

Giới hạn ingest mặc định20req/s/dự án,burst40 theo tiến trình; quá trả429 Retry-After2, producer giữ eventId và backoff. Cấu hình loglens.ingest.dedupe-window-seconds/max-per-second/burst. WorkerAI mặc định3req/phút,100req/ngàyUTC theo tiến trình (tính cả call lỗi), reset khi restart. Hết ngân sách không claimjob, giữpending;429provider cócooldown. Nhiềuinstance cần quota chung để chặn toàncụm. maxInputChars/maxOutputTokens vẫn giới hạn token đầu vào/đầu ra, không cam kết quota provider.

## Log, AI và thông báo

Ngay transaction nhận log mới tạo LL_ERROR_LOG,LL_ANALYSIS_JOB PENDING và một LL_NOTIFICATION cho từng Dev hoạt động. Lặp chỉ tăng đếm, không tạo job/noti mới. AI chạyHTTP ngoài transaction; thành công lưu LL_AI_ANALYSIS và cập nhật nội dung cùng noti; không resetREAD_DATE và không spam push mới. AI tắt/thiếukey/quota/lỗi:log và noti vẫn hiển thị;severityUNKNOWN,hasAiAnalysis=false. Hết lượt retry là DEAD, vẫn GETchi tiết/nhậnxửlý/ghi chú bình thường. Không dùng RULES giảAI.

Gemini config loglens.analysis.enabled/api-key/model/base-url trong example; khóa ở server. Chỉ gửi stack đãche/môi trường/chức năng, không gắn usernameDB/contextnghiệpvụ vào prompt. Chẩn đoán cần Dev xác minh. FCM tùy chọn cần serviceaccount ngoàiGit và Firebase Android tương ứng. Mỗi Dev hiện1bindingFCM theo schema; polling dùng được khi chưa có FCM. POST/devices đăng ký đúnginstallationJWT,DELETE/devices/{id} gỡ binding. Logout gỡ token của thiết bị đăng xuất. Payloadpush có incidentId/eventId/type/recipientId; không chứa stack hoặc credential.

Hộp thư GET/notifications có phân trang/bộ lọc; /notifications/changes?afterId=… đọc tăngdần cho polling. Response unreadCount/latestId/developerId; không có trạng thái xem theo máy. POST/notifications/{id}/read hoặc /notifications/incident/{id}/read body read:true; READ_DATE giữ thời điểm đầu. /notifications/read-all body upToId:latestId, noti mới hơn không bị đọc nhầm. Quyền lấyIDDev từJWT, không tin ID client. Noti mở đúng GET/incidents/{id}; thất bại không đánh dấu xem.

## API màn hình

GET/projects: mã và projectEnvironments. GET/dashboard:project/environment/from/to(epochms), counts/trend/byProject/priority. Đếm sự cố đãgom theo lầnphátsinh gần nhất;summary cótotalOccurrences/duplicateEvents cho nhóm đượclọc, không giảlịch sử riêng từnglượt. PriorityAI CRITICAL/HIGH tốiđa5; không cóAI vẫn tính nhómchưa phânloại.

GET/incidents:limit1–100,cursor,project,environment,from,to,status,severity,q,function,exceptionType,analyzedOnly. Mặc định gồm cả chưaAI; preview nhỏ, fullCLOB chỉ GET/incidents/{id}. Bấmnoti cũng dùng endpointnày. POST/incidents/{id}/status chỉ body status; tiếpnhận lưu IDDevJWT, hoànthành/mởlại chỉ người tiếpnhận/ADMIN. POST/incidents/{id}/notes body text,previousText thay NOTE_RESOLUTION; retrycùngtext khôngnhânđôi, xungđột409. Không tạo bảng lịch sử/JSONnote.

GET/statistics:year1970–2100,project,environment,exceptionType,projectOrderASC/DESC; đủ12tháng theo múigiờAsia/Ho_Chi_Minh,cơcấu top20 loại+Khác,xếphạng top50dựán+Khác cả0lỗi,top10nhómlặpxuấthiện>=2. ĐếmSUM(OCCURRENCE_COUNT);nhóm cùngproject/env/type/class/hàm/file/dòng. Loạilỗigốc TYPE_ROOT_EXCEPTION fallbackTYPE_EXCEPTION/UNKNOWN. Tấtcảquerycùngsnapshot, khôngquétCLOB; khôngcóDB thì503khôngtrảsốgiả.

## Kiểm tra đã thực hiện

Đã biên dịch Java backend và Android, không khởi động Spring/Oracle hoặc chạy bộ test DB. GPG biên dịch riêng và phép thử exceptiongiả/HTTPloopbackstub đã qua root/frame/owner/time/redaction/retry/coalescing/causecycle. Chưa xác nhận end-to-end trên Oracle/Firebase/SMTP thật. Không pushGit.



Logging server dùng Lombok `@Log4j2` trực tiếp trong controller/service/worker. Có log cho các API, kết quả xử lý, AI, FCM, SMTP và ngoại lệ; không ghi body, mật khẩu, OTP, JWT hoặc token FCM. Log ra console và `logs/loglens.log`; chỉnh bằng `logging.level.*` và `logging.file.name` trong application.properties. Reload Maven rồi restart backend để áp dụng.
