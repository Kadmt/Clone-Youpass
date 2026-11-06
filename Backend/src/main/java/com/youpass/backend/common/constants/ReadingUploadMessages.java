package com.youpass.backend.common.constants;

public final class ReadingUploadMessages {
    public static final String FILE_EMPTY = "File tải lên không được để trống.";
    public static final String FILE_INVALID_FORMAT = "Hệ thống chỉ hỗ trợ định dạng file Word (.docx).";
    public static final String RATE_LIMIT_EXCEEDED ="Bạn đang có %d đề thi đang được xử lý. Vui lòng đợi hoàn tất trước khi tải lên đề thi mới.";
    public static final String TASK_ACCEPTED = "File đã được tiếp nhận thành công. Tiến trình phân tích AI đang chạy ngầm.";
    public static final String TASK_NOT_FOUND = "Không tìm thấy task upload với ID: %s";
    public static final String FILE_NOT_FOUND = "Không tìm thấy file gốc trên hệ thống lưu trữ.";
    public static final String SAVE_DATA_EMPTY = "Dữ liệu đề thi lưu không được để trống.";
}
