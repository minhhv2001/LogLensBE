ALTER TABLE "LL_ERROR_LOG" ADD ("NOTE_IMAGES" CLOB);

COMMENT ON COLUMN "LL_ERROR_LOG"."NOTE_IMAGES" IS 'Metadata JSON ảnh ghi chú xử lý; file ảnh lưu ở thư mục dữ liệu riêng của server';
