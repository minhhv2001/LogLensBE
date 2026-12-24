# LogLensBE — PHÂN TÍCH LỖI

Spring Boot2.7.18, Java8, Maven, Oracle12c+. Backend lưu exception và hàng đợi trước khi AI chạy; app luôn xem được log dù AI tắt/hết quota/lỗi. Không có demo runtime hoặc chẩn đoán giả.

Base URL mặc định http://localhost:1702/loglens/api/v1. Các controller giữ alias /loglens/api cũ. Máy chạy GPG và LogLens cùng lúc phải dùng hai cổng khác nhau. File private application.properties không được đọc/sửa ở lượt này và không đóng gói JAR. Cấu hình công khai trong src/deployment/resource/application.properties.

## SQL do người vận hành tự chạy

Không chạy SQL/migration tự động. Không có khóa ngoại. Chạy riêng các script CHƯA áp dụng, không chạy lại ALTER nếu đã thêm cột:

1. database/developer_auth.sql:8 cột tài khoản/JWT/OTP; không có cờ kiểm tra lần đầu.
2. database/exception_dedupe.sql:6 cột tổng hợp LL_ERROR_LOG, LL_INGEST_RECEIPT nhỏ để chống retry, không lưu CLOB trùng.
3. database/project_environments.sql:ENVIRONMENT của LL_PROJECT và unique CODE_PROJECT+ENVIRONMENT. Dự án hiện có mặc định TEST; không tự sửa các log cũ. Nếu dự án cũ thực tế thuộc môi trường khác, người vận hành tự điều chỉnh sau khi kiểm tra dữ liệu.
4. database/projects_insert.sql:16 cặp TEST/PRODUCTION cho HRM,AOM,KPI,EAM,GPG,HOLARETAIL,FINANCE,ITOPUP; bỏ qua cặp đã tồn tại.
5. database/developers_insert.sql:4 câu INSERT chạy một lần, không reset tài khoản cũ. Username/email: minhhv,anhnq,trungtt,huyln @imediatech.com.vn; họ tên đúng yêu cầu. Mật khẩu 123456 lưu BCrypt cost12,salt riêng; tất cả DEV. ADMIN ban đầu do quản trị viên cấp riêng.

READ_DATE trên LL_NOTIFICATION là trường DUY NHẤT xác định đã xem:NULL chưa xem,có timestamp đã xem, dùng chung tài khoản Dev. Không cần LL_NOTIFICATION_READ. File/entity/repository theo máy đã bỏ khỏi code; không DROP hay đọc bảng thật trên Oracle.

## Tài khoản

Cấu hình LOGLENS_JWT_SECRET (ngẫu nhiên >=32byte); token mặc định 5 ngày (432000 giây), không refresh token. POST /auth/login(username,password), GET /auth/me, POST /auth/logout. JWT ràng buộc X-Device-Id với phiên, không dùng thiết bị để chia cờ đã xem. Đổi mật khẩu/verify email/logout tăng AUTH_VERSION thu hồi token cũ.

Đổi mật khẩu:POST /auth/password/send-code rồi /auth/password/change(currentPassword,newPassword,code). Quên mật khẩu:/auth/password/forgot(email) trả202 thống nhất; /auth/password/reset(email,code,newPassword) rồi đăng nhập lại. Xác thực email độc lập:/auth/email/send-code và /auth/email/verify(code). Mật khẩu mới >=10ký tự hoa/thường/số,<=72byte và khác mật khẩu cũ. Không kiểm tra lần đầu.

SMTP_HOST,SMTP_PORT(587),SMTP_USERNAME,SMTP_PASSWORD,SMTP_FROM cấu hình môi trường hoặc properties local; STARTTLS bắt buộc, timeout10giây. OTP6số,hạn10phút,5lần sai,gửi lại sau60giây; lưu HMAC không lưu mã rõ. Một mã hiện hành mỗi tài khoản; mã mới thay mã cũ. Email cần duy nhất một tài khoản hoạt động để reset. Giới hạn login/gửi mã theo tiến trình; nhiều instance cần rate limit dùng chung ở gateway. Chưa có SMTP/khóa thì API báo chưa cấu hình, không giả gửi mail thành công.

POST /developers chỉ ADMIN, body username/name/code/email, mật khẩu khởi tạo123456 băm BCrypt; không public signup.

## Nhận log và chống trùng

POST /logs nhận JSON từ các service nội bộ, không yêu cầu khóa API hoặc JWT. Body eventId,project,environment(TEST/STAGING/PRODUCTION),occurredAt ISO8601 có timezone,stackTrace; tùy chọn functionName,codeAuthor,codeAuthorEmail,message,host,release,traceId,requestPath,context. Cặp project+environment phải đăng ký trước. Che bí mật, lấy code từ stack chứ không để AI tự tạo, tối đa2MiBJSON/1triệukýtựstack. Các API dành cho Dev tiếp tục dùng JWT.

Cùng eventId+payload →200 duplicate=true, không tăng đếm; đổi payload cùng ID →409. Event mới cùng fingerprint đang mở STATUS1/2 trong hạn gom →202 aggregated=true,cùnglogId/job, chỉ tăng occurrences và thời gian gần nhất. Mặc định24h im lặng,gia hạn khi lặp. Đã xử lý,hết hạn,khác release hoặc sang tháng nguồn →sự cố mới. Không gộp xuyên tháng để thống kê tháng vẫn giữ đủ lượt. Log CLOB giữ mẫu đầu, raw sampleOccurredAt riêng với lastOccurredAt.

Fingerprint gồm dự án/môi trường/release/chức năng/chuỗi exception/code location/stack frames, chuẩn hóa số/UUID/timestamp/request ID. Không khẳng định cùng fingerprint luôn cùng nguyên nhân. Format lạ không có location dùng stack nguyên văn bảo thủ. KEY_HASH vẫn là hash nguyên payload để kiểm tra retry. LL_INGEST_RECEIPT chỉ ID/hash/thời gian, không tự xóa; cần chính sách retry trước khi dọn.

Giới hạn ingest mặc định20req/s/dự án,burst40 theo tiến trình; quá trả429 Retry-After2, producer giữ eventId và backoff. Cấu hình loglens.ingest.dedupe-window-seconds/max-per-second/burst. WorkerAI mặc định3req/phút,100req/ngàyUTC theo tiến trình (tính cả call lỗi), reset khi restart. Hết ngân sách không claimjob, giữpending;429provider cócooldown. Nhiềuinstance cần quota chung để chặn toàncụm. maxInputChars/maxOutputTokens vẫn giới hạn token đầu vào/đầu ra, không cam kết quota provider.

## Log, AI và thông báo

Nhắc lỗi tối đa một lần trong mỗi giai đoạn trạng thái: CRITICAL chưa nhận sau 15 phút, hoặc đang xử lý sau 4 giờ (các ngưỡng có thể cấu hình). Không nhắc lặp mỗi giờ. Chuyển trạng thái sẽ bắt đầu giai đoạn mới; lỗi hoàn thành không được nhắc. Giữ nguyên hộp thư cũ; khi gửi push, bỏ qua lời nhắc đã đọc, hết hiệu lực hoặc bị lời nhắc mới hơn trong cùng giai đoạn thay thế. Không cần đổi schema hay dọn dữ liệu để áp dụng.

Ngay transaction nhận log mới tạo LL_ERROR_LOG,LL_ANALYSIS_JOB PENDING và một LL_NOTIFICATION cho từng Dev hoạt động. Lặp chỉ tăng đếm, không tạo job/noti mới. AI chạyHTTP ngoài transaction; thành công lưu LL_AI_ANALYSIS và cập nhật nội dung cùng noti; không resetREAD_DATE và không spam push mới. AI tắt/thiếukey/quota/lỗi:log và noti vẫn hiển thị;severityUNKNOWN,hasAiAnalysis=false. Hết lượt retry là DEAD, vẫn GETchi tiết/nhậnxửlý/ghi chú bình thường. Không dùng RULES giảAI.

Gemini config loglens.analysis.enabled/api-key/model/base-url trong example; khóa ở server. Chỉ gửi stack đãche/môi trường/chức năng, không gắn usernameDB/contextnghiệpvụ vào prompt. Chẩn đoán cần Dev xác minh. FCM tùy chọn cần serviceaccount ngoàiGit và Firebase Android tương ứng. Mỗi Dev hiện1bindingFCM theo schema; polling dùng được khi chưa có FCM. POST/devices đăng ký đúnginstallationJWT,DELETE/devices/{id} gỡ binding. Logout gỡ token của thiết bị đăng xuất. Payloadpush có incidentId/eventId/type/recipientId và metadata ngắn project/environment/codeAuthor; không chứa stack hoặc credential.

Hộp thư GET/notifications có phân trang/bộ lọc; /notifications/changes?afterId=… đọc tăngdần cho polling. Response unreadCount/latestId/developerId; không có trạng thái xem theo máy. POST/notifications/{id}/read hoặc /notifications/incident/{id}/read body read:true; READ_DATE giữ thời điểm đầu. /notifications/read-all body upToId:latestId, noti mới hơn không bị đọc nhầm. Quyền lấyIDDev từJWT, không tin ID client. Noti mở đúng GET/incidents/{id}; thất bại không đánh dấu xem.

## API màn hình

GET/projects: mã và projectEnvironments. GET/dashboard:project/environment/from/to(epochms), counts/trend/byProject/priority. Đếm sự cố đãgom theo lầnphátsinh gần nhất;summary cótotalOccurrences/duplicateEvents cho nhóm đượclọc, không giảlịch sử riêng từnglượt. PriorityAI CRITICAL/HIGH tốiđa5; không cóAI vẫn tính nhómchưa phânloại.

GET/incidents:limit1–100,cursor,project,environment,from,to,status,severity,q,function,exceptionType,analyzedOnly. Mặc định gồm cả chưaAI; preview nhỏ, fullCLOB chỉ GET/incidents/{id}. Bấmnoti cũng dùng endpointnày. POST/incidents/{id}/status chỉ body status; tiếpnhận lưu IDDevJWT, hoànthành/mởlại chỉ người tiếpnhận/ADMIN. POST/incidents/{id}/notes body text,previousText thay NOTE_RESOLUTION; retrycùngtext khôngnhânđôi, xungđột409. Không tạo bảng lịch sử/JSONnote.

GET/statistics:year1970–2100,project,environment,exceptionType,projectOrderASC/DESC; đủ12tháng theo múigiờAsia/Ho_Chi_Minh,cơcấu top20 loại+Khác,xếphạng top50dựán+Khác cả0lỗi,top10nhómlặpxuấthiện>=2. ĐếmSUM(OCCURRENCE_COUNT);nhóm cùngproject/env/type/class/hàm/file/dòng. Loạilỗigốc TYPE_ROOT_EXCEPTION fallbackTYPE_EXCEPTION/UNKNOWN. Tấtcảquerycùngsnapshot, khôngquétCLOB; khôngcóDB thì503khôngtrảsốgiả.

## Kiểm tra đã thực hiện

Đã biên dịch Java backend và Android, không khởi động Spring/Oracle hoặc chạy bộ test DB. GPG biên dịch riêng và phép thử exceptiongiả/HTTPloopbackstub đã qua root/frame/owner/time/redaction/retry/coalescing/causecycle. Chưa xác nhận end-to-end trên Oracle/Firebase/SMTP thật. Không pushGit.



Logging server dùng Lombok `@Log4j2` trực tiếp trong controller/service/worker. Có log cho các API, kết quả xử lý, AI, FCM, SMTP và ngoại lệ; không ghi body, mật khẩu, OTP, JWT hoặc token FCM. Log ra console và `logs/loglens.log`; chỉnh bằng `logging.level.*` và `logging.file.name` trong application.properties. Reload Maven rồi restart backend để áp dụng.

Hồ sơ Dev và avatar: trước khi chạy bản mới, người vận hành tự chạy `database/developer_profile.sql` thêm PHONE_NUMBER VARCHAR2(20 BYTE), AVATAR_IMAGE CLOB vào LL_DEVELOPER. Không thêm bảng hay khóa ngoại. GET/PUT `/developers/me` đọc/sửa hồ sơ của Dev theo JWT; PUT `/developers/me/avatar` nhận JPEG/PNG data URL tối đa 96 KB ảnh và 512 x 512 pixel, chuỗi rỗng để xóa. Server chuẩn hóa JPEG. resolvedCount/inProgressCount đếm sự cố STATUS=3/2, IS_SIMULATED=0, ID_ASSIGNED_DEVELOPER đúng Dev; không thêm cột đếm và không đếm số lần lặp.


## Firebase khi chuyển môi trường

`loglens.push.service-account-file=${FCM_SERVICE_ACCOUNT_FILE:./secrets/firebase-service-account.json}` dùng file ngoài JAR. Mặc định đặt file trong `secrets/firebase-service-account.json`, tính từ thư mục làm việc khi khởi động backend. Khi triển khai, chép file khóa riêng vào thư mục đó trên máy đích hoặc đặt biến môi trường `FCM_SERVICE_ACCOUNT_FILE` trỏ đến file được mount trên máy đích. Không đưa khóa service account vào Git, JAR hoặc app Android.

`application.properties` riêng không được đóng gói vào JAR. Khi chạy JAR trên server, đặt cấu hình của môi trường tại `./config/application.properties` hoặc truyền vị trí bằng `--spring.config.additional-location=file:/duong-dan/config/`.


## Top Dev theo tác giả exception

GET /loglens/api/v1/statistics/developers/top cần JWT Dev và X-Device-Id như API hồ sơ. Mặc định cả năm hiện tại theo múi giờ loglens.dashboard.time-zone; fromDate/toDate trong response là ngày đầu/ngày cuối có tính cả hai ngày, from/toExclusive là epoch milliseconds.

- Cả năm: /statistics/developers/top?year=2026
- Theo tháng: /statistics/developers/top?year=2026&month=12
- Khoảng ngày: /statistics/developers/top?fromDate=2026-01-01&toDate=2026-12-31 (không gửi year/month cùng lúc; tối đa 5 năm).
- metric=INCIDENTS mặc định: số nhóm sự cố có lượt phát sinh trong khoảng. metric=OCCURRENCES: số lượt sự kiện đã tiếp nhận, không đếm lại retry cùng eventId. Có bộ lọc project/environment, limit tối đa 20. Cùng số đếm chính được đồng hạng; Dev 0 lỗi không có hạng.

Tác giả dùng ID_CODE_AUTHOR đã lưu, hoặc đối chiếu NAME_CODE_AUTHOR với mã Dev, username, email hoặc họ tên khớp duy nhất sau chuẩn hóa Unicode, chữ hoa/thường và khoảng trắng. Nguồn có thể gửi codeAuthor là mã Dev hoặc email để đối chiếu ổn định hơn họ tên. Không lấy ID_ASSIGNED_DEVELOPER và không suy đoán tác giả bằng AI. Log chưa đối chiếu được nằm trong unknownIncidents/unknownOccurrences. Tài khoản hoạt động 0 lỗi vẫn xuất hiện; tài khoản đã khóa chỉ xuất hiện khi có lỗi trong khoảng.

LL_INGEST_RECEIPT cung cấp từng lượt phát sinh, nên lọc theo ngày dùng đúng thời gian của từng sự kiện. Nhóm cũ hoàn toàn chưa có receipt dùng ngày đầu và bộ đếm đã lưu, được công bố qua legacyIncidents; không thể tách chính xác từng lượt lịch sử chưa được ghi nhận. Avatar chỉ lấy cho tối đa 20 Dev trả về; không trả entity chứa mật khẩu, token, email hay OTP. Số tổng luôn tính toàn bộ Dev kể cả khi hasMore=true. Không cần bảng/cột mới cho chức năng này.


Preview thông báo mới chỉ gồm dự án, môi trường và tác giả chức năng; kết quả AI đầy đủ nằm ở màn/API chi tiết lỗi. API hộp thư trả thêm codeAuthor; FCM data-only gửi project/environment/codeAuthor với độ dài giới hạn để Android hiện cùng định dạng ngắn khi app chạy nền. Không gửi exception, vị trí code hay kết quả AI trong push. Không cần thay đổi schema.


Phiên đăng nhập có hạn tuyệt đối tối đa 5 ngày từ lần nhập tài khoản/mật khẩu thành công (`loglens.auth.token-seconds=432000`). Mở app, đồng bộ, thay đổi cài đặt không kéo dài hạn. Đổi mật khẩu/xác thực email cấp token mới do AUTH_VERSION thay đổi nhưng giữ thời điểm hết hạn của phiên cũ. Hết hạn backend trả 401, app yêu cầu đăng nhập lại; không dùng refresh token. Token đã cấp trước khi đổi cấu hình giữ hạn cũ: restart backend rồi đăng nhập lại để nhận token theo chính sách mới. Không đổi secret hoặc dữ liệu DB cho thay đổi này.


OTP được gửi cách nhau tối thiểu 60 giây trên cùng tài khoản, dùng OTP_SENT_DATE đã có và khóa hàng như trước. OTP_COOLDOWN trả Retry-After bằng số giây còn lại để app đếm đúng. Trần phụ theo giờ: 60 lượt/tài khoản cho gửi OTP, 60 lượt/email và 120 lượt/IP cho quên mật khẩu; giới hạn sai OTP và các API đăng nhập/đổi mật khẩu giữ nguyên. Thời hạn mã vẫn 600 giây. Không cần SQL mới cho thay đổi này.


PUT /developers/me nhận name, phoneNumber và email (tùy chọn cho client cũ). Đổi email kiểm tra hợp lệ và trùng; xóa EMAIL_VERIFIED_DATE/OTP cũ, tăng AUTH_VERSION và trả thêm session mới với thời điểm hết hạn cũ. App phải thay session bằng dữ liệu đó. Không thêm cột. Người vận hành tự chạy database/developer_email_unique.sql để chặn email trùng kể cả cập nhật đồng thời; assistant không thực hiện SQL trên Oracle.

## Đóng gói deployment

Chạy `mvn -Dmaven.test.skip=true clean package` để tạo `deployment/lib/application.jar`, các thư viện runtime trong `deployment/lib`, tài nguyên/config trong `deployment/resource` và `deployment/run.sh`. Không chạy ứng dụng hay SQL trong bước build.

Đưa thư mục deployment lên Ubuntu, điền cấu hình ở `resource/application.properties`, đặt Firebase service account trong `secrets/firebase-service-account.json` rồi chạy `bash run.sh start`. Cấu hình DB trong bản mẫu để trống; file cấu hình riêng trên máy không được đọc/copy vào gói build. Ảnh được lưu ở `data/incident-images` theo working directory deployment.

Quản lý tiến trình: `bash run.sh start`, `bash run.sh stop`, `bash run.sh restart`, `bash run.sh status`. Log console ở `logs/console.log`, PID ở `loglens.pid`. Script tự lấy thư mục đặt nó làm BASE_DIR. Dùng `PORT=1704 bash run.sh start` nếu 1702 đã được GPG sử dụng; PORT trong script được truyền trực tiếp vào backend. Có thể đặt JAVA_HOME/JAVA_BIN và HEAP_SIZE theo server.
